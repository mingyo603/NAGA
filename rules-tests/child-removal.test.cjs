const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment
} = require("@firebase/rules-unit-testing");

const {
  doc,
  setDoc,
  getDoc,
  Timestamp
} = require("firebase/firestore");

const PROJECT_ID = "demo-naga";

const AUTH_URL =
  "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1";

const FUNCTIONS_URL =
  "http://127.0.0.1:5001/demo-naga/asia-northeast3";

let testEnv;
const accounts = {};


async function createAccount(name, role, kgId = "") {
  const response = await fetch(
    `${AUTH_URL}/accounts:signUp?key=fake-api-key`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        email: `${name}_${Date.now()}@example.com`,
        password: "TestPassword123!",
        returnSecureToken: true
      })
    }
  );

  const result = await response.json();

  assert.equal(response.status, 200);
  assert.ok(result.localId);
  assert.ok(result.idToken);

  accounts[name] = {
    uid: result.localId,
    token: result.idToken
  };

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, `users/${result.localId}`), {
      name: name,
      role: role,
      kg_id: kgId
    });
  });
}

async function callFunction(name, data, accountName) {
  const headers = {
    "Content-Type": "application/json"
  };

  if (accountName) {
    headers.Authorization =
      `Bearer ${accounts[accountName].token}`;
  }

  const response = await fetch(
    `${FUNCTIONS_URL}/${name}`,
    {
      method: "POST",
      headers: headers,
      body: JSON.stringify({ data: data })
    }
  );

  return {
    status: response.status,
    body: await response.json()
  };
}

function assertError(result, status) {
  assert.equal(
    result.body.error?.status,
    status,
    JSON.stringify(result.body)
  );
}

async function readDocument(path) {
  let result;

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const snapshot = await getDoc(doc(db, path));

    assert.ok(snapshot.exists());

    result = snapshot.data();
  });

  assert.ok(result, `Document data missing: ${path}`);

  return result;
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: "127.0.0.1",
      port: 8080
    }
  });

  await testEnv.clearFirestore();

  await createAccount("teacher_a", "TEACHER", "kg_a");
  await createAccount("teacher_same_kg", "TEACHER", "kg_a");
  await createAccount("teacher_other_kg", "TEACHER", "kg_b");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A",
      invite_code: "AB12C3",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(doc(db, "kindergartens/kg_b"), {
      name: "Kindergarten B",
      invite_code: "654321",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(doc(db, "kindergartens/kg_expired"), {
      name: "Expired Kindergarten",
      invite_code: "111111",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() - 3600000
      )
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Class A",
        teacher_id: accounts.teacher_a.uid
      }
    );

    await setDoc(
      doc(db, "kindergartens/kg_expired/classes/class_expired"),
      {
        name: "Expired Class",
        teacher_id: accounts.teacher_a.uid
      }
    );
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});


let sequence = 0;
const approvedAt = Timestamp.fromMillis(1700000000000);
const kstDate = (offset = 0) => new Date(Date.now() + 9 * 3600000 + offset * 86400000)
  .toISOString().slice(0, 10);

async function seed(path, data) {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), path), data);
  });
}

async function fixture(status = 1) {
  const account = `removal_parent_${++sequence}`;
  await createAccount(account, "PARENT", "kg_a");
  const uid = accounts[account].uid;
  const childId = `removal_child_${sequence}`;
  const child = {
    kg_id: "kg_a", class_id: "class_a", status,
    name: "Test Child", birth_date: "2020-01-01", gender: "F",
    guardian_ids: [uid], guardians: { [uid]: { relation: "Mother", is_primary: true } },
    main_photo_id: "photo_one", created_at: approvedAt,
    decided_at: approvedAt, decided_by: accounts.teacher_a.uid
  };
  await seed(`children/${childId}`, child);
  return { account, uid, childId, child, payload: {
    child_id: childId,
    expected_decided_seconds: approvedAt.seconds,
    expected_decided_nanos: approvedAt.nanoseconds
  }};
}

async function remove(f, actor = "teacher_a", overrides = {}) {
  return callFunction("removeChildEnrollment", { ...f.payload, ...overrides }, actor);
}

async function assertUnchanged(f) {
  assert.deepEqual(await readDocument(`children/${f.childId}`), f.child);
  assert.equal((await readDocument(`users/${f.uid}`)).kg_id, "kg_a");
}

test("Removal requires authentication", async () => {
  assertError(await callFunction("removeChildEnrollment", {}), "UNAUTHENTICATED");
});

test("Removal rejects missing approval version", async () => {
  assertError(await callFunction("removeChildEnrollment", { child_id: "x" }, "teacher_a"), "INVALID_ARGUMENT");
});

for (const actor of ["parent", "teacher_same_kg", "teacher_other_kg"]) {
  test(`Removal denies ${actor}`, async () => {
    const f = await fixture();
    assertError(await remove(f, actor === "parent" ? f.account : actor), "PERMISSION_DENIED");
    await assertUnchanged(f);
  });
}

for (const status of [0, 2, 3]) {
  test(`Removal denies non-approved state ${status}`, async () => {
    const f = await fixture(status);
    assertError(await remove(f), "FAILED_PRECONDITION");
    await assertUnchanged(f);
  });
}

test("Removal rejects stale approval version", async () => {
  const f = await fixture();
  assertError(await remove(f, "teacher_a", { expected_decided_seconds: approvedAt.seconds - 1 }), "FAILED_PRECONDITION");
  await assertUnchanged(f);
});

