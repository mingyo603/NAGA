const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { test, before, after } = require("node:test");
const assert = require("node:assert/strict");

const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require("@firebase/rules-unit-testing");

const {
  doc,
  collection,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  deleteField,
  writeBatch,
  collectionGroup,
  query,
  where,
  serverTimestamp,
  Timestamp,
  GeoPoint
} = require("firebase/firestore");
const { createHash } = require("node:crypto");

// 반 문서 ID = class_name_ + sha256(소문자 이름) (앱·서버·규칙과 같은 규칙)
function classIdFor(name) {
  return "class_name_" + createHash("sha256").update(name.toLowerCase(), "utf8").digest("hex");
}

function classPathFor(name) {
  return `kindergartens/kg_a/classes/${classIdFor(name)}`;
}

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

function childData(name, photoId = null) {
  return {
    name: name,
    kg_id: "kg_a",
    class_id: "class_a",
    guardian_ids: ["parent_a"],
    birth_date: "2020-01-01",
    gender: "F",
    main_photo_id: photoId,
    status: 1
  };
}

function photoData() {
  return {
    image_ref: "https://example.com/photo.jpg",
    registered_at: serverTimestamp()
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

    const users = [
      ["test_user", "PARENT", ""],
      ["parent_a", "PARENT", "kg_a"],
      ["parent_b", "PARENT", "kg_a"],
      ["teacher_a", "TEACHER", "kg_a"],
      ["teacher_same_kg", "TEACHER", "kg_a"],
      ["teacher_b", "TEACHER", "kg_b"],
      ["teacher_pending", "TEACHER", ""],
      ["teacher_creator", "TEACHER", ""],
      ["teacher_standalone", "TEACHER", ""],
      ["teacher_approve", "TEACHER", ""],
      ["teacher_reject", "TEACHER", ""],
      ["teacher_cross", "TEACHER", ""],
      ["teacher_self", "TEACHER", ""],
      ["teacher_no_approval", "TEACHER", ""]
    ];

    for (const [uid, role, kgId] of users) {
      await setDoc(doc(db, `users/${uid}`), {
        name: uid,
        role: role,
        kg_id: kgId,
        accepts_requests: false
      });
    }

    await setDoc(doc(db, "users/test_user/private/info"), {
      phone: "01000000000",
      email: "test@example.com"
    });

    await setDoc(doc(db, "kindergartens/kg_a"), {
      ...kindergartenData("Kindergarten A"),
      invite_code: "123456"
    });

    await setDoc(doc(db, "kindergartens/kg_b"), {
      ...kindergartenData("Kindergarten B"),
      invite_code: "654321"
    });

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_a"),
      {
        name: "Class A",
        teacher_id: "teacher_a"
      }
    );

    await setDoc(
      doc(db, "kindergartens/kg_a/classes/class_b"),
      {
        name: "Class B",
        teacher_id: "teacher_same_kg"
      }
    );

    await setDoc(
      doc(db, "kindergartens/kg_b/classes/class_a"),
      {
        name: "Class A",
        teacher_id: "teacher_b"
      }
    );

    await setDoc(
      doc(db, "children/child_a"),
      childData("Child A", "photo_a")
    );

    await setDoc(
      doc(db, "children/child_empty"),
      childData("Child Empty")
    );

    await setDoc(
      doc(db, "children/child_delete"),
      childData("Child Delete", "photo_delete")
    );

    await setDoc(
      doc(db, "children/child_legacy"),
      childData("Child Legacy")
    );

    await setDoc(
      doc(db, "children/child_other_class"),
      {
        ...childData("Other Class"),
        class_id: "class_b",
        guardian_ids: ["parent_b"]
      }
    );

    await setDoc(
      doc(db, "children/child_other_kg"),
      {
        ...childData("Other Kindergarten"),
        kg_id: "kg_b",
        guardian_ids: ["parent_b"]
      }
    );

    const photos = [
      ["child_a", "photo_a"],
      ["child_delete", "photo_delete"],
      ["child_legacy", "photo_legacy"]
    ];

    for (const [childId, photoId] of photos) {
      await setDoc(
        doc(db, `children/${childId}/photos/${photoId}`),
        {
          image_ref: "https://example.com/test.jpg",
          registered_at: Timestamp.now()
        }
      );
    }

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

function addPhotoBatch(uid, childId, photoId, data = photoData()) {
  const db = authDb(uid);
  const batch = writeBatch(db);

  batch.set(
    doc(db, `children/${childId}/photos/${photoId}`),
    data
  );

  batch.update(doc(db, `children/${childId}`), {
    main_photo_id: photoId
  });

  return batch.commit();
}

function deletePhotoBatch(uid, childId, photoId) {
  const db = authDb(uid);
  const batch = writeBatch(db);

  batch.update(doc(db, `children/${childId}`), {
    main_photo_id: null
  });

  batch.delete(
    doc(db, `children/${childId}/photos/${photoId}`)
  );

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
    readAs("parent_a", "users/test_user")
  );
});

