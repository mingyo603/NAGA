// Part C 보안 규칙 테스트: 채팅방(chat_rooms), 메시지(messages),
// 알림 보내기(notifications), 명예의 전당(helper_stats), 공개 여부(hof_public)
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { test, before, beforeEach, after } = require("node:test");

const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require("@firebase/rules-unit-testing");

const {
  doc,
  collection,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  query,
  where,
  orderBy,
  serverTimestamp,
  increment,
  arrayUnion,
  GeoPoint,
  Timestamp
} = require("firebase/firestore");

let testEnv;

// 한국 시간 기준 이번 달·오늘
const KST = new Date(Date.now() + 9 * 3600000).toISOString();
const YEAR_MONTH = KST.slice(0, 7);                 // 2026-11
const COMPACT_MONTH = YEAR_MONTH.replace("-", "");  // 202611
const TODAY = KST.slice(0, 10);
const PICKUP_ID = `child_a_${TODAY.replace(/-/g, "")}`;

// 등장인물: alice·bob = 같은 기관(kg_a) 보호자, carol = 같은 기관 제3자, dave = 다른 기관
const ROOM_ID = "alice_bob";

function userData(kgId) {
  return {
    role: "PARENT",
    name: "user",
    kg_id: kgId,
    accepts_requests: true,
    home_geo: new GeoPoint(37.59, 127.02)
  };
}

function roomData(a, b) {
  return {
    participants: [a, b],
    last_read: {},
    last_msg: null,
    last_msg_at: null,
    last_msg_id: null
  };
}

function dbOf(uid) {
  return testEnv.authenticatedContext(uid).firestore();
}

// 메시지 저장 + 방 미리보기 갱신 (ChatRepository.writeMessage 와 같은 모양)
// 채팅 목록 미리보기 (ChatRepository.preview 와 같게)
function preview(text) {
  return text.length > 50 ? text.substring(0, 50) + "…" : text;
}

function sendMessage(uid, overrides = {}, roomOverrides = {}) {
  const db = dbOf(uid);
  const msgRef = doc(collection(db, `chat_rooms/${ROOM_ID}/messages`));
  const msg = {
    sender_id: uid,
    msg_type: "TEXT",
    content: "안녕하세요",
    created_at: serverTimestamp(),
    ...overrides
  };
  const batch = writeBatch(db);
  batch.set(msgRef, msg);
  batch.update(doc(db, "chat_rooms", ROOM_ID), {
    last_msg: preview(msg.content),
    last_msg_at: serverTimestamp(),
    last_msg_id: msgRef.id,
    [`last_read.${uid}`]: msgRef.id,
    ...roomOverrides
  });
  return batch.commit();
}

function notiData(overrides = {}) {
  return {
    noti_type: "CHAT",
    title: "alice",
    body: "안녕하세요",
    ref_type: "CHAT_ROOM",
    ref_id: ROOM_ID,
    is_read: false,
    created_at: serverTimestamp(),
    ...overrides
  };
}

// 이번 달 명예의 전당 기록 (FirestoreHelperStatsRecorder.recordHelp 와 같은 모양)
function recordHelp(uid, pickupId, statId = `${COMPACT_MONTH}_${uid}`, extra = {}) {
  return setDoc(doc(dbOf(uid), `kindergartens/kg_a/helper_stats/${statId}`), {
    user_id: uid,
    year_month: YEAR_MONTH,
    help_count: increment(1),
    score: increment(1),
    pickup_ids: arrayUnion(pickupId),
    ...extra
  }, { merge: true });
}

async function seedPickup(overrides = {}) {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), {
      child_id: "child_a",
      kg_id: "kg_a",
      class_id: "class_a",
      pickup_date: TODAY,
      status: 40,
      guardian_id: "bob",
      original_guardian_id: "alice",
      requested_by: "alice",
      request_status: 20,
      arrived_home_at: Timestamp.now(),
      ...overrides
    }));
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "demo-naga",
    firestore: {
      host: "127.0.0.1",
      port: 8080,
      rules: readFileSync(join(__dirname, "../firestore.rules"), "utf8")
    }
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "users/alice"), userData("kg_a"));
    await setDoc(doc(db, "users/bob"), userData("kg_a"));
    await setDoc(doc(db, "users/carol"), userData("kg_a"));
    await setDoc(doc(db, "users/dave"), userData("kg_b"));
  });
});