for (const status of [10, 20, 30]) {
  test(`Removal blocks unfinished pickup ${status}`, async () => {
    const f = await fixture();
    await seed(`daily_pickups/${f.childId}_20261129`, { child_id: f.childId, guardian_id: f.uid, status, request_status: 20, pickup_date: kstDate() });
    assertError(await remove(f), "FAILED_PRECONDITION");
    await assertUnchanged(f);
  });
}

test("Removal preserves history and profile, clears last membership, allows reapplication", async () => {
  const f = await fixture();
  const history = { child_id: f.childId, guardian_id: f.uid, status: 40, request_status: 20 };
  const absent = { child_id: f.childId, guardian_id: f.uid, status: 90 };
  await seed(`daily_pickups/${f.childId}_20261127`, history);
  await seed(`daily_pickups/${f.childId}_20261128`, absent);
  const result = await remove(f);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.status, 3);
  assert.deepEqual(await readDocument(`children/${f.childId}`), {
    ...f.child, status: 3, kg_id: null, class_id: null, decided_at: null, decided_by: null
  });
  assert.equal((await readDocument(`users/${f.uid}`)).kg_id, null);
  assert.deepEqual(await readDocument(`daily_pickups/${f.childId}_20261127`), history);
  assert.deepEqual(await readDocument(`daily_pickups/${f.childId}_20261128`), absent);
  const again = await callFunction("requestEnrollment", {
    child_id: f.childId, kg_id: "kg_a", class_id: "class_a", invite_code: "AB12C3"
  }, f.account);
  assert.equal(again.status, 200, JSON.stringify(again.body));
  assert.equal(again.body.result.status, 0);
  const approved = await callFunction("decideChildEnrollment", {child_id: f.childId, status: 1}, "teacher_a");
  assert.equal(approved.status, 200, JSON.stringify(approved.body));
  assertError(await remove(f), "FAILED_PRECONDITION");
});

test("Removal preserves membership when another approved child remains", async () => {
  const f = await fixture();
  await seed(`children/${f.childId}_sibling`, f.child);
  const result = await remove(f);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal((await readDocument(`users/${f.uid}`)).kg_id, "kg_a");
  assert.deepEqual(await readDocument(`children/${f.childId}_sibling`), f.child);
});

test("Last membership removal blocks unfinished helper assignment", async () => {
  const f = await fixture();
  await seed(`daily_pickups/other_${f.childId}`, { child_id: "another_child", guardian_id: f.uid, status: 30, request_status: 20, pickup_date: kstDate() });
  assertError(await remove(f), "FAILED_PRECONDITION");
  await assertUnchanged(f);
});

test("Last membership removal blocks outstanding request target", async () => {
  const f = await fixture();
  const path = `daily_pickups/target_${f.childId}`;
  await seed(path, { child_id: "another_child", guardian_id: "another_guardian", status: 10, request_status: 10, pickup_date: kstDate() });
  await seed(`${path}/targets/${f.uid}`, { user_id: f.uid, response: 0 });
  assertError(await remove(f), "FAILED_PRECONDITION");
  await assertUnchanged(f);
});

async function assertMissing(path) {
  await testEnv.withSecurityRulesDisabled(async context => {
    assert.equal((await getDoc(doc(context.firestore(), path))).exists(), false);
  });
}

test("Removal deletes current and future waiting pickups without requests", async () => {
  const f = await fixture();
  for (const offset of [0, 1]) {
    await seed(`daily_pickups/${f.childId}_${offset}`, {
      child_id: f.childId, guardian_id: f.uid, kg_id: "kg_a", class_id: "class_a",
      status: 10, request_status: null, pickup_date: kstDate(offset)
    });
  }
  const result = await remove(f);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  for (const offset of [0, 1]) await assertMissing(`daily_pickups/${f.childId}_${offset}`);
  assert.equal((await readDocument(`children/${f.childId}`)).status, 3);
});

test("Removal preserves past unfinished pickups and ignores past request targets", async () => {
  const f = await fixture();
  for (const status of [10, 30]) {
    await seed(`daily_pickups/${f.childId}_past_${status}`, {
      child_id: f.childId, guardian_id: f.uid, status,
      request_status: 20, pickup_date: kstDate(-1)
    });
  }
  const path = `daily_pickups/old_target_${f.childId}`;
  await seed(path, { child_id: "another_child", guardian_id: "another_guardian",
    status: 10, request_status: 10, pickup_date: kstDate(-1) });
  await seed(`${path}/targets/${f.uid}`, { user_id: f.uid, response: 0 });
  const result = await remove(f);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  for (const status of [10, 30]) {
    assert.equal((await readDocument(`daily_pickups/${f.childId}_past_${status}`)).status, status);
  }
  assert.equal((await readDocument(path)).request_status, 10);
});

test("Removal blocks a future pending request and preserves basic pickup", async () => {
  const f = await fixture();
  const path = `daily_pickups/${f.childId}_basic`;
  await seed(path, { child_id: f.childId, guardian_id: f.uid,
    status: 10, request_status: null, pickup_date: kstDate() });
  await seed(`daily_pickups/${f.childId}_future`, { child_id: f.childId,
    guardian_id: f.uid, status: 10, request_status: 10, pickup_date: kstDate(1) });
  assertError(await remove(f), "FAILED_PRECONDITION");
  await assertUnchanged(f);
  assert.equal((await readDocument(path)).status, 10);
});

test("Removal preserves today's handed-over ordinary pickup", async () => {
  const f = await fixture();
  const path = `daily_pickups/${f.childId}_handed`;
  const record = { child_id: f.childId, guardian_id: f.uid,
    status: 30, request_status: null, pickup_date: kstDate() };
  await seed(path, record);
  const result = await remove(f);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.deepEqual(await readDocument(path), record);
});
