// 회원 탈퇴(deleteAccount)와 Auth 삭제 트리거(cleanupDeletedAccount) 테스트
// 실행: firebase emulators:exec --only auth,firestore,functions,storage --project demo-naga
//       "node --test rules-tests/account-deletion.test.cjs"
const { test, before } = require("node:test");
const assert = require("node:assert/strict");
const { initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { doc, getDoc, setDoc, Timestamp } = require("firebase/firestore");

const { ref, uploadBytes, getBytes } = require("firebase/storage");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");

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

async function read(path) {
  let data = null;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const snap = await getDoc(doc(ctx.firestore(), path));
    data = snap.exists() ? snap.data() : null;
  });
  return data;
}

// 서명 없는 토큰 (Functions 에뮬레이터는 서명을 검사하지 않는다): 로그인 시각만 과거로 만든다
function staleToken(uid, secondsAgo) {
  const now = Math.floor(Date.now() / 1000);
  const enc = (o) => Buffer.from(JSON.stringify(o)).toString("base64url");
  return `${enc({ alg: "none", typ: "JWT" })}.${enc({
    iss: `https://securetoken.google.com/${PROJECT_ID}`, aud: PROJECT_ID,
    sub: uid, user_id: uid, iat: now, exp: now + 3600, auth_time: now - secondsAgo,
    firebase: { sign_in_provider: "password", identities: {} },
  })}.`;
}

const compactDate = (date) => date.replace(/-/g, "");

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
    storage: { host: "127.0.0.1", port: 9199, rules: readFileSync(join(__dirname, "../storage.rules"), "utf8") },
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
  const today = kstDate(0);
  const pickup = `daily_pickups/child_del_2_${today.replace(/-/g, "")}`;
  await put(pickup, {
    child_id: "child_del_2", kg_id: "kg_del", class_id: "c1", pickup_date: today,
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 40,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(await exists(pickup), true);
  assert.equal(await exists(`users/${user.uid}`), false);
});

test("재인증한 지 5분이 지나면 탈퇴를 막는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);

  const result = await callDeleteAccount(staleToken(user.uid, 6 * 60));

  assert.equal(result.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(result.body));
  assert.equal(await exists(`users/${user.uid}`), true);
  assert.equal(await authUserExists(user.uid), true);
});

test("내가 부탁해서 수락된 오늘 이후 대리하원이 있으면 탈퇴를 막는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const tomorrow = kstDate(1);
  await put(`daily_pickups/child_req_1_${compactDate(tomorrow)}`, {
    child_id: "child_req_1", kg_id: "kg_del", class_id: "c1", pickup_date: tomorrow,
    guardian_id: "helper_x", original_guardian_id: user.uid, requested_by: user.uid,
    request_status: 20, status: 10,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(result.body));
  assert.equal(await authUserExists(user.uid), true);
});

test("내가 보낸 요청이 수락 대기 중이면 탈퇴를 막는다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const today = kstDate(0);
  await put(`daily_pickups/child_req_2_${compactDate(today)}`, {
    child_id: "child_req_2", kg_id: "kg_del", class_id: "c1", pickup_date: today,
    guardian_id: user.uid, requested_by: user.uid, request_status: 10, status: 10,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(result.body));
});

test("pickup_date가 없거나 형식이 틀리면 문서 ID의 날짜로 판단한다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const today = compactDate(kstDate(0));
  await put(`daily_pickups/child_bad_1_${today}`, {
    child_id: "child_bad_1", kg_id: "kg_del", class_id: "c1",
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 30,
  });
  await put(`daily_pickups/child_bad_2_20200101`, {
    child_id: "child_bad_2", kg_id: "kg_del", class_id: "c1", pickup_date: "잘못된 날짜",
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 30,
  });

  const blocked = await callDeleteAccount(user.token);
  assert.equal(blocked.body.error?.status, "FAILED_PRECONDITION", JSON.stringify(blocked.body));

  // 오늘 문서를 귀가 처리하면, 형식이 틀린 옛날 문서(ID 2020-01-01)는 막지 않는다
  await put(`daily_pickups/child_bad_1_${today}`, {
    child_id: "child_bad_1", kg_id: "kg_del", class_id: "c1",
    guardian_id: user.uid, original_guardian_id: "other_parent",
    request_status: 20, status: 40,
  });
  const allowed = await callDeleteAccount(user.token);
  assert.equal(allowed.status, 200, JSON.stringify(allowed.body));
});

test("탈퇴하면 내가 받은 수락 대기 요청을 마감해서 새로 수락할 수 없다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const today = kstDate(0);
  const pickup = `daily_pickups/child_tgt_1_${compactDate(today)}`;
  await put(pickup, {
    child_id: "child_tgt_1", kg_id: "kg_del", class_id: "c1", pickup_date: today,
    guardian_id: "other_parent", requested_by: "other_parent", request_status: 10, status: 10,
  });
  await put(`${pickup}/targets/${user.uid}`, { user_id: user.uid, pickup_date: today, response: 0 });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal((await read(`${pickup}/targets/${user.uid}`)).response, 3);
});

test("다른 보호자가 남은 아이는 보호자 목록에서만 빠지고 주 보호자가 넘어간다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const childPath = `children/child_shared_${user.uid}`;
  await put(childPath, {
    name: "공동아이", kg_id: "kg_del", class_id: "c1", status: 1,
    guardian_ids: [user.uid, "other_guardian"],
    guardians: {
      [user.uid]: { relation: "엄마", is_primary: true },
      other_guardian: { relation: "아빠", is_primary: false },
    },
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  const child = await read(childPath);
  assert.deepEqual(child.guardian_ids, ["other_guardian"]);
  assert.equal(child.guardians[user.uid], undefined);
  assert.equal(child.guardians.other_guardian.is_primary, true);
});

test("마지막 보호자가 탈퇴하면 아이·사진 문서·오늘 이후 하원과 등록 잠금을 지우고 지난 기록은 남긴다", async () => {
  const user = await signUp();
  await seedUser(user.uid);
  const childId = `child_solo_${user.uid}`;
  const today = kstDate(0);
  const past = kstDate(-3);
  await put(`children/${childId}`, {
    name: "혼자아이", kg_id: "kg_del", class_id: "c1", status: 1,
    guardian_ids: [user.uid], guardians: { [user.uid]: { relation: "엄마", is_primary: true } },
  });
  await put(`children/${childId}/photos/p1`, { image_ref: "x" });
  await put(`child_registration_slots/${user.uid}`, { child_id: childId });
  await put(`daily_pickups/${childId}_${compactDate(today)}`, {
    child_id: childId, kg_id: "kg_del", class_id: "c1", pickup_date: today,
    guardian_id: user.uid, request_status: null, status: 10,
  });
  await put(`daily_pickups/${childId}_${compactDate(past)}`, {
    child_id: childId, kg_id: "kg_del", class_id: "c1", pickup_date: past,
    guardian_id: user.uid, request_status: null, status: 40,
  });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(await exists(`children/${childId}`), false);
  assert.equal(await exists(`children/${childId}/photos/p1`), false);
  assert.equal(await exists(`child_registration_slots/${user.uid}`), false);
  assert.equal(await exists(`daily_pickups/${childId}_${compactDate(today)}`), false);
  assert.equal(await exists(`daily_pickups/${childId}_${compactDate(past)}`), true);
});

test("승인된 교사가 탈퇴하면 담당 반의 교사 정보가 비워진다", async () => {
  const user = await signUp();
  await seedUser(user.uid, { role: "TEACHER", kg_id: "kg_teacher" });
  await put(`kindergartens/kg_teacher/classes/class_a`, { name: "해님반", teacher_id: user.uid });
  await put(`kindergartens/kg_teacher/classes/class_b`, { name: "달님반", teacher_id: "other_teacher" });

  const result = await callDeleteAccount(user.token);

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal((await read(`kindergartens/kg_teacher/classes/class_a`)).teacher_id, null);
  assert.equal((await read(`kindergartens/kg_teacher/classes/class_b`)).teacher_id, "other_teacher");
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


const photoBytes = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMwSpkGAAH4AS3k7SvZAAAAAElFTkSuQmCC", "base64");
async function photoObject(childId, action) {
  let result;
  await testEnv.withSecurityRulesDisabled(async ctx => {
    result = await action(ref(ctx.storage(`gs://${PROJECT_ID}.firebasestorage.app`),
      `child_photos/${childId}/representative`));
  });
  return result;
}
async function seedPhotoChild(user, extra = {}) {
  const childId = `photo_del_${user.uid}`;
  await seedUser(user.uid);
  await put(`children/${childId}`, {
    name: "사진테스트", guardian_ids: [user.uid], main_photo_id: null,
    guardians: { [user.uid]: { is_primary: true } }, ...extra,
  });
  await photoObject(childId, object => uploadBytes(object, photoBytes));
  return childId;
}
async function assertPhotoRemoved(childId) {
  await assert.rejects(photoObject(childId, object => getBytes(object)), { code: "storage/object-not-found" });
}

