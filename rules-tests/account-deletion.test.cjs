// 회원 탈퇴(deleteAccount)와 Auth 삭제 트리거(cleanupDeletedAccount) 테스트
// 실행: firebase emulators:exec --only auth,firestore,functions --project demo-naga
//       "node --test rules-tests/account-deletion.test.cjs"
const { test, before } = require("node:test");
const assert = require("node:assert/strict");
const { initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { doc, getDoc, setDoc } = require("firebase/firestore");

const PROJECT_ID = "demo-naga";
const AUTH_URL = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1";
const FUNCTIONS_URL = `http://127.0.0.1:5001/${PROJECT_ID}/asia-northeast3`;
const ADMIN = { "Content-Type": "application/json", Authorization: "Bearer owner" };

let testEnv;
let seq = 0;

// 한국 시간 기준 날짜 (offset일 뒤), yyyy-MM-dd
function kstDate(offset = 0) {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
  }).format(new Date(Date.now() + offset * 24 * 60 * 60 * 1000));
}

async function signUp() {
  const res = await fetch(`${AUTH_URL}/accounts:signUp?key=fake-api-key`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      email: `deletion_${Date.now()}_${seq++}@example.com`,
      password: "TestPassword123!",
      returnSecureToken: true,
    }),
  });
  const body = await res.json();
  assert.equal(res.status, 200, JSON.stringify(body));
  return { uid: body.localId, token: body.idToken, email: body.email };
}

// 관리자 권한으로 계정에 전화번호 연결 (이미 다른 계정이 쓰는 번호면 실패)
async function setPhone(uid, phone) {
  const res = await fetch(`${AUTH_URL}/projects/${PROJECT_ID}/accounts:update`, {
    method: "POST",
    headers: ADMIN,
    body: JSON.stringify({ localId: uid, phoneNumber: phone }),
  });
  return { status: res.status, body: await res.json() };
}

async function authUserExists(uid) {
  const res = await fetch(`${AUTH_URL}/projects/${PROJECT_ID}/accounts:lookup`, {
    method: "POST",
    headers: ADMIN,
    body: JSON.stringify({ localId: [uid] }),
  });
  const body = await res.json();
  return Array.isArray(body.users) && body.users.length > 0;
}

