/**
 * 파트 C: 알림 푸시 (Cloud Functions 2세대)
 *
 * users/{uid}/notifications/{notiId} 문서가 새로 생기면
 * 받는 사람의 기기(private/info.device_tokens)로 FCM 푸시를 보낸다.
 * - notification_settings에서 그 종류를 꺼 둔 사람에게는 보내지 않는다. (알림 문서는 그대로 남음)
 * - 만료된 토큰은 device_tokens에서 지운다.
 * - data 메시지로 보내서, 앱이 켜져 있으면 앱 안 팝업이, 꺼져 있으면 시스템 알림이 뜬다.
 */
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { setGlobalOptions } = require("firebase-functions/v2");
const logger = require("firebase-functions/logger");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { randomInt, createHash } = require("node:crypto");

// 신규 초대코드는 영문 대문자와 숫자를 모두 포함한 6자리로 생성한다.
function generateMixedInviteCode() {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  let code;
  do {
    code = Array.from({ length: 6 }, () =>
      alphabet[randomInt(alphabet.length)]).join("");
  } while (!/[A-Z]/.test(code) || !/[0-9]/.test(code));
  return code;
}

const {
  createNotificationInTx,
  teacherJoinRequestNotification,
} = require("./enrollmentNotifications");

initializeApp();

// Firestore 데이터베이스 위치와 같아야 한다.
setGlobalOptions({ region: "asia-northeast3", maxInstances: 10 });

/** 지워야 하는 토큰 오류 (앱 삭제·토큰 만료) */
const DEAD_TOKEN_ERRORS = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

exports.sendPushOnNotification = onDocumentCreated(
  "users/{uid}/notifications/{notiId}",
  async (event) => {
    const snap = event.data;
    if (!snap) return;

    const { uid, notiId } = event.params;
    const noti = snap.data() || {};
    const db = getFirestore();
    const infoRef = db.doc(`users/${uid}/private/info`);

    const infoSnap = await infoRef.get();
    const info = infoSnap.exists ? infoSnap.data() : {};

    // 1. 알림 설정에서 꺼 둔 종류면 보내지 않음
    const settings = info.notification_settings || {};
    if (settings[noti.noti_type] === false) {
      logger.info("알림 설정이 꺼져 있어 푸시 안 보냄", { uid, notiId, type: noti.noti_type });
      return;
    }

    // 2. 받는 사람 기기 토큰
    const tokens = (info.device_tokens || []).filter((t) => t && t.fcm_token);
    if (tokens.length === 0) {
      logger.info("등록된 기기가 없음", { uid, notiId });
      return;
    }

    // 3. 푸시
    const response = await getMessaging().sendEachForMulticast({
      tokens: tokens.map((t) => t.fcm_token),
      data: {
        noti_id: notiId,
        noti_type: String(noti.noti_type || ""),
        title: String(noti.title || ""),
        body: String(noti.body || ""),
        ref_type: String(noti.ref_type || ""),
        ref_id: String(noti.ref_id || ""),
      },
      android: { priority: "high" },
    });

    // 4. 만료된 토큰 정리
    const dead = [];
    response.responses.forEach((r, i) => {
      if (!r.success && r.error && DEAD_TOKEN_ERRORS.has(r.error.code)) {
        dead.push(tokens[i]);
      }
    });

    if (dead.length > 0) {
      await infoRef.update({
        device_tokens: FieldValue.arrayRemove(...dead),
      });
    }

    logger.info("푸시 발송", {
      uid,
      notiId,
      success: response.successCount,
      failure: response.failureCount,
      removed: dead.length,
    });
  }
);

// ─────────────────────────────────────────────
// 파트 B: 하원 요청 자동 만료 (5분마다)
// ─────────────────────────────────────────────

const REQUEST_EXPIRE_MINUTES = 60;
const REQUEST_PENDING = 10;
const REQUEST_EXPIRED = 90;
const RESPONSE_WAITING = 0;
const RESPONSE_EXPIRED = 3;
const PICKUP_WAITING = 10;

