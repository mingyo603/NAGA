const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment,
  assertFails
} = require("@firebase/rules-unit-testing");

const {
  doc,
  collection,
  getDoc,
  getDocs,
  setDoc,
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

let createdKgId;
let originalCode;
let regeneratedCode;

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

function assertError(result, expectedStatus) {
  assert.equal(
    result.body.error?.status,
    expectedStatus,
    JSON.stringify(result.body)
  );
}

function kindergartenData(overrides = {}) {
  return {
    name: "Test Kindergarten",
    address: "Test Address",
    latitude: 37.59,
    longitude: 127.02,
    ...overrides
  };
}

async function readDocument(path) {
  let result;

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDoc(
      doc(context.firestore(), path)
    );

    result = snapshot.exists()
      ? snapshot.data()
      : null;
  });

  return result;
}

async function readCollection(path) {
  let result = [];

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDocs(
      collection(context.firestore(), path)
    );

    result = snapshot.docs.map((item) => ({
      id: item.id,
      data: item.data()
    }));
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

  await createAccount("creator", "TEACHER");
  await createAccount("parent", "PARENT");
  await createAccount("no_kg_teacher", "TEACHER");
  await createAccount("other_teacher", "TEACHER", "kg_legacy");
  await createAccount("parallel_teacher_a", "TEACHER");
  await createAccount("parallel_teacher_b", "TEACHER");
  await createAccount("duplicate_teacher", "TEACHER");
  await createAccount("verify_parent", "PARENT");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "kindergartens/kg_legacy"), {
      name: "Legacy Kindergarten",
      address: "Legacy Address",
      geo: new GeoPoint(37.58, 127.03),
      invite_code: "123456",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

// Kindergarten creation tests

test("111. Unauthenticated kindergarten creation denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData()
  );

  assertError(result, "UNAUTHENTICATED");
});

