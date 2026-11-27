#!/usr/bin/env node
/*
 * NAGA 팀 공용 테스트 데이터 (실제 Firebase 프로젝트 naga-e328c에 만든다)
 *
 * 사용법 (프로젝트 루트에서, PowerShell):
 *   $env:GOOGLE_APPLICATION_CREDENTIALS="C:\keys\naga-admin.json"
 *   node scripts/seed-test-data.cjs                  # 무엇을 할지 보여 주기만 함 (아무것도 안 씀)
 *   node scripts/seed-test-data.cjs --yes            # 지우고 다시 만들기 (언제 실행해도 처음 상태로)
 *   node scripts/seed-test-data.cjs --clean --yes    # 테스트 데이터 전부 지우기
 *
 * 모든 테스트 데이터는 uid/문서 ID가 test_ 로 시작하고, 이름에 [TEST]가 붙어 있다.
 * 테스트 계정으로 앱에서 만든 데이터(아이, 채팅방, 하원 문서 등)도 --clean 때 같이 지운다.
 */
"use strict";

const path = require("node:path");
const { createRequire } = require("node:module");

// functions 폴더에 설치된 firebase-admin을 쓴다 (따로 npm install 필요 없음)
const fnRequire = createRequire(path.join(__dirname, "..", "functions", "package.json"));
const { initializeApp, applicationDefault } = fnRequire("firebase-admin/app");
const { getAuth } = fnRequire("firebase-admin/auth");
const { getFirestore, Timestamp, GeoPoint, FieldValue } = fnRequire("firebase-admin/firestore");

// ── 설정 ─────────────────────────────────────────────

const PROJECT_ID = "naga-e328c";
const PASSWORD = "NagaTest123!";

const KG_ID = "test_kg";
const CLASS_1 = "test_class_1"; // 햇님반 (김선생)
const CLASS_2 = "test_class_2"; // 달님반 (이선생)
const INVITE_CODE = "TESTKG";   // 영문 대문자+숫자 6자리
const INVITE_VALID_DAYS = 30;

const KG_GEO = [37.5663, 126.9779]; // 서울시청 근처

/**
 * 전화번호는 010-0000-01xx (실제로 발급되지 않는 번호대).
 * 아이디 찾기를 테스트하려면 Firebase 콘솔 → Authentication → 로그인 방법 → 전화
 * → "테스트용 전화번호"에 같은 번호와 인증코드(예: 123456)를 등록해 둔다.
 */
const ACCOUNTS = [
  { key: "t1", uid: "test_teacher_1", role: "TEACHER", name: "[TEST] 김선생", phone: "01000000101", inKg: true },
  { key: "t2", uid: "test_teacher_2", role: "TEACHER", name: "[TEST] 이선생", phone: "01000000102", inKg: true },
  { key: "t3", uid: "test_teacher_3", role: "TEACHER", name: "[TEST] 박선생", phone: "01000000103", inKg: false }, // 원 가입 신청 중
  { key: "p1", uid: "test_parent_1", role: "PARENT", name: "[TEST] 민준 엄마", phone: "01000000111", inKg: true,
    geo: [37.5668, 126.9785], road: "서울특별시 중구 세종대로 110", accepts: true },
  { key: "p2", uid: "test_parent_2", role: "PARENT", name: "[TEST] 서연 아빠", phone: "01000000112", inKg: true,
    geo: [37.5655, 126.9770], road: "서울특별시 중구 태평로1가 31", accepts: true },
  { key: "p3", uid: "test_parent_3", role: "PARENT", name: "[TEST] 지호 엄마", phone: "01000000113", inKg: true,
    geo: [37.5672, 126.9801], road: "서울특별시 중구 무교로 21", accepts: true },
  { key: "p4", uid: "test_parent_4", role: "PARENT", name: "[TEST] 하은 엄마", phone: "01000000114", inKg: true,
    geo: [37.5640, 126.9760], road: "서울특별시 중구 서소문로 100", accepts: false, hofPublic: false }, // 명예의 전당 비공개
  { key: "p5", uid: "test_parent_5", role: "PARENT", name: "[TEST] 도윤 아빠", phone: "01000000115", inKg: false,
    geo: [37.5700, 126.9820], road: "서울특별시 종로구 종로 1", accepts: false }, // 아직 원 미가입
];
const A = Object.fromEntries(ACCOUNTS.map((a) => [a.key, a]));
const email = (a) => `naga.${a.key}@example.com`;

