/**
 * 교사 계정을 "원 가입 전" 초기 상태로 되돌리는 스크립트 (테스트용)
 *
 * 지우는 것
 *  1. kindergartens/{kgId}/teacher_requests/{uid}  : 가입 신청 문서 자체를 삭제
 *     (대기·승인·거절 상태 상관없이, 이 교사가 넣은 신청은 모든 원에서 삭제)
 *  2. users/{uid}.kg_id                              : null (원 소속 해제)
 *  3. 승인 때 만들어진 담당 반 (classes 중 teacher_id == uid)
 *     → 아이가 없는 반은 삭제
 *     → 아이가 있는 반은 반은 남기고 teacher_id만 null로 비움
 *  4. 이 교사가 받은 가입 결과 알림 (users/{uid}/notifications 중 JOIN_RESULT)
 *
 * 실행 (functions 폴더에서, GOOGLE_APPLICATION_CREDENTIALS 설정 후)
 *   node reset-teacher-join.js 0104@sungshin.ac.kr          → 무엇을 바꿀지 보여주기만 함
 *   node reset-teacher-join.js 0104@sungshin.ac.kr --yes    → 실제로 초기화
 *   (이메일 대신 uid도 가능)
 */

const admin = require("firebase-admin");

admin.initializeApp({ projectId: "naga-e328c" });

const db = admin.firestore();

const target = process.argv[2];
const apply = process.argv.includes("--yes");

const STATUS_LABEL = { 0: "대기", 1: "승인", 2: "거절" };

async function resolveUid(idOrEmail) {
  if (idOrEmail.includes("@")) {
    return (await admin.auth().getUserByEmail(idOrEmail)).uid;
  }
  return idOrEmail;
}

async function main() {
  if (!target || target.startsWith("--")) {
    throw new Error("교사 이메일 또는 uid를 입력하세요. 예) node reset-teacher-join.js 0104@sungshin.ac.kr");
  }

  const uid = await resolveUid(target);
  const userRef = db.collection("users").doc(uid);
  const userSnap = await userRef.get();

  if (!userSnap.exists) throw new Error(`users/${uid} 문서가 없습니다.`);
  if (userSnap.get("role") !== "TEACHER") throw new Error("교사 계정이 아닙니다.");

  const name = userSnap.get("name") || uid;
  const currentKgId = userSnap.get("kg_id") || null;

  // 1. 이 교사가 넣은 가입 신청 (모든 원)
  const reqSnap = await db.collectionGroup("teacher_requests").where("user_id", "==", uid).get();
  const requests = reqSnap.docs;

  // 신청이 없는데 소속 원이 있으면 원장(원을 직접 만든 계정)일 수 있음
  if (requests.length === 0 && currentKgId) {
    const kgSnap = await db.collection("kindergartens").doc(currentKgId).get();
    const ownerId = kgSnap.exists ? (kgSnap.get("owner_id") || kgSnap.get("director_id")) : null;
    if (ownerId === uid) {
      throw new Error("원을 직접 만든 원장 계정이라 이 스크립트로 초기화하지 않아요.");
    }
  }

  // 관련된 원 목록: 현재 소속 원 + 신청을 넣은 원
  const kgIds = new Set();
  if (currentKgId) kgIds.add(currentKgId);
  for (const r of requests) kgIds.add(r.ref.parent.parent.id);

  // 3. 담당 반
  const classesToDelete = [];
  const classesToUnassign = [];
  for (const kgId of kgIds) {
    const classSnap = await db
      .collection("kindergartens").doc(kgId)
      .collection("classes").where("teacher_id", "==", uid).get();

    for (const doc of classSnap.docs) {
      const kids = await db.collection("children").where("class_id", "==", doc.id).limit(1).get();
      if (kids.empty) classesToDelete.push(doc);
      else classesToUnassign.push(doc);
    }
  }

  // 4. 가입 결과 알림
  const notiSnap = await userRef.collection("notifications").where("noti_type", "==", "JOIN_RESULT").get();
  const notisToDelete = notiSnap.docs;

  // 계획 출력
  console.log(`대상: ${name} (${uid})`);
  console.log(`  · users.kg_id ${currentKgId ?? "(없음)"} → null`);
  if (requests.length === 0) console.log("  · 가입 신청 문서: 없음");
  for (const r of requests) {
    const s = r.get("status");
    console.log(`  · 가입 신청 삭제: 원 ${r.ref.parent.parent.id} (${STATUS_LABEL[s] ?? s})`);
  }
  for (const c of classesToDelete) console.log(`  · 반 삭제: ${c.get("name")} (${c.id})`);
  for (const c of classesToUnassign) console.log(`  · 반 유지, 담임만 비움(아이 있음): ${c.get("name")} (${c.id})`);
  console.log(`  · 가입 결과 알림 삭제: ${notisToDelete.length}개`);

  if (!apply) {
    console.log("\n미리보기만 했어요. 실제로 초기화하려면 끝에 --yes 를 붙여 실행하세요.");
    return;
  }

  const batch = db.batch();
  batch.update(userRef, { kg_id: null });
  requests.forEach((r) => batch.delete(r.ref));
  classesToDelete.forEach((c) => batch.delete(c.ref));
  classesToUnassign.forEach((c) => batch.update(c.ref, { teacher_id: null }));
  notisToDelete.forEach((n) => batch.delete(n.ref));
  await batch.commit();

  console.log("\n초기화 완료. 그 교사 계정은 앱에서 로그아웃 후 다시 로그인하세요.");
  console.log("※ 원장 쪽에 와 있던 '가입 요청' 알림은 남아 있어요. 거슬리면 콘솔에서 지우세요.");
}

main()
  .then(() => process.exit(0))
  .catch((e) => {
    console.error("실패:", e.message);
    process.exit(1);
  });
