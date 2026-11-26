// Part B 보안 규칙 테스트: 하원(daily_pickups), 요청 대상자(targets),
// 중복 수락 방지(helper_locks), 실시간 위치(live_locations),
// 도우미의 아이 정보 조회, 같은 기관 사용자 정보 조회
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
  collectionGroup,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  query,
  where,
  serverTimestamp,
  Timestamp,
  GeoPoint,
  arrayUnion
} = require("firebase/firestore");

let testEnv;

// 한국 시간 오늘 날짜
const TODAY = new Date(Date.now() + 9 * 3600000).toISOString().slice(0, 10);
const TODAY_COMPACT = TODAY.replace(/-/g, "");
const PICKUP_ID = `child_a_${TODAY_COMPACT}`;

// 등장인물: mom·dad = child_a 보호자, helper = 같은 반 다른 보호자(도우미),
// teacher = class_a 담당 교사, teacher2 = 같은 기관 다른 교사, outsider = 다른 기관 보호자
function userData(role, kgId) {
  return {
    role: role,
    name: "user",
    kg_id: kgId,
    accepts_requests: true,
    home_geo: new GeoPoint(37.59, 127.02)
  };
}

function basePickup(overrides = {}) {
  return {
    child_id: "child_a",
    kg_id: "kg_a",
    class_id: "class_a",
    pickup_date: TODAY,
    scheduled_time: null,
    status: 10,
    guardian_id: "mom",
    request_status: null,
    request_message: null,
    requested_by: null,
    original_guardian_id: null,
    requested_at: null,
    dest_geo: null,
    dest_label: null,
    teacher_id: null,
    handed_at: null,
    arrived_home_at: null,
    ...overrides
  };
}

// 같은 반 다른 보호자가 오늘 직접 데리러 오는 자기 아이 하원 (근처 보호자 후보의 근거)
function ownPickupId(uid) {
  return `kid_${uid}_${TODAY_COMPACT}`;
}

function targetData(uid, overrides = {}) {
  return {
    user_id: uid,
    pickup_date: TODAY,
    distance_m: 300,
    walk_min: 5,
    drive_min: 2,
    response: 0,
    responded_at: null,
    helper_pickup_id: ownPickupId(uid),
    ...overrides
  };
}

// 요청 중(10) 상태 + helper 에게 보낸 대상자 문서
async function seedPending(requestedAt = Timestamp.now()) {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "daily_pickups", PICKUP_ID), basePickup({
      request_status: 10,
      request_message: "부탁해요",
      requested_by: "mom",
      requested_at: requestedAt
    }));
    await setDoc(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`), targetData("helper"));
    await setDoc(doc(db, `daily_pickups/${PICKUP_ID}/targets/dad2`), targetData("dad2"));
  });
}

// 수락(20) 상태: 도우미 helper 가 맡음
async function seedAccepted(status = 10) {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "daily_pickups", PICKUP_ID), basePickup({
      status: status,
      guardian_id: "helper",
      original_guardian_id: "mom",
      request_status: 20,
      requested_by: "mom",
      requested_at: Timestamp.now()
    }));
    await setDoc(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`),
      targetData("helper", { response: 1, responded_at: Timestamp.now() }));
    await setDoc(doc(db, `daily_pickups/${PICKUP_ID}/targets/dad2`), targetData("dad2"));
  });
}

