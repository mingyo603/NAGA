const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const {
  createNotificationInTx,
  childJoinRequestNotification,
  childJoinResultNotification
} = require("./enrollmentNotifications");

const PENDING = 0;
const APPROVED = 1;
const REJECTED = 2;
const NOT_ENROLLED = 3; // 원 미가입 (아이 등록만 하고 원 가입 신청 전)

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

  validateChildProfile(data);
}

// 아이 기본정보 확인 (이름, 생년월일, 성별)
// 원생 가입 신청과 아이 등록(registerChild)이 같은 기준을 쓴다.
function validateChildProfile(data) {
  if (!data) {
    throw new HttpsError(
      "invalid-argument",
      "아이 정보가 필요합니다."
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

// 아이와의 관계 확인 (예: "Mother")
function validateRelation(value) {
  if (isBlank(value) ||
      value.trim().length > 50) {

    throw new HttpsError(
      "invalid-argument",
      "아이와의 관계를 확인해주세요."
    );
  }

  return value.trim();
}

// 아이 등록 요청 ID 확인 (재시도 시 중복 생성 방지용)
function validateRequestId(value) {
  if (typeof value !== "string" ||
      !/^[A-Za-z0-9_-]{1,64}$/.test(value)) {

    throw new HttpsError(
      "invalid-argument",
      "요청 ID가 올바르지 않습니다."
    );
  }

  return value;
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
      !/^[A-Z0-9]{6}$/.test(code)) {

    throw new HttpsError(
      "invalid-argument",
      "영문 대문자와 숫자로 구성된 6자리 초대코드가 필요합니다."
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

// 두 등록 API가 같은 보호자 잠금 문서를 사용한다. 기존 아이도 조회하여
// 미가입·대기·승인·거절 상태 모두 한 명 제한에 포함한다.
async function reserveChildSlot(tx, db, uid, childRef) {
  const slot = db.doc(`child_registration_slots/${uid}`);
  await tx.get(slot);
  const existing = await tx.get(db.collection("children")
    .where("guardian_ids", "array-contains", uid).limit(2));
  if (!existing.empty) {
    throw new HttpsError("already-exists", "아이를 한 명만 등록할 수 있습니다. 기존 아이를 이용해주세요.");
  }
  tx.set(slot, { child_id: childRef.id });
}

// [예전 흐름] 보호자의 원생 가입 신청 (아이 생성 + 가입 신청을 한 번에)
// 새 흐름은 registerChild → requestEnrollment. 기존 앱·테스트 호환을 위해 남겨 둔다.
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
         !/^[A-Z0-9]{6}$/.test(data.invite_code))) {

      throw new HttpsError(
        "invalid-argument",
        "영문 대문자와 숫자로 구성된 6자리 초대코드가 필요합니다."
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

      await reserveChildSlot(tx, db, uid, childRef);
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

      // 반 담당 교사에게 가입 요청 알림 (신청과 같은 트랜잭션)
      const teacherId = classSnapshot.get("teacher_id");

      if (validId(teacherId)) {
        createNotificationInTx(
          tx,
          db,
          teacherId,
          childJoinRequestNotification(
            data.name.trim(),
            childRef.id
          )
        );
      }
    });

    return {
      child_id: childRef.id,
      status: PENDING
    };
  }
);

// 보호자의 아이 등록 (계정당 최대 1명)
// 원 미가입(3) 상태로 만든다. 원 가입은 requestEnrollment로 아이별로 따로 신청한다.
// 아이 문서 ID를 `{uid}_{request_id}`로 고정해서, 같은 요청을 재시도해도 아이가 중복으로 생기지 않는다.
exports.registerChild = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const data = request.data || {};

    validateChildProfile(data);

    const relation = validateRelation(data.relation);
    const requestId = validateRequestId(data.request_id);

    const db = getFirestore();

    const userRef = db.doc(`users/${uid}`);
    const childRef = db.doc(`children/${uid}_${requestId}`);

    const status = await db.runTransaction(async (tx) => {
      const userSnapshot = await tx.get(userRef);
      const childSnapshot = await tx.get(childRef);

      const user = userSnapshot.data();

      if (!user || user.role !== "PARENT") {
        throw new HttpsError(
          "permission-denied",
          "보호자 계정만 아이를 등록할 수 있습니다."
        );
      }

      // 같은 요청의 재시도: 이미 만든 아이를 그대로 돌려준다
      if (childSnapshot.exists) {
        if (!childSnapshot.data().guardian_ids?.includes(uid)) {
          throw new HttpsError("permission-denied", "해당 아이의 보호자가 아닙니다.");
        }
        return childSnapshot.get("status");
      }

      await reserveChildSlot(tx, db, uid, childRef);
      tx.create(childRef, {
        kg_id: null,
        class_id: null,
        name: data.name.trim(),
        birth_date: data.birth_date,
        gender: data.gender ?? null,
        main_photo_id: null,
        status: NOT_ENROLLED,
        decided_at: null,
        decided_by: null,
        created_at: FieldValue.serverTimestamp(),
        guardians: {
          [uid]: {
            relation: relation,
            is_primary: true
          }
        },
        guardian_ids: [uid]
      });

      return NOT_ENROLLED;
    });

    return {
      child_id: childRef.id,
      status: status
    };
  }
);

