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
const { setGlobalOptions } = require("firebase-functions/v2");
const logger = require("firebase-functions/logger");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

// ⚠️ Firestore 데이터베이스 위치와 같아야 한다.
//    Firebase 콘솔 → Firestore → 데이터베이스 → "위치"를 보고 맞출 것 (서울이면 asia-northeast3)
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

    // 1. 알림 설정에서 꺼 둔 종류면 보내지 않음 (키가 없으면 켜진 것으로 봄)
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

    // 3. 푸시 (FCM data 값은 전부 문자열이어야 함)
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
      await infoRef.update({ device_tokens: FieldValue.arrayRemove(...dead) });
    }

    logger.info("푸시 발송", {
      uid, notiId, success: response.successCount, failure: response.failureCount, removed: dead.length,
    });
  }
);

// ─────────────────────────────────────────────
// 파트 B: 하원 요청 자동 만료 (5분마다)
// 요청 중(10)인데 요청한 지 1시간이 지났거나, 하원 날짜가 지난 요청을 만료(90) 처리한다.
// 대기 중 후보(targets.response 0)는 만료(3)로 바꾼다.
// 요청자 알림은 "1시간 지남 + 아직 그날 + 하원 대기 중"일 때만 보낸다.
// (지난 날짜·이미 인계된 하원은 알림 없이 조용히 정리)
// (복합 인덱스: daily_pickups request_status + requested_at, request_status + pickup_date)
// ─────────────────────────────────────────────
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { Timestamp } = require("firebase-admin/firestore");

const REQUEST_EXPIRE_MINUTES = 60;          // 앱의 PickupRequestRepository.REQUEST_EXPIRE_MINUTES 와 같게
const REQUEST_PENDING = 10;
const REQUEST_EXPIRED = 90;
const RESPONSE_WAITING = 0;
const RESPONSE_EXPIRED = 3;
const PICKUP_WAITING = 10;                  // daily_pickups.status 대기

/** 한국 날짜 "yyyy-MM-dd" */
function todayKst() {
  return new Date(Date.now() + 9 * 60 * 60 * 1000).toISOString().slice(0, 10);
}

exports.expirePickupRequests = onSchedule(
  { schedule: "every 5 minutes", timeZone: "Asia/Seoul" },
  async () => {
    const db = getFirestore();
    const cutoff = Timestamp.fromMillis(Date.now() - REQUEST_EXPIRE_MINUTES * 60 * 1000);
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
    for (const d of [...byTime.docs, ...byDate.docs]) refs.set(d.id, d.ref);

    let expired = 0;
    for (const ref of refs.values()) {
      try {
        if (await expireOne(db, ref, cutoff, today)) expired++;
      } catch (e) {
        logger.error("하원 요청 만료 실패", { pickupId: ref.id, error: e.message });
      }
    }
    logger.info("하원 요청 만료 실행", { checked: refs.size, expired });
  }
);

/** 하원 한 건을 만료 처리한다. 그사이 수락·취소됐으면 건드리지 않는다. */
async function expireOne(db, ref, cutoff, today) {
  const targetsSnap = await ref.collection("targets").get();

  const result = await db.runTransaction(async (tx) => {
    // 읽기
    const snap = await tx.get(ref);
    const p = snap.data();
    if (!p || p.request_status !== REQUEST_PENDING) return null;
    const timedOut = p.requested_at && p.requested_at.toMillis() <= cutoff.toMillis();
    const pastDay = p.pickup_date && p.pickup_date < today;
    if (!timedOut && !pastDay) return null;
    const targets = await Promise.all(targetsSnap.docs.map((d) => tx.get(d.ref)));

    // 쓰기
    tx.update(ref, { request_status: REQUEST_EXPIRED });
    for (const t of targets) {
      if (t.exists && t.get("response") === RESPONSE_WAITING) {
        tx.update(t.ref, { response: RESPONSE_EXPIRED, responded_at: FieldValue.serverTimestamp() });
      }
    }
    return {
      to: p.requested_by || p.guardian_id || "",
      // 아직 데리러 갈 수 있는 하원일 때만 알림. 지난 날짜·이미 인계된 건은 조용히 정리
      notify: Boolean(timedOut) && !pastDay && p.status === PICKUP_WAITING,
    };
  });

  if (result === null) return false;

  // 요청한 보호자에게 알림 (문서가 생기면 위 sendPushOnNotification 이 푸시를 보냄)
  if (result.to && result.notify) {
    await db.collection(`users/${result.to}/notifications`).add({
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