function dbOf(uid) {
  return testEnv.authenticatedContext(uid).firestore();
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
    await setDoc(doc(db, "users/mom"), userData("PARENT", "kg_a"));
    await setDoc(doc(db, "users/dad"), userData("PARENT", "kg_a"));
    await setDoc(doc(db, "users/helper"), userData("PARENT", "kg_a"));
    await setDoc(doc(db, "users/dad2"), userData("PARENT", "kg_a"));
    await setDoc(doc(db, "users/teacher"), userData("TEACHER", "kg_a"));
    await setDoc(doc(db, "users/teacher2"), userData("TEACHER", "kg_a"));
    await setDoc(doc(db, "users/outsider"), userData("PARENT", "kg_b"));
    await setDoc(doc(db, "users/neighbor"), userData("PARENT", "kg_a"));
    // 같은 반 보호자들이 오늘 자기 아이를 직접 데리러 오는 하원 (요청 대상 후보)
    for (const uid of ["helper", "dad2", "neighbor"]) {
      await setDoc(doc(db, "daily_pickups", ownPickupId(uid)),
        basePickup({ child_id: `kid_${uid}`, guardian_id: uid }));
    }
    await setDoc(doc(db, "kindergartens/kg_a/classes/class_a"), {
      name: "해바라기반",
      teacher_id: "teacher"
    });
    await setDoc(doc(db, "children/child_a"), {
      name: "아이",
      kg_id: "kg_a",
      class_id: "class_a",
      guardian_ids: ["mom", "dad"],
      guardians: { mom: { is_primary: true }, dad: { is_primary: false } },
      status: 1
    });
    await setDoc(doc(db, "children/child_pending"), {
      name: "승인 전 아이",
      kg_id: "kg_a",
      class_id: "class_a",
      guardian_ids: ["mom"],
      status: 0
    });
  });
});

after(async () => {
  await testEnv.cleanup();
});

// ───────── 하원 조회 ─────────

test("B 같은 기관 사람은 하원 문서를 읽을 수 있고 다른 기관·비로그인은 못 읽는다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  await assertSucceeds(getDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID)));
  await assertFails(getDoc(doc(dbOf("outsider"), "daily_pickups", PICKUP_ID)));
  await assertFails(getDoc(doc(testEnv.unauthenticatedContext().firestore(),
    "daily_pickups", PICKUP_ID)));
});

test("B 아직 없는 하원 문서는 로그인한 사람이 '없음'을 확인할 수 있다", async () => {
  await assertSucceeds(getDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID)));
});

test("B 반 하원 목록 조회는 kg_id 조건을 붙이면 같은 기관만 성공한다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  const q = (db) => query(collection(db, "daily_pickups"),
    where("kg_id", "==", "kg_a"),
    where("class_id", "==", "class_a"),
    where("pickup_date", "==", TODAY));

  await assertSucceeds(getDocs(q(dbOf("teacher"))));
  await assertSucceeds(getDocs(q(dbOf("helper"))));
  await assertFails(getDocs(q(dbOf("outsider"))));
});

test("B 아이별 한 달 일정·내가 맡은 일정 조회", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  await assertSucceeds(getDocs(query(collection(dbOf("mom"), "daily_pickups"),
    where("child_id", "==", "child_a"),
    where("pickup_date", ">=", TODAY.slice(0, 8) + "01"),
    where("pickup_date", "<=", TODAY.slice(0, 8) + "31"))));

  await assertSucceeds(getDocs(query(collection(dbOf("mom"), "daily_pickups"),
    where("guardian_id", "==", "mom"),
    where("pickup_date", "==", TODAY))));

  // 남의 guardian_id 로 조회 불가 (다른 기관)
  await assertFails(getDocs(query(collection(dbOf("outsider"), "daily_pickups"),
    where("guardian_id", "==", "mom"))));
});

// ───────── 하원 생성 ─────────

test("B 보호자는 가입 승인된 아이의 하원 일정을 대기 상태로 만들 수 있다", async () => {
  await assertSucceeds(setDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), basePickup()));
});

test("B 하원 생성: 보호자가 아니거나 상태·ID·기관이 틀리면 실패", async () => {
  await assertFails(setDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID), basePickup()));
  await assertFails(setDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID),
    basePickup({ status: 40 })));
  await assertFails(setDoc(doc(dbOf("mom"), "daily_pickups", "child_a_20000101"),
    basePickup()));
  await assertFails(setDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID),
    basePickup({ kg_id: "kg_b" })));
  await assertFails(setDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID),
    basePickup({ guardian_id: "helper" })));
  await assertFails(setDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID),
    basePickup({ request_status: 20, guardian_id: "mom" })));
  await assertFails(setDoc(
    doc(dbOf("mom"), "daily_pickups", `child_pending_${TODAY_COMPACT}`),
    basePickup({ child_id: "child_pending" })));
});

// ───────── 일정 수정·결석 ─────────