async function callDeleteAccount(token) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${FUNCTIONS_URL}/deleteAccount`, {
    method: "POST",
    headers,
    body: JSON.stringify({ data: {} }),
  });
  return { status: res.status, body: await res.json() };
}

async function seedUser(uid, extra = {}) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, `users/${uid}`), {
      name: "탈퇴테스트", role: "PARENT", kg_id: "kg_del",
      accepts_requests: true, ...extra,
    });
    await setDoc(doc(db, `users/${uid}/private/info`), { phone: "01012340000" });
    await setDoc(doc(db, `users/${uid}/notifications/n1`), { title: "알림", is_read: false });
  });
}

async function exists(path) {
  let found = false;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    found = (await getDoc(doc(ctx.firestore(), path))).exists();
  });
  return found;
}

async function put(path, data) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), path), data);
  });
}

async function waitUntil(check, timeoutMs = 15000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    if (await check()) return true;
    await new Promise((r) => setTimeout(r, 300));
  }
  return false;
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { host: "127.0.0.1", port: 8080 },
  });
  await testEnv.clearFirestore();
});

test("로그인하지 않으면 탈퇴할 수 없다", async () => {
  const result = await callDeleteAccount(null);
  assert.equal(result.body.error?.status, "UNAUTHENTICATED", JSON.stringify(result.body));
});

test("도우미로 수락한 대리하원이 진행 중이면 탈퇴를 막고 아무것도 지우지 않는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const today = kstDate(0);
  const pickup = `daily_pickups/child_del_1_${today.replace(/-/g, "")}`;
  await put(pickup, {
    child_id: "child_del_1", kg_id: "kg_del", class_id: "c1", pickup_date: today,
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 30,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(result.body));
  assert.equal(await exists(`users/${user.uid}`), true);
  assert.equal(await authUserExists(user.uid), true);
});

test("지난 날짜에 귀가 처리를 안 한 대리하원은 탈퇴를 막지 않는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const past = kstDate(-2);
  const pickup = `daily_pickups/child_del_3_${past.replace(/-/g, "")}`;
  await put(pickup, {
    child_id: "child_del_3", kg_id: "kg_del", class_id: "c1", pickup_date: past,
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 30,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(await exists(pickup), true);
  assert.equal(await authUserExists(user.uid), false);
});

test("내일 수락한 대리하원이 있으면 탈퇴를 막는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const tomorrow = kstDate(1);
  await put(`daily_pickups/child_del_4_${tomorrow.replace(/-/g, "")}`, {
    child_id: "child_del_4", kg_id: "kg_del", class_id: "c1", pickup_date: tomorrow,
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 10,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(result.body));
  assert.equal(await authUserExists(user.uid), true);
});

test("귀가가 끝난 대리하원만 있으면 탈퇴할 수 있고, 하원 기록은 남는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const pickup = `daily_pickups/child_del_2_20261127`;
  await put(pickup, {
    child_id: "child_del_2", kg_id: "kg_del", class_id: "c1", pickup_date: "2026-11-27",
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 40,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(await exists(pickup), true);
  assert.equal(await exists(`users/${user.uid}`), false);
});

test("탈퇴하면 회원 문서·B 문서·Auth 계정이 지워지고 같은 번호로 재가입할 수 있다", async () => {
  const phone = "+821077778888";
  const user = await signUp();
  assert.equal((await setPhone(user.uid, phone)).status, 200);
  await seedUser(user.uid, { role: "TEACHER", kg_id: "" });
  await put(`helper_locks/${user.uid}_20261201`, { user_id: user.uid, pickup_id: "p1" });
  await put(`live_locations/${user.uid}`, { viewer_ids: ["x"] });
  await put(`kindergartens/kg_del/teacher_requests/${user.uid}`, { user_id: user.uid, status: 0 });

  // 탈퇴 전에는 같은 번호를 다른 계정에 연결할 수 없다
  const before = await signUp();
  const blocked = await setPhone(before.uid, phone);
  assert.notEqual(blocked.status, 200, "탈퇴 전에는 번호가 사용 중이어야 한다");

  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));

  assert.equal(await exists(`users/${user.uid}`), false);
  assert.equal(await exists(`users/${user.uid}/private/info`), false);
  assert.equal(await exists(`users/${user.uid}/notifications/n1`), false);
  assert.equal(await exists(`helper_locks/${user.uid}_20261201`), false);
  assert.equal(await exists(`live_locations/${user.uid}`), false);
  assert.equal(await exists(`kindergartens/kg_del/teacher_requests/${user.uid}`), false);
  assert.equal(await authUserExists(user.uid), false);

  // 재가입: 새 계정에 같은 번호 연결 성공
  const rejoin = await signUp();
  const linked = await setPhone(rejoin.uid, phone);
  assert.equal(linked.status, 200, JSON.stringify(linked.body));
});

test("회원 문서가 이미 없어도 다시 호출하면 Auth 계정까지 지운다", async () => {
  const user = await signUp();
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(await authUserExists(user.uid), false);
});

test("콘솔 등에서 Auth 계정만 지워도 트리거가 회원 문서를 지운다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  await put(`live_locations/${user.uid}`, { viewer_ids: ["x"] });

  const res = await fetch(`${AUTH_URL}/projects/${PROJECT_ID}/accounts:delete`, {
    method: "POST",
    headers: ADMIN,
    body: JSON.stringify({ localId: user.uid }),
  });
  assert.equal(res.status, 200);

  const cleaned = await waitUntil(async () =>
    !(await exists(`users/${user.uid}`)) && !(await exists(`live_locations/${user.uid}`)));
  assert.equal(cleaned, true, "트리거가 회원 문서와 위치 문서를 지워야 한다");
});