// status: 0 승인 대기, 1 승인, 3 원 미가입
const CHILDREN = [
  { id: "test_child_1", parent: "p1", relation: "엄마", name: "[TEST] 김민준", birth: "2021-03-14", gender: "M", cls: CLASS_1, status: 1 },
  { id: "test_child_2", parent: "p2", relation: "아빠", name: "[TEST] 이서연", birth: "2021-07-02", gender: "F", cls: CLASS_1, status: 1 },
  { id: "test_child_3", parent: "p3", relation: "엄마", name: "[TEST] 박지호", birth: "2020-11-20", gender: "M", cls: CLASS_1, status: 1 },
  { id: "test_child_4", parent: "p4", relation: "엄마", name: "[TEST] 최하은", birth: "2021-01-09", gender: "F", cls: CLASS_2, status: 1 },
  { id: "test_child_5", parent: "p4", relation: "엄마", name: "[TEST] 최하준", birth: "2022-05-30", gender: "M", cls: CLASS_1, status: 0 },
  { id: "test_child_6", parent: "p5", relation: "아빠", name: "[TEST] 정도윤", birth: "2021-09-12", gender: "M", cls: null, status: 3 },
];
const CLASS_TEACHER = { [CLASS_1]: A.t1.uid, [CLASS_2]: A.t2.uid };

const NOTI_TYPES = [
  "PICKUP_REQUEST", "PICKUP_ACCEPTED", "PICKUP_CANCELED", "HANDOVER", "CHAT",
  "JOIN_REQUEST", "PICKUP_GUARDIAN_CHANGED",
];

// ── 도우미 ────────────────────────────────────────────

const args = new Set(process.argv.slice(2));
const CONFIRMED = args.has("--yes");
const CLEAN_ONLY = args.has("--clean");

const ago = (minutes) => Timestamp.fromMillis(Date.now() - minutes * 60 * 1000);
const daysLater = (days) => Timestamp.fromMillis(Date.now() + days * 24 * 60 * 60 * 1000);
const geo = ([lat, lng]) => new GeoPoint(lat, lng);

/** 한국 시간 기준 "2026-11-26" */
function kstDate(d = new Date()) {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
  }).format(d);
}
const TODAY = kstDate();                          // 2026-11-26
const TODAY_COMPACT = TODAY.replace(/-/g, "");    // 20261126
const YEAR_MONTH = TODAY.slice(0, 7);             // 2026-11
const YEAR_MONTH_COMPACT = YEAR_MONTH.replace("-", ""); // 202611

const pickupId = (childId) => `${childId}_${TODAY_COMPACT}`;
const chatRoomId = (a, b) => (a < b ? `${a}_${b}` : `${b}_${a}`);

/** ChatRepository.preview와 같은 기준: 50칸(UTF-16) + …, 이모지가 걸치면 그 이모지는 뺌 */
function preview(text) {
  if (text.length <= 50) return text;
  let end = 50;
  const c = text.charCodeAt(end - 1);
  if (c >= 0xd800 && c <= 0xdbff) end--;
  return text.slice(0, end) + "…";
}

function consents() {
  const c = { agreed: true, responded_at: Timestamp.now(), terms_version: "v1" };
  return { TERMS: c, PRIVACY: c, LOCATION: c, AGE_14: c };
}

// ── 초기화 ────────────────────────────────────────────

initializeApp({ credential: applicationDefault(), projectId: PROJECT_ID });
const auth = getAuth();
const db = getFirestore();

const target = process.env.FIRESTORE_EMULATOR_HOST
  ? `에뮬레이터 (${process.env.FIRESTORE_EMULATOR_HOST})`
  : `⚠️ 실제 Firebase (${PROJECT_ID})`;

// ── 지우기 ────────────────────────────────────────────

