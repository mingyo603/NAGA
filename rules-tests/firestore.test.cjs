const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { test, before, after } = require("node:test");

const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require("@firebase/rules-unit-testing");

const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  Timestamp
} = require("firebase/firestore");

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "demo-naga",
    firestore: {
      host: "127.0.0.1",
      port: 8080,
      rules: readFileSync(
        join(__dirname, "../firestore.rules"),
        "utf8"
      )
    }
  });

  await testEnv.clearFirestore();

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "users/test_user"), {
      name: "Test Parent",
      role: "PARENT",
      kg_id: "",
      accepts_requests: false
    });

    await setDoc(doc(db, "users/test_user/private/info"), {
      phone: "01000000000",
      email: "test@example.com"
    });

    await setDoc(doc(db, "users/parent_a"), {
      name: "Parent A",
      role: "PARENT",
      kg_id: "kg_a",
      accepts_requests: false
    });

    await setDoc(doc(db, "users/parent_b"), {
      name: "Parent B",
      role: "PARENT",
      kg_id: "kg_a",
      accepts_requests: false
    });

    await setDoc(doc(db, "users/teacher_a"), {
      name: "Teacher A",
      role: "TEACHER",
      kg_id: "kg_a"
    });

    await setDoc(doc(db, "users/teacher_b"), {
      name: "Teacher B",
      role: "TEACHER",
      kg_id: "kg_b"
    });

    await setDoc(doc(db, "users/teacher_pending"), {
      name: "Pending Teacher",
      role: "TEACHER",
      kg_id: ""
    });

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A",
      address: "Test Address A",
      invite_code: "123456",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(doc(db, "kindergartens/kg_b"), {
      name: "Kindergarten B",
      address: "Test Address B",
      invite_code: "654321",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Class A"
      }
    );

    await setDoc(doc(db, "children/child_a"), {
      name: "Child A",
      kg_id: "kg_a",
      class_id: "class_a",
      guardian_ids: ["parent_a"]
    });

    await setDoc(
      doc(db, "children/child_a/photos/photo_a"),
      {
        photo_url: "https://example.com/test.jpg"
      }
    );

    await setDoc(
      doc(db, "kindergartens/kg_a/teacher_requests/teacher_pending"),
      {
        user_id: "teacher_pending",
        status: 0,
        requested_at: Timestamp.now()
      }
    );
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

function authDb(uid) {
  return testEnv.authenticatedContext(uid).firestore();
}

// Basic user security tests

test("01. Unauthenticated access denied", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(
    getDoc(doc(db, "users/test_user"))
  );
});

test("02. Own profile read allowed", async () => {
  const db = authDb("test_user");

  await assertSucceeds(
    getDoc(doc(db, "users/test_user"))
  );
});

test("03. Other profile read denied", async () => {
  const db = authDb("other_user");

  await assertFails(
    getDoc(doc(db, "users/test_user"))
  );
});

test("04. Valid registration allowed", async () => {
  const db = authDb("new_user");

  await assertSucceeds(
    setDoc(doc(db, "users/new_user"), {
      name: "New Parent",
      role: "PARENT",
      kg_id: "",
      accepts_requests: false
    })
  );
});

test("05. Unauthorized kindergarten assignment denied", async () => {
  const db = authDb("invalid_user");

  await assertFails(
    setDoc(doc(db, "users/invalid_user"), {
      name: "Invalid Parent",
      role: "PARENT",
      kg_id: "test_kg",
      accepts_requests: false
    })
  );
});

test("06. Other private information read denied", async () => {
  const db = authDb("other_user");

  await assertFails(
    getDoc(doc(db, "users/test_user/private/info"))
  );
});

test("07. Own private information read allowed", async () => {
  const db = authDb("test_user");

  await assertSucceeds(
    getDoc(doc(db, "users/test_user/private/info"))
  );
});

test("08. Own name update allowed", async () => {
  const db = authDb("test_user");

  await assertSucceeds(
    updateDoc(doc(db, "users/test_user"), {
      name: "Updated Parent"
    })
  );
});

test("09. Unauthorized role change denied", async () => {
  const db = authDb("test_user");

  await assertFails(
    updateDoc(doc(db, "users/test_user"), {
      role: "TEACHER"
    })
  );
});

test("10. Unauthorized kindergarten change denied", async () => {
  const db = authDb("test_user");

  await assertFails(
    updateDoc(doc(db, "users/test_user"), {
      kg_id: "test_kg"
    })
  );
});

// Kindergarten and class security tests

test("11. Own kindergarten read allowed", async () => {
  const db = authDb("parent_a");

  await assertSucceeds(
    getDoc(doc(db, "kindergartens/kg_a"))
  );
});

test("12. Other kindergarten read denied", async () => {
  const db = authDb("parent_a");

  await assertFails(
    getDoc(doc(db, "kindergartens/kg_b"))
  );
});

test("13. Teacher invite code update allowed", async () => {
  const db = authDb("teacher_a");

  await assertSucceeds(
    updateDoc(doc(db, "kindergartens/kg_a"), {
      invite_code: "234567",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    })
  );
});

test("14. Parent invite code update denied", async () => {
  const db = authDb("parent_a");

  await assertFails(
    updateDoc(doc(db, "kindergartens/kg_a"), {
      invite_code: "345678",
      invite_code_expires_at: Timestamp.fromMillis(
        Date.now() + 3600000
      )
    })
  );
});

test("15. Teacher class creation allowed", async () => {
  const db = authDb("teacher_a");

  await assertSucceeds(
    setDoc(
      doc(db, "kindergartens/kg_a/classes/class_new"),
      {
        name: "New Class"
      }
    )
  );
});

test("16. Parent class creation denied", async () => {
  const db = authDb("parent_a");

  await assertFails(
    setDoc(
      doc(db, "kindergartens/kg_a/classes/class_invalid"),
      {
        name: "Invalid Class"
      }
    )
  );
});

// Child security tests

test("17. Own child read allowed", async () => {
  const db = authDb("parent_a");

  await assertSucceeds(
    getDoc(doc(db, "children/child_a"))
  );
});

test("18. Other parent child read denied", async () => {
  const db = authDb("parent_b");

  await assertFails(
    getDoc(doc(db, "children/child_a"))
  );
});

test("19. Own kindergarten teacher child read allowed", async () => {
  const db = authDb("teacher_a");

  await assertSucceeds(
    getDoc(doc(db, "children/child_a"))
  );
});

test("20. Other kindergarten teacher child read denied", async () => {
  const db = authDb("teacher_b");

  await assertFails(
    getDoc(doc(db, "children/child_a"))
  );
});

// Teacher enrollment security tests

test("21. Own teacher request read allowed", async () => {
  const db = authDb("teacher_pending");

  await assertSucceeds(
    getDoc(
      doc(
        db,
        "kindergartens/kg_a/teacher_requests/teacher_pending"
      )
    )
  );
});

test("22. Other teacher request read denied", async () => {
  const db = authDb("teacher_b");

  await assertFails(
    getDoc(
      doc(
        db,
        "kindergartens/kg_a/teacher_requests/teacher_pending"
      )
    )
  );
});

// Child photo security tests

test("23. Own child photo read allowed", async () => {
  const db = authDb("parent_a");

  await assertSucceeds(
    getDoc(
      doc(db, "children/child_a/photos/photo_a")
    )
  );
});

test("24. Other child photo read denied", async () => {
  const db = authDb("parent_b");

  await assertFails(
    getDoc(
      doc(db, "children/child_a/photos/photo_a")
    )
  );
});