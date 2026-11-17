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
