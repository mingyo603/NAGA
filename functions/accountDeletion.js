/**
 * 회원 탈퇴 (파트 A 회원 + 파트 B 대리하원 정리)
 *
 * 앱에서 문서를 하나씩 지우다 중간에 실패하면 Auth 계정이 남아
 * 같은 전화번호로 재가입할 수 없었다. 탈퇴를 서버에서 처리한다.
 *
 * deleteAccount (callable)
 * 1. 최근 5분 안에 다시 로그인(재인증)한 본인만 호출할 수 있다.
 * 2. 오늘 이후 진행 중인 대리하원이 있으면 탈퇴를 막는다.
 *    - 도우미로 수락한 하원 (guardian_id)
 *    - 내가 부탁해서 수락된 하원 (original_guardian_id)
 *    - 내가 보낸 수락 대기 요청 (requested_by, 1시간 뒤 자동 만료)
 * 3. 내가 받은 수락 대기 요청을 마감해서, 탈퇴 도중 새로 수락하지 못하게 한 뒤 다시 확인한다.
 * 4. 아이 정리
 *    - 다른 보호자가 남은 아이: 보호자 목록에서 나만 빼고, 내가 주 보호자였으면 남은 보호자에게 넘긴다.
 *    - 내가 마지막 보호자인 아이: 아이 문서(사진 문서 포함), 사진 파일, 오늘 이후 하원 문서를 지운다.
 *    - 아이 등록 잠금(child_registration_slots)을 지운다.
 * 5. 교사: 담당 반의 teacher_id를 비운다.
 * 6. 잠금 문서, 위치 문서, 교사 가입 신청, users/{uid} 전체(하위 문서 포함)를 지운다.
 * 7. Auth 계정 삭제 → 연결된 전화번호가 풀려 같은 번호로 재가입할 수 있다.
 * 중간에 실패해도 다시 호출하면 남은 것부터 지운다. (users 문서가 없어도 진행)
 *
 * cleanupDeletedAccount (Auth 삭제 트리거)
 * 콘솔 등 다른 경로로 Auth 계정만 지워진 경우에도 4~6번 정리를 한다.
 *
 * 지난 하원 기록(daily_pickups)은 지우지 않는다.
 */
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const functionsV1 = require("firebase-functions/v1");
const logger = require("firebase-functions/logger");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getAuth } = require("firebase-admin/auth");
const { objectFor } = require("./childPhotoObject");

const REAUTH_WINDOW_SEC = 5 * 60;

const REQUEST_PENDING = 10;
const REQUEST_ACCEPTED = 20;
const PICKUP_ARRIVED = 40;
const PICKUP_ABSENT = 90;
const TARGET_WAITING = 0;
const TARGET_CLOSED = 3;

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

// 오늘 날짜 (한국 시간, yyyy-MM-dd)
function todayKst() {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
  }).format(new Date());
}

// 하원 날짜: pickup_date가 없거나 형식이 틀리면 문서 ID 끝의 yyyyMMdd로 판단한다.
// 둘 다 알 수 없으면 null (진행 중일 수 있는 것으로 본다)
function pickupDateOf(doc) {
  const date = doc.get("pickup_date");
  if (typeof date === "string" && DATE_PATTERN.test(date)) return date;
  const match = /_(\d{4})(\d{2})(\d{2})$/.exec(doc.id);
  return match ? `${match[1]}-${match[2]}-${match[3]}` : null;
}

function isUpcoming(doc, today) {
  const date = pickupDateOf(doc);
  return date === null || date >= today;
}

function isUnfinished(doc) {
  const status = doc.get("status");
  return status !== PICKUP_ARRIVED && status !== PICKUP_ABSENT;
}

// 오늘 이후 진행 중인 대리하원 (내가 도우미, 내가 부탁한 사람, 내가 보낸 대기 요청)
async function findActivePickups(db, uid) {
  const pickups = db.collection("daily_pickups");
  const [helping, requestedAccepted, requestedPending] = await Promise.all([
    pickups.where("guardian_id", "==", uid)
      .where("request_status", "==", REQUEST_ACCEPTED).get(),
    pickups.where("original_guardian_id", "==", uid)
      .where("request_status", "==", REQUEST_ACCEPTED).get(),
    pickups.where("requested_by", "==", uid)
      .where("request_status", "==", REQUEST_PENDING).get(),
  ]);
  const today = todayKst();
  const active = new Map();
  for (const doc of [...helping.docs, ...requestedAccepted.docs, ...requestedPending.docs]) {
    if (isUpcoming(doc, today) && isUnfinished(doc)) active.set(doc.id, doc);
  }
  return [...active.values()];
}

async function assertNoActivePickups(db, uid) {
  const active = await findActivePickups(db, uid);
  if (active.length > 0) {
    throw new HttpsError(
      "failed-precondition",
      "진행 중인 대리하원이 있어 탈퇴할 수 없습니다. 대리하원을 마치거나 취소한 뒤 다시 시도해주세요."
    );
  }
}