/** 한국 날짜 "yyyy-MM-dd" */
function todayKst() {
  return new Date(
    Date.now() + 9 * 60 * 60 * 1000
  ).toISOString().slice(0, 10);
}

exports.expirePickupRequests = onSchedule(
  { schedule: "every 5 minutes", timeZone: "Asia/Seoul" },
  async () => {
    const db = getFirestore();

    const cutoff = Timestamp.fromMillis(
      Date.now() - REQUEST_EXPIRE_MINUTES * 60 * 1000
    );

    const today = todayKst();

    const [byTime, byDate] = await Promise.all([
      db.collection("daily_pickups")
        .where("request_status", "==", REQUEST_PENDING)
        .where("requested_at", "<=", cutoff)
        .get(),

      db.collection("daily_pickups")
        .where("request_status", "==", REQUEST_PENDING)
        .where("pickup_date", "<", today)
        .get(),
    ]);

    const refs = new Map();

    for (const d of [...byTime.docs, ...byDate.docs]) {
      refs.set(d.id, d.ref);
    }

    let expired = 0;

    for (const ref of refs.values()) {
      try {
        if (await expireOne(db, ref, cutoff, today)) {
          expired++;
        }
      } catch (e) {
        logger.error("하원 요청 만료 실패", {
          pickupId: ref.id,
          error: e.message,
        });
      }
    }

    logger.info("하원 요청 만료 실행", {
      checked: refs.size,
      expired,
    });
  }
);

/** 하원 한 건을 만료 처리한다. */
async function expireOne(db, ref, cutoff, today) {
  const targetsSnap = await ref.collection("targets").get();

  const result = await db.runTransaction(async (tx) => {
    // 읽기
    const snap = await tx.get(ref);
    const p = snap.data();

    if (!p || p.request_status !== REQUEST_PENDING) {
      return null;
    }

    const timedOut =
      p.requested_at &&
      p.requested_at.toMillis() <= cutoff.toMillis();

    const pastDay =
      p.pickup_date && p.pickup_date < today;

    if (!timedOut && !pastDay) {
      return null;
    }

    const targets = await Promise.all(
      targetsSnap.docs.map((d) => tx.get(d.ref))
    );

    // 쓰기
    tx.update(ref, {
      request_status: REQUEST_EXPIRED,
    });

    for (const t of targets) {
      if (t.exists && t.get("response") === RESPONSE_WAITING) {
        tx.update(t.ref, {
          response: RESPONSE_EXPIRED,
          responded_at: FieldValue.serverTimestamp(),
        });
      }
    }

    return {
      to: p.requested_by || p.guardian_id || "",
      notify:
        Boolean(timedOut) &&
        !pastDay &&
        p.status === PICKUP_WAITING,
    };
  });

  if (result === null) return false;

  // 요청한 보호자에게 알림
  if (result.to && result.notify) {
    await db.collection(
      `users/${result.to}/notifications`
    ).add({
      noti_type: "PICKUP_CANCELED",
      title: "하원 요청이 만료됐어요",
      body: `${REQUEST_EXPIRE_MINUTES}분 동안 수락한 보호자가 없어요. 다시 요청하거나 직접 데리러 가 주세요`,
      ref_type: "PICKUP",
      ref_id: ref.id,
      is_read: false,
      created_at: FieldValue.serverTimestamp(),
    });
  }

  return true;
}

// ─────────────────────────────────────────────
// 파트 A: 초대코드 검증 및 교사 원 가입
// ─────────────────────────────────────────────

const TEACHER_PENDING = 0;
const TEACHER_APPROVED = 1;
const TEACHER_REJECTED = 2;
const MAX_CODE_ATTEMPTS = 20;
const MAX_CLASS_NAME_LENGTH = 30;

// 로그인 여부 확인
function requireAuthenticated(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError(
      "unauthenticated",
      "로그인이 필요합니다."
    );
  }

  return request.auth.uid;
}

