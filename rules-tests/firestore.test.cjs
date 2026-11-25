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
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  collectionGroup,
  query,
  where,
  serverTimestamp,
  Timestamp,
  GeoPoint
} = require("firebase/firestore");

let testEnv;

function futureTimestamp() {
  return Timestamp.fromMillis(Date.now() + 3600000);
}

function kindergartenData(name) {
  return {
    name: name,
    address: "Test Address",
    geo: new GeoPoint(37.59, 127.02),
    invite_code: "456789",
    invite_code_expires_at: futureTimestamp()
  };
}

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

    const pendingTeachers = [
      "teacher_pending",
      "teacher_creator",
      "teacher_standalone",
      "teacher_approve",
      "teacher_reject",
      "teacher_cross",
      "teacher_self",
      "teacher_no_approval"
    ];

    for (const uid of pendingTeachers) {
      await setDoc(doc(db, `users/${uid}`), {
        name: uid,
        role: "TEACHER",
        kg_id: ""
      });
    }

    await setDoc(doc(db, "kindergartens/kg_a"), {
      name: "Kindergarten A",
      address: "Test Address A",
      geo: new GeoPoint(37.59, 127.02),
      invite_code: "123456",
      invite_code_expires_at: futureTimestamp()
    });

    await setDoc(doc(db, "kindergartens/kg_b"), {
      name: "Kindergarten B",
      address: "Test Address B",
      geo: new GeoPoint(37.58, 127.03),
      invite_code: "654321",
      invite_code_expires_at: futureTimestamp()
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Class A",
        teacher_id: "teacher_a"
      }
    );

    await setDoc(doc(db, "children/child_a"), {
      name: "Child A",
      kg_id: "kg_a",
      class_id: "class_a",
      guardian_ids: ["parent_a"],
      birth_date: "2020-01-01",
      gender: "FEMALE",
      main_photo_id: "photo_a",
      status: 1
    });

    await setDoc(
      doc(db, "children/child_a/photos/photo_a"),
      {
        photo_url: "https://example.com/test.jpg"
      }
    );

    await setDoc(
      doc(db, "children/child_a/photos/photo_delete"),
      {
        photo_url: "https://example.com/delete.jpg"
      }
    );

    const applicants = [
      "teacher_pending",
      "teacher_approve",
      "teacher_reject",
      "teacher_cross",
      "teacher_self",
      "teacher_no_approval"
    ];

    for (const uid of applicants) {
      await setDoc(
        doc(
          db,
          `kindergartens/kg_a/teacher_requests/${uid}`
        ),
        {
          user_id: uid,
          status: 0,
          requested_at: Timestamp.now(),
          decided_at: null,
          decided_by: null
        }
      );
    }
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

function readAs(uid, path) {
  return getDoc(doc(authDb(uid), path));
}

function createAs(uid, path, data) {
  return setDoc(doc(authDb(uid), path), data);
}

function updateAs(uid, path, data) {
  return updateDoc(doc(authDb(uid), path), data);
}

function deleteAs(uid, path) {
  return deleteDoc(doc(authDb(uid), path));
}

function createKindergartenBatch(db, uid, kgId) {
  const batch = writeBatch(db);

  batch.set(
    doc(db, `kindergartens/${kgId}`),
    kindergartenData(kgId)
  );

  batch.update(doc(db, `users/${uid}`), {
    kg_id: kgId
  });

  return batch.commit();
}

function decideTeacherBatch(
  db,
  approverUid,
  applicantUid,
  approve
) {
  const batch = writeBatch(db);

  batch.update(
    doc(
      db,
      `kindergartens/kg_a/teacher_requests/${applicantUid}`
    ),
    {
      status: approve ? 1 : 2,
      decided_at: serverTimestamp(),
      decided_by: approverUid
    }
  );

  if (approve) {
    batch.update(doc(db, `users/${applicantUid}`), {
      kg_id: "kg_a"
    });
  }

  return batch.commit();
}

// Basic user security tests

test("01. Unauthenticated access denied", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(
    getDoc(doc(db, "users/test_user"))
  );
});

test("02. Own profile read allowed", async () => {
  await assertSucceeds(
    readAs("test_user", "users/test_user")
  );
});

test("03. Other profile read denied", async () => {
  await assertFails(
    readAs("other_user", "users/test_user")
  );
});

test("04. Valid registration allowed", async () => {
  await assertSucceeds(
    createAs("new_user", "users/new_user", {
      name: "New Parent",
      role: "PARENT",
      kg_id: "",
      accepts_requests: false
    })
  );
});