async function clean() {
  const uids = ACCOUNTS.map((a) => a.uid);
  const deleted = [];
  const del = async (ref) => {
    await db.recursiveDelete(ref);
    deleted.push(ref.path);
  };

  // 테스트 보호자가 보호자로 들어간 아이 (스크립트가 만든 것 + 앱에서 추가한 것)
  const childIds = new Set(CHILDREN.map((c) => c.id));
  for (let i = 0; i < uids.length; i += 10) {
    const snap = await db.collection("children")
      .where("guardian_ids", "array-contains-any", uids.slice(i, i + 10)).get();
    snap.forEach((d) => childIds.add(d.id));
  }

  // 그 아이들의 하원 문서 (오늘 것 + 앱에서 만든 다른 날짜 것)
  const ids = [...childIds];
  for (let i = 0; i < ids.length; i += 30) {
    const snap = await db.collection("daily_pickups")
      .where("child_id", "in", ids.slice(i, i + 30)).get();
    for (const d of snap.docs) await del(d.ref);
  }
  for (const id of ids) await del(db.doc(`children/${id}`));

  // 테스트 계정이 들어간 채팅방
  for (const uid of uids) {
    const snap = await db.collection("chat_rooms").where("participants", "array-contains", uid).get();
    for (const d of snap.docs) await del(d.ref);
  }

  // 계정별 문서
  for (const uid of uids) {
    await del(db.doc(`users/${uid}`)); // private/info, notifications 포함
    await del(db.doc(`live_locations/${uid}`));
    await del(db.doc(`invite_attempts/${uid}`));
  }

  // 원 (반, 교사 가입 신청, 명예의 전당 포함), 초대 코드
  await del(db.doc(`kindergartens/${KG_ID}`));
  await del(db.doc(`invite_codes/${INVITE_CODE}`));

  // Auth 계정
  const res = await auth.deleteUsers(uids);
  console.log(`  - 문서 ${deleted.length}개 경로 정리, Auth 계정 ${uids.length - res.failureCount}개 삭제`);
}

// ── 만들기 ────────────────────────────────────────────

