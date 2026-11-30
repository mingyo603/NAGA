// 파트 C: 아이 등록·원 가입 신청 분리 + 가입 신청 알림(서버 생성) 테스트
//
// 실행 (Auth·Firestore·Functions 에뮬레이터가 켜진 상태에서, 이 파일만 단독으로):
//   cd rules-tests
//   node --test --test-concurrency=1 enrollment-notification.test.cjs
//
// 다른 테스트 파일은 시작할 때 Firestore를 비우므로 동시에 돌리면 데이터가 지워질 수 있다.
// 이 파일은 Firestore를 비우지 않고 kg_noti / class_noti 같은 전용 ID만 쓴다.

const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require("@firebase/rules-unit-testing");

const {
  doc,
  setDoc,
  getDoc,
  getDocs,
  collection,
  query,
  where,
  writeBatch,
  serverTimestamp,
  Timestamp
} = require("firebase/firestore");

const PROJECT_ID = "demo-naga";

const AUTH_URL =
  "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1";

const FUNCTIONS_URL =
  "http://127.0.0.1:5001/demo-naga/asia-northeast3";

const KG_ID = "kg_noti";
const CLASS_ID = "class_noti";
const INVITE_CODE = "246802";

let testEnv;
const accounts = {};

let childId;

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

function assertOk(result) {
  assert.equal(result.status, 200, JSON.stringify(result.body));
}

async function readDocument(path) {
  let result;

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDoc(doc(context.firestore(), path));

    assert.ok(snapshot.exists(), `Document missing: ${path}`);

    result = snapshot.data();
  });

  return result;
}

// 받는 사람의 알림 중 종류(ref_type)가 맞는 것만
async function notifications(accountName, refType) {
  let result = [];

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDocs(
      collection(
        context.firestore(),
        `users/${accounts[accountName].uid}/notifications`
      )
    );

    result = snapshot.docs
      .map((item) => item.data())
      .filter((item) => item.ref_type === refType);
  });

  return result;
}

async function childrenOf(accountName) {
  let result = [];

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDocs(
      query(
        collection(context.firestore(), "children"),
        where(
          "guardian_ids",
          "array-contains",
          accounts[accountName].uid
        )
      )
    );

    result = snapshot.docs;
  });

  return result;
}