function registrationBatch(uid, claims, userChanges = {}, privateChanges = {}) {
  const db = testEnv.authenticatedContext(uid, claims).firestore();
  const batch = writeBatch(db);
  const geo = new GeoPoint(37.59, 127.02);
  const consents = Object.fromEntries(
    ["TERMS", "PRIVACY", "LOCATION", "AGE_14"].map(key => [key, {
      agreed: true, responded_at: Timestamp.now(), terms_version: "v1"
    }])
  );
  batch.set(doc(db, `users/${uid}`), {
    name: "New Parent", role: "PARENT", kg_id: "", accepts_requests: false,
    home_geo: geo, profile_img: null, hof_public: null, ...userChanges
  });
  batch.set(doc(db, `users/${uid}/private/info`), {
    phone: "01012345678", email: "new@example.com", consents,
    addresses: { home: { nickname: "Home", road_address: "Test Address", geo, is_primary: true } },
    notification_settings: {}, ...privateChanges
  });
  return batch.commit();
}

const verifiedClaims = { email: "new@example.com", phone_number: "+821012345678" };

test("04. Valid registration allowed", async () => {
  await assertSucceeds(registrationBatch("new_user", verifiedClaims));
});

test("05. Unauthorized kindergarten assignment denied", async () => {
  await assertFails(
    createAs("invalid_user", "users/invalid_user", {
      name: "Invalid Parent",
      role: "PARENT",
      kg_id: "kg_a",
      accepts_requests: false
    })
  );
});