// 문자열 공백 확인
function isBlank(value) {
  return typeof value !== "string" ||
    value.trim().length === 0;
}

// 초대코드 형식 확인
function validateInviteCode(value) {
  if (typeof value !== "string") {
    throw new HttpsError(
      "invalid-argument",
      "초대코드를 입력해주세요."
    );
  }

  const code = value.trim();

  if (!/^[A-Z0-9]{6}$/.test(code)) {
    throw new HttpsError(
      "invalid-argument",
      "초대코드는 영문 대문자와 숫자로 구성된 6자리여야 합니다."
    );
  }

  return code;
}

// 교사 가입 신청 시 맡을 반 이름 확인 (선택)
// 없거나 빈 문자열이면 null → 승인해도 반을 만들지 않는다.
function validateClassName(value) {
  if (value === undefined || value === null) {
    return null;
  }

  if (typeof value !== "string") {
    throw new HttpsError(
      "invalid-argument",
      "반 이름을 확인해주세요."
    );
  }

    const name = normalizeClassName(value);

  if (name.length === 0) {
    return null;
  }

  if (name.length > MAX_CLASS_NAME_LENGTH) {
    throw new HttpsError(
      "invalid-argument",
      `반 이름은 ${MAX_CLASS_NAME_LENGTH}자 이내로 입력해주세요.`
    );
  }

  return name;
}

// 반 이름 정규화: 연속 공백 → 한 칸, 앞뒤 공백 제거 (앱 KindergartenRepository.normalizeClassName과 같은 규칙)
function normalizeClassName(value) {
  return value.replace(/\s+/g, " ").trim();
}

// 중복 비교용 키: 정규화 + 소문자
function classNameKey(value) {
  return typeof value === "string" ? normalizeClassName(value).toLowerCase() : "";
}

// 반 문서 ID (앱 KindergartenRepository.classIdForName과 같은 규칙)
function classIdForName(name) {
  return "class_name_" +
    createHash("sha256")
      .update(name.toLowerCase(), "utf8")
      .digest("hex");
}

// 초대코드 일치 및 만료 여부 확인
function isValidKindergartenCode(data, code) {
  return data &&
    data.invite_code === code &&
    data.invite_code_expires_at instanceof Timestamp &&
    data.invite_code_expires_at.toMillis() > Date.now();
}