test("마지막 보호자 탈퇴 시 실제 Storage 사진도 삭제", async () => {
  const user = await signUp();
  const childId = await seedPhotoChild(user, { main_photo_id: "representative" });
  await put(`children/${childId}/photos/representative`, { image_ref: `child_photos/${childId}/representative` });
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  await assertPhotoRemoved(childId);
  assert.equal(await exists(`children/${childId}`), false);
});

test("참조 없는 미완료 업로드도 마지막 보호자 탈퇴 시 삭제", async () => {
  const user = await signUp();
  const childId = await seedPhotoChild(user);
  await put(`children/${childId}/photo_internal/lock`, {
    pending: true, owner: "interrupted", expires_at: Timestamp.fromMillis(Date.now() - 1000),
  });
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  await assertPhotoRemoved(childId);
  assert.equal(await exists(`children/${childId}/photo_internal/lock`), false);
});

test("활성 사진 잠금 중 탈퇴 차단, 만료 후 재시도 성공", async () => {
  const user = await signUp();
  const childId = await seedPhotoChild(user);
  const lockPath = `children/${childId}/photo_internal/lock`;
  await put(lockPath, { pending: true, owner: "active", expires_at: Timestamp.fromMillis(Date.now() + 180000) });
  const blocked = await callDeleteAccount(user.token);
  assert.equal(blocked.body.error?.status, "ABORTED", JSON.stringify(blocked.body));
  assert.equal(await authUserExists(user.uid), true);
  assert.equal(await exists(`children/${childId}`), true);
  assert.deepEqual(Buffer.from(await photoObject(childId, object => getBytes(object))), photoBytes);
  await put(lockPath, { pending: true, owner: "active", expires_at: Timestamp.fromMillis(Date.now() - 1000) });
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  await assertPhotoRemoved(childId);
});