test("B 보호자는 일정 시각과 데려갈 보호자를 바꿀 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  await assertSucceeds(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), {
    scheduled_time: Timestamp.now(),
    guardian_id: "dad"
  }));
  // 보호자가 아닌 사람을 데려갈 사람으로 지정 불가
  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), {
    guardian_id: "helper"
  }));
  // 보호자가 아니면 수정 불가
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID), {
    scheduled_time: Timestamp.now()
  }));
});

test("B 결석은 보호자가 요청이 없을 때만 할 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID), { status: 90 }));
  await assertSucceeds(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), { status: 90 }));

  await seedPending();
  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), { status: 90 }));
});

// ───────── 인계 완료 ─────────

test("B 인계 완료는 그 반 담당 교사만 할 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  const handover = (uid) => updateDoc(doc(dbOf(uid), "daily_pickups", PICKUP_ID), {
    status: 30,
    teacher_id: uid,
    handed_at: serverTimestamp()
  });
  await assertFails(handover("teacher2"));
  await assertFails(handover("mom"));
  await assertSucceeds(handover("teacher"));
});

test("B 상태 건너뛰기(10 → 40)와 하원 문서 삭제는 불가", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), {
    status: 40,
    arrived_home_at: serverTimestamp()
  }));
  await assertFails(deleteDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID)));
});

// ───────── 하원 요청 보내기 ─────────

test("B 보호자는 같은 반 보호자에게 하원 요청을 보낼 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  const db = dbOf("mom");
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", PICKUP_ID), {
    request_status: 10,
    request_message: "부탁해요",
    requested_by: "mom",
    requested_at: serverTimestamp(),
    dest_geo: null,
    dest_label: null
  });
  batch.set(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`), targetData("helper"));
  await assertSucceeds(batch.commit());
});

test("B 하원 요청: 보호자가 아니거나 requested_by 가 다르거나 나에게 보내면 실패", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "daily_pickups", PICKUP_ID), basePickup()));

  const start = (uid, requestedBy, toUid) => {
    const db = dbOf(uid);
    const batch = writeBatch(db);
    batch.update(doc(db, "daily_pickups", PICKUP_ID), {
      request_status: 10,
      request_message: "부탁해요",
      requested_by: requestedBy,
      requested_at: serverTimestamp()
    });
    batch.set(doc(db, `daily_pickups/${PICKUP_ID}/targets/${toUid}`), targetData(toUid));
    return batch.commit();
  };
  await assertFails(start("helper", "helper", "dad2"));
  await assertFails(start("mom", "dad", "helper"));
  await assertFails(start("mom", "mom", "mom"));
  await assertFails(start("outsider", "outsider", "helper"));
});

test("B 요청 대상자를 처음부터 수락 상태로 만들 수 없다", async () => {
  await seedPending();
  await assertFails(setDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/neighbor`),
    targetData("neighbor", { response: 1 })));
  await assertSucceeds(setDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/neighbor`),
    targetData("neighbor")));
});

test("B 요청 대상자: 교사·다른 기관·없는 사용자에게는 보낼 수 없다", async () => {
  await seedPending();
  const send = (uid) => setDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/${uid}`),
    targetData(uid));
  await assertFails(send("teacher2"));
  await assertFails(send("outsider"));
  await assertFails(send("nobody"));
});

