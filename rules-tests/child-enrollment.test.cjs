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

let approvedChildId;
let rejectedChildId;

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

function childData(accountName, overrides = {}) {
  const uid = accounts[accountName].uid;

  return {
    kg_id: "kg_a",
    class_id: "class_a",
    name: "Test Child",
    birth_date: "2020-01-01",
    gender: "F",
    invite_code: "123456",
    guardian_ids: [uid],
    guardians: {
      [uid]: {
        relation: "Mother",
        is_primary: true
      }
    },
    ...overrides
  };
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

  await createAccount("parent_approve", "PARENT");
  await createAccount("parent_reject", "PARENT");
  await createAccount("parent_invalid", "PARENT");
  await createAccount("parent_other_kg", "PARENT", "kg_b");
  await createAccount("parent_member", "PARENT", "kg_a");

  await createAccount("teacher_a", "TEACHER", "kg_a");
  await createAccount("teacher_same_kg", "TEACHER", "kg_a");
  await createAccount("teacher_other_kg", "TEACHER", "kg_b");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A",
      invite_code: "123456",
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

// Child enrollment request tests

test("67. Unauthenticated child enrollment denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    {}
  );

  assertError(result, "UNAUTHENTICATED");
});

test("68. Valid child enrollment allowed", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_approve"),
    "parent_approve"
  );

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.status, 0);

  approvedChildId = result.body.result.child_id;

  assert.ok(approvedChildId);
});

test("69. Child enrollment document verified", async () => {
  const child = await readDocument(
    `children/${approvedChildId}`
  );

  assert.equal(child.status, 0);
  assert.equal(child.kg_id, "kg_a");
  assert.equal(child.class_id, "class_a");
  assert.equal(child.name, "Test Child");
  assert.equal(child.main_photo_id, null);
  assert.equal(child.decided_at, null);

  assert.deepEqual(
    child.guardian_ids,
    [accounts.parent_approve.uid]
  );
});

test("70. Parent remains unaffiliated before approval", async () => {
  const parent = await readDocument(
    `users/${accounts.parent_approve.uid}`
  );

  assert.equal(parent.kg_id, "");
});

test("71. Invalid invite code denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_invalid", {
      invite_code: "999999"
    }),
    "parent_invalid"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("72. Missing invite code denied", async () => {
  const data = childData("parent_invalid");

  delete data.invite_code;

  const result = await callFunction(
    "requestChildEnrollment",
    data,
    "parent_invalid"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("73. Nonexistent class denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_invalid", {
      class_id: "class_missing"
    }),
    "parent_invalid"
  );

  assertError(result, "NOT_FOUND");
});

test("74. Teacher child enrollment denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("teacher_a"),
    "teacher_a"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("75. Cross-kindergarten parent enrollment denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_other_kg"),
    "parent_other_kg"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("76. Unauthorized guardian assignment denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_invalid", {
      guardian_ids: [
        accounts.parent_invalid.uid,
        accounts.parent_approve.uid
      ]
    }),
    "parent_invalid"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("77. Invalid child birth date denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_invalid", {
      birth_date: "2020-02-30"
    }),
    "parent_invalid"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("78. Expired invite code denied", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_invalid", {
      kg_id: "kg_expired",
      class_id: "class_expired",
      invite_code: "111111"
    }),
    "parent_invalid"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("79. Existing member child enrollment allowed", async () => {
  const data = childData("parent_member");

  delete data.invite_code;

  const result = await callFunction(
    "requestChildEnrollment",
    data,
    "parent_member"
  );

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.status, 0);
});

// Child enrollment approval tests

test("80. Unauthenticated approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    }
  );

  assertError(result, "UNAUTHENTICATED");
});

test("81. Parent self-approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    },
    "parent_approve"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("82. Other kindergarten teacher approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    },
    "teacher_other_kg"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("83. Nonassigned teacher approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    },
    "teacher_same_kg"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("84. Assigned teacher approval allowed", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    },
    "teacher_a"
  );

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.status, 1);
});

test("85. Approved child status verified", async () => {
  const child = await readDocument(
    `children/${approvedChildId}`
  );

  assert.equal(child.status, 1);
  assert.equal(child.decided_by, accounts.teacher_a.uid);
  assert.ok(child.decided_at instanceof Timestamp);
});

test("86. Parent kindergarten membership verified", async () => {
  const parent = await readDocument(
    `users/${accounts.parent_approve.uid}`
  );

  assert.equal(parent.kg_id, "kg_a");
});

test("87. Duplicate approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: approvedChildId,
      status: 1
    },
    "teacher_a"
  );

  assertError(result, "FAILED_PRECONDITION");
});

// Child enrollment rejection tests

test("88. Second child enrollment allowed", async () => {
  const result = await callFunction(
    "requestChildEnrollment",
    childData("parent_reject"),
    "parent_reject"
  );

  assert.equal(result.status, 200, JSON.stringify(result.body));

  rejectedChildId = result.body.result.child_id;

  assert.ok(rejectedChildId);
});

test("89. Assigned teacher rejection allowed", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: rejectedChildId,
      status: 2
    },
    "teacher_a"
  );

  assert.equal(result.status, 200, JSON.stringify(result.body));
  assert.equal(result.body.result.status, 2);
});

test("90. Rejected child status verified", async () => {
  const child = await readDocument(
    `children/${rejectedChildId}`
  );

  assert.equal(child.status, 2);
  assert.equal(child.decided_by, accounts.teacher_a.uid);
  assert.ok(child.decided_at instanceof Timestamp);
});

test("91. Rejected parent membership unchanged", async () => {
  const parent = await readDocument(
    `users/${accounts.parent_reject.uid}`
  );

  assert.equal(parent.kg_id, "");
});

test("92. Rejected child approval denied", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    {
      child_id: rejectedChildId,
      status: 1
    },
    "teacher_a"
  );

  assertError(result, "FAILED_PRECONDITION");
});