// 내가 받은 수락 대기 요청을 마감한다. (탈퇴 도중 새로 수락하는 것을 막음)
// 수락 트랜잭션은 이 문서를 읽으므로, 마감과 동시에 수락하면 수락 쪽이 다시 시도하다 실패한다.
async function closeWaitingTargets(db, uid) {
  const snap = await db.collectionGroup("targets")
    .where("user_id", "==", uid)
    .where("pickup_date", ">=", todayKst())
    .get();
  for (const doc of snap.docs) {
    if (doc.get("response") === TARGET_WAITING) {
      await doc.ref.update({ response: TARGET_CLOSED, responded_at: FieldValue.serverTimestamp() });
    }
  }
}

async function deleteChildPhotoFile(childId) {
  try {
    await objectFor(childId).delete({ ignoreNotFound: true });
  } catch (error) {
    logger.warn("아이 사진 파일 삭제 실패", { childId, code: error.code });
    throw new HttpsError("unavailable", "사진 삭제를 완료하지 못했습니다. 다시 시도해주세요.");
  }
}

// 마지막 보호자가 탈퇴한 아이의 오늘 이후 하원 문서 (지난 기록은 남긴다)
async function deleteUpcomingPickups(db, childId) {
  const today = todayKst();
  const snap = await db.collection("daily_pickups").where("child_id", "==", childId).get();
  for (const doc of snap.docs) {
    const date = pickupDateOf(doc);
    if (date !== null && date >= today) await db.recursiveDelete(doc.ref);
  }
}

async function cleanupChildren(db, uid) {
  const snap = await db.collection("children")
    .where("guardian_ids", "array-contains", uid)
    .get();

  for (const childDoc of snap.docs) {
    const lastGuardian = await db.runTransaction(async (tx) => {
      const fresh = await tx.get(childDoc.ref);
      if (!fresh.exists) return false;
      const currentIds = fresh.get("guardian_ids") || [];
      if (!currentIds.includes(uid)) return false;
      const lock = await tx.get(childDoc.ref.collection("photo_internal").doc("lock"));
      if (lock.data()?.expires_at?.toMillis() > Date.now()) {
        throw new HttpsError("aborted", "사진 처리 중입니다. 잠시 후 탈퇴를 다시 시도해주세요.");
      }
      const ids = currentIds.filter((id) => id !== uid);
      if (ids.length === 0) {
        // 부모 문서에 표시를 유지하여 하위 잠금 문서가 먼저 삭제되어도 새 사진 처리를 차단한다.
        tx.update(childDoc.ref, { photo_deletion_pending: true });
        return true;
      }

      const guardians = { ...(fresh.get("guardians") || {}) };
      const wasPrimary = guardians[uid]?.is_primary === true;
      delete guardians[uid];
      const hasPrimary = ids.some((id) => guardians[id]?.is_primary === true);
      if ((wasPrimary || !hasPrimary) && guardians[ids[0]]) {
        guardians[ids[0]] = { ...guardians[ids[0]], is_primary: true };
      }
      tx.update(childDoc.ref, { guardian_ids: ids, guardians });
      return false;
    });

    if (lastGuardian) {
      // 참조가 아직 없는 미완료 업로드도 고정 경로에서 제거한다.
      await deleteChildPhotoFile(childDoc.id);
      await deleteUpcomingPickups(db, childDoc.id);
      await db.recursiveDelete(childDoc.ref); // photos 하위 문서 포함
    }
  }

  await db.doc(`child_registration_slots/${uid}`).delete();
}

// 교사: 담당 반의 teacher_id를 비운다.
async function cleanupTeacherClasses(db, uid, kgId) {
  if (typeof kgId !== "string" || kgId === "" || kgId.includes("/")) return;
  const classes = await db.collection(`kindergartens/${kgId}/classes`)
    .where("teacher_id", "==", uid)
    .get();
  for (const doc of classes.docs) {
    await doc.ref.update({ teacher_id: null });
  }
}

// Firestore에 남은 이 회원의 데이터 정리 (여러 번 실행해도 안전)
async function cleanupUserData(db, uid) {
  const userSnap = await db.doc(`users/${uid}`).get();
  const user = userSnap.exists ? userSnap.data() : {};

  await cleanupChildren(db, uid);
  if (user.role === "TEACHER") {
    await cleanupTeacherClasses(db, uid, user.kg_id);
  }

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

  await assertNoActivePickups(db, uid);
  await closeWaitingTargets(db, uid);
  // 마감 직전에 수락이 끝났을 수 있으므로 한 번 더 확인한다.
  await assertNoActivePickups(db, uid);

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
  .runWith({ failurePolicy: true })
  .auth.user()
  .onDelete(async (user) => {
    await cleanupUserData(getFirestore(), user.uid);
  });