// 보호자의 원 가입 신청 (아이별)
// 원 미가입(3) 또는 거절(2)인 아이만 신청할 수 있고, 신청하면 승인 대기(0)가 된다.
// 보안 검증은 requestChildEnrollment와 같다.
// - 미소속 보호자는 초대코드 누락·형식 오류 요청도 횟수 제한에 포함
// - 기관·반 존재 여부는 초대코드 검증을 통과한 뒤에만 확인 (기관 정보 노출 방지)
// 반 담당 교사 알림을 신청과 같은 트랜잭션에서 만든다.
// → 신청이 저장될 때만 알림이 정확히 한 번 생기고, 이미 대기 중인 아이를 다시 신청하면 거부되어 알림도 다시 가지 않는다.
exports.requestEnrollment = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const data = request.data || {};

    if (!validId(data.child_id) ||
        !validId(data.kg_id) ||
        !validId(data.class_id)) {

      throw new HttpsError(
        "invalid-argument",
        "아이 ID, 기관 ID, 반 ID가 필요합니다."
      );
    }

    const db = getFirestore();

    const childRef = db.doc(`children/${data.child_id}`);
    const userRef = db.doc(`users/${uid}`);

    const kgRef = db.doc(
      `kindergartens/${data.kg_id}`
    );

    const classRef = kgRef
      .collection("classes")
      .doc(data.class_id);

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
         !/^[A-Z0-9]{6}$/.test(data.invite_code))) {

      throw new HttpsError(
        "invalid-argument",
        "영문 대문자와 숫자로 구성된 6자리 초대코드가 필요합니다."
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

      const childSnapshot = await tx.get(childRef);
      const child = childSnapshot.data();

      if (!child) {
        throw new HttpsError(
          "not-found",
          "아이 정보를 찾을 수 없습니다."
        );
      }

      if (!Array.isArray(child.guardian_ids) ||
          !child.guardian_ids.includes(uid)) {

        throw new HttpsError(
          "permission-denied",
          "해당 아이의 보호자만 원 가입을 신청할 수 있습니다."
        );
      }

      if (child.status === PENDING) {
        throw new HttpsError(
          "already-exists",
          "이미 승인을 기다리고 있는 아이입니다."
        );
      }

      if (child.status === APPROVED) {
        throw new HttpsError(
          "already-exists",
          "이미 원에 가입된 아이입니다."
        );
      }

      if (child.status !== NOT_ENROLLED &&
          child.status !== REJECTED) {

        throw new HttpsError(
          "failed-precondition",
          "아이 상태가 올바르지 않습니다."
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

      tx.update(childRef, {
        kg_id: data.kg_id,
        class_id: data.class_id,
        status: PENDING,
        decided_at: null,
        decided_by: null
      });

      // 반 담당 교사에게 가입 요청 알림 (신청과 같은 트랜잭션)
      const teacherId = classSnapshot.get("teacher_id");

      if (validId(teacherId)) {
        createNotificationInTx(
          tx,
          db,
          teacherId,
          childJoinRequestNotification(
            child.name,
            data.child_id
          )
        );
      }
    });

    return {
      child_id: data.child_id,
      status: PENDING
    };
  }
);