test("06. Other private information read denied", async () => {
  await assertFails(
    readAs("parent_a", "users/test_user/private/info")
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
      kg_id: "kg_a"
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

test("13. Teacher invite code update denied", async () => {
  await assertFails(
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
      classPathFor("New Class"),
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

// Child read security tests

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

test("19. Assigned class teacher child read allowed", async () => {
  await assertSucceeds(
    readAs("teacher_a", "children/child_a")
  );
});

test("20. Other kindergarten teacher child read denied", async () => {
  await assertFails(
    readAs("teacher_b", "children/child_a")
  );
});

// Teacher enrollment read tests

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

// Kindergarten creation tests

test("25. New teacher kindergarten creation denied", async () => {
  await assertFails(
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

// Teacher approval and rejection tests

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

// Child information update tests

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
      gender: "M"
    })
  );
});

test("40. Existing child photo assignment denied", async () => {
  await assertFails(
    updateAs("parent_a", "children/child_legacy", {
      main_photo_id: "photo_legacy"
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

// Child photo management tests

test("45. Own child atomic photo creation denied", async () => {
  await assertFails(
    addPhotoBatch(
      "parent_a",
      "child_empty",
      "photo_new"
    )
  );
});

test("46. Own child photo update denied", async () => {
  await assertFails(
    updateAs(
      "parent_a",
      "children/child_a/photos/photo_a",
      {
        image_ref: "https://example.com/updated.jpg"
      }
    )
  );
});

test("47. Own child atomic photo deletion denied", async () => {
  await assertFails(
    deletePhotoBatch(
      "parent_a",
      "child_delete",
      "photo_delete"
    )
  );
});

test("48. Other parent child photo creation denied", async () => {
  await assertFails(
    addPhotoBatch(
      "parent_b",
      "child_delete",
      "photo_invalid"
    )
  );
});

test("49. Other parent child photo update denied", async () => {
  await assertFails(
    updateAs(
      "parent_b",
      "children/child_a/photos/photo_a",
      {
        image_ref: "https://example.com/invalid.jpg"
      }
    )
  );
});

test("50. Other parent child photo deletion denied", async () => {
  await assertFails(
    deletePhotoBatch(
      "parent_b",
      "child_a",
      "photo_a"
    )
  );
});

// Additional child and photo security tests

test("93. Same kindergarten nonassigned teacher read denied", async () => {
  await assertFails(
    readAs("teacher_same_kg", "children/child_a")
  );
});

test("94. Assigned teacher child photo read allowed", async () => {
  await assertSucceeds(
    readAs("teacher_a", "children/child_a/photos/photo_a")
  );
});

test("95. Nonassigned teacher child photo read denied", async () => {
  await assertFails(
    readAs("teacher_same_kg", "children/child_a/photos/photo_a")
  );
});

test("96. Teacher assigned class query allowed", async () => {
  const db = authDb("teacher_a");

  await assertSucceeds(
    getDocs(
      query(
        collection(db, "children"),
        where("kg_id", "==", "kg_a"),
        where("class_id", "==", "class_a"),
        where("status", "==", 1)
      )
    )
  );
});

test("97. Teacher other class query denied", async () => {
  const db = authDb("teacher_a");

  await assertFails(
    getDocs(
      query(
        collection(db, "children"),
        where("kg_id", "==", "kg_a"),
        where("class_id", "==", "class_b"),
        where("status", "==", 1)
      )
    )
  );
});

test("98. Own guardian child query allowed", async () => {
  const db = authDb("parent_a");

  await assertSucceeds(
    getDocs(
      query(
        collection(db, "children"),
        where("guardian_ids", "array-contains", "parent_a")
      )
    )
  );
});

test("99. Nonexistent main photo assignment denied", async () => {
  await assertFails(
    updateAs(
      "parent_a",
      "children/child_delete",
      {
        main_photo_id: "missing_photo"
      }
    )
  );
});

test("100. Standalone photo creation denied", async () => {
  await assertFails(
    createAs(
      "parent_a",
      "children/child_delete/photos/photo_standalone",
      photoData()
    )
  );
});

test("101. Second child photo creation denied", async () => {
  await assertFails(
    addPhotoBatch(
      "parent_a",
      "child_a",
      "photo_second"
    )
  );
});

test("102. Main photo deletion without clearing reference denied", async () => {
  await assertFails(
    deleteAs(
      "parent_a",
      "children/child_a/photos/photo_a"
    )
  );
});

test("103. Main photo reference clearing without deletion denied", async () => {
  await assertFails(
    updateAs("parent_a", "children/child_a", {
      main_photo_id: null
    })
  );
});

test("104. Invalid photo field name denied", async () => {
  await assertFails(
    addPhotoBatch(
      "parent_a",
      "child_delete",
      "photo_invalid_field",
      {
        photo_url: "https://example.com/invalid.jpg",
        registered_at: serverTimestamp()
      }
    )
  );
});

test("105. Photo registration time modification denied", async () => {
  await assertFails(
    updateAs(
      "parent_a",
      "children/child_a/photos/photo_a",
      {
        registered_at: Timestamp.now()
      }
    )
  );
});

test("106. Assigned teacher child photo modification denied", async () => {
  await assertFails(
    updateAs(
      "teacher_a",
      "children/child_a/photos/photo_a",
      {
        image_ref: "https://example.com/invalid.jpg"
      }
    )
  );
});

test("107. Direct child enrollment creation denied", async () => {
  await assertFails(
    createAs(
      "parent_a",
      "children/child_direct",
      {
        ...childData("Direct Child"),
        status: 0
      }
    )
  );
});

test("108. Direct teacher child approval modification denied", async () => {
  await assertFails(
    updateAs("teacher_a", "children/child_a", {
      status: 2
    })
  );
});

test("109. Child query without kindergarten restriction denied", async () => {
  const db = authDb("teacher_a");

  await assertFails(
    getDocs(
      query(
        collection(db, "children"),
        where("class_id", "==", "class_a"),
        where("status", "==", 1)
      )
    )
  );
});

test("110. Teacher class creation without teacher id denied", async () => {
  await assertFails(
    createAs(
      "teacher_a",
      "kindergartens/kg_a/classes/class_no_teacher",
      {
        name: "Invalid Class"
      }
    )
  );
});

// Additional registration and profile security tests
const registrationCases = [
  ["148. Missing verified phone denied", { email: "new@example.com" }, {}, {}],
  ["149. Different phone denied", verifiedClaims, {}, { phone: "01087654321" }],
  ["150. Different email denied", verifiedClaims, {}, { email: "other@example.com" }],
  ["151. Missing consents denied", verifiedClaims, {}, { consents: {} }],
  ["152. Invalid role denied", verifiedClaims, { role: "ADMIN" }, {}],
  ["153. Extra user field denied", verifiedClaims, { admin: true }, {}],
  ["154. Invalid name type denied", verifiedClaims, { name: 123 }, {}],
  ["155. Invalid accepts_requests denied", verifiedClaims, { accepts_requests: "yes" }, {}],
  ["156. Membership injection denied", verifiedClaims, { kg_id: "kg_a" }, {}],
  ["157. Missing initial address denied", verifiedClaims, {}, { addresses: {} }],
];
for (const [name, claims, userChanges, privateChanges] of registrationCases) {
  test(name, async () => {
    await assertFails(registrationBatch(`registration_${name.slice(0,3)}`, claims, userChanges, privateChanges));
  });
}
test("158. Standalone user creation denied", async () => {
  const db = testEnv.authenticatedContext("standalone_user", verifiedClaims).firestore();
  await assertFails(setDoc(doc(db, "users/standalone_user"), {
    name: "Test", role: "PARENT", kg_id: "", accepts_requests: false,
    home_geo: new GeoPoint(37.59, 127.02)
  }));
});
test("159. Invalid profile name denied", async () => {
  await assertFails(updateAs("test_user", "users/test_user", { name: 42 }));
});
test("160. Invalid profile coordinate denied", async () => {
  await assertFails(updateAs("test_user", "users/test_user", { home_geo: "invalid" }));
});
test("161. Invalid accepts_requests update denied", async () => {
  await assertFails(updateAs("test_user", "users/test_user", { accepts_requests: 1 }));
});
test("162. Arbitrary private phone update denied", async () => {
  await assertFails(updateAs("test_user", "users/test_user/private/info", { phone: "01012345678" }));
});
test("163. Private email modification without verified claims denied", async () => {
  await assertFails(updateAs("test_user", "users/test_user/private/info", { email: "other@example.com" }));
});
test("164. Valid verified phone update allowed", async () => {
  const db = testEnv.authenticatedContext("test_user", verifiedClaims).firestore();
  await assertSucceeds(updateDoc(doc(db, "users/test_user/private/info"), { phone: "01012345678" }));
});
test("165. Invalid child date format denied", async () => {
  await assertFails(updateAs("parent_a", "children/child_a", { birth_date: "2020-99-99" }));
});
test("166. Invalid child gender denied", async () => {
  await assertFails(updateAs("parent_a", "children/child_a", { gender: "invalid" }));
});
test("167. Overseas verified phone registration allowed", async () => {
  await assertSucceeds(registrationBatch("overseas_user", { ...verifiedClaims, phone_number: "+16505553434" }, {}, { phone: "16505553434" }));
});

// Role-specific registration address requirements.
test("Teacher registration without address allowed", async () => {
  await assertSucceeds(registrationBatch("teacher_no_address", verifiedClaims,
    { role: "TEACHER", home_geo: null }, { addresses: null }));
});
test("Teacher registration with empty address map allowed", async () => {
  await assertSucceeds(registrationBatch("teacher_empty_address", verifiedClaims,
    { role: "TEACHER", home_geo: null }, { addresses: {} }));
});
test("Parent registration without coordinates denied", async () => {
  await assertFails(registrationBatch("parent_no_geo", verifiedClaims,
    { home_geo: null }, {}));
});
test("Teacher registration with invalid address type denied", async () => {
  await assertFails(registrationBatch("teacher_bad_address", verifiedClaims,
    { role: "TEACHER", home_geo: null }, { addresses: "invalid" }));
});
test("Teacher without address cannot supply an unrelated coordinate", async () => {
  await assertFails(registrationBatch("teacher_unrelated_geo", verifiedClaims,
    { role: "TEACHER" }, { addresses: {} }));
});
test("Teacher without address still requires verified phone", async () => {
  await assertFails(registrationBatch("teacher_no_phone", { email: "new@example.com" },
    { role: "TEACHER", home_geo: null }, { addresses: {} }));
});
test("Teacher without address still requires mandatory consents", async () => {
  await assertFails(registrationBatch("teacher_no_consent", verifiedClaims,
    { role: "TEACHER", home_geo: null }, { addresses: {}, consents: {} }));
});

// Verified email changes: only the owner may sync the verified token email.
test("Verified owner email sync allowed", async () => {
  const db = testEnv.authenticatedContext("test_user", {
    email: "updated@example.com", email_verified: true
  }).firestore();
  await assertSucceeds(updateDoc(doc(db, "users/test_user/private/info"), {
    email: "updated@example.com"
  }));
});

for (const [label, claims, email] of [
  ["unverified email", { email: "new@example.com", email_verified: false }, "new@example.com"],
  ["missing verification claim", { email: "new@example.com" }, "new@example.com"],
  ["different token email", { email: "old@example.com", email_verified: true }, "new@example.com"],
  ["missing token email", { email_verified: true }, "new@example.com"],
  ["empty email", { email: "", email_verified: true }, ""],
  ["null email", { email: "new@example.com", email_verified: true }, null],
  ["deleted email", { email: "new@example.com", email_verified: true }, deleteField()]
]) {
  test(`Private email sync denies ${label}`, async () => {
    const db = testEnv.authenticatedContext("test_user", claims).firestore();
    await assertFails(updateDoc(doc(db, "users/test_user/private/info"), { email }));
  });
}

test("Verified email cannot modify another user's private document", async () => {
  const db = testEnv.authenticatedContext("parent_a", {
    email: "new@example.com", email_verified: true
  }).firestore();
  await assertFails(updateDoc(doc(db, "users/test_user/private/info"), {
    email: "new@example.com"
  }));
});

test("Unauthenticated private email sync denied", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(updateDoc(doc(db, "users/test_user/private/info"), {
    email: "new@example.com"
  }));
});

test("Verified email sync cannot change protected consents", async () => {
  const db = testEnv.authenticatedContext("test_user", {
    email: "new@example.com", email_verified: true
  }).firestore();
  await assertFails(updateDoc(doc(db, "users/test_user/private/info"), {
    email: "new@example.com", consents: {}
  }));
});

// 프로필 사진은 원생 사진 서버 API에서만 설정할 수 있다.
test("Registration with arbitrary profile image denied", async () => {
  await assertFails(registrationBatch("forged_profile_parent", verifiedClaims,
    { profile_img: "https://example.com/arbitrary.jpg" }));
  await assertFails(registrationBatch("forged_profile_teacher", verifiedClaims,
    { role: "TEACHER", home_geo: null, profile_img: "https://example.com/arbitrary.jpg" },
    { addresses: {} }));
});

test("Client cannot write child registration slot", async () => {
  await assertFails(createAs("parent_a", "child_registration_slots/parent_a", {child_id: "other"}));
  await assertFails(readAs("parent_a", "child_registration_slots/parent_a"));
});

// 반 대리 생성: 같은 원 교사를 담임으로 지정할 수 있다.
test("Same kindergarten teacher can create class for another teacher", async () => {
  await assertSucceeds(createAs("teacher_a", classPathFor("Proxy Class"), {
    name: "Proxy Class", teacher_id: "teacher_same_kg"
  }));
});

for (const [label, actor, name, teacherId] of [
  ["other kindergarten teacher", "teacher_a", "Proxy Other Kg", "teacher_b"],
  ["unaffiliated teacher", "teacher_a", "Proxy Pending", "teacher_pending"],
  ["parent as teacher", "teacher_a", "Proxy Parent", "parent_a"],
  ["nonexistent teacher", "teacher_a", "Proxy Missing", "missing_teacher"],
  ["outsider creator", "teacher_b", "Proxy Outsider", "teacher_a"]
]) {
  test(`Class creation with ${label} denied`, async () => {
    await assertFails(createAs(actor, classPathFor(name), { name, teacher_id: teacherId }));
  });
}

test("Proxy-created class cannot be reassigned afterwards", async () => {
  await assertFails(updateAs("teacher_a", classPathFor("Proxy Class"), { teacher_id: "teacher_a" }));
});

// 직접 요청 중복 방지: 문서 ID는 이름으로 정해진다.
test("Class with non-deterministic document ID denied", async () => {
  await assertFails(createAs("teacher_a", "kindergartens/kg_a/classes/class_random", {
    name: "Random Id", teacher_id: "teacher_a"
  }));
});

test("Duplicate class name with different case denied", async () => {
  await assertSucceeds(createAs("teacher_a", classPathFor("Dup Class"), {
    name: "Dup Class", teacher_id: "teacher_a"
  }));
  await assertFails(createAs("teacher_same_kg", classPathFor("DUP CLASS"), {
    name: "DUP CLASS", teacher_id: "teacher_same_kg"
  }));
});

for (const [label, data] of [
  ["31 char name", { name: "가".repeat(31), teacher_id: "teacher_a" }],
  ["untrimmed name", { name: " Spaced ", teacher_id: "teacher_a" }],
  ["double space", { name: "Double  Space", teacher_id: "teacher_a" }],
  ["tab", { name: "Tab\tName", teacher_id: "teacher_a" }],
  ["wide space", { name: "Wide\u3000Space", teacher_id: "teacher_a" }],
  ["extra field", { name: "Extra Field", teacher_id: "teacher_a", admin: true }]
]) {
  test(`Class creation with ${label} denied`, async () => {
    await assertFails(createAs("teacher_a", classPathFor(data.name), data));
  });
}

// ── 교사 가입 승인과 같은 쓰기에서 신청한 반 만들기 (담임 = 신청 교사) + 결과 알림 ──
const APPLICANT_REQUESTED_MS = 1700000000000;
const RESULT_NOTI_ID = `join_result_kg_a_${APPLICANT_REQUESTED_MS}`;

async function seedClassApplicant(uid, className) {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, `users/${uid}`), {
      name: uid, role: "TEACHER", kg_id: "", accepts_requests: false
    });
    await setDoc(doc(db, `kindergartens/kg_a/teacher_requests/${uid}`), {
      user_id: uid, status: 0, class_name: className,
      requested_at: Timestamp.fromMillis(APPLICANT_REQUESTED_MS),
      decided_at: null, decided_by: null
    });
  });
}

function decideWithClassBatch(approverUid, applicantUid, className, approve) {
  const db = authDb(approverUid);
  const batch = writeBatch(db);
  batch.update(doc(db, `kindergartens/kg_a/teacher_requests/${applicantUid}`), {
    status: approve ? 1 : 2, decided_at: serverTimestamp(), decided_by: approverUid
  });
  if (approve) {
    batch.update(doc(db, `users/${applicantUid}`), { kg_id: "kg_a" });
  }
  batch.set(doc(db, classPathFor(className)), { name: className, teacher_id: applicantUid });
  batch.set(doc(db, `users/${applicantUid}/notifications/${RESULT_NOTI_ID}`), {
    noti_type: "JOIN_RESULT",
    title: approve ? "원 가입 승인" : "원 가입 거절",
    body: approve
      ? "원 가입 신청이 승인됐어요. 이제 우리 원 기능을 쓸 수 있어요"
      : "원 가입 신청이 거절됐어요. 초대코드로 다시 신청할 수 있어요",
    ref_type: "KINDERGARTEN", ref_id: "kg_a",
    is_read: false, created_at: serverTimestamp()
  });
  return batch.commit();
}

// 승인 결과 상태를 한 번에 읽기
async function approvalState(uid, className) {
  let state;
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const request = (await getDoc(doc(db, `kindergartens/kg_a/teacher_requests/${uid}`))).data();
    const user = (await getDoc(doc(db, `users/${uid}`))).data();
    const noti = await getDoc(doc(db, `users/${uid}/notifications/${RESULT_NOTI_ID}`));
    const cls = await getDoc(doc(db, classPathFor(className)));
    state = {
      status: request.status, decidedBy: request.decided_by, kgId: user.kg_id,
      notiExists: noti.exists(), classTeacher: cls.exists() ? cls.data().teacher_id : null
    };
  });
  return state;
}

function assertNotApproved(state) {
  assert.equal(state.status, 0);
  assert.equal(state.kgId, "");
  assert.equal(state.notiExists, false);
}

test("Teacher approval can create the applicant's class and result notification in the same write", async () => {
  await seedClassApplicant("teacher_class_ok", "Applicant Ok");
  await assertSucceeds(decideWithClassBatch("teacher_a", "teacher_class_ok", "Applicant Ok", true));
});

test("Class for applicant without approval denied", async () => {
  await seedClassApplicant("teacher_class_no_approval", "Applicant None");
  await assertFails(createAs("teacher_a", classPathFor("Applicant None"), {
    name: "Applicant None", teacher_id: "teacher_class_no_approval"
  }));
});

test("Class for rejected applicant denied", async () => {
  await seedClassApplicant("teacher_class_rejected", "Applicant Rejected");
  await assertFails(decideWithClassBatch("teacher_a", "teacher_class_rejected", "Applicant Rejected", false));
});

// 롤백: 같은 이름 반이 이미 있으면 (반 쓰기가 덮어쓰기라 거부) 승인·소속·알림 모두 취소
test("Approval rolls back entirely when the applicant's class already exists", async () => {
  await seedClassApplicant("teacher_class_taken", "Applicant Taken");
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), classPathFor("Applicant Taken")), {
      name: "Applicant Taken", teacher_id: "teacher_a"
    });
  });

  await assertFails(decideWithClassBatch("teacher_a", "teacher_class_taken", "Applicant Taken", true));
  assertNotApproved(await approvalState("teacher_class_taken", "Applicant Taken"));
});