function newChild(overrides = {}) {
  return {
    name: "Noti Child",
    birth_date: "2021-03-04",
    gender: "M",
    relation: "Mother",
    request_id: "signup",
    ...overrides
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: "127.0.0.1",
      port: 8080
    }
  });

  await createAccount("noti_parent", "PARENT");
  await createAccount("noti_other_parent", "PARENT");
  await createAccount("noti_class_teacher", "TEACHER", KG_ID);
  await createAccount("noti_other_teacher", "TEACHER", KG_ID);
  await createAccount("noti_applicant", "TEACHER");
  await createAccount("noti_probe", "PARENT");

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, `kindergartens/${KG_ID}`), {
      name: "Noti Kindergarten",
      invite_code: INVITE_CODE,
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(
      doc(db, `kindergartens/${KG_ID}/classes/${CLASS_ID}`),
      {
        name: "Noti Class",
        teacher_id: accounts.noti_class_teacher.uid
      }
    );
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

// ── 아이 등록 (registerChild) ──

test("N1. Unauthenticated child registration denied", async () => {
  const result = await callFunction("registerChild", newChild());

  assertError(result, "UNAUTHENTICATED");
});

test("N2. Teacher child registration denied", async () => {
  const result = await callFunction(
    "registerChild",
    newChild(),
    "noti_class_teacher"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("N3. Invalid birth date denied", async () => {
  const result = await callFunction(
    "registerChild",
    newChild({ birth_date: "2021-13-40" }),
    "noti_parent"
  );

  assertError(result, "INVALID_ARGUMENT");
});

test("N4. Parent child registration creates not-enrolled child", async () => {
  const result = await callFunction(
    "registerChild",
    newChild(),
    "noti_parent"
  );

  assertOk(result);
  assert.equal(result.body.result.status, 3);

  childId = result.body.result.child_id;
  assert.ok(childId);

  const child = await readDocument(`children/${childId}`);
  const uid = accounts.noti_parent.uid;

  assert.equal(child.status, 3);
  assert.equal(child.kg_id, null);
  assert.equal(child.class_id, null);
  assert.equal(child.name, "Noti Child");
  assert.deepEqual(child.guardian_ids, [uid]);
  assert.equal(child.guardians[uid].relation, "Mother");
  assert.equal(child.guardians[uid].is_primary, true);
});

test("N5. Same request ID retry does not duplicate child", async () => {
  const result = await callFunction(
    "registerChild",
    newChild(),
    "noti_parent"
  );

  assertOk(result);
  assert.equal(result.body.result.child_id, childId);
  assert.equal((await childrenOf("noti_parent")).length, 1);
});

test("N6. Client direct child creation denied by rules", async () => {
  const uid = accounts.noti_parent.uid;
  const db = testEnv.authenticatedContext(uid).firestore();

  await assertFails(
    setDoc(doc(db, "children/direct_child"), {
      name: "Direct",
      status: 3,
      kg_id: null,
      class_id: null,
      guardian_ids: [uid]
    })
  );
});

// ── 원 가입 신청 (requestEnrollment) + 반 담당 교사 알림 ──

function enrollment(overrides = {}) {
  return {
    child_id: childId,
    kg_id: KG_ID,
    class_id: CLASS_ID,
    invite_code: INVITE_CODE,
    ...overrides
  };
}

test("N7. Unauthenticated enrollment denied", async () => {
  const result = await callFunction(
    "requestEnrollment",
    enrollment()
  );

  assertError(result, "UNAUTHENTICATED");
});

test("N8. Non-guardian enrollment denied", async () => {
  const result = await callFunction(
    "requestEnrollment",
    enrollment(),
    "noti_other_parent"
  );

  assertError(result, "PERMISSION_DENIED");
});

test("N9. Wrong invite code denied without notification", async () => {
  const result = await callFunction(
    "requestEnrollment",
    enrollment({ invite_code: "999999" }),
    "noti_parent"
  );

  assertError(result, "FAILED_PRECONDITION");

  assert.equal(
    (await notifications("noti_class_teacher", "CHILD")).length,
    0
  );
});

test("N10. Valid enrollment moves child to pending", async () => {
  const result = await callFunction(
    "requestEnrollment",
    enrollment(),
    "noti_parent"
  );

  assertOk(result);
  assert.equal(result.body.result.status, 0);

  const child = await readDocument(`children/${childId}`);

  assert.equal(child.status, 0);
  assert.equal(child.kg_id, KG_ID);
  assert.equal(child.class_id, CLASS_ID);
});

test("N11. Class teacher receives one join request notification", async () => {
  const list = await notifications("noti_class_teacher", "CHILD");

  assert.equal(list.length, 1);
  assert.equal(list[0].noti_type, "JOIN_REQUEST");
  assert.equal(list[0].ref_id, childId);
  assert.equal(list[0].is_read, false);
  assert.ok(list[0].title);
  assert.ok(list[0].created_at);

  // 반 담당이 아닌 교사에게는 가지 않는다
  assert.equal(
    (await notifications("noti_other_teacher", "CHILD")).length,
    0
  );
});

test("N12. Duplicate enrollment denied and no duplicate notification", async () => {
  const result = await callFunction(
    "requestEnrollment",
    enrollment(),
    "noti_parent"
  );

  assertError(result, "ALREADY_EXISTS");

  assert.equal(
    (await notifications("noti_class_teacher", "CHILD")).length,
    1
  );
});

test("N13. Rejected child can re-apply and teacher is notified again", async () => {
  const reject = await callFunction(
    "decideChildEnrollment",
    { child_id: childId, status: 2 },
    "noti_class_teacher"
  );

  assertOk(reject);

  const result = await callFunction(
    "requestEnrollment",
    enrollment(),
    "noti_parent"
  );

  assertOk(result);

  const child = await readDocument(`children/${childId}`);

  assert.equal(child.status, 0);
  assert.equal(child.decided_at, null);
  assert.equal(child.decided_by, null);

  assert.equal(
    (await notifications("noti_class_teacher", "CHILD")).length,
    2
  );
});

test("N14. Legacy child enrollment also notifies class teacher", async () => {
  const uid = accounts.noti_other_parent.uid;

  const result = await callFunction(
    "requestChildEnrollment",
    {
      kg_id: KG_ID,
      class_id: CLASS_ID,
      name: "Legacy Child",
      birth_date: "2020-01-01",
      gender: "F",
      invite_code: INVITE_CODE,
      guardian_ids: [uid],
      guardians: {
        [uid]: {
          relation: "Father",
          is_primary: true
        }
      }
    },
    "noti_other_parent"
  );

  assertOk(result);

  const list = await notifications("noti_class_teacher", "CHILD");

  assert.equal(list.length, 3);
  assert.ok(
    list.some((item) => item.ref_id === result.body.result.child_id)
  );
});

// ── 원 가입 신청 보안 검증 (기존 requestChildEnrollment와 같은 기준) ──

test("N17. Missing invite code is denied and counted for rate limit", async () => {
  const registered = await callFunction(
    "registerChild",
    newChild({ request_id: "probe" }),
    "noti_probe"
  );

  assertOk(registered);

  const result = await callFunction(
    "requestEnrollment",
    {
      child_id: registered.body.result.child_id,
      kg_id: KG_ID,
      class_id: CLASS_ID
    },
    "noti_probe"
  );

  assertError(result, "INVALID_ARGUMENT");

  const attempts = await readDocument(
    `invite_attempts/${accounts.noti_probe.uid}`
  );

  assert.equal(attempts.count, 1);
});

test("N18. Unknown kindergarten is not revealed before invite check", async () => {
  const childPath =
    `children/${accounts.noti_probe.uid}_probe`;

  const result = await callFunction(
    "requestEnrollment",
    {
      child_id: `${accounts.noti_probe.uid}_probe`,
      kg_id: "kg_not_exists",
      class_id: "class_not_exists",
      invite_code: "135791"
    },
    "noti_probe"
  );

  // NOT_FOUND가 아니라 초대코드 오류로 응답해야 기관 존재 여부가 드러나지 않는다
  assertError(result, "FAILED_PRECONDITION");

  const child = await readDocument(childPath);

  assert.equal(child.status, 3);
  assert.equal(child.kg_id, null);
});

// ── 교사 원 가입 신청 (requestTeacherEnrollment) + 원 교사 전원 알림 ──

test("N15. Teacher enrollment notifies every teacher of the kindergarten", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: INVITE_CODE },
    "noti_applicant"
  );

  assertOk(result);

  for (const name of ["noti_class_teacher", "noti_other_teacher"]) {
    const list = await notifications(name, "TEACHER_REQUEST");

    assert.equal(list.length, 1, name);
    assert.equal(list[0].noti_type, "JOIN_REQUEST");
    assert.equal(list[0].ref_id, accounts.noti_applicant.uid);
    assert.equal(list[0].is_read, false);
  }

  // 신청자 본인에게는 가지 않는다
  assert.equal(
    (await notifications("noti_applicant", "TEACHER_REQUEST")).length,
    0
  );
});

test("N16. Duplicate teacher enrollment sends no extra notification", async () => {
  const result = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: INVITE_CODE },
    "noti_applicant"
  );

  assertError(result, "ALREADY_EXISTS");

  for (const name of ["noti_class_teacher", "noti_other_teacher"]) {
    assert.equal(
      (await notifications(name, "TEACHER_REQUEST")).length,
      1,
      name
    );
  }
});