// 보호자가 승인 대기 중인 아이의 가입 신청만 취소한다.
exports.cancelChildEnrollment = onCall(async (request) => {
  const uid = requireAuth(request);
  const childId = request.data?.child_id;

  if (!validId(childId)) {
    throw new HttpsError("invalid-argument", "아이 ID가 올바르지 않습니다.");
  }

  const db = getFirestore();
  const childRef = db.doc(`children/${childId}`);
  const userRef = db.doc(`users/${uid}`);

  await db.runTransaction(async (tx) => {
    const user = (await tx.get(userRef)).data();
    const child = (await tx.get(childRef)).data();

    if (!user || user.role !== "PARENT") {
      throw new HttpsError("permission-denied", "보호자 계정만 신청을 취소할 수 있습니다.");
    }
    if (!child) {
      throw new HttpsError("not-found", "아이 정보를 찾을 수 없습니다.");
    }
    if (!Array.isArray(child.guardian_ids) || !child.guardian_ids.includes(uid)) {
      throw new HttpsError("permission-denied", "해당 아이의 보호자만 신청을 취소할 수 있습니다.");
    }
    if (child.status !== PENDING) {
      throw new HttpsError("failed-precondition", "승인 대기 중인 신청만 취소할 수 있습니다.");
    }

    tx.update(childRef, {
      kg_id: null,
      class_id: null,
      status: NOT_ENROLLED,
      decided_at: null,
      decided_by: null
    });
  });

  return { child_id: childId, status: NOT_ENROLLED };
});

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

      // 결과 알림 받을 보호자: guardian_ids 중 사용자 문서가 실제로 있고 역할이 PARENT인 계정만
      // (알림에 아이 이름이 들어가므로 수신 자격을 확인한다. 트랜잭션은 읽기를 쓰기보다 먼저 끝내야 한다)
      const guardianIds = Array.isArray(child.guardian_ids)
        ? [...new Set(child.guardian_ids.filter(validId))]
        : [];

      const guardianSnapshots = guardianIds.length > 0
        ? await tx.getAll(
          ...guardianIds.map((id) => db.doc(`users/${id}`))
        )
        : [];

      const recipients = guardianSnapshots
        .filter((snapshot) =>
          snapshot.exists && snapshot.get("role") === "PARENT")
        .map((snapshot) => snapshot.id);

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

      // 보호자에게 가입 결과 알림 (결정과 같은 트랜잭션)
      // → 결정이 저장될 때만 정확히 한 번 생기고, 이미 처리된 신청은 위에서 거부되어 다시 가지 않는다.
      for (const guardianUid of recipients) {
        createNotificationInTx(
          tx,
          db,
          guardianUid,
          childJoinResultNotification(
            child.name,
            childId,
            status === APPROVED
          )
        );
      }
    });

    return {
      child_id: childId,
      status: status
    };
  }
);

