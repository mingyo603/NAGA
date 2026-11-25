const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");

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

async function createAccount(name, kgId = "") {
  const response = await fetch(
    `${AUTH_URL}/accounts:signUp?key=fake-api-key`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        email: `${name}_${randomUUID()}@example.com`,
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
      role: "PARENT",
      kg_id: kgId,
      accepts_requests: false
    });
  });
}

function childData(accountName, overrides = {}) {
  const uid = accounts[accountName].uid;

  return {
    kg_id: "kg_a",
    class_id: "class_a",
    name: "Test Child",
    birth_date: "2020-01-01",
    gender: "F",
    guardian_ids: [uid],
    guardians: {
      [uid]: {
        relation: "mother",
        is_primary: true
      }
    },
    ...overrides
  };
}

async function callFunction(name, data, accountName) {
  const response = await fetch(
    `${FUNCTIONS_URL}/${name}`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization:
          `Bearer ${accounts[accountName].token}`
      },
      body: JSON.stringify({
        data: data
      })
    }
  );

  return {
    status: response.status,
    body: await response.json()
  };
}

async function enroll(accountName, overrides = {}) {
  return callFunction(
    "requestChildEnrollment",
    childData(accountName, overrides),
    accountName
  );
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
    result = await getDoc(
      doc(context.firestore(), path)
    );
  });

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

  await createAccount("missing");
  await createAccount("malformed");
  await createAccount("kindergarten_check");
  await createAccount("class_check");
  await createAccount("invalid_code");
  await createAccount("missing_limit");
  await createAccount("malformed_limit");
  await createAccount("shared_limit");
  await createAccount("member", "kg_a");
  await createAccount("valid");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A",
      invite_code: "AB12C3",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Class A",
        teacher_id: "teacher_a"
      }
    );
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test("168. Missing invite code consumes an attempt", async () => {
  const result = await enroll("missing");

  assertError(result, "INVALID_ARGUMENT");

  const uid = accounts.missing.uid;
  const attempt = await readDocument(
    `invite_attempts/${uid}`
  );

  assert.equal(attempt.get("count"), 1);
});

test("169. Malformed invite code consumes an attempt", async () => {
  const result = await enroll("malformed", {
    invite_code: "abc"
  });

  assertError(result, "INVALID_ARGUMENT");

  const uid = accounts.malformed.uid;
  const attempt = await readDocument(
    `invite_attempts/${uid}`
  );

  assert.equal(attempt.get("count"), 1);
});

test("170. Invalid code cannot reveal kindergarten existence", async () => {
  const existing = await enroll(
    "kindergarten_check",
    {
      invite_code: "999999"
    }
  );

  const missing = await enroll(
    "kindergarten_check",
    {
      kg_id: "missing_kg",
      invite_code: "999999"
    }
  );

  assertError(existing, "FAILED_PRECONDITION");
  assertError(missing, "FAILED_PRECONDITION");

  assert.equal(
    existing.body.error.message,
    missing.body.error.message
  );
});

test("171. Invalid code cannot reveal class existence", async () => {
  const existing = await enroll("class_check", {
    invite_code: "999999"
  });

  const missing = await enroll("class_check", {
    class_id: "missing_class",
    invite_code: "999999"
  });

  assertError(existing, "FAILED_PRECONDITION");
  assertError(missing, "FAILED_PRECONDITION");

  assert.equal(
    existing.body.error.message,
    missing.body.error.message
  );
});

test("172. Valid code with nonexistent class denied", async () => {
  const result = await enroll("valid", {
    class_id: "missing_class",
    invite_code: "AB12C3"
  });

  assertError(result, "NOT_FOUND");
});

test("173. Invalid code requests are rate limited", async () => {
  for (let i = 0; i < 10; i++) {
    const result = await enroll("invalid_code", {
      invite_code: "999999"
    });

    assertError(result, "FAILED_PRECONDITION");
  }

  const blocked = await enroll("invalid_code", {
    invite_code: "AB12C3"
  });

  assertError(blocked, "RESOURCE_EXHAUSTED");
});

test("174. Missing code requests are rate limited", async () => {
  for (let i = 0; i < 10; i++) {
    const result = await enroll("missing_limit");

    assertError(result, "INVALID_ARGUMENT");
  }

  const blocked = await enroll("missing_limit", {
    invite_code: "AB12C3"
  });

  assertError(blocked, "RESOURCE_EXHAUSTED");
});

test("175. Malformed code requests are rate limited", async () => {
  for (let i = 0; i < 10; i++) {
    const result = await enroll("malformed_limit", {
      invite_code: "abc"
    });

    assertError(result, "INVALID_ARGUMENT");
  }

  const blocked = await enroll("malformed_limit", {
    invite_code: "AB12C3"
  });

  assertError(blocked, "RESOURCE_EXHAUSTED");
});

test("176. Invite verification and enrollment share attempt limit", async () => {
  for (let i = 0; i < 5; i++) {
    const result = await callFunction(
      "verifyKindergartenInviteCode",
      {
        invite_code: "AB12C3"
      },
      "shared_limit"
    );

    assert.equal(
      result.status,
      200,
      JSON.stringify(result.body)
    );
  }

  for (let i = 0; i < 5; i++) {
    const result = await enroll("shared_limit", {
      invite_code: "999999"
    });

    assertError(result, "FAILED_PRECONDITION");
  }

  const blocked = await enroll("shared_limit", {
    invite_code: "AB12C3"
  });

  assertError(blocked, "RESOURCE_EXHAUSTED");
});

test("177. Existing member enrollment does not require invite", async () => {
  const result = await enroll("member");

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.ok(result.body.result.child_id);

  const uid = accounts.member.uid;
  const attempt = await readDocument(
    `invite_attempts/${uid}`
  );

  assert.equal(attempt.exists(), false);
});

test("178. Valid first enrollment remains allowed", async () => {
  const result = await enroll("valid", {
    invite_code: "AB12C3"
  });

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.ok(result.body.result.child_id);

  assert.equal(result.body.result.status, 0);
});