async function seed() {
  // 1. Auth 계정
  for (const a of ACCOUNTS) {
    await auth.createUser({
      uid: a.uid,
      email: email(a),
      password: PASSWORD,
      phoneNumber: "+82" + a.phone.slice(1),
      displayName: a.name,
    });
  }

  const batch = db.batch();
  const set = (p, data) => batch.set(db.doc(p), data);

  // 2. 원, 반, 초대 코드
  const inviteExpires = daysLater(INVITE_VALID_DAYS);
  set(`kindergartens/${KG_ID}`, {
    name: "[TEST] 나도가요 유치원",
    address: "서울특별시 중구 세종대로 110",
    geo: geo(KG_GEO),
    invite_code: INVITE_CODE,
    invite_code_expires_at: inviteExpires,
  });
  set(`invite_codes/${INVITE_CODE}`, { kg_id: KG_ID, expires_at: inviteExpires });
  set(`kindergartens/${KG_ID}/classes/${CLASS_1}`, { name: "[TEST] 햇님반", teacher_id: A.t1.uid });
  set(`kindergartens/${KG_ID}/classes/${CLASS_2}`, { name: "[TEST] 달님반", teacher_id: A.t2.uid });

  // 교사 원 가입 신청 (박선생, 승인 대기)
  set(`kindergartens/${KG_ID}/teacher_requests/${A.t3.uid}`, {
    user_id: A.t3.uid, status: 0, requested_at: ago(90), decided_at: null, decided_by: null,
  });

  // 3. users, private/info
  const settings = Object.fromEntries(NOTI_TYPES.map((t) => [t, true]));
  for (const a of ACCOUNTS) {
    const isParent = a.role === "PARENT";
    set(`users/${a.uid}`, {
      role: a.role,
      name: a.name,
      kg_id: a.inKg ? KG_ID : null,
      accepts_requests: Boolean(a.accepts),
      home_geo: isParent ? geo(a.geo) : null,
      profile_img: null,
      hof_public: a.hofPublic === false ? false : null,
    });
    set(`users/${a.uid}/private/info`, {
      phone: a.phone,
      email: email(a),
      consents: consents(),
      addresses: isParent
        ? { home: { nickname: "집", road_address: a.road, detail: "101호", geo: geo(a.geo), is_primary: true } }
        : {},
      notification_settings: settings,
    });
  }

  // 4. 아이, 오늘 하원 문서
  for (const c of CHILDREN) {
    const parentUid = A[c.parent].uid;
    const approved = c.status === 1;
    set(`children/${c.id}`, {
      kg_id: c.status === 3 ? null : KG_ID,
      class_id: c.status === 3 ? null : c.cls,
      name: c.name,
      birth_date: c.birth,
      gender: c.gender,
      main_photo_id: null,
      status: c.status,
      decided_at: approved ? ago(60 * 24 * 7) : null,
      decided_by: approved ? CLASS_TEACHER[c.cls] : null,
      created_at: ago(60 * 24 * 8),
      guardians: { [parentUid]: { relation: c.relation, is_primary: true } },
      guardian_ids: [parentUid],
    });
    if (approved) {
      set(`daily_pickups/${pickupId(c.id)}`, {
        child_id: c.id, kg_id: KG_ID, class_id: c.cls, pickup_date: TODAY,
        scheduled_time: null, status: 10, guardian_id: parentUid,
        request_status: null, request_message: null, requested_by: null,
        original_guardian_id: null, requested_at: null, dest_geo: null, dest_label: null,
        teacher_id: null, handed_at: null, arrived_home_at: null,
      });
    }
  }

  // 5. 채팅
  // 방 1: 민준 엄마 ↔ 서연 아빠 (서연 아빠에게 안 읽은 메시지 1개)
  const room1 = chatRoomId(A.p1.uid, A.p2.uid);
  const room1Msgs = [
    ["seed_01", A.p1.uid, "TEXT", "안녕하세요! 민준 엄마예요 😊", 60],
    ["seed_02", A.p2.uid, "TEXT", "안녕하세요~ 서연 아빠입니다. 오늘 하원 도와드릴게요", 55],
    ["seed_03", A.p2.uid, "SYSTEM", "하원 요청이 수락됐어요", 50],
    ["seed_04", A.p1.uid, "TEXT", "감사합니다! 4시에 정문에서 봬요", 45],
  ];
  // 방 2: 지호 엄마 → 민준 엄마 (50자 넘는 미리보기, 민준 엄마에게 안 읽음)
  // PR 가능한지 확인용. 의미 없는 커밋
  const room2 = chatRoomId(A.p1.uid, A.p3.uid);
  const room2Msgs = [
    ["seed_01", A.p3.uid, "TEXT",
      "내일 소풍 준비물 공지 보셨어요? 도시락이랑 돗자리, 여벌 옷까지 챙기라고 하던데 혹시 돗자리 남는 거 있으세요?", 30],
  ];
  const writeRoom = (roomId, members, msgs, lastRead) => {
    for (const [id, sender, type, content, min] of msgs) {
      set(`chat_rooms/${roomId}/messages/${id}`, {
        sender_id: sender, msg_type: type, content, created_at: ago(min),
      });
    }
    const last = msgs[msgs.length - 1];
    set(`chat_rooms/${roomId}`, {
      participants: members,
      last_read: lastRead,
      last_msg: preview(last[3]),
      last_msg_at: ago(last[4]),
      last_msg_id: last[0],
    });
  };
  writeRoom(room1, [A.p1.uid, A.p2.uid], room1Msgs, { [A.p1.uid]: "seed_04", [A.p2.uid]: "seed_03" });
  writeRoom(room2, [A.p3.uid, A.p1.uid], room2Msgs, { [A.p3.uid]: "seed_01" });

  // 6. 알림 (종류별, 읽음/안 읽음 섞어서)
  const noti = (uid, id, type, title, body, refType, refId, isRead, min) =>
    set(`users/${uid}/notifications/${id}`, {
      noti_type: type, title, body, ref_type: refType, ref_id: refId, is_read: isRead, created_at: ago(min),
    });

  noti(A.p1.uid, "seed_01", "CHAT", A.p3.name, preview(room2Msgs[0][3]), "CHAT_ROOM", room2, false, 30);
  noti(A.p1.uid, "seed_02", "PICKUP_REQUEST", "하원 요청이 도착했어요",
    "하원을 도와줄 수 있는지 확인해 주세요", "PICKUP", pickupId("test_child_3"), false, 40);
  noti(A.p1.uid, "seed_03", "HANDOVER", "하원 인계 완료",
    "[TEST] 김민준 하원 인계가 완료됐어요", "PICKUP", pickupId("test_child_1"), true, 60 * 24);
  noti(A.p1.uid, "seed_04", "PICKUP_ACCEPTED", "하원 요청이 수락됐어요",
    "도우미가 아이를 데리러 가요", "PICKUP", pickupId("test_child_1"), true, 60 * 24 * 2);
  noti(A.p1.uid, "seed_05", "PICKUP_CANCELED", "하원 요청이 만료됐어요",
    "60분 동안 수락한 보호자가 없어요. 다시 요청하거나 직접 데리러 가 주세요",
    "PICKUP", pickupId("test_child_1"), true, 60 * 24 * 3);

  noti(A.p2.uid, "seed_01", "CHAT", A.p1.name, preview(room1Msgs[3][3]), "CHAT_ROOM", room1, false, 45);

  noti(A.t1.uid, "seed_01", "JOIN_REQUEST", "원생 가입 요청",
    "[TEST] 최하준 보호자가 원생 가입을 요청했어요", "CHILD", "test_child_5", false, 20);
  noti(A.t1.uid, "seed_02", "JOIN_REQUEST", "교사 가입 신청",
    `${A.t3.name} 선생님이 원 가입을 신청했어요`, "TEACHER_REQUEST", A.t3.uid, false, 90);
  noti(A.t1.uid, "seed_03", "PICKUP_GUARDIAN_CHANGED", "하원 담당자 변경",
    "오늘 하원 담당자가 바뀌었어요. 하원 명단을 확인해 주세요", "PICKUP", pickupId("test_child_1"), true, 50);
  noti(A.t2.uid, "seed_01", "JOIN_REQUEST", "교사 가입 신청",
    `${A.t3.name} 선생님이 원 가입을 신청했어요`, "TEACHER_REQUEST", A.t3.uid, false, 90);

  // 7. 이번 달 명예의 전당
  //    민준 엄마 3점(1등), 서연 아빠·지호 엄마 2점(공동 2등), 하은 엄마 5점이지만 비공개라 빠짐
  const stats = [["p1", 3], ["p2", 2], ["p3", 2], ["p4", 5]];
  for (const [key, score] of stats) {
    const uid = A[key].uid;
    set(`kindergartens/${KG_ID}/helper_stats/${YEAR_MONTH_COMPACT}_${uid}`, {
      user_id: uid,
      year_month: YEAR_MONTH,
      help_count: score,
      score,
      pickup_ids: Array.from({ length: score }, (_, i) => `seed_hof_${key}_${i + 1}`),
    });
  }

  await batch.commit();
}

