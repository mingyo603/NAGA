const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment
} = require("@firebase/rules-unit-testing");

const {
  doc,
  setDoc,
  getDoc,
  updateDoc,
  Timestamp,
  GeoPoint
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
      kg_id: kgId,
      accepts_requests: false
    });
  });
}

async function callFunction(functionName, data, accountName) {
  const headers = {
    "Content-Type": "application/json"
  };

  if (accountName) {
    headers.Authorization =
      `Bearer ${accounts[accountName].token}`;
  }

  const response = await fetch(
    `${FUNCTIONS_URL}/${functionName}`,
    {
      method: "POST",
      headers: headers,
      body: JSON.stringify({
        data: data
      })
    }
  );

  const body = await response.json();

  return {
    status: response.status,
    body: body
  };
}

function assertError(result, expectedStatus) {
  assert.equal(
    result.body.error?.status,
    expectedStatus,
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

  await createAccount("parent", "PARENT");
  await createAccount("teacher", "TEACHER");
  await createAccount("rate_limit", "TEACHER");
  await createAccount("other_teacher", "TEACHER", "kg_b");
  await createAccount("legacy_parent", "PARENT");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Test Kindergarten",
      address: "Test Address",
      geo: new GeoPoint(37.59, 127.02),
      invite_code: "AB12C3",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Test Class"
      }
    );

    await setDoc(doc(db, "kindergartens/kg_legacy"), {
      name: "Legacy Kindergarten", invite_code: "123456",
      invite_code_expires_at: Timestamp.fromMillis(Date.now() + 3600000)
    });

    await setDoc(doc(db, "kindergartens/kg_expired"), {
      name: "Expired Kindergarten",
      address: "Test Address",
      geo: new GeoPoint(37.58, 127.03),
      invite_code: "654321",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() - 3600000
      )
    });
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

// Invite code verification tests

test("51. Unauthenticated function call denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "AB12C3" }
  );

  assert.equal(result.status, 401);
  assertError(result, "UNAUTHENTICATED");
});

test("52. Valid invite code allowed", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "AB12C3" },
    "parent"
  );

  assert.equal(result.status, 200);
  assert.equal(result.body.result.kg_id, "kg_a");
  assert.equal(
    result.body.result.name,
    "Test Kindergarten"
  );
  assert.ok(
    result.body.result.classes.some(
      (item) => item.class_id === "class_a"
    )
  );
});

test("53. Invalid invite code format denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "abc123" },
    "parent"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("54. Unknown invite code denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "999999" },
    "parent"
  );

  assertError(result, "NOT_FOUND");
});

test("55. Expired invite code denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "654321" },
    "parent"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("56. Cross-kindergarten invite verification denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "AB12C3" },
    "other_teacher"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("57. Invite verification rate limit enforced", async () => {
  for (let i = 0; i < 10; i++) {
    const result = await callFunction(
      "verifyKindergartenInviteCode",
      { invite_code: "999999" },
      "rate_limit"
    );

    assertError(result, "NOT_FOUND");
  }

  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: "999999" },
    "rate_limit"
  );

  assertError(result, "RESOURCE_EXHAUSTED");
});

// Teacher enrollment tests

test("58. Valid teacher enrollment request allowed", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: "AB12C3" },
    "teacher"
  );

  assert.equal(result.status, 200);
  assert.equal(result.body.result.kg_id, "kg_a");
  assert.equal(result.body.result.status, 0);
});

test("59. Teacher enrollment document created", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const uid = accounts.teacher.uid;

    const snapshot = await getDoc(
      doc(
        db,
        `kindergartens/kg_a/teacher_requests/${uid}`
      )
    );

    assert.ok(snapshot.exists());
    assert.equal(snapshot.data().user_id, uid);
    assert.equal(snapshot.data().status, 0);
    assert.equal(snapshot.data().decided_by, null);
    assert.ok(snapshot.data().requested_at instanceof Timestamp);

    const user = await getDoc(doc(db, `users/${uid}`));
    assert.equal(user.data().kg_id, "");
  });
});

test("60. Parent teacher enrollment request denied", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: "AB12C3" },
    "parent"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("61. Duplicate teacher enrollment request denied", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: "AB12C3" },
    "teacher"
  );

  assertError(result, "ALREADY_EXISTS");
});

test("62. Existing teacher enrollment request denied", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: "AB12C3" },
    "other_teacher"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("63. Rejected teacher enrollment retry allowed", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const uid = accounts.teacher.uid;

    await updateDoc(
      doc(
        db,
        `kindergartens/kg_a/teacher_requests/${uid}`
      ),
      {
        status: 2,
        decided_at: Timestamp.now(),
        decided_by: "test_approver"
      }
    );
  });

  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: "AB12C3" },
    "teacher"
  );

  assert.equal(result.status, 200);
  assert.equal(result.body.result.status, 0);
});

// Invite code generation tests

test("64. Teacher invite code generation allowed", async () => {
  const result = await callFunction(
    "generateKindergartenInviteCode",
    {},
    "teacher"
  );

  assert.equal(result.status, 200);

  const code = result.body.result.invite_code;

  assert.match(code, /^[A-Z0-9]{6}$/);
  assert.match(code, /[A-Z]/);
  assert.match(code, /[0-9]/);
  assert.notEqual(code, "AB12C3");
  assert.notEqual(code, "654321");
});

test("65. Parent invite code generation denied", async () => {
  const result = await callFunction(
    "generateKindergartenInviteCode",
    {},
    "parent"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("66. Unauthenticated invite code generation denied", async () => {
  const result = await callFunction(
    "generateKindergartenInviteCode",
    {}
  );

  assertError(result, "UNAUTHENTICATED");
});

test("Invite compatibility: existing numeric code remains valid", async () => {
  const result = await callFunction("verifyKindergartenInviteCode", { invite_code: "123456" }, "legacy_parent");
  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.kg_id, "kg_legacy");
});
