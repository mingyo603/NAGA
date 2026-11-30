/**
 * 회원 탈퇴 (파트 A 회원 + 파트 B 대리하원 정리)
 *
 * 앱에서 문서를 하나씩 지우다 중간에 실패하면 Auth 계정이 남아
 * 같은 전화번호로 재가입할 수 없었다. 탈퇴를 서버에서 처리한다.
 *
 * deleteAccount (callable)
 * 1. 최근 5분 안에 다시 로그인(재인증)한 본인만 호출할 수 있다.
 * 2. 도우미로 수락한 대리하원이 아직 끝나지 않았으면 탈퇴를 막는다.
 * 3. Firestore 정리: 잠금 문서, 위치 문서, 교사 가입 신청, users/{uid} 전체(하위 문서 포함)
 * 4. Auth 계정 삭제 → 연결된 전화번호가 풀려 같은 번호로 재가입할 수 있다.
 * 중간에 실패해도 다시 호출하면 남은 것부터 지운다. (users 문서가 없어도 진행)
 *
 * cleanupDeletedAccount (Auth 삭제 트리거)
 * 콘솔 등 다른 경로로 Auth 계정만 지워진 경우에도 같은 Firestore 정리를 한다.
 * 회원 문서가 남아 있으면 대리하원 후보로 잡힐 수 있기 때문이다.
 *
 * 지난 하원 기록(daily_pickups)과 아이 문서는 지우지 않는다.
 */
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const functionsV1 = require("firebase-functions/v1");
const logger = require("firebase-functions/logger");
const { getFirestore } = require("firebase-admin/firestore");
const { getAuth } = require("firebase-admin/auth");

const REAUTH_WINDOW_SEC = 5 * 60;

const REQUEST_ACCEPTED = 20;
const PICKUP_ARRIVED = 40;
const PICKUP_ABSENT = 90;

// 오늘 날짜 (한국 시간, yyyy-MM-dd)
function todayKst() {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
  }).format(new Date());
}

// 도우미로 수락했고 아직 귀가·결석 처리되지 않은 오늘 이후의 대리하원
// 지난 날짜는 귀가 처리를 안 했어도 이미 끝난 하원으로 보고 막지 않는다.
async function findActiveHelpPickups(db, uid) {
  const snap = await db.collection("daily_pickups")
    .where("guardian_id", "==", uid)
    .where("request_status", "==", REQUEST_ACCEPTED)
    .get();
  const today = todayKst();
  return snap.docs.filter((doc) => {
    const status = doc.get("status");
    const date = doc.get("pickup_date");
    return typeof date === "string" && date >= today
      && status !== PICKUP_ARRIVED && status !== PICKUP_ABSENT;
  });
}

// Firestore에 남은 이 회원의 데이터 정리 (여러 번 실행해도 안전)
async function cleanupUserData(db, uid) {
  const locks = await db.collection("helper_locks")
    .where("user_id", "==", uid)
    .get();
  for (const doc of locks.docs) {
    await doc.ref.delete();
  }

  await db.doc(`live_locations/${uid}`).delete();

  const teacherRequests = await db.collectionGroup("teacher_requests")
    .where("user_id", "==", uid)
    .get();
  for (const doc of teacherRequests.docs) {
    await doc.ref.delete();
  }

  await db.recursiveDelete(db.doc(`users/${uid}`));
}

exports.deleteAccount = onCall(async (request) => {
  const uid = request.auth?.uid;
  if (!uid) {
    throw new HttpsError("unauthenticated", "로그인이 필요합니다.");
  }

  const authTime = Number(request.auth.token?.auth_time || 0);
  const nowSec = Math.floor(Date.now() / 1000);
  if (!authTime || nowSec - authTime > REAUTH_WINDOW_SEC) {
    throw new HttpsError(
      "failed-precondition",
      "보안을 위해 비밀번호를 다시 입력한 뒤 탈퇴해주세요."
    );
  }

  const db = getFirestore();

  const active = await findActiveHelpPickups(db, uid);
  if (active.length > 0) {
    throw new HttpsError(
      "failed-precondition",
      "진행 중인 대리하원이 있어 탈퇴할 수 없습니다. 대리하원을 마치거나 취소한 뒤 다시 시도해주세요."
    );
  }

  await cleanupUserData(db, uid);

  try {
    await getAuth().deleteUser(uid);
  } catch (error) {
    if (error.code !== "auth/user-not-found") {
      logger.error("Auth 계정 삭제 실패", { uid, code: error.code });
      throw new HttpsError(
        "internal",
        "계정 삭제 중 오류가 발생했습니다. 다시 시도해주세요."
      );
    }
  }

  return { deleted: true };
});

exports.cleanupDeletedAccount = functionsV1
  .region("asia-northeast3")
  .auth.user()
  .onDelete(async (user) => {
    await cleanupUserData(getFirestore(), user.uid);
  });
