// 테스트 학부모 1명 추가 (prod: naga-e328c)
// 서동수(naga.p6@example.com) + 아이 서인국, test_kg / test_class_1 승인 상태
//
// $env:GOOGLE_APPLICATION_CREDENTIALS="C:\keys\naga-admin.json"
// node scripts/seed-parent-6.cjs          → 생성 (이미 있으면 멈춤)
// node scripts/seed-parent-6.cjs --clean  → 삭제
const path = require("node:path");
const { createRequire } = require("node:module");

const req = createRequire(path.join(__dirname, "../functions/package.json"));
const { initializeApp, applicationDefault } = req("firebase-admin/app");
const { getAuth } = req("firebase-admin/auth");
const { getFirestore, Timestamp, GeoPoint } = req("firebase-admin/firestore");

initializeApp({ credential: applicationDefault(), projectId: "naga-e328c" });
const db = getFirestore();
const auth = getAuth();

const UID = "test_parent_6";
const EMAIL = "0106@sungshin.ac.kr";
const PASSWORD = "Naga0106!";          // 다른 테스트 계정과 같은 비밀번호로 바꿔서 써
const PHONE = "01000000006";
const NAME = "서동수";

const CHILD_ID = "test_child_6";
const CHILD_NAME = "서인국";
const KG_ID = "1mpGdAlzgnWU68eB7Oit";
const CLASS_ID = "class_name_5204132e4fb69fb54f1e7aa99514c0ea7ea4dc7c2e56da79d82a7abc76265152";

async function seed() {
  // 이미 있으면 덮어쓰지 않는다
  const existingAuth = await auth.getUser(UID).catch(() => null);
  const existingEmail = await auth.getUserByEmail(EMAIL).catch(() => null);
  const existingUser = await db.doc(`users/${UID}`).get();
  const existingChild = await db.doc(`children/${CHILD_ID}`).get();
  if (existingAuth || existingEmail || existingUser.exists || existingChild.exists) {
    console.log({
      authUid: existingAuth?.uid || null,
      emailUid: existingEmail?.uid || null,
      userDoc: existingUser.exists,
      childDoc: existingChild.exists,
    });
    throw new Error("이미 같은 계정·문서가 있습니다. 위 내용을 확인하세요. (--clean은 uid test_parent_6만 지움)");
  }

  const home = new GeoPoint(37.5915, 127.0221);   // 성신여대 근처 임의 좌표
  const now = Timestamp.now();
  const consent = { agreed: true, responded_at: now, terms_version: "v1" };

  await auth.createUser({ uid: UID, email: EMAIL, password: PASSWORD, displayName: NAME });

  const batch = db.batch();
  // 원 미가입 학부모
  batch.set(db.doc(`users/${UID}`), {
    role: "PARENT",
    name: NAME,
    kg_id: "",
    accepts_requests: false,
    home_geo: home,
    profile_img: null,
    hof_public: true,
  });
  batch.set(db.doc(`users/${UID}/private/info`), {
    phone: PHONE,
    email: EMAIL,
    consents: { TERMS: consent, PRIVACY: consent, LOCATION: consent, AGE_14: consent },
    addresses: {
      home: { nickname: "우리 집", road_address: "[TEST] 서동수네 집", geo: home, is_primary: true },
    },
    notification_settings: {},
  });
  // 등록만 된 아이 (원 가입 신청 전)
  batch.set(db.doc(`children/${CHILD_ID}`), {
    name: CHILD_NAME,
    birth_date: "2021-03-15",
    gender: "M",
    kg_id: null,
    class_id: null,
    guardian_ids: [UID],
    guardians: { [UID]: { relation: "아버지", is_primary: true } },
    main_photo_id: null,
    status: 3,
    decided_at: null,
    decided_by: null,
  });
  await batch.commit();

  console.log(`생성 완료: ${NAME} (${EMAIL}, uid ${UID}) / 아이 ${CHILD_NAME} (${CHILD_ID})`);
  console.log("원 미가입 상태: 앱에서 초대코드로 원 가입 신청 가능");
}

async function clean() {
  const batch = db.batch();
  batch.delete(db.doc(`children/${CHILD_ID}`));
  batch.delete(db.doc(`users/${UID}/private/info`));
  batch.delete(db.doc(`users/${UID}`));
  await batch.commit();
  await auth.deleteUser(UID).catch(() => {});
  console.log("삭제 완료 (알림·채팅 등 이후에 생긴 데이터는 남아 있을 수 있음)");
}

(process.argv.includes("--clean") ? clean() : seed()).catch((e) => {
  console.error(e.message || e);
  process.exit(1);
});