after(async () => {
  await testEnv.cleanup();
});

async function seedRoom() {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "chat_rooms", ROOM_ID), roomData("alice", "bob")));
}

// ───────── 채팅방 ─────────

test("C 같은 기관 사람과 채팅방을 만들 수 있다 (없는 방 확인 포함)", async () => {
  await assertSucceeds(getDoc(doc(dbOf("alice"), "chat_rooms", ROOM_ID)));
  await assertSucceeds(setDoc(doc(dbOf("alice"), "chat_rooms", ROOM_ID),
    roomData("alice", "bob")));
});

test("C 채팅방 만들기: 다른 기관·남끼리·ID 불일치·내용 있는 방은 실패", async () => {
  await assertFails(setDoc(doc(dbOf("alice"), "chat_rooms", "alice_dave"),
    roomData("alice", "dave")));
  await assertFails(setDoc(doc(dbOf("carol"), "chat_rooms", ROOM_ID),
    roomData("alice", "bob")));
  await assertFails(setDoc(doc(dbOf("alice"), "chat_rooms", "bob_alice"),
    roomData("alice", "bob")));
  await assertFails(setDoc(doc(dbOf("alice"), "chat_rooms", ROOM_ID),
    { ...roomData("alice", "bob"), last_msg: "가짜 미리보기" }));
});

test("C 채팅방은 참여자만 읽고, 내 방 목록 조회는 내 방만", async () => {
  await seedRoom();
  await assertSucceeds(getDoc(doc(dbOf("bob"), "chat_rooms", ROOM_ID)));
  await assertFails(getDoc(doc(dbOf("carol"), "chat_rooms", ROOM_ID)));

  await assertSucceeds(getDocs(query(collection(dbOf("alice"), "chat_rooms"),
    where("participants", "array-contains", "alice"),
    orderBy("last_msg_at", "desc"))));
  await assertFails(getDocs(query(collection(dbOf("carol"), "chat_rooms"),
    where("participants", "array-contains", "alice"))));
});

test("C 채팅방 삭제는 불가", async () => {
  await seedRoom();
  await assertFails(deleteDoc(doc(dbOf("alice"), "chat_rooms", ROOM_ID)));
});

// ───────── 메시지 ─────────

test("C 참여자는 메시지를 보낼 수 있다 (텍스트·안내 문구)", async () => {
  await seedRoom();
  await assertSucceeds(sendMessage("alice"));
  await assertSucceeds(sendMessage("bob", { msg_type: "SYSTEM", content: "하원 요청이 수락됐어요" }));
});

test("C 메시지: 참여자가 아니거나 남의 이름으로 보내거나 방 갱신 없이 보내면 실패", async () => {
  await seedRoom();
  await assertFails(sendMessage("carol"));
  await assertFails(sendMessage("alice", { sender_id: "bob" }));
  await assertFails(sendMessage("alice", { msg_type: "HACK" }));
  await assertFails(sendMessage("alice", { content: "" }));
  await assertFails(setDoc(doc(dbOf("alice"), `chat_rooms/${ROOM_ID}/messages/m1`), {
    sender_id: "alice",
    msg_type: "TEXT",
    content: "방 갱신 없음",
    created_at: serverTimestamp()
  }));
});

test("C 채팅 목록 미리보기는 실제 메시지 내용과 같아야 한다 (긴 글은 앞 50자 + …)", async () => {
  await seedRoom();
  await assertFails(sendMessage("alice", {}, { last_msg: "가짜 미리보기" }));
  await assertSucceeds(sendMessage("alice", { content: "가".repeat(60) }));
});

test("C 메시지는 참여자만 읽고, 수정·삭제는 불가", async () => {
  await seedRoom();
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), `chat_rooms/${ROOM_ID}/messages/m1`), {
      sender_id: "alice", msg_type: "TEXT", content: "hi", created_at: new Date()
    }));

  await assertSucceeds(getDocs(query(collection(dbOf("bob"), `chat_rooms/${ROOM_ID}/messages`),
    orderBy("created_at"))));
  await assertFails(getDocs(collection(dbOf("carol"), `chat_rooms/${ROOM_ID}/messages`)));
  await assertFails(updateDoc(doc(dbOf("alice"), `chat_rooms/${ROOM_ID}/messages/m1`),
    { content: "수정" }));
  await assertFails(deleteDoc(doc(dbOf("alice"), `chat_rooms/${ROOM_ID}/messages/m1`)));
});