// ── 실행 ──────────────────────────────────────────────

async function main() {
  console.log(`대상: ${target}`);
  console.log(`작업: ${CLEAN_ONLY ? "테스트 데이터 지우기" : "테스트 데이터 지우고 다시 만들기"}`);

  if (!CONFIRMED) {
    console.log("\n아직 아무것도 하지 않았어요. 실행하려면 --yes 를 붙여 주세요.");
    console.log("만들 계정:");
    for (const a of ACCOUNTS) console.log(`  ${a.role.padEnd(7)} ${email(a).padEnd(26)} ${a.name}`);
    return;
  }

  console.log("\n1) 기존 테스트 데이터 지우는 중...");
  await clean();
  if (CLEAN_ONLY) {
    console.log("\n완료: 테스트 데이터를 지웠어요.");
    return;
  }

  console.log("2) 테스트 데이터 만드는 중...");
  await seed();

  console.log("\n완료! 로그인 정보 (비밀번호는 모두 " + PASSWORD + ")");
  for (const a of ACCOUNTS) console.log(`  ${a.role.padEnd(7)} ${email(a).padEnd(26)} ${a.name}`);
  console.log(`\n원: [TEST] 나도가요 유치원 (초대 코드 ${INVITE_CODE}, ${INVITE_VALID_DAYS}일 유효)`);
  console.log(`오늘 하원 문서: ${TODAY} 기준. 날짜가 바뀌면 앱이 열릴 때 새로 만들어요.`);
}

main().catch((e) => {
  console.error("\n실패:", e.message || e);
  process.exit(1);
});