test("B 요청 대상자: 요청 받기를 끈 사람에게는 보낼 수 없다", async () => {
  await seedPending();
  await testEnv.withSecurityRulesDisabled(async (c) =>
    updateDoc(doc(c.firestore(), "users/neighbor"), { accepts_requests: false }));
  await assertFails(setDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/neighbor`),
    targetData("neighbor")));
});

test("B 요청 대상자: 같은 반·같은 날짜에 직접 데리러 오는 담당자만 (근처 보호자 후보 기준)", async () => {
  await seedPending();
  const send = (overrides) => setDoc(
    doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/neighbor`),
    targetData("neighbor", overrides));

  // 근거 하원 없이
  await assertFails(send({ helper_pickup_id: "" }));
  // 남이 맡은 하원을 근거로
  await assertFails(send({ helper_pickup_id: ownPickupId("dad2") }));

  await testEnv.withSecurityRulesDisabled(async (c) => {
    const db = c.firestore();
    // 다른 반
    await setDoc(doc(db, "daily_pickups", "kid_other_class"),
      basePickup({ child_id: "kid_x", guardian_id: "neighbor", class_id: "class_b" }));
    // 다른 날짜
    await setDoc(doc(db, "daily_pickups", "kid_other_day"),
      basePickup({ child_id: "kid_y", guardian_id: "neighbor", pickup_date: "2000-01-01" }));
    // 결석
    await setDoc(doc(db, "daily_pickups", "kid_absent"),
      basePickup({ child_id: "kid_z", guardian_id: "neighbor", status: 90 }));
    // 본인도 대리 하원을 요청 중
    await setDoc(doc(db, "daily_pickups", "kid_requesting"),
      basePickup({ child_id: "kid_w", guardian_id: "neighbor", request_status: 10 }));
  });
  await assertFails(send({ helper_pickup_id: "kid_other_class" }));
  await assertFails(send({ helper_pickup_id: "kid_other_day" }));
  await assertFails(send({ helper_pickup_id: "kid_absent" }));
  await assertFails(send({ helper_pickup_id: "kid_requesting" }));

  // 정상 후보
  await assertSucceeds(send({}));
});

// days 일 뒤 하원에 helper 에게 요청 보내기 (helper 도 그날 같은 반 하원 담당)
async function requestDaysLater(days) {
  const date = new Date(Date.now() + 9 * 3600000 + days * 86400000).toISOString().slice(0, 10);
  const compact = date.replace(/-/g, "");
  const pickupId = `child_a_${compact}`;
  const helperPickupId = `kid_helper_${compact}`;
  await testEnv.withSecurityRulesDisabled(async (c) => {
    const db = c.firestore();
    await setDoc(doc(db, "daily_pickups", pickupId), basePickup({ pickup_date: date }));
    await setDoc(doc(db, "daily_pickups", helperPickupId),
      basePickup({ child_id: "kid_helper", guardian_id: "helper", pickup_date: date }));
  });

  const db = dbOf("mom");
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", pickupId), {
    request_status: 10,
    request_message: "부탁해요",
    requested_by: "mom",
    requested_at: serverTimestamp()
  });
  batch.set(doc(db, `daily_pickups/${pickupId}/targets/helper`),
    targetData("helper", { pickup_date: date, helper_pickup_id: helperPickupId }));
  return batch.commit();
}

test("B 요청 가능 날짜는 오늘 포함 7일(오늘 ~ 6일 뒤)까지", async () => {
  await assertSucceeds(requestDaysLater(6));
  await assertFails(requestDaysLater(7));
});

// ───────── 수락·거절 ─────────

function acceptBatch(uid, overrides = {}) {
  const db = dbOf(uid);
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", PICKUP_ID), {
    original_guardian_id: "mom",
    guardian_id: uid,
    request_status: 20,
    ...overrides
  });
  batch.update(doc(db, `daily_pickups/${PICKUP_ID}/targets/${uid}`), {
    response: 1,
    responded_at: serverTimestamp()
  });
  batch.update(doc(db, `daily_pickups/${PICKUP_ID}/targets/dad2`), {
    response: 3,
    responded_at: serverTimestamp()
  });
  batch.set(doc(db, "helper_locks", `${uid}_${TODAY_COMPACT}`), {
    user_id: uid,
    pickup_id: PICKUP_ID,
    pickup_date: TODAY,
    updated_at: serverTimestamp()
  });
  return batch.commit();
}

test("B 요청 대상자는 수락할 수 있다 (나머지 대상자 마감 + 중복 방지 문서)", async () => {
  await seedPending();
  await assertSucceeds(getDocs(collection(dbOf("helper"), `daily_pickups/${PICKUP_ID}/targets`)));
  await assertSucceeds(getDoc(doc(dbOf("helper"), "helper_locks", `helper_${TODAY_COMPACT}`)));
  await assertSucceeds(acceptBatch("helper"));
});

test("B 수락: 대상자가 아니거나 1시간이 지났거나 데려갈 사람을 남으로 바꾸면 실패", async () => {
  await seedPending();
  await assertFails(acceptBatch("teacher2"));
  await assertFails(acceptBatch("helper", { guardian_id: "dad2" }));

  await seedPending(Timestamp.fromMillis(Date.now() - 2 * 3600000));
  await assertFails(acceptBatch("helper"));
});