// ── 가입 결과 알림 (JOIN_RESULT) ──

async function resultNotis(accountName) {
  let result = [];

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDocs(
      collection(
        context.firestore(),
        `users/${accounts[accountName].uid}/notifications`
      )
    );

    result = snapshot.docs
      .map((item) => item.data())
      .filter((item) => item.noti_type === "JOIN_RESULT");
  });

  return result;
}

const RESULT_TEXT = {
  approved: {
    title: "원 가입 승인",
    body: "원 가입 신청이 승인됐어요. 이제 우리 원 기능을 쓸 수 있어요"
  },
  rejected: {
    title: "원 가입 거절",
    body: "원 가입 신청이 거절됐어요. 초대코드로 다시 신청할 수 있어요"
  }
};

function teacherResultNoti(approved, overrides = {}) {
  const text = approved ? RESULT_TEXT.approved : RESULT_TEXT.rejected;

  return {
    noti_type: "JOIN_RESULT",
    title: text.title,
    body: text.body,
    ref_type: "KINDERGARTEN",
    ref_id: KG_ID,
    is_read: false,
    created_at: serverTimestamp(),
    ...overrides
  };
}

// 신청 1건당 고정된 결과 알림 ID: join_result_{kgId}_{신청 시각 ms}
async function teacherResultId(accountName) {
  const request = await readDocument(
    `kindergartens/${KG_ID}/teacher_requests/${accounts[accountName].uid}`
  );

  return `join_result_${KG_ID}_${request.requested_at.toMillis()}`;
}

test("N19. Child rejection (N13) notified the guardian once", async () => {
  const list = await resultNotis("noti_parent");

  assert.equal(list.length, 1);
  assert.equal(list[0].title, "원 가입 거절");
  assert.equal(list[0].ref_type, "CHILD");
  assert.equal(list[0].ref_id, childId);
  assert.equal(list[0].is_read, false);
  assert.ok(list[0].created_at);

  // 결정한 교사에게는 가지 않는다
  assert.equal((await resultNotis("noti_class_teacher")).length, 0);
});