// ── 동시 실행: 하나만 성공하고, 실패한 쪽은 부분 반영이 없어야 한다 ──
test("Concurrent same-name class creation: only one succeeds", async () => {
  const results = await Promise.allSettled([
    createAs("teacher_a", classPathFor("Race Class"), { name: "Race Class", teacher_id: "teacher_a" }),
    createAs("teacher_same_kg", classPathFor("race class"), { name: "race class", teacher_id: "teacher_same_kg" })
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1, JSON.stringify(results));
});

test("Concurrent approvals of the same applicant: only one succeeds", async () => {
  await seedClassApplicant("teacher_race_applicant", "Race Applicant");
  const results = await Promise.allSettled([
    decideWithClassBatch("teacher_a", "teacher_race_applicant", "Race Applicant", true),
    decideWithClassBatch("teacher_same_kg", "teacher_race_applicant", "Race Applicant", true)
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1, JSON.stringify(results));

  const state = await approvalState("teacher_race_applicant", "Race Applicant");
  const winner = results[0].status === "fulfilled" ? "teacher_a" : "teacher_same_kg";
  assert.equal(state.status, 1);
  assert.equal(state.decidedBy, winner);
  assert.equal(state.kgId, "kg_a");
  assert.equal(state.notiExists, true);
  assert.equal(state.classTeacher, "teacher_race_applicant");
});

test("Concurrent class creation and approval with the same class name: no partial approval", async () => {
  await seedClassApplicant("teacher_race_mixed", "Race Mixed");
  const results = await Promise.allSettled([
    createAs("teacher_same_kg", classPathFor("Race Mixed"), { name: "Race Mixed", teacher_id: "teacher_same_kg" }),
    decideWithClassBatch("teacher_a", "teacher_race_mixed", "Race Mixed", true)
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1, JSON.stringify(results));

  const state = await approvalState("teacher_race_mixed", "Race Mixed");
  if (results[1].status === "fulfilled") {
    assert.equal(state.status, 1);
    assert.equal(state.kgId, "kg_a");
    assert.equal(state.notiExists, true);
    assert.equal(state.classTeacher, "teacher_race_mixed");
  } else {
    assertNotApproved(state);
    assert.equal(state.classTeacher, "teacher_same_kg");
  }
});

// 서로 다른 교사 두 명이 같은 반 이름으로 신청 → 동시에 승인: 하나만 성공, 나머지는 부분 반영 없음
test("Concurrent approvals of two applicants with the same class name: only one succeeds", async () => {
  await seedClassApplicant("teacher_twin_1", "Twin Class");
  await seedClassApplicant("teacher_twin_2", "twin class");

  const results = await Promise.allSettled([
    decideWithClassBatch("teacher_a", "teacher_twin_1", "Twin Class", true),
    decideWithClassBatch("teacher_same_kg", "teacher_twin_2", "twin class", true)
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1, JSON.stringify(results));

  const [winner, loser, loserName] = results[0].status === "fulfilled"
    ? ["teacher_twin_1", "teacher_twin_2", "twin class"]
    : ["teacher_twin_2", "teacher_twin_1", "Twin Class"];

  const won = await approvalState(winner, "Twin Class");
  assert.equal(won.status, 1);
  assert.equal(won.kgId, "kg_a");
  assert.equal(won.notiExists, true);
  assert.equal(won.classTeacher, winner);

  // 진 쪽: 승인 상태·소속·알림 모두 반영되지 않음 (반은 이긴 쪽 담임)
  const lost = await approvalState(loser, loserName);
  assertNotApproved(lost);
  assert.equal(lost.classTeacher, winner);
});