// 초대코드 조회 시도 횟수 제한
async function limitInviteAttempts(db, uid) {
  const ref = db.doc(`invite_attempts/${uid}`);

  const allowed = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const data = snap.data() || {};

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
      count: count + 1,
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

// 서버에서 초대코드에 해당하는 기관 조회
async function findKindergartenByCode(db, code) {
  const snapshot = await db.collection("kindergartens")
    .where("invite_code", "==", code)
    .limit(2)
    .get();

  if (snapshot.size !== 1) {
    throw new HttpsError(
      "not-found",
      "유효한 초대코드를 찾을 수 없습니다."
    );
  }

  const document = snapshot.docs[0];
  const data = document.data();

  if (!isValidKindergartenCode(data, code)) {
    throw new HttpsError(
      "failed-precondition",
      "유효하지 않거나 만료된 초대코드입니다."
    );
  }

  return document;
}

// 초대코드 검증 및 기관·반 정보 조회
exports.verifyKindergartenInviteCode = onCall(
  async (request) => {
    const uid = requireAuthenticated(request);

    const code = validateInviteCode(
      request.data?.invite_code
    );

    const db = getFirestore();
    const userSnap = await db.doc(`users/${uid}`).get();
    const user = userSnap.data();

    if (!user || !["PARENT", "TEACHER"].includes(user.role)) {
      throw new HttpsError(
        "failed-precondition",
        "회원정보를 확인할 수 없습니다."
      );
    }

    await limitInviteAttempts(db, uid);

    const kindergarten =
      await findKindergartenByCode(db, code);

    const kg = kindergarten.data();

    if (!isBlank(user.kg_id) &&
        user.kg_id !== kindergarten.id) {
      throw new HttpsError(
        "failed-precondition",
        "이미 다른 원에 소속되어 있습니다."
      );
    }

    const classes = await kindergarten.ref
      .collection("classes")
      .get();

    return {
      kg_id: kindergarten.id,
      name: kg.name || "",
      address: kg.address || "",
      classes: classes.docs.map((item) => ({
        class_id: item.id,
        name: item.get("name") || "",
      })),
    };
  }
);

// 교사의 원 가입 신청
// class_name(선택): 승인되면 이 이름으로 반을 만들고 신청한 교사를 담임으로 지정한다. (앱 decideTeacherRequest)
exports.requestTeacherEnrollment = onCall(
  async (request) => {
    const uid = requireAuthenticated(request);

    const code = validateInviteCode(
      request.data?.invite_code
    );

    // 입력값 오류는 조회 횟수에 포함하지 않도록 먼저 확인한다.
    const className = validateClassName(
      request.data?.class_name
    );

    const db = getFirestore();

    await limitInviteAttempts(db, uid);

    const kindergarten =
      await findKindergartenByCode(db, code);

    const kgId = kindergarten.id;

    const userRef = db.doc(`users/${uid}`);
    const kgRef = kindergarten.ref;

    const requestRef = kgRef
      .collection("teacher_requests")
      .doc(uid);

    const classesRef = kgRef.collection("classes");

    await db.runTransaction(async (tx) => {
      const userSnap = await tx.get(userRef);
      const kgSnap = await tx.get(kgRef);
      const requestSnap = await tx.get(requestRef);

      // 알림 받을 이 원의 교사들 (트랜잭션은 읽기를 쓰기보다 먼저 끝내야 한다)
      const teachersSnap = await tx.get(
        db.collection("users")
          .where("kg_id", "==", kgId)
          .where("role", "==", "TEACHER")
      );

      // 같은 이름의 반이 이미 있는지 (대소문자·공백 차이 무시, 자동 ID로 만든 예전 반 포함)
      let classNameTaken = false;

      if (className !== null) {
        const key = classNameKey(className);
        const classesSnap = await tx.get(classesRef);
        classNameTaken = classesSnap.docs.some((c) => classNameKey(c.get("name")) === key);
      }

      const user = userSnap.data();
      const kg = kgSnap.data();

      if (!user || user.role !== "TEACHER") {
        throw new HttpsError(
          "permission-denied",
          "교사 계정만 원 가입을 신청할 수 있습니다."
        );
      }

      if (!isBlank(user.kg_id)) {
        throw new HttpsError(
          "failed-precondition",
          "이미 소속된 원이 있습니다."
        );
      }

      if (!isValidKindergartenCode(kg, code)) {
        throw new HttpsError(
          "failed-precondition",
          "유효하지 않거나 만료된 초대코드입니다."
        );
      }

      if (requestSnap.exists) {
        const previous = requestSnap.data();

        if (previous.status === TEACHER_PENDING) {
          throw new HttpsError(
            "already-exists",
            "이미 가입 승인을 기다리고 있습니다."
          );
        }

        if (previous.status === TEACHER_APPROVED) {
          throw new HttpsError(
            "already-exists",
            "이미 승인된 가입 신청입니다."
          );
        }

        if (previous.status !== TEACHER_REJECTED) {
          throw new HttpsError(
            "failed-precondition",
            "기존 가입 신청 상태가 올바르지 않습니다."
          );
        }
      }

      if (classNameTaken) {
        throw new HttpsError(
          "already-exists",
          "같은 이름의 반이 이미 있습니다. 다른 반 이름을 입력해주세요."
        );
      }

      tx.set(requestRef, {
        user_id: uid,
        status: TEACHER_PENDING,
        class_name: className,
        requested_at: FieldValue.serverTimestamp(),
        decided_at: null,
        decided_by: null,
      });

      // 원 교사 전원에게 가입 신청 알림 (신청과 같은 트랜잭션)
      // 신청이 저장될 때만 알림이 생기므로, 중복 신청(already-exists)으로는 알림이 다시 가지 않는다.
      const noti = teacherJoinRequestNotification(user.name, uid);

      teachersSnap.docs
        .filter((teacher) => teacher.id !== uid)
        .forEach((teacher) => {
          createNotificationInTx(tx, db, teacher.id, noti);
        });
    });

    return {
      kg_id: kgId,
      status: TEACHER_PENDING,
      class_name: className,
    };
  }
);

// 신청 교사 본인이 승인 대기 중인 원 가입 신청을 취소한다.
exports.cancelTeacherEnrollment = onCall(async (request) => {
  const uid = requireAuthenticated(request);
  const kgId = request.data?.kg_id;

  if (isBlank(kgId) || kgId.includes("/") ||
      kgId === "." || kgId === ".." || kgId.length > 150) {
    throw new HttpsError("invalid-argument", "기관 ID가 올바르지 않습니다.");
  }

  const db = getFirestore();
  const userRef = db.doc(`users/${uid}`);
  const requestRef = db.doc(`kindergartens/${kgId}/teacher_requests/${uid}`);

  await db.runTransaction(async (tx) => {
    const user = (await tx.get(userRef)).data();
    const enrollment = (await tx.get(requestRef)).data();

    if (!user || user.role !== "TEACHER") {
      throw new HttpsError("permission-denied", "교사 계정만 신청을 취소할 수 있습니다.");
    }
    if (!enrollment) {
      throw new HttpsError("not-found", "가입 신청 정보가 없습니다.");
    }
    if (enrollment.user_id !== uid) {
      throw new HttpsError("permission-denied", "본인의 가입 신청만 취소할 수 있습니다.");
    }
    if (!isBlank(user.kg_id) || enrollment.status !== TEACHER_PENDING) {
      throw new HttpsError("failed-precondition", "승인 대기 중인 미소속 교사의 신청만 취소할 수 있습니다.");
    }

    tx.delete(requestRef);
  });

  return { kg_id: kgId, canceled: true };
});

// 사용 가능한 초대코드 후보 생성
exports.generateKindergartenInviteCode = onCall(
  async (request) => {
    const uid = requireAuthenticated(request);
    const db = getFirestore();

    const userSnap = await db.doc(`users/${uid}`).get();
    const user = userSnap.data();

    if (!user || user.role !== "TEACHER") {
      throw new HttpsError(
        "permission-denied",
        "교사 계정만 초대코드를 생성할 수 있습니다."
      );
    }

    for (let i = 0; i < MAX_CODE_ATTEMPTS; i++) {
      const code = generateMixedInviteCode();

      const existing = await db.collection("kindergartens")
        .where("invite_code", "==", code)
        .limit(1)
        .get();

      if (existing.empty) {
        return {
          invite_code: code,
        };
      }
    }

    throw new HttpsError(
      "resource-exhausted",
      "사용 가능한 초대코드를 생성하지 못했습니다."
    );
  }
);
Object.assign(exports, require("./childEnrollment"));
Object.assign(exports, require("./childPhotoStorage"));


Object.assign(exports, require("./kindergartenManagement"));


Object.assign(exports, require("./teacherDirectory"));

// 회원 탈퇴: Firestore 정리 후 Auth 계정 삭제 (같은 번호로 재가입 가능)
Object.assign(exports, require("./accountDeletion"));

// Recovery can leave a phone-only account if the app terminates before cleanup.
const { getAuth } = require("firebase-admin/auth");
const { cleanupRecoveryAccounts } = require("./accountRecoveryCleanup");
exports.cleanupOrphanRecoveryAccounts = onSchedule(
  { schedule: "every 5 minutes", timeZone: "Asia/Seoul", maxInstances: 1, concurrency: 1 },
  async () => {
    const result = await cleanupRecoveryAccounts(getAuth(), getFirestore());
    logger.info("Recovery account cleanup", result);
    if (result.failed) throw new Error("Some recovery accounts could not be checked or removed");
  }
);