test("삭제 진행 표시가 남으면 새 사진 저장 차단 후 탈퇴 재시도 가능", async () => {
  const user = await signUp();
  const childId = await seedPhotoChild(user, { photo_deletion_pending: true });
  const res = await fetch(`${FUNCTIONS_URL}/saveChildPhoto`, {
    method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${user.token}` },
    body: JSON.stringify({ data: { childId, imageBase64: photoBytes.toString("base64") } }),
  });
  const body = await res.json();
  assert.equal(body.error?.status, "ABORTED", JSON.stringify(body));
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  await assertPhotoRemoved(childId);
});

test("공동 보호자가 남으면 실제 Storage 사진 유지", async () => {
  const user = await signUp();
  const other = await signUp();
  await seedUser(other.uid);
  const childId = await seedPhotoChild(user, { guardian_ids: [user.uid, other.uid],
    guardians: { [user.uid]: { is_primary: true }, [other.uid]: { is_primary: false } } });
  const result = await callDeleteAccount(user.token);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.deepEqual((await read(`children/${childId}`)).guardian_ids, [other.uid]);
  assert.deepEqual(Buffer.from(await photoObject(childId, object => getBytes(object))), photoBytes);
  const last = await callDeleteAccount(other.token);
  assert.equal(last.status, 200, JSON.stringify(last.body));
  await assertPhotoRemoved(childId);
});