test("N20. Child approval notifies the guardian", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    { child_id: childId, status: 1 },
    "noti_class_teacher"
  );

  assertOk(result);

  const list = await resultNotis("noti_parent");
  const approved = list.filter((item) => item.title === "원 가입 승인");

  assert.equal(list.length, 2);
  assert.equal(approved.length, 1);
  assert.equal(approved[0].ref_id, childId);
});

test("N21. Deciding again is denied and sends no extra notification", async () => {
  const result = await callFunction(
    "decideChildEnrollment",
    { child_id: childId, status: 1 },
    "noti_class_teacher"
  );

  assertError(result, "FAILED_PRECONDITION");
  assert.equal((await resultNotis("noti_parent")).length, 2);
});

test("N22. Non-class teacher cannot decide, guardian gets nothing", async () => {
  const legacy = (await childrenOf("noti_other_parent"))[0];

  const result = await callFunction(
    "decideChildEnrollment",
    { child_id: legacy.id, status: 1 },
    "noti_other_teacher"
  );

  assertError(result, "PERMISSION_DENIED");
  assert.equal((await resultNotis("noti_other_parent")).length, 0);
});

test("N22-1. Child result goes only to existing PARENT guardians", async () => {
  const mixedId = "child_mixed_guardians";
  const parentUid = accounts.noti_probe.uid;
  const teacherUid = accounts.noti_other_teacher.uid;

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), `children/${mixedId}`), {
      kg_id: KG_ID,
      class_id: CLASS_ID,
      name: "Mixed Child",
      birth_date: "2021-01-01",
      gender: "F",
      main_photo_id: null,
      status: 0,
      decided_at: null,
      decided_by: null,
      guardian_ids: [parentUid, teacherUid, "ghost_uid_not_exists"],
      guardians: {
        [parentUid]: { relation: "Mother", is_primary: true },
        [teacherUid]: { relation: "Other", is_primary: false },
        ghost_uid_not_exists: { relation: "Ghost", is_primary: false }
      }
    });
  });

  const result = await callFunction(
    "decideChildEnrollment",
    { child_id: mixedId, status: 2 },
    "noti_class_teacher"
  );

  assertOk(result);

  // PARENT 보호자만 받는다
  const parentList = (await resultNotis("noti_probe"))
    .filter((item) => item.ref_id === mixedId);

  assert.equal(parentList.length, 1);

  // guardian_ids에 있어도 TEACHER 계정은 받지 않는다
  assert.equal(
    (await resultNotis("noti_other_teacher"))
      .filter((item) => item.ref_id === mixedId).length,
    0
  );

  // 없는 사용자에게는 알림 문서가 생기지 않는다
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const snapshot = await getDocs(
      collection(context.firestore(), "users/ghost_uid_not_exists/notifications")
    );

    assert.equal(snapshot.size, 0);
  });
});

test("N23. Client cannot create child join result notification", async () => {
  const db = testEnv
    .authenticatedContext(accounts.noti_class_teacher.uid)
    .firestore();

  await assertFails(
    setDoc(
      doc(db, `users/${accounts.noti_parent.uid}/notifications/fake_child_result`),
      {
        noti_type: "JOIN_RESULT",
        title: "원 가입 승인",
        body: null,
        ref_type: "CHILD",
        ref_id: childId,
        is_read: false,
        created_at: serverTimestamp()
      }
    )
  );
});

test("N24. Teacher result notification without a decision is denied", async () => {
  // N15에서 신청한 noti_applicant: 아직 대기(0)
  const db = testEnv
    .authenticatedContext(accounts.noti_other_teacher.uid)
    .firestore();

  await assertFails(
    setDoc(
      doc(db, `users/${accounts.noti_applicant.uid}/notifications/forged_result`),
      teacherResultNoti(true)
    )
  );
});

test("N24-1. Two different result notifications in one batch are denied", async () => {
  const applicant = accounts.noti_applicant.uid;
  const approver = accounts.noti_class_teacher.uid;
  const db = testEnv.authenticatedContext(approver).firestore();
  const id = await teacherResultId("noti_applicant");

  const batch = writeBatch(db);

  batch.update(
    doc(db, `kindergartens/${KG_ID}/teacher_requests/${applicant}`),
    { status: 2, decided_at: serverTimestamp(), decided_by: approver }
  );
  // 정해진 ID의 알림 + ID가 다른 두 번째 알림
  batch.set(doc(db, `users/${applicant}/notifications/${id}`), teacherResultNoti(false));
  batch.set(doc(db, `users/${applicant}/notifications/${id}_duplicate`), teacherResultNoti(false));

  await assertFails(batch.commit());

  // Batch 전체가 거부되어 알림도, 신청 상태 변경도 남지 않는다
  assert.equal((await resultNotis("noti_applicant")).length, 0);

  const request = await readDocument(
    `kindergartens/${KG_ID}/teacher_requests/${applicant}`
  );
  assert.equal(request.status, 0);
});

