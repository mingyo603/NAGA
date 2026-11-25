const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");

const PENDING = 0;
const APPROVED = 1;
const REJECTED = 2;

function requireAuth(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError(
      "unauthenticated",
      "로그인이 필요합니다."
    );
  }

  return request.auth.uid;
}

function isBlank(value) {
  return typeof value !== "string" ||
    value.trim().length === 0;
}

function validId(value) {
  return !isBlank(value) &&
    !value.includes("/") &&
    value !== "." &&
    value !== ".." &&
    value.length <= 150;
}

function validateChild(data) {
  if (!data || !validId(data.kg_id) ||
      !validId(data.class_id)) {

    throw new HttpsError(
      "invalid-argument",
      "기관 ID와 반 ID가 필요합니다."
    );
  }

  if (isBlank(data.name) ||
      data.name.trim().length > 100) {

    throw new HttpsError(
      "invalid-argument",
      "아이 이름을 확인해주세요."
    );
  }

  if (typeof data.birth_date !== "string" ||
      !/^\d{4}-\d{2}-\d{2}$/.test(data.birth_date)) {

    throw new HttpsError(
      "invalid-argument",
      "생년월일 형식을 확인해주세요."
    );
  }

  const birthDate = new Date(
    `${data.birth_date}T00:00:00Z`
  );

  if (Number.isNaN(birthDate.getTime()) ||
      birthDate.toISOString().slice(0, 10) !== data.birth_date ||
      birthDate.getTime() > Date.now()) {

    throw new HttpsError(
      "invalid-argument",
      "올바른 생년월일을 입력해주세요."
    );
  }

  if (data.gender != null &&
      !["M", "F"].includes(data.gender)) {

    throw new HttpsError(
      "invalid-argument",
      "성별 정보를 확인해주세요."
    );
  }
}

// 보호자 본인의 가입 신청 정보 확인
function validateGuardian(data, uid) {
  if (!Array.isArray(data.guardian_ids) ||
      data.guardian_ids.length !== 1 ||
      data.guardian_ids[0] !== uid) {

    throw new HttpsError(
      "permission-denied",
      "본인 보호자 정보로만 가입을 신청할 수 있습니다."
    );
  }

  if (!data.guardians ||
      typeof data.guardians !== "object" ||
      Object.keys(data.guardians).length !== 1) {

    throw new HttpsError(
      "invalid-argument",
      "보호자 정보가 올바르지 않습니다."
    );
  }

  const guardian = data.guardians[uid];

  if (!guardian ||
      isBlank(guardian.relation) ||
      guardian.relation.trim().length > 50 ||
      guardian.is_primary !== true) {

    throw new HttpsError(
      "invalid-argument",
      "주 보호자 정보를 확인해주세요."
    );
  }

  return {
    [uid]: {
      relation: guardian.relation.trim(),
      is_primary: true
    }
  };
}

// 초대코드 검증
function verifyInviteCode(kindergarten, code) {
  if (typeof code !== "string" ||
      !/^[0-9]{6}$/.test(code)) {

    throw new HttpsError(
      "invalid-argument",
      "6자리 초대코드가 필요합니다."
    );
  }

  if (!kindergarten ||
      kindergarten.invite_code !== code ||
      !(kindergarten.invite_code_expires_at instanceof Timestamp) ||
      kindergarten.invite_code_expires_at.toMillis() <= Date.now()) {

    throw new HttpsError(
      "failed-precondition",
      "유효하지 않거나 만료된 초대코드입니다."
    );
  }
}

// 초대코드 검증 요청 횟수 제한
async function limitAttempts(db, uid) {
  const ref = db.doc(`invite_attempts/${uid}`);

  const allowed = await db.runTransaction(async (tx) => {
    const snapshot = await tx.get(ref);
    const data = snapshot.data() || {};

    const now = Date.now();

    const start = data.window_start instanceof Timestamp
      ? data.window_start.toMillis()
      : 0;

    const active = now - start < 10 * 60 * 1000;
    const count = active ? Number(data.count || 0) : 0;

    if (count >= 10) {
      return false;
    }

    tx.set(ref, {
      window_start: Timestamp.fromMillis(
        active ? start : now
      ),
      count: count + 1
    });

    return true;
  });

  if (!allowed) {
    throw new HttpsError(
      "resource-exhausted",
      "초대코드 조회 횟수를 초과했습니다."
    );
  }
}

// 보호자 계정 및 기존 소속 확인
function validateParent(user, kgId) {
  if (!user || user.role !== "PARENT") {
    throw new HttpsError(
      "permission-denied",
      "보호자 계정만 가입을 신청할 수 있습니다."
    );
  }

  if (user.kg_id != null &&
      user.kg_id !== "" &&
      user.kg_id !== kgId) {

    throw new HttpsError(
      "failed-precondition",
      "이미 다른 원에 소속되어 있습니다."
    );
  }
}

