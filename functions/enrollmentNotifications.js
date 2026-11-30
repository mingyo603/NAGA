/**
 * 파트 C: 가입 신청 알림 (서버에서 생성)
 *
 * 보안 규칙상 클라이언트는 알림 문서를 직접 만들 수 없고, 다른 사용자(교사) 목록도 조회할 수 없다.
 * 그래서 가입 신청 Cloud Functions가 신청 처리와 "같은 트랜잭션" 안에서 알림 문서를 만든다.
 * - 신청이 저장되면 알림도 정확히 한 번 생기고, 신청이 실패하면 알림도 생기지 않는다.
 * - 이미 대기 중인 신청을 다시 보내면 함수가 거부하므로 알림도 중복되지 않는다.
 * - 푸시는 sendPushOnNotification 트리거가 알림 문서 생성을 보고 보낸다.
 * - 필드는 앱의 Notification 모델(users/{uid}/notifications/{notiId})과 같다.
 *
 * 이 파일은 함수를 내보내지 않는 도우미 모듈이다. (index.js의 exports에 합치지 않는다)
 */
const { FieldValue } = require("firebase-admin/firestore");

const TITLE_MAX = 128;

/** 알림 문서 데이터 */
function notificationData(notiType, title, body, refType, refId) {
  return {
    noti_type: notiType,
    title: String(title).slice(0, TITLE_MAX),
    body: body ?? null,
    ref_type: refType ?? null,
    ref_id: refType ? refId : null,
    is_read: false,
    created_at: FieldValue.serverTimestamp(),
  };
}

/**
 * 트랜잭션 안에서 알림 문서를 만든다.
 * 트랜잭션은 읽기를 쓰기보다 먼저 끝내야 하므로, 모든 tx.get 뒤에 호출한다.
 */
function createNotificationInTx(tx, db, toUid, data) {
  const ref = db
    .collection("users")
    .doc(toUid)
    .collection("notifications")
    .doc();

  tx.create(ref, data);
  return ref;
}

/** 반 담당 교사에게: 원생 가입 요청 (누르면 아이 문서로 이동) */
function childJoinRequestNotification(childName, childId) {
  const name = typeof childName === "string" && childName.trim()
    ? childName.trim()
    : "원생";

  return notificationData(
    "JOIN_REQUEST",
    "원생 가입 요청",
    `${name} 보호자가 원생 가입을 요청했어요`,
    "CHILD",
    childId
  );
}

/** 원 교사 전원에게: 교사 가입 신청 (누르면 교사 가입 신청으로 이동, ref_id = 신청자 uid) */
function teacherJoinRequestNotification(teacherName, applicantUid) {
  const who = typeof teacherName === "string" && teacherName.trim()
    ? `${teacherName.trim()} 선생님이`
    : "새 선생님이";

  return notificationData(
    "JOIN_REQUEST",
    "교사 가입 신청",
    `${who} 원 가입을 신청했어요`,
    "TEACHER_REQUEST",
    applicantUid
  );
}

/** 보호자에게: 원생 가입 결과 (승인·거절, 누르면 아이 문서로 이동) */
function childJoinResultNotification(childName, childId, approved) {
  const name = typeof childName === "string" && childName.trim()
    ? childName.trim()
    : "아이";

  return approved
    ? notificationData(
      "JOIN_RESULT",
      "원 가입 승인",
      `${name}의 원 가입이 승인됐어요`,
      "CHILD",
      childId
    )
    : notificationData(
      "JOIN_RESULT",
      "원 가입 거절",
      `${name}의 원 가입 신청이 거절됐어요. 다시 신청할 수 있어요`,
      "CHILD",
      childId
    );
}

module.exports = {
  createNotificationInTx,
  childJoinRequestNotification,
  teacherJoinRequestNotification,
  childJoinResultNotification,
};