test("N24-2. Result title must match the actual decision", async () => {
  const applicant = accounts.noti_applicant.uid;
  const approver = accounts.noti_class_teacher.uid;
  const db = testEnv.authenticatedContext(approver).firestore();
  const id = await teacherResultId("noti_applicant");

  const batch = writeBatch(db);

  // 실제로는 거절(2)인데 "원 가입 승인" 알림
  batch.update(
    doc(db, `kindergartens/${KG_ID}/teacher_requests/${applicant}`),
    { status: 2, decided_at: serverTimestamp(), decided_by: approver }
  );
  batch.set(doc(db, `users/${applicant}/notifications/${id}`), teacherResultNoti(true));

  await assertFails(batch.commit());
  assert.equal((await resultNotis("noti_applicant")).length, 0);
});

test("N24-3. Result body must match the actual decision", async () => {
  const applicant = accounts.noti_applicant.uid;
  const approver = accounts.noti_class_teacher.uid;
  const db = testEnv.authenticatedContext(approver).firestore();
  const id = await teacherResultId("noti_applicant");

  const batch = writeBatch(db);

  // 거절(2) + 거절 제목인데 본문은 승인 문구
  batch.update(
    doc(db, `kindergartens/${KG_ID}/teacher_requests/${applicant}`),
    { status: 2, decided_at: serverTimestamp(), decided_by: approver }
  );
  batch.set(
    doc(db, `users/${applicant}/notifications/${id}`),
    teacherResultNoti(false, { body: RESULT_TEXT.approved.body })
  );

  await assertFails(batch.commit());
  assert.equal((await resultNotis("noti_applicant")).length, 0);
});

test("N25. Rejecting with a result notification in the same write succeeds", async () => {
  const applicant = accounts.noti_applicant.uid;
  const approver = accounts.noti_class_teacher.uid;
  const db = testEnv.authenticatedContext(approver).firestore();

  const batch = writeBatch(db);

  batch.update(
    doc(db, `kindergartens/${KG_ID}/teacher_requests/${applicant}`),
    { status: 2, decided_at: serverTimestamp(), decided_by: approver }
  );
  batch.set(
    doc(db, `users/${applicant}/notifications/${await teacherResultId("noti_applicant")}`),
    teacherResultNoti(false)
  );

  await assertSucceeds(batch.commit());

  const list = await resultNotis("noti_applicant");

  assert.equal(list.length, 1);
  assert.equal(list[0].ref_type, "KINDERGARTEN");
  assert.equal(list[0].ref_id, KG_ID);
});

test("N26. Extra teacher result notification after the decision is denied", async () => {
  const db = testEnv
    .authenticatedContext(accounts.noti_class_teacher.uid)
    .firestore();

  await assertFails(
    setDoc(
      doc(db, `users/${accounts.noti_applicant.uid}/notifications/${await teacherResultId("noti_applicant")}`),
      teacherResultNoti(false)
    )
  );

  assert.equal((await resultNotis("noti_applicant")).length, 1);
});

test("N27. Re-applied teacher approval with result notification succeeds", async () => {
  const applicant = accounts.noti_applicant.uid;
  const approver = accounts.noti_class_teacher.uid;

  const again = await callFunction(
    "requestTeacherEnrollment",
    { invite_code: INVITE_CODE },
    "noti_applicant"
  );

  assertOk(again);

  const id = await teacherResultId("noti_applicant");

  const db = testEnv.authenticatedContext(approver).firestore();
  const batch = writeBatch(db);

  batch.update(
    doc(db, `kindergartens/${KG_ID}/teacher_requests/${applicant}`),
    { status: 1, decided_at: serverTimestamp(), decided_by: approver }
  );
  batch.update(doc(db, `users/${applicant}`), { kg_id: KG_ID });
  batch.set(doc(db, `users/${applicant}/notifications/${id}`), teacherResultNoti(true));

  await assertSucceeds(batch.commit());

  const list = await resultNotis("noti_applicant");

  assert.equal(list.length, 2);
  assert.equal(
    list.filter((item) => item.title === "원 가입 승인").length,
    1
  );
});