test("05. Unauthorized kindergarten assignment denied", async () => {
  await assertFails(
    createAs("invalid_user", "users/invalid_user", {
      name: "Invalid Parent",
      role: "PARENT",
      kg_id: "test_kg",
      accepts_requests: false
    })
  );
});

test("06. Other private information read denied", async () => {
  await assertFails(
    readAs("other_user", "users/test_user/private/info")
  );
});

test("07. Own private information read allowed", async () => {
  await assertSucceeds(
    readAs("test_user", "users/test_user/private/info")
  );
});

test("08. Own name update allowed", async () => {
  await assertSucceeds(
    updateAs("test_user", "users/test_user", {
      name: "Updated Parent"
    })
  );
});

test("09. Unauthorized role change denied", async () => {
  await assertFails(
    updateAs("test_user", "users/test_user", {
      role: "TEACHER"
    })
  );
});

test("10. Unauthorized kindergarten change denied", async () => {
  await assertFails(
    updateAs("test_user", "users/test_user", {
      kg_id: "test_kg"
    })
  );
});

// Kindergarten and class security tests

test("11. Own kindergarten read allowed", async () => {
  await assertSucceeds(
    readAs("parent_a", "kindergartens/kg_a")
  );
});

test("12. Other kindergarten read denied", async () => {
  await assertFails(
    readAs("parent_a", "kindergartens/kg_b")
  );
});

test("13. Teacher invite code update allowed", async () => {
  await assertSucceeds(
    updateAs("teacher_a", "kindergartens/kg_a", {
      invite_code: "234567",
      invite_code_expires_at: futureTimestamp()
    })
  );
});

test("14. Parent invite code update denied", async () => {
  await assertFails(
    updateAs("parent_a", "kindergartens/kg_a", {
      invite_code: "345678",
      invite_code_expires_at: futureTimestamp()
    })
  );
});

test("15. Teacher class creation allowed", async () => {
  await assertSucceeds(
    createAs(
      "teacher_a",
      "kindergartens/kg_a/classes/class_new",
      {
        name: "New Class",
        teacher_id: "teacher_a"
      }
    )
  );
});

test("16. Parent class creation denied", async () => {
  await assertFails(
    createAs(
      "parent_a",
      "kindergartens/kg_a/classes/class_invalid",
      {
        name: "Invalid Class",
        teacher_id: "parent_a"
      }
    )
  );
});

// Child security tests

test("17. Own child read allowed", async () => {
  await assertSucceeds(
    readAs("parent_a", "children/child_a")
  );
});

test("18. Other parent child read denied", async () => {
  await assertFails(
    readAs("parent_b", "children/child_a")
  );
});

test("19. Own kindergarten teacher child read allowed", async () => {
  await assertSucceeds(
    readAs("teacher_a", "children/child_a")
  );
});

test("20. Other kindergarten teacher child read denied", async () => {
  await assertFails(
    readAs("teacher_b", "children/child_a")
  );
});

// Teacher enrollment security tests

test("21. Own teacher request read allowed", async () => {
  await assertSucceeds(
    readAs(
      "teacher_pending",
      "kindergartens/kg_a/teacher_requests/teacher_pending"
    )
  );
});

test("22. Other teacher request read denied", async () => {
  await assertFails(
    readAs(
      "teacher_b",
      "kindergartens/kg_a/teacher_requests/teacher_pending"
    )
  );
});

// Child photo read tests

test("23. Own child photo read allowed", async () => {
  await assertSucceeds(
    readAs("parent_a", "children/child_a/photos/photo_a")
  );
});

test("24. Other child photo read denied", async () => {
  await assertFails(
    readAs("parent_b", "children/child_a/photos/photo_a")
  );
});

// Kindergarten creation security tests

test("25. New teacher kindergarten creation allowed", async () => {
  await assertSucceeds(
    createKindergartenBatch(
      authDb("teacher_creator"),
      "teacher_creator",
      "kg_created"
    )
  );
});

test("26. Parent kindergarten creation denied", async () => {
  await assertFails(
    createKindergartenBatch(
      authDb("test_user"),
      "test_user",
      "kg_invalid_parent"
    )
  );
});

test("27. Existing teacher additional kindergarten creation denied", async () => {
  await assertFails(
    createKindergartenBatch(
      authDb("teacher_a"),
      "teacher_a",
      "kg_additional"
    )
  );
});

test("28. Standalone kindergarten creation denied", async () => {
  await assertFails(
    createAs(
      "teacher_standalone",
      "kindergartens/kg_standalone",
      kindergartenData("Standalone Kindergarten")
    )
  );
});