// 담당 교사의 원생 소속 해제. 아이와 보호자 관계 및 과거 하원 기록은 보존한다.
exports.removeChildEnrollment = onCall(async (request) => {
  const uid = requireAuth(request);
  const data = request.data || {};
  const childId = data.child_id;
  const seconds = data.expected_decided_seconds;
  const nanos = data.expected_decided_nanos;

  if (!validId(childId) || !Number.isSafeInteger(seconds) ||
      seconds < 0 || seconds > 253402300799 ||
      !Number.isInteger(nanos) || nanos < 0 || nanos >= 1000000000) {
    throw new HttpsError("invalid-argument", "아이 ID와 승인 시각을 확인해주세요.");
  }

  const db = getFirestore();
  const childRef = db.doc(`children/${childId}`);
  await db.runTransaction(async (tx) => {
    const teacher = (await tx.get(db.doc(`users/${uid}`))).data();
    const child = (await tx.get(childRef)).data();
    if (!teacher || teacher.role !== "TEACHER" || !validId(teacher.kg_id)) {
      throw new HttpsError("permission-denied", "소속 교사만 처리할 수 있습니다.");
    }
    if (!child || child.kg_id !== teacher.kg_id || !validId(child.class_id)) {
      throw new HttpsError("permission-denied", "해당 원의 원생만 처리할 수 있습니다.");
    }
    const classSnapshot = await tx.get(db.doc(
      `kindergartens/${child.kg_id}/classes/${child.class_id}`
    ));
    if (!classSnapshot.exists || classSnapshot.get("teacher_id") !== uid) {
      throw new HttpsError("permission-denied", "담당 반 교사만 내보낼 수 있습니다.");
    }
    if (child.status !== APPROVED || !(child.decided_at instanceof Timestamp) ||
        child.decided_at.seconds !== seconds || child.decided_at.nanoseconds !== nanos) {
      throw new HttpsError("failed-precondition", "가입 상태가 변경되었습니다. 목록을 새로고침해주세요.");
    }

    // 현재 승인 로직과 동일하게 주 보호자 1명인 데이터만 처리한다.
    if (!Array.isArray(child.guardian_ids) || child.guardian_ids.length !== 1 ||
        !validId(child.guardian_ids[0]) ||
        child.guardians?.[child.guardian_ids[0]]?.is_primary !== true) {
      throw new HttpsError("failed-precondition", "보호자 정보를 확인해주세요.");
    }
    const guardianUid = child.guardian_ids[0];
    const guardianRef = db.doc(`users/${guardianUid}`);
    const guardian = (await tx.get(guardianRef)).data();
    if (!guardian || guardian.role !== "PARENT" || guardian.kg_id !== child.kg_id) {
      throw new HttpsError("failed-precondition", "보호자 소속 정보를 확인해주세요.");
    }

    // B 파트 정책: 오늘(KST) 이후 미완료 대리 하원만 소속 해제를 제한한다.
    const today = new Date(Date.now() + 9 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const isCurrentPickup = pickup => typeof pickup.pickup_date === "string" &&
      /^\d{4}-\d{2}-\d{2}$/.test(pickup.pickup_date) && pickup.pickup_date >= today;
    const isActiveRequest = pickup => [10, 20].includes(pickup.request_status) &&
      ![40, 90].includes(pickup.status) && isCurrentPickup(pickup);
    const pickups = await tx.get(db.collection("daily_pickups").where("child_id", "==", childId));
    if (pickups.docs.some(doc => isActiveRequest(doc.data()))) {
      throw new HttpsError("failed-precondition", "미완료 하원 일정이 있어 내보낼 수 없습니다.");
    }
    const siblings = await tx.get(db.collection("children").where("guardian_ids", "array-contains", guardianUid));
    const hasOtherApproved = siblings.docs.some(doc => doc.id !== childId &&
      doc.get("kg_id") === child.kg_id && doc.get("status") === APPROVED);

    if (!hasOtherApproved) {
      // 마지막 소속 원생이면 보호자의 미완료 대리 하원 및 수락 가능 요청도 확인한다.
      const assigned = await tx.get(db.collection("daily_pickups").where("guardian_id", "==", guardianUid));
      if (assigned.docs.some(doc => isActiveRequest(doc.data()))) {
        throw new HttpsError("failed-precondition", "보호자의 미완료 하원 일정이 있습니다.");
      }
      const targets = await tx.get(db.collectionGroup("targets").where("user_id", "==", guardianUid));
      for (const target of targets.docs) {
        if (target.get("response") !== 0) continue;
        const pickupRef = target.ref.parent.parent;
        if (!pickupRef || pickupRef.parent.id !== "daily_pickups") continue;
        const pickup = (await tx.get(pickupRef)).data();
        if (pickup && pickup.request_status === 10 && isActiveRequest(pickup)) {
          throw new HttpsError("failed-precondition", "보호자에게 응답 대기 중인 하원 요청이 있습니다.");
        }
      }
    }

    // 요청 없는 오늘 이후 기본 문서는 새 소속에서 다시 생성할 수 있도록 정리한다.
    for (const pickup of pickups.docs) {
      const record = pickup.data();
      if (isCurrentPickup(record) && record.request_status == null && record.status === 10) {
        tx.delete(pickup.ref);
      }
    }

    tx.update(childRef, {
      kg_id: null,
      class_id: null,
      status: NOT_ENROLLED,
      decided_at: null,
      decided_by: null
    });
    if (!hasOtherApproved) tx.update(guardianRef, { kg_id: null });
  });
  return { child_id: childId, status: NOT_ENROLLED };
});