// 같은 날 helper 가 이미 맡은 다른 대리 하원(child_b) + 그걸 가리키는 잠금 문서
async function seedOtherProxy(status) {
  await testEnv.withSecurityRulesDisabled(async (c) => {
    const db = c.firestore();
    await setDoc(doc(db, "daily_pickups", `child_b_${TODAY_COMPACT}`), basePickup({
      child_id: "child_b",
      guardian_id: "helper",
      original_guardian_id: "dad2",
      request_status: 20,
      requested_by: "dad2",
      status: status
    }));
    await setDoc(doc(db, "helper_locks", `helper_${TODAY_COMPACT}`), {
      user_id: "helper",
      pickup_id: `child_b_${TODAY_COMPACT}`,
      pickup_date: TODAY,
      updated_at: Timestamp.now()
    });
  });
}

test("B 수락: 같은 날 진행 중인 다른 대리 하원이 있으면 실패, 끝났으면 성공", async () => {
  await seedPending();
  await seedOtherProxy(20);
  await assertFails(acceptBatch("helper"));

  await seedOtherProxy(40);
  await assertSucceeds(acceptBatch("helper"));
});

test("B 수락: 잠금 문서를 같이 쓰지 않으면 실패 (앱을 거치지 않은 직접 수락 차단)", async () => {
  await seedPending();
  const db = dbOf("helper");
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", PICKUP_ID), {
    original_guardian_id: "mom",
    guardian_id: "helper",
    request_status: 20
  });
  batch.update(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`), {
    response: 1,
    responded_at: serverTimestamp()
  });
  await assertFails(batch.commit());
});

test("B 잠금 문서를 진행 중인 다른 하원에서 몰래 옮길 수 없다", async () => {
  await seedPending();
  await seedOtherProxy(20);
  await assertFails(setDoc(doc(dbOf("helper"), "helper_locks", `helper_${TODAY_COMPACT}`), {
    user_id: "helper",
    pickup_id: PICKUP_ID,
    pickup_date: TODAY,
    updated_at: serverTimestamp()
  }));
});

test("B 대상자가 하원 수락 없이 혼자 자기 응답만 '수락(1)'으로 바꿀 수 없다", async () => {
  await seedPending();
  await assertFails(updateDoc(doc(dbOf("helper"), `daily_pickups/${PICKUP_ID}/targets/helper`),
    { response: 1, responded_at: serverTimestamp() }));
});

test("B 대상자 마감(3)은 실제 수락·취소가 일어날 때 그 도우미만 할 수 있다", async () => {
  // 이미 수락된 상태에서 상태 변화 없이 다른 대상자를 마감 처리 불가
  await seedAccepted();
  await assertFails(updateDoc(doc(dbOf("helper"), `daily_pickups/${PICKUP_ID}/targets/dad2`),
    { response: 3, responded_at: serverTimestamp() }));
  // 요청 중에 대상자가 혼자 다른 대상자를 마감 처리 불가
  await seedPending();
  await assertFails(updateDoc(doc(dbOf("helper"), `daily_pickups/${PICKUP_ID}/targets/dad2`),
    { response: 3, responded_at: serverTimestamp() }));
});

test("B 진행 중인 요청에서 거절한 대상자를 보호자가 다시 대기로 덮어쓸 수 없다", async () => {
  await seedPending();
  await testEnv.withSecurityRulesDisabled(async (c) =>
    updateDoc(doc(c.firestore(), `daily_pickups/${PICKUP_ID}/targets/helper`),
      { response: 2, responded_at: Timestamp.now() }));
  await assertFails(setDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/helper`),
    targetData("helper")));
});

