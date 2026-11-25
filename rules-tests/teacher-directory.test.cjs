const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment,
  assertFails
} = require("@firebase/rules-unit-testing");

const {
  doc,
  collection,
  getDocs,
  setDoc,
  query,
  where,
  GeoPoint
} = require("firebase/firestore");

const PROJECT_ID = "demo-naga";

const AUTH_URL =
  "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1";

const FUNCTIONS_URL =
  "http://127.0.0.1:5001/demo-naga/asia-northeast3";

let testEnv;
const accounts = {};

async function createAccount(name, role, kgId) {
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
      kg_id: kgId,
      accepts_requests: false,
      home_geo: new GeoPoint(37.59, 127.02),
      profile_img: null
    });

    await setDoc(
      doc(db, `users/${result.localId}/private/info`),
      {
        phone: "01000000000",
        email: `${name}@example.com`
      }
    );
  });
}

async function callFunction(data, accountName) {
  const headers = {
    "Content-Type": "application/json"
  };

  if (accountName) {
    headers.Authorization =
      `Bearer ${accounts[accountName].token}`;
  }

  const response = await fetch(
    `${FUNCTIONS_URL}/getKindergartenTeachers`,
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
  await createAccount("teacher_b", "TEACHER", "kg_a");
  await createAccount("teacher_other", "TEACHER", "kg_b");
  await createAccount("teacher_pending", "TEACHER", "");
  await createAccount("parent_a", "PARENT", "kg_a");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A"
    });

    await setDoc(doc(db, "kindergartens/kg_b"), {
      name: "Kindergarten B"
    });
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test("138. Unauthenticated teacher directory denied", async () => {
  const result = await callFunction({
    kg_id: "kg_a"
  });

  assertError(result, "UNAUTHENTICATED");
});

test("139. Own kindergarten teacher directory allowed", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "teacher_a"
  );

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.ok(
    Array.isArray(result.body.result.teachers)
  );
});

test("140. Directory includes only own kindergarten teachers", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "teacher_a"
  );

  assert.equal(result.status, 200);

  const teachers = result.body.result.teachers;

  assert.equal(teachers.length, 2);

  assert.deepEqual(
    teachers.map((teacher) => teacher.user_id).sort(),
    [
      accounts.teacher_a.uid,
      accounts.teacher_b.uid
    ].sort()
  );

  for (const teacher of teachers) {
    assert.equal(teacher.role, "TEACHER");
    assert.equal(teacher.kg_id, "kg_a");
  }
});

test("141. Parent teacher directory access denied", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "parent_a"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("142. Other kindergarten teacher directory denied", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "teacher_other"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("143. Unaffiliated teacher directory denied", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "teacher_pending"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("144. Invalid kindergarten ID denied", async () => {
  const result = await callFunction(
    { kg_id: "" },
    "teacher_a"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("145. Invalid kindergarten path denied", async () => {
  const result = await callFunction(
    { kg_id: "kg_a/private/info" },
    "teacher_a"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("146. Teacher directory excludes private fields", async () => {
  const result = await callFunction(
    { kg_id: "kg_a" },
    "teacher_a"
  );

  assert.equal(result.status, 200);

  const teachers = result.body.result.teachers;

  assert.equal(teachers.length, 2);

  const allowedFields = [
    "user_id",
    "name",
    "role",
    "kg_id",
    "profile_img"
  ].sort();

  for (const teacher of teachers) {
    assert.deepEqual(
      Object.keys(teacher).sort(),
      allowedFields
    );

    assert.equal(
      Object.hasOwn(teacher, "home_geo"),
      false
    );

    assert.equal(
      Object.hasOwn(teacher, "phone"),
      false
    );

    assert.equal(
      Object.hasOwn(teacher, "email"),
      false
    );
  }
});

test("147. Direct teacher directory query remains denied", async () => {
  const db = testEnv.authenticatedContext(
    accounts.teacher_a.uid
  ).firestore();

  await assertFails(
    getDocs(
      query(
        collection(db, "users"),
        where("kg_id", "==", "kg_a"),
        where("role", "==", "TEACHER")
      )
    )
  );
});