test("C 읽음 처리는 내 읽음 위치만 바꿀 수 있다", async () => {
  await seedRoom();
  await assertSucceeds(updateDoc(doc(dbOf("bob"), "chat_rooms", ROOM_ID),
    { "last_read.bob": "m1" }));
  await assertFails(updateDoc(doc(dbOf("bob"), "chat_rooms", ROOM_ID),
    { "last_read.alice": "m1" }));
  await assertFails(updateDoc(doc(dbOf("bob"), "chat_rooms", ROOM_ID),
    { participants: ["bob", "carol"] }));
  await assertFails(updateDoc(doc(dbOf("carol"), "chat_rooms", ROOM_ID),
    { "last_read.carol": "m1" }));
});

// ───────── 알림 ─────────

test("C 같은 채팅방·같은 하원의 관계자에게 알림을 보낼 수 있다", async () => {
  await seedRoom();
  await seedPickup();
  await assertSucceeds(setDoc(doc(dbOf("alice"), "users/bob/notifications/n1"), notiData()));
  await assertSucceeds(setDoc(doc(dbOf("alice"), "users/bob/notifications/n2"),
    notiData({ noti_type: "PICKUP_REQUEST", ref_type: "PICKUP", ref_id: PICKUP_ID })));
});

test("C 알림: 실제 채팅방·하원과 관계없는 사람끼리는 보낼 수 없다", async () => {
  await seedRoom();
  await seedPickup();
  // 채팅방에 없는 carol 에게 / carol 이 채팅 알림 보내기
  await assertFails(setDoc(doc(dbOf("alice"), "users/carol/notifications/n1"), notiData()));
  await assertFails(setDoc(doc(dbOf("carol"), "users/bob/notifications/n1"), notiData()));
  // 하원과 관계없는 carol 에게 / carol 이 하원 알림 보내기
  const pickupNoti = notiData({ noti_type: "HANDOVER", ref_type: "PICKUP", ref_id: PICKUP_ID });
  await assertFails(setDoc(doc(dbOf("alice"), "users/carol/notifications/n2"), pickupNoti));
  await assertFails(setDoc(doc(dbOf("carol"), "users/bob/notifications/n2"), pickupNoti));
  // 없는 채팅방·하원, 종류와 대상이 안 맞는 알림
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n3"),
    notiData({ ref_id: "alice_nobody" })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n4"),
    notiData({ noti_type: "HANDOVER", ref_type: "PICKUP", ref_id: "nope_20000101" })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n5"),
    notiData({ noti_type: "HANDOVER" })));
});

test("C 알림 보내기: 다른 기관·읽음 상태·이상한 종류·긴 제목은 실패", async () => {
  await seedRoom();
  await assertFails(setDoc(doc(dbOf("alice"), "users/dave/notifications/n1"), notiData()));
  await assertFails(setDoc(doc(dbOf("dave"), "users/bob/notifications/n1"), notiData()));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n1"),
    notiData({ is_read: true })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n1"),
    notiData({ noti_type: "HACK" })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n1"),
    notiData({ title: "가".repeat(129) })));
});

test("C 알림은 받은 사람만 읽고 읽음 처리할 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "users/bob/notifications/n1"),
      { ...notiData(), created_at: new Date() }));

  await assertSucceeds(getDoc(doc(dbOf("bob"), "users/bob/notifications/n1")));
  await assertFails(getDoc(doc(dbOf("alice"), "users/bob/notifications/n1")));
  await assertSucceeds(updateDoc(doc(dbOf("bob"), "users/bob/notifications/n1"),
    { is_read: true }));
  await assertFails(updateDoc(doc(dbOf("alice"), "users/bob/notifications/n1"),
    { is_read: true }));
  await assertFails(deleteDoc(doc(dbOf("bob"), "users/bob/notifications/n1")));
});

// ───────── 명예의 전당 ─────────

