// 원 미가입 교사 테스트 계정 1명 (prod: naga-e328c)
//
// $env:GOOGLE_APPLICATION_CREDENTIALS="C:\keys\naga-admin.json"
// node scripts/seed-teacher.cjs          → 생성 (이미 있으면 무엇이 있는지 출력하고 멈춤)
// node scripts/seed-teacher.cjs --clean  → 삭제 (아래 UID 계정만)
const path = require("node:path");
const { createRequire } = require("node:module");

const req = createRequire(path.join(__dirname, "../functions/package.json"));
const { initializeApp, applicationDefault } = req("firebase-admin/app");
const { getAuth } = req("firebase-admin/auth");
const { getFirestore, Timestamp } = req("firebase-admin/firestore");

initializeApp({ credential: applicationDefault(), projectId: "naga-e328c" });
const db = getFirestore();
const auth = getAuth();

// ── 필요하면 바꿔서 쓰기 ──
const UID = "test_teacher_new";
const EMAIL = "naga.t4@example.com";
const PASSWORD = "Test1234!";        // 다른 테스트 계정과 같은 비밀번호로
const PHONE = "01000000014";
const NAME = "김선생";

async function seed() {
  const existingAuth = await auth.getUser(UID).catch(() => null);
  const existingEmail = await auth.getUserByEmail(EMAIL).catch(() => null);
  const existingUser = await db.doc(`users/${UID}`).get();
  if (existingAuth || existingEmail || existingUser.exists) {
    console.log({
      authUid: existingAuth?.uid || null,
      emailUid: existingEmail?.uid || null,
      userDoc: existingUser.exists,
    });
    throw new Error(`이미 같은 계정·문서가 있습니다. 위 내용을 확인하세요. (--clean은 uid ${UID}만 지움)`);
  }

  const now = Timestamp.now();
  const consent = { agreed: true, responded_at: now, terms_version: "v1" };

  await auth.createUser({ uid: UID, email: EMAIL, password: PASSWORD, displayName: NAME });

  const batch = db.batch();
  // 원 미가입 교사: kg_id 빈 값, 집 좌표·주소 없음, 프로필 사진 없음(교사는 항상 기본 이미지)
  batch.set(db.doc(`users/${UID}`), {
    role: "TEACHER",
    name: NAME,
    kg_id: "",
    accepts_requests: false,
    home_geo: null,
    profile_img: null,
    hof_public: null,
  });
  batch.set(db.doc(`users/${UID}/private/info`), {
    phone: PHONE,
    email: EMAIL,
    consents: { TERMS: consent, PRIVACY: consent, LOCATION: consent, AGE_14: consent },
    addresses: {},
    notification_settings: {},
  });
  await batch.commit();

  console.log(`생성 완료: 교사 ${NAME} (${EMAIL}, uid ${UID}) / 원 미가입`);
  console.log("앱에서 초대코드로 원 가입 신청하거나, 원 만들기를 테스트할 수 있음");
}

async function clean() {
  const pending = await db.collectionGroup("teacher_requests").where("user_id", "==", UID).get();
  const batch = db.batch();
  pending.docs.forEach((d) => batch.delete(d.ref));
  batch.delete(db.doc(`users/${UID}/private/info`));
  batch.delete(db.doc(`users/${UID}`));
  await batch.commit();
  await auth.deleteUser(UID).catch(() => {});
  console.log(`삭제 완료 (가입 신청 ${pending.size}건 포함, 알림 등 이후 데이터는 남을 수 있음)`);
}

(process.argv.includes("--clean") ? clean() : seed()).catch((e) => {
  console.error(e.message || e);
  process.exit(1);
});