// 보호자의 원생 가입 신청
exports.requestChildEnrollment = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const data = request.data;

    validateChild(data);

    const guardians = validateGuardian(data, uid);

    const db = getFirestore();

    const userRef = db.doc(`users/${uid}`);

    const kgRef = db.doc(
      `kindergartens/${data.kg_id}`
    );

    const classRef = kgRef
      .collection("classes")
      .doc(data.class_id);

    const childRef = db.collection("children").doc();

    // 기관 및 반 정보를 조회하기 전에
    // 보호자 역할과 기존 소속을 확인한다.
    const initialUser = (await userRef.get()).data();

    validateParent(initialUser, data.kg_id);

    const needsInvite =
      initialUser.kg_id !== data.kg_id;

    // 미소속 보호자는 코드 누락 및 잘못된 형식의
    // 요청도 횟수 제한에 포함한다.
    const countedAttempt =
      needsInvite || data.invite_code != null;

    if (countedAttempt) {
      await limitAttempts(db, uid);
    }

    if (needsInvite &&
        (typeof data.invite_code !== "string" ||
         !/^[0-9]{6}$/.test(data.invite_code))) {

      throw new HttpsError(
        "invalid-argument",
        "6자리 초대코드가 필요합니다."
      );
    }

    await db.runTransaction(async (tx) => {
      const userSnapshot = await tx.get(userRef);
      const user = userSnapshot.data();

      // 트랜잭션 내부에서 권한과 소속을 재확인한다.
      validateParent(user, data.kg_id);

      // 소속 변경 경쟁 상황에서 횟수 제한을
      // 거치지 않은 가입 요청은 차단한다.
      if (user.kg_id !== data.kg_id &&
          !countedAttempt) {

        throw new HttpsError(
          "failed-precondition",
          "소속 정보가 변경되었습니다. 다시 시도해주세요."
        );
      }

      const kgSnapshot = await tx.get(kgRef);
      const kindergarten = kgSnapshot.data();

      // 미소속 보호자는 기관 존재 여부를 반환하기 전에
      // 초대코드부터 확인한다.
      if (user.kg_id !== data.kg_id) {
        verifyInviteCode(
          kindergarten,
          data.invite_code
        );
      }

      if (!kindergarten) {
        throw new HttpsError(
          "not-found",
          "기관 또는 반 정보를 찾을 수 없습니다."
        );
      }

      // 초대코드 검증을 통과한 경우에만 반 조회
      const classSnapshot = await tx.get(classRef);

      if (!classSnapshot.exists) {
        throw new HttpsError(
          "not-found",
          "기관 또는 반 정보를 찾을 수 없습니다."
        );
      }

      tx.create(childRef, {
        kg_id: data.kg_id,
        class_id: data.class_id,
        name: data.name.trim(),
        birth_date: data.birth_date,
        gender: data.gender ?? null,
        main_photo_id: null,
        status: PENDING,
        decided_at: null,
        decided_by: null,
        created_at: FieldValue.serverTimestamp(),
        guardians: guardians,
        guardian_ids: [uid]
      });
    });

    return {
      child_id: childRef.id,
      status: PENDING
    };
  }
);

// 담당 교사의 원생 가입 승인 및 거절
exports.decideChildEnrollment = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const data = request.data || {};

    const childId = data.child_id;
    const status = data.status;

    if (!validId(childId) ||
        ![APPROVED, REJECTED].includes(status)) {

      throw new HttpsError(
        "invalid-argument",
        "아이 ID 또는 승인 상태가 올바르지 않습니다."
      );
    }

    const db = getFirestore();

    const childRef = db.doc(`children/${childId}`);
    const teacherRef = db.doc(`users/${uid}`);

    await db.runTransaction(async (tx) => {
      const childSnapshot = await tx.get(childRef);
      const teacherSnapshot = await tx.get(teacherRef);

      const child = childSnapshot.data();
      const teacher = teacherSnapshot.data();

      if (!child) {
        throw new HttpsError(
          "not-found",
          "아이 정보를 찾을 수 없습니다."
        );
      }

      if (!teacher ||
          teacher.role !== "TEACHER" ||
          teacher.kg_id !== child.kg_id) {

        throw new HttpsError(
          "permission-denied",
          "해당 원의 교사만 처리할 수 있습니다."
        );
      }

      if (child.status !== PENDING) {
        throw new HttpsError(
          "failed-precondition",
          "승인 대기 중인 신청만 처리할 수 있습니다."
        );
      }

      if (!validId(child.kg_id) ||
          !validId(child.class_id)) {

        throw new HttpsError(
          "failed-precondition",
          "기관 또는 반 정보가 올바르지 않습니다."
        );
      }

      const classRef = db.doc(
        `kindergartens/${child.kg_id}/classes/${child.class_id}`
      );

      const classSnapshot = await tx.get(classRef);

      if (!classSnapshot.exists ||
          classSnapshot.get("teacher_id") !== uid) {

        throw new HttpsError(
          "permission-denied",
          "해당 반의 담당 교사만 처리할 수 있습니다."
        );
      }

      const guardianRefs = [];

      if (status === APPROVED) {
        if (!Array.isArray(child.guardian_ids) ||
            child.guardian_ids.length !== 1 ||
            !validId(child.guardian_ids[0])) {

          throw new HttpsError(
            "failed-precondition",
            "보호자 정보의 추가 확인이 필요합니다."
          );
        }

        const guardianUid = child.guardian_ids[0];

        if (!child.guardians ||
            !child.guardians[guardianUid] ||
            child.guardians[guardianUid].is_primary !== true) {

          throw new HttpsError(
            "failed-precondition",
            "주 보호자 정보가 올바르지 않습니다."
          );
        }

        const guardianRef = db.doc(
          `users/${guardianUid}`
        );

        const guardianSnapshot =
          await tx.get(guardianRef);

        const guardian = guardianSnapshot.data();

        if (!guardian ||
            guardian.role !== "PARENT" ||
            (
              guardian.kg_id != null &&
              guardian.kg_id !== "" &&
              guardian.kg_id !== child.kg_id
            )) {

          throw new HttpsError(
            "failed-precondition",
            "보호자 회원정보 또는 소속 원이 올바르지 않습니다."
          );
        }

        guardianRefs.push(guardianRef);
      }

      tx.update(childRef, {
        status: status,
        decided_at: FieldValue.serverTimestamp(),
        decided_by: uid
      });

      for (const guardianRef of guardianRefs) {
        tx.update(guardianRef, {
          kg_id: child.kg_id
        });
      }
    });

    return {
      child_id: childId,
      status: status
    };
  }
);