test("C 귀가 완료한 대리 하원 한 건을 명예의 전당에 기록할 수 있다 (같은 건 중복 불가)", async () => {
  await seedPickup();
  await assertSucceeds(recordHelp("bob", PICKUP_ID));

  // 같은 하원 건으로 또 올리기 불가
  await assertFails(recordHelp("bob", PICKUP_ID));
});

test("C 명예의 전당: 내가 맡지 않았거나 귀가 전이거나 자기 아이 하원은 기록 불가", async () => {
  await seedPickup();
  await assertFails(recordHelp("carol", PICKUP_ID));

  await seedPickup({ status: 30 });
  await assertFails(recordHelp("bob", PICKUP_ID));

  await seedPickup({ request_status: null, guardian_id: "bob" });
  await assertFails(recordHelp("bob", PICKUP_ID));
});

test("C 명예의 전당: 점수 부풀리기·남의 문서·지난 달 문서는 불가", async () => {
  await seedPickup();
  await assertFails(recordHelp("bob", PICKUP_ID, undefined, { score: increment(100) }));
  await assertFails(recordHelp("bob", PICKUP_ID, `${COMPACT_MONTH}_carol`));
  await assertFails(recordHelp("bob", PICKUP_ID, `200001_bob`));
});

test("C 명예의 전당: 지난 달에 귀가한 하원은 이번 달에 기록 불가", async () => {
  await seedPickup({ arrived_home_at: Timestamp.fromMillis(Date.now() - 40 * 86400000) });
  await assertFails(recordHelp("bob", PICKUP_ID));
});

test("C 명예의 전당: 기존 기록을 지우거나 덮어쓸 수 없다", async () => {
  await seedPickup();
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), `kindergartens/kg_a/helper_stats/${COMPACT_MONTH}_bob`), {
      user_id: "bob", year_month: YEAR_MONTH, help_count: 1, score: 1, pickup_ids: ["old_pickup"]
    }));

  // 기존 old_pickup 을 빼고 새 건만 남기기 (횟수는 +1)
  await assertFails(setDoc(doc(dbOf("bob"), `kindergartens/kg_a/helper_stats/${COMPACT_MONTH}_bob`), {
    user_id: "bob", year_month: YEAR_MONTH, help_count: 2, score: 2, pickup_ids: [PICKUP_ID]
  }));
  // 정상 기록은 가능
  await assertSucceeds(recordHelp("bob", PICKUP_ID));
});

test("C 명예의 전당은 같은 기관만 볼 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), `kindergartens/kg_a/helper_stats/${COMPACT_MONTH}_bob`), {
      user_id: "bob", year_month: YEAR_MONTH, help_count: 1, score: 1, pickup_ids: ["x"]
    }));

  await assertSucceeds(getDocs(query(collection(dbOf("alice"), "kindergartens/kg_a/helper_stats"),
    where("year_month", "==", YEAR_MONTH),
    orderBy("score", "desc"))));
  await assertFails(getDocs(collection(dbOf("dave"), "kindergartens/kg_a/helper_stats")));
});

test("C 명예의 전당 공개 여부는 본인만 바꿀 수 있다", async () => {
  await assertSucceeds(updateDoc(doc(dbOf("bob"), "users/bob"), { hof_public: false }));
  await assertFails(updateDoc(doc(dbOf("alice"), "users/bob"), { hof_public: false }));
  await assertFails(updateDoc(doc(dbOf("bob"), "users/bob"), { hof_public: "no" }));
});

test("C 당일 담당자 변경 알림은 보낼 수 있고, 가입 요청 알림은 앱이 직접 만들 수 없다 (서버 전용)", async () => {
  await seedPickup();
  await assertSucceeds(setDoc(doc(dbOf("alice"), "users/bob/notifications/n1"),
    notiData({ noti_type: "PICKUP_GUARDIAN_CHANGED", ref_type: "PICKUP", ref_id: PICKUP_ID })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n2"),
    notiData({ noti_type: "JOIN_REQUEST", ref_type: "CHILD", ref_id: "child_a" })));
  await assertFails(setDoc(doc(dbOf("alice"), "users/bob/notifications/n3"),
    notiData({ noti_type: "JOIN_REQUEST", ref_type: "TEACHER_REQUEST", ref_id: "alice" })));
});