test("B 요청이 취소된 뒤 같은 사람에게 다시 요청할 때는 지난 대상자 문서를 덮어쓸 수 있다", async () => {
  await testEnv.withSecurityRulesDisabled(async (c) => {
    const db = c.firestore();
    await setDoc(doc(db, "daily_pickups", PICKUP_ID), basePickup({
      request_status: 80, request_message: "부탁해요", requested_by: "mom",
      requested_at: Timestamp.now()
    }));
    await setDoc(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`),
      targetData("helper", { response: 3, responded_at: Timestamp.now() }));
  });

  const db = dbOf("mom");
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", PICKUP_ID), {
    request_status: 10,
    request_message: "다시 부탁해요",
    requested_by: "mom",
    requested_at: serverTimestamp()
  });
  batch.set(doc(db, `daily_pickups/${PICKUP_ID}/targets/helper`), targetData("helper"));
  await assertSucceeds(batch.commit());
});

test("B 거절은 대상자 본인만, 대기 → 거절로만", async () => {
  await seedPending();
  const reject = (uid, target) => updateDoc(
    doc(dbOf(uid), `daily_pickups/${PICKUP_ID}/targets/${target}`),
    { response: 2, responded_at: serverTimestamp() });

  await assertFails(reject("dad2", "helper"));
  await assertSucceeds(reject("helper", "helper"));
  await assertFails(reject("helper", "helper"));  // 이미 응답함
});

test("B 남의 중복 방지 문서는 읽거나 쓸 수 없다", async () => {
  await seedPending();
  await assertFails(getDoc(doc(dbOf("dad2"), "helper_locks", `helper_${TODAY_COMPACT}`)));
  await assertFails(setDoc(doc(dbOf("dad2"), "helper_locks", `helper_${TODAY_COMPACT}`), {
    user_id: "dad2",
    pickup_id: PICKUP_ID,
    pickup_date: TODAY,
    updated_at: serverTimestamp()
  }));
});

test("B 받은 요청 목록은 내 것만 조회할 수 있다", async () => {
  await seedPending();
  await assertSucceeds(getDocs(query(collectionGroup(dbOf("helper"), "targets"),
    where("user_id", "==", "helper"),
    where("pickup_date", ">=", TODAY))));
  await assertFails(getDocs(query(collectionGroup(dbOf("dad2"), "targets"),
    where("user_id", "==", "helper"))));
});

// ───────── 취소 (수락한 도우미만, 하원 전날까지) ─────────

// 내일 하원에 helper 가 수락한 대리 하원 (취소 가능한 경우)
const TOMORROW = new Date(Date.now() + 9 * 3600000 + 86400000).toISOString().slice(0, 10);
const TOMORROW_ID = `child_a_${TOMORROW.replace(/-/g, "")}`;

async function seedAcceptedTomorrow() {
  await testEnv.withSecurityRulesDisabled(async (c) => {
    const db = c.firestore();
    await setDoc(doc(db, "daily_pickups", TOMORROW_ID), basePickup({
      pickup_date: TOMORROW,
      guardian_id: "helper",
      original_guardian_id: "mom",
      request_status: 20,
      requested_by: "mom",
      requested_at: Timestamp.now()
    }));
    await setDoc(doc(db, `daily_pickups/${TOMORROW_ID}/targets/helper`),
      targetData("helper", { pickup_date: TOMORROW, response: 1, responded_at: Timestamp.now() }));
    await setDoc(doc(db, `daily_pickups/${TOMORROW_ID}/targets/dad2`),
      targetData("dad2", { pickup_date: TOMORROW }));
  });
}

test("B 수락한 도우미는 하원 전날까지 취소할 수 있고 데려갈 사람은 원래 담당자로 돌아간다", async () => {
  await seedAcceptedTomorrow();
  const db = dbOf("helper");
  const batch = writeBatch(db);
  batch.update(doc(db, "daily_pickups", TOMORROW_ID), {
    request_status: 80,
    guardian_id: "mom"
  });
  batch.update(doc(db, `daily_pickups/${TOMORROW_ID}/targets/dad2`),
    { response: 3, responded_at: serverTimestamp() });
  await assertSucceeds(batch.commit());
});

test("B 하원 당일에는 도우미도 취소할 수 없다", async () => {
  await seedAccepted();   // 오늘 하원
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID),
    { request_status: 80, guardian_id: "mom" }));
});

test("B 요청한 보호자는 취소할 수 없다 (요청 중·수락 모두)", async () => {
  await seedPending();
  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID),
    { request_status: 80 }));
  await assertFails(updateDoc(doc(dbOf("dad"), "daily_pickups", PICKUP_ID),
    { request_status: 80 }));
  // 요청 중 대상자를 마음대로 마감(3) 처리하는 것도 불가
  await assertFails(updateDoc(doc(dbOf("mom"), `daily_pickups/${PICKUP_ID}/targets/helper`),
    { response: 3, responded_at: serverTimestamp() }));

  await seedAcceptedTomorrow();
  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", TOMORROW_ID),
    { request_status: 80, guardian_id: "mom" }));
});

test("B 취소: 관계없는 사람은 불가, 도우미가 남에게 넘기거나 담당자로 남은 채 취소 불가", async () => {
  await seedAcceptedTomorrow();
  await assertFails(updateDoc(doc(dbOf("dad2"), "daily_pickups", TOMORROW_ID),
    { request_status: 80 }));
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", TOMORROW_ID),
    { request_status: 80, guardian_id: "dad2" }));
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", TOMORROW_ID),
    { request_status: 80 }));
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", TOMORROW_ID),
    { request_status: 80, guardian_id: "dad" }));
});

// ───────── 출발·귀가 ─────────

test("B 출발은 하원 상태를 바꾸지 않는다 (이동 중 20 으로 바꾸기는 누구도 불가)", async () => {
  await seedAccepted();
  await assertFails(updateDoc(doc(dbOf("mom"), "daily_pickups", PICKUP_ID), { status: 20 }));
  await assertFails(updateDoc(doc(dbOf("helper"), "daily_pickups", PICKUP_ID), { status: 20 }));
});

test("B 귀가 완료는 데려간 사람만, 인계 완료(30)에서만", async () => {
  await seedAccepted(20);
  const arrive = (uid) => updateDoc(doc(dbOf(uid), "daily_pickups", PICKUP_ID), {
    status: 40,
    arrived_home_at: serverTimestamp()
  });
  await assertFails(arrive("helper"));     // 아직 인계 전(20)

  await seedAccepted(30);
  await assertFails(arrive("mom"));
  await assertSucceeds(arrive("helper"));
});

// ───────── 도우미의 아이 정보 ─────────

test("B 오늘 대리 하원을 맡은 도우미만 그 아이 정보를 읽을 수 있다", async () => {
  await seedPending();
  await assertFails(getDoc(doc(dbOf("helper"), "children/child_a")));

  await seedAccepted();
  await assertSucceeds(getDoc(doc(dbOf("helper"), "children/child_a")));
  await assertFails(getDoc(doc(dbOf("dad2"), "children/child_a")));

  // 귀가 완료(40) 뒤에는 더 이상 볼 수 없음
  await seedAccepted(40);
  await assertFails(getDoc(doc(dbOf("helper"), "children/child_a")));
});

// ───────── 실시간 위치 ─────────

function locationData(viewers, pickupId = PICKUP_ID) {
  return {
    geo: new GeoPoint(37.59, 127.02),
    travel_mode: "WALK",
    updated_at: serverTimestamp(),
    eta_min: null,
    remaining_m: null,
    departed_at: serverTimestamp(),
    viewer_ids: viewers,
    pickup_id: pickupId
  };
}

test("B 위치 문서는 본인만 만들고·바꾸고·지울 수 있다", async () => {
  await seedAccepted(30);   // 인계 완료: helper 가 child_a 를 데리고 목적지로 가는 중
  await assertFails(setDoc(doc(dbOf("mom"), "live_locations/helper"),
    locationData(["mom"])));
  await assertSucceeds(setDoc(doc(dbOf("helper"), "live_locations/helper"),
    locationData(["mom", "dad", "teacher"])));
  await assertSucceeds(updateDoc(doc(dbOf("helper"), "live_locations/helper"), {
    geo: new GeoPoint(37.6, 127.03),
    updated_at: serverTimestamp()
  }));
  await assertFails(updateDoc(doc(dbOf("mom"), "live_locations/helper"), {
    geo: new GeoPoint(0, 0)
  }));
  await assertFails(deleteDoc(doc(dbOf("mom"), "live_locations/helper")));
  await assertSucceeds(deleteDoc(doc(dbOf("helper"), "live_locations/helper")));
});

test("B 위치 문서는 지금 데려가는 중인 내 대리 하원을 가리켜야 한다", async () => {
  // 인계 전(10·20): 유치원으로 가는 동안은 위치 공유 시작 불가
  await seedAccepted(10);
  await assertFails(setDoc(doc(dbOf("helper"), "live_locations/helper"), locationData(["mom"])));
  await seedAccepted(20);
  await assertFails(setDoc(doc(dbOf("helper"), "live_locations/helper"), locationData(["mom"])));
  // 하원 ID 없이 / 남이 맡은 하원을 가리키며 시작 불가
  await seedAccepted(30);
  const noPickup = locationData(["mom"]);
  delete noPickup.pickup_id;
  await assertFails(setDoc(doc(dbOf("helper"), "live_locations/helper"), noPickup));
  await assertFails(setDoc(doc(dbOf("dad2"), "live_locations/dad2"), locationData(["mom"])));
});

test("B 위치는 그 하원 아이의 보호자와 담당 교사만 볼 수 있다", async () => {
  await seedAccepted(30);
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "live_locations/helper"), locationData(["mom", "teacher"])));

  await assertSucceeds(getDoc(doc(dbOf("mom"), "live_locations/helper")));
  await assertSucceeds(getDoc(doc(dbOf("dad"), "live_locations/helper")));
  await assertSucceeds(getDoc(doc(dbOf("teacher"), "live_locations/helper")));
  await assertFails(getDoc(doc(dbOf("teacher2"), "live_locations/helper")));
  await assertFails(getDoc(doc(dbOf("dad2"), "live_locations/helper")));
  await assertFails(getDoc(doc(dbOf("outsider"), "live_locations/helper")));
});

test("B viewer_ids 에 관계없는 사람을 넣어도 위치를 볼 수 없다", async () => {
  await seedAccepted(30);
  await assertSucceeds(setDoc(doc(dbOf("helper"), "live_locations/helper"),
    locationData(["mom", "dad2", "outsider"])));
  await assertFails(getDoc(doc(dbOf("dad2"), "live_locations/helper")));
  await assertFails(getDoc(doc(dbOf("outsider"), "live_locations/helper")));
});

test("B 오늘 하원이 아니면(지난·미래 날짜) 위치 공유를 시작하거나 볼 수 없다", async () => {
  for (const days of [-1, 1]) {
    const date = new Date(Date.now() + 9 * 3600000 + days * 86400000).toISOString().slice(0, 10);
    const pid = `child_a_${date.replace(/-/g, "")}`;
    await testEnv.withSecurityRulesDisabled(async (c) => {
      const db = c.firestore();
      await deleteDoc(doc(db, "live_locations/helper"));
      await setDoc(doc(db, "daily_pickups", pid), basePickup({
        pickup_date: date, status: 30, guardian_id: "helper",
        original_guardian_id: "mom", request_status: 20, requested_by: "mom"
      }));
    });
    await assertFails(setDoc(doc(dbOf("helper"), "live_locations/helper"),
      locationData(["mom"], pid)));

    await testEnv.withSecurityRulesDisabled(async (c) =>
      setDoc(doc(c.firestore(), "live_locations/helper"), locationData(["mom"], pid)));
    await assertFails(getDoc(doc(dbOf("mom"), "live_locations/helper")));
  }
});

test("B 인계 전(이동 중 20)이나 귀가 완료(40) 뒤에는 남은 위치 문서도 볼 수 없다", async () => {
  await seedAccepted(20);
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "live_locations/helper"), locationData(["mom"])));
  await assertFails(getDoc(doc(dbOf("mom"), "live_locations/helper")));

  await seedAccepted(40);
  await testEnv.withSecurityRulesDisabled(async (c) =>
    setDoc(doc(c.firestore(), "live_locations/helper"), locationData(["mom"])));
  await assertFails(getDoc(doc(dbOf("mom"), "live_locations/helper")));
});

// ───────── 같은 기관 사용자 정보 ─────────

test("B 같은 기관 사람의 사용자 정보는 하나씩 읽을 수 있고 목록·다른 기관은 불가", async () => {
  await assertSucceeds(getDoc(doc(dbOf("mom"), "users/helper")));
  await assertFails(getDoc(doc(dbOf("outsider"), "users/helper")));
  await assertFails(getDocs(collection(dbOf("mom"), "users")));
});