test("112. Parent kindergarten creation denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData(),
    "parent"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("113. Invalid kindergarten name denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData({ name: "" }),
    "creator"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("114. Invalid kindergarten address denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData({ address: "" }),
    "creator"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("115. Invalid kindergarten coordinates denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData({ latitude: 999 }),
    "creator"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("116. Valid teacher kindergarten creation allowed", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData(),
    "creator"
  );

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  createdKgId = result.body.result.kg_id;
  originalCode = result.body.result.invite_code;

  assert.ok(createdKgId);
  assert.match(originalCode, /^[A-Z0-9]{6}$/);
  assert.match(originalCode, /[A-Z]/);
  assert.match(originalCode, /[0-9]/);
  assert.notEqual(originalCode, "123456");
});

test("117. Kindergarten document correctly created", async () => {
  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  assert.ok(kg);
  assert.equal(kg.name, "Test Kindergarten");
  assert.equal(kg.address, "Test Address");
  assert.equal(kg.invite_code, originalCode);
  assert.equal(kg.geo.latitude, 37.59);
  assert.equal(kg.geo.longitude, 127.02);
  assert.ok(
    kg.invite_code_expires_at instanceof Timestamp
  );

  const remaining =
    kg.invite_code_expires_at.toMillis() - Date.now();

  assert.ok(remaining > 6 * 24 * 60 * 60 * 1000);
  assert.ok(remaining <= 7 * 24 * 60 * 60 * 1000);
});

test("118. Invite code reservation correctly created", async () => {
  const reservation = await readDocument(
    `invite_codes/${originalCode}`
  );

  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  assert.ok(reservation);
  assert.equal(reservation.kg_id, createdKgId);
  assert.ok(reservation.expires_at instanceof Timestamp);

  assert.equal(
    reservation.expires_at.toMillis(),
    kg.invite_code_expires_at.toMillis()
  );
});

test("119. Teacher membership correctly connected", async () => {
  const user = await readDocument(
    `users/${accounts.creator.uid}`
  );

  assert.ok(user);
  assert.equal(user.kg_id, createdKgId);
  assert.equal(user.role, "TEACHER");
});

test("120. Existing teacher additional creation denied", async () => {
  const result = await callFunction(
    "createKindergarten",
    kindergartenData(),
    "creator"
  );

  assertError(result, "FAILED_PRECONDITION");
});

// Invite code regeneration tests

test("121. Unauthenticated invite regeneration denied", async () => {
  const result = await callFunction(
    "regenerateKindergartenInviteCode",
    {}
  );

  assertError(result, "UNAUTHENTICATED");
});

test("122. Parent invite regeneration denied", async () => {
  const result = await callFunction(
    "regenerateKindergartenInviteCode",
    {},
    "parent"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("123. Unaffiliated teacher regeneration denied", async () => {
  const result = await callFunction(
    "regenerateKindergartenInviteCode",
    {},
    "no_kg_teacher"
  );

  assertError(result, "FAILED_PRECONDITION");
});

test("124. Valid teacher invite regeneration allowed", async () => {
  const result = await callFunction(
    "regenerateKindergartenInviteCode",
    {},
    "creator"
  );

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.equal(
    result.body.result.kg_id,
    createdKgId
  );

  regeneratedCode = result.body.result.invite_code;

  assert.match(regeneratedCode, /^[A-Z0-9]{6}$/);
  assert.match(regeneratedCode, /[A-Z]/);
  assert.match(regeneratedCode, /[0-9]/);
  assert.notEqual(regeneratedCode, originalCode);
});

test("125. Kindergarten invite code correctly updated", async () => {
  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  assert.ok(kg);
  assert.equal(kg.invite_code, regeneratedCode);
});

test("126. Previous invite reservation removed", async () => {
  const oldReservation = await readDocument(
    `invite_codes/${originalCode}`
  );

  assert.equal(oldReservation, null);
});

test("127. New invite reservation correctly created", async () => {
  const reservation = await readDocument(
    `invite_codes/${regeneratedCode}`
  );

  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  assert.ok(reservation);
  assert.equal(reservation.kg_id, createdKgId);

  assert.equal(
    reservation.expires_at.toMillis(),
    kg.invite_code_expires_at.toMillis()
  );
});

test("128. Legacy kindergarten regeneration supported", async () => {
  const result = await callFunction(
    "regenerateKindergartenInviteCode",
    {},
    "other_teacher"
  );

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.equal(
    result.body.result.kg_id,
    "kg_legacy"
  );

  const code = result.body.result.invite_code;

  assert.match(code, /^[A-Z0-9]{6}$/);
  assert.match(code, /[A-Z]/);
  assert.match(code, /[0-9]/);
  assert.notEqual(code, "123456");

  const reservation = await readDocument(
    `invite_codes/${code}`
  );

  assert.ok(reservation);
  assert.equal(reservation.kg_id, "kg_legacy");
});

test("129. New invite code verification allowed", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: regeneratedCode },
    "verify_parent"
  );

  assert.equal(
    result.status,
    200,
    JSON.stringify(result.body)
  );

  assert.equal(
    result.body.result.kg_id,
    createdKgId
  );
});

test("130. Previous invite code verification denied", async () => {
  const result = await callFunction(
    "verifyKindergartenInviteCode",
    { invite_code: originalCode },
    "verify_parent"
  );

  assertError(result, "NOT_FOUND");
});

// Concurrent request tests

test("131. Different teachers concurrent creation allowed", async () => {
  const results = await Promise.all([
    callFunction(
      "createKindergarten",
      kindergartenData({ name: "Parallel A" }),
      "parallel_teacher_a"
    ),
    callFunction(
      "createKindergarten",
      kindergartenData({ name: "Parallel B" }),
      "parallel_teacher_b"
    )
  ]);

  for (const result of results) {
    assert.equal(
      result.status,
      200,
      JSON.stringify(result.body)
    );
  }

  assert.notEqual(
    results[0].body.result.kg_id,
    results[1].body.result.kg_id
  );

  assert.notEqual(
    results[0].body.result.invite_code,
    results[1].body.result.invite_code
  );
});

test("132. Same teacher concurrent duplicate creation prevented", async () => {
  const results = await Promise.all([
    callFunction(
      "createKindergarten",
      kindergartenData({ name: "Duplicate A" }),
      "duplicate_teacher"
    ),
    callFunction(
      "createKindergarten",
      kindergartenData({ name: "Duplicate B" }),
      "duplicate_teacher"
    )
  ]);

  const successful = results.filter(
    (result) => result.status === 200
  );

  const rejected = results.filter(
    (result) => result.status !== 200
  );

  assert.equal(successful.length, 1);
  assert.equal(rejected.length, 1);

  assertError(
    rejected[0],
    "FAILED_PRECONDITION"
  );

  const user = await readDocument(
    `users/${accounts.duplicate_teacher.uid}`
  );

  assert.equal(
    user.kg_id,
    successful[0].body.result.kg_id
  );
});

test("133. Concurrent invite regeneration remains consistent", async () => {
  const results = await Promise.all([
    callFunction(
      "regenerateKindergartenInviteCode",
      {},
      "creator"
    ),
    callFunction(
      "regenerateKindergartenInviteCode",
      {},
      "creator"
    )
  ]);

  for (const result of results) {
    assert.equal(
      result.status,
      200,
      JSON.stringify(result.body)
    );
  }

  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  const reservations = await readCollection(
    "invite_codes"
  );

  const ownReservations = reservations.filter(
    (item) => item.data.kg_id === createdKgId
  );

  assert.equal(ownReservations.length, 1);

  assert.equal(
    ownReservations[0].id,
    kg.invite_code
  );
});

test("134. All kindergarten invite codes are unique", async () => {
  const kindergartens = await readCollection(
    "kindergartens"
  );

  const codes = kindergartens.map(
    (item) => item.data.invite_code
  );

  assert.equal(
    new Set(codes).size,
    codes.length
  );
});

test("135. All reservations match kindergarten documents", async () => {
  const reservations = await readCollection(
    "invite_codes"
  );

  for (const reservation of reservations) {
    const kg = await readDocument(
      `kindergartens/${reservation.data.kg_id}`
    );

    assert.ok(kg);
    assert.equal(kg.invite_code, reservation.id);

    assert.equal(
      kg.invite_code_expires_at.toMillis(),
      reservation.data.expires_at.toMillis()
    );
  }
});

// Reservation access security tests

test("136. Direct invite reservation read denied", async () => {
  const db = testEnv.authenticatedContext(
    accounts.creator.uid
  ).firestore();

  const kg = await readDocument(
    `kindergartens/${createdKgId}`
  );

  await assertFails(
    getDoc(
      doc(db, `invite_codes/${kg.invite_code}`)
    )
  );
});

test("137. Direct invite reservation creation denied", async () => {
  const db = testEnv.authenticatedContext(
    accounts.creator.uid
  ).firestore();

  await assertFails(
    setDoc(
      doc(db, "invite_codes/999999"),
      {
        kg_id: createdKgId,
        expires_at: Timestamp.fromMillis(
          Date.now() + 3600000
        )
      }
    )
  );
});