test("29. Unauthorized existing kindergarten membership denied", async () => {
  await assertFails(
    updateAs("teacher_standalone", "users/teacher_standalone", {
      kg_id: "kg_a"
    })
  );
});

// Teacher approval and rejection security tests

test("30. Valid teacher approval allowed", async () => {
  await assertSucceeds(
    decideTeacherBatch(
      authDb("teacher_a"),
      "teacher_a",
      "teacher_approve",
      true
    )
  );
});

test("31. Valid teacher rejection allowed", async () => {
  await assertSucceeds(
    decideTeacherBatch(
      authDb("teacher_a"),
      "teacher_a",
      "teacher_reject",
      false
    )
  );
});

test("32. Cross-kindergarten teacher approval denied", async () => {
  await assertFails(
    decideTeacherBatch(
      authDb("teacher_b"),
      "teacher_b",
      "teacher_cross",
      true
    )
  );
});

test("33. Teacher self-approval denied", async () => {
  await assertFails(
    decideTeacherBatch(
      authDb("teacher_self"),
      "teacher_self",
      "teacher_self",
      true
    )
  );
});

test("34. Teacher membership change without approval denied", async () => {
  await assertFails(
    updateAs("teacher_a", "users/teacher_no_approval", {
      kg_id: "kg_a"
    })
  );
});

test("35. Pending teacher profile read allowed", async () => {
  await assertSucceeds(
    readAs("teacher_a", "users/teacher_pending")
  );
});

test("36. Own teacher request collection group query allowed", async () => {
  const db = authDb("teacher_pending");

  await assertSucceeds(
    getDocs(
      query(
        collectionGroup(db, "teacher_requests"),
        where("user_id", "==", "teacher_pending")
      )
    )
  );
});

// Child information update security tests

test("37. Own child name update allowed", async () => {
  await assertSucceeds(
    updateAs("parent_a", "children/child_a", {
      name: "Updated Child"
    })
  );
});

test("38. Own child birth date update allowed", async () => {
  await assertSucceeds(
    updateAs("parent_a", "children/child_a", {
      birth_date: "2020-02-01"
    })
  );
});

test("39. Own child gender update allowed", async () => {
  await assertSucceeds(
    updateAs("parent_a", "children/child_a", {
      gender: "MALE"
    })
  );
});

test("40. Own child main photo update allowed", async () => {
  await assertSucceeds(
    updateAs("parent_a", "children/child_a", {
      main_photo_id: "photo_delete"
    })
  );
});

test("41. Other parent child update denied", async () => {
  await assertFails(
    updateAs("parent_b", "children/child_a", {
      name: "Unauthorized Name"
    })
  );
});

test("42. Unauthorized guardian change denied", async () => {
  await assertFails(
    updateAs("parent_a", "children/child_a", {
      guardian_ids: ["parent_a", "parent_b"]
    })
  );
});

test("43. Unauthorized child kindergarten change denied", async () => {
  await assertFails(
    updateAs("parent_a", "children/child_a", {
      kg_id: "kg_b"
    })
  );
});

test("44. Unauthorized child approval status change denied", async () => {
  await assertFails(
    updateAs("parent_a", "children/child_a", {
      status: 2
    })
  );
});

// Child photo management security tests

test("45. Own child photo creation allowed", async () => {
  await assertSucceeds(
    createAs(
      "parent_a",
      "children/child_a/photos/photo_new",
      {
        photo_url: "https://example.com/new.jpg"
      }
    )
  );
});

test("46. Own child photo update allowed", async () => {
  await assertSucceeds(
    updateAs(
      "parent_a",
      "children/child_a/photos/photo_a",
      {
        photo_url: "https://example.com/updated.jpg"
      }
    )
  );
});

test("47. Own child photo deletion allowed", async () => {
  await assertSucceeds(
    deleteAs(
      "parent_a",
      "children/child_a/photos/photo_delete"
    )
  );
});

test("48. Other parent child photo creation denied", async () => {
  await assertFails(
    createAs(
      "parent_b",
      "children/child_a/photos/photo_invalid",
      {
        photo_url: "https://example.com/invalid.jpg"
      }
    )
  );
});

test("49. Other parent child photo update denied", async () => {
  await assertFails(
    updateAs(
      "parent_b",
      "children/child_a/photos/photo_a",
      {
        photo_url: "https://example.com/invalid.jpg"
      }
    )
  );
});

test("50. Other parent child photo deletion denied", async () => {
  await assertFails(
    deleteAs(
      "parent_b",
      "children/child_a/photos/photo_a"
    )
  );
});