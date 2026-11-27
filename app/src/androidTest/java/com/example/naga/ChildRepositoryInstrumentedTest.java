package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.Source;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.FirebaseFunctionsException;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ChildRepositoryInstrumentedTest {

    // Android Studio 가상 기기 전용. 실제 Firebase 프로젝트를 사용하지 않는다.
    private static final String HOST = "10.0.2.2";
    private static final String PROJECT = "demo-naga";
    private static final String PASSWORD = "TestPassword123!";
    private static final String INVITE = "123456";

    private FirebaseApp app;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ChildRepository repository;
    private String runId;
    private String kgId;
    private String classId;
    private Account parent;
    private Account teacher;
    private Account outsider;
    private final List<Account> accounts = new ArrayList<>();
    private final List<String> fixturePaths = new ArrayList<>();

    private static final class Account {
        final String uid;
        final String email;

        Account(String uid, String email) {
            this.uid = uid;
            this.email = email;
        }
    }

    @Before
    public void setUp() throws Exception {
        runId = UUID.randomUUID().toString().replace("-", "");
        kgId = "child_test_kg_" + runId;
        classId = "child_test_class_" + runId;

        FirebaseOptions options = new FirebaseOptions.Builder()
                .setProjectId(PROJECT)
                .setApplicationId("1:1234567890:android:1234567890abcdef")
                // Unique fake key isolates Auth emulator state from deleted FirebaseApp instances.
                .setApiKey("AIza" + runId + "000")
                .build();

        // 별도 이름의 FirebaseApp으로 기본 앱과 실제 로그인 세션을 건드리지 않는다.
        app = FirebaseApp.initializeApp(
                ApplicationProvider.getApplicationContext(), options,
                "child-test-" + runId);
        assertEquals(PROJECT, app.getOptions().getProjectId());

        auth = FirebaseAuth.getInstance(app);
        auth.useEmulator(HOST, 9099);

        db = FirebaseFirestore.getInstance(app);
        db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(false).build());
        db.useEmulator(HOST, 8080);

        FirebaseFunctions functions = FirebaseFunctions.getInstance(
                app, "asia-northeast3");
        functions.useEmulator(HOST, 5001);
        repository = new ChildRepository(auth, db, functions);

        // 권한 검증을 위한 사전 데이터만 로컬 Emulator 관리자 권한으로 준비한다.
        // 아이 생성·가입 신청·승인·거절은 반드시 실제 앱 Repository를 사용한다.
        parent = createAccount("parent", "PARENT", null);
        outsider = createAccount("outsider", "PARENT", null);
        teacher = createAccount("teacher", "TEACHER", kgId);

        seed("kindergartens/" + kgId, new JSONObject()
                .put("name", stringValue("Test Kindergarten"))
                .put("invite_code", stringValue(INVITE))
                .put("invite_code_expires_at", new JSONObject()
                        .put("timestampValue", futureTimestamp())));
        seed("kindergartens/" + kgId + "/classes/" + classId,
                new JSONObject()
                        .put("name", stringValue("Test Class"))
                        .put("teacher_id", stringValue(teacher.uid)));
    }

    @Test(timeout = 240000)
    public void enrollmentRequestApproveReject_works() throws Exception {
        signIn(parent);
        Child child = new Child();
        child.name = "Test Child";
        child.birth_date = "2021-03-04";
        child.gender = "F";

        String requestId = ChildRepository.newRequestId();
        String expectedId = parent.uid + "_" + requestId;
        fixturePaths.add("children/" + expectedId);

        // 1. 원 미가입 아이 등록 및 동일 요청 재시도
        String childId = await(repository.addChild(child, "Mother", requestId));
        assertEquals(expectedId, childId);
        assertEquals(childId, await(repository.addChild(child, "Mother", requestId)));
        Child registered = await(repository.getChild(childId));
        assertEquals(ChildStatus.NOT_ENROLLED, registered.status);
        assertNull(registered.kg_id);
        assertNull(registered.class_id);
        assertEquals(Collections.singletonList(parent.uid), registered.guardian_ids);
        assertEquals(1, registered.guardians.size());
        assertTrue(registered.guardians.get(parent.uid).is_primary);
        assertEquals(1, await(repository.getChildrenByGuardian(parent.uid)).size());

        // 2. 직접 생성·상태 변경은 보안 규칙에서 거부되어야 한다.
        String forbiddenId = "forbidden_" + runId;
        fixturePaths.add("children/" + forbiddenId);
        expectFirestoreDenied(db.collection("children").document(forbiddenId)
                .set(registered));
        expectFirestoreDenied(db.collection("children").document(childId)
                .update("status", ChildStatus.APPROVED));
        expectFirestoreDenied(db.collection("children").document(childId)
                .update("kg_id", kgId, "class_id", classId));

        // 3. 다른 보호자는 읽기 및 가입 신청 불가
        signIn(outsider);
        expectFirestoreDenied(repository.getChild(childId));
        expectFunctionError(repository.requestEnrollment(childId, kgId, classId, INVITE),
                FirebaseFunctionsException.Code.PERMISSION_DENIED);

        // 4. 미소속 보호자의 초대코드 검증 및 정상 가입 신청
        signIn(parent);
        expectFunctionError(repository.requestEnrollment(childId, kgId, classId, null),
                FirebaseFunctionsException.Code.INVALID_ARGUMENT);
        expectFunctionError(repository.requestEnrollment(childId, kgId, classId, "999999"),
                FirebaseFunctionsException.Code.FAILED_PRECONDITION);
        await(repository.requestEnrollment(childId, kgId, classId, INVITE));
        assertEquals(ChildStatus.PENDING, await(repository.getChild(childId)).status);
        assertNull(readOwnMembership(parent));
        expectFunctionError(repository.requestEnrollment(childId, kgId, classId, INVITE),
                FirebaseFunctionsException.Code.ALREADY_EXISTS);
        expectFunctionError(repository.approveChildEnrollment(childId),
                FirebaseFunctionsException.Code.PERMISSION_DENIED);

        // 5. 담당 교사에게만 승인·거절 권한이 있고 알림은 중복 생성되지 않는다.
        signIn(teacher);
        assertEquals(ChildStatus.PENDING, await(repository.getChild(childId)).status);
        assertEquals(1, await(db.collection("users").document(teacher.uid)
                .collection("notifications").whereEqualTo("ref_id", childId)
                .get(Source.SERVER)).size());
        await(repository.rejectChildEnrollment(childId));
        assertEquals(ChildStatus.REJECTED, await(repository.getChild(childId)).status);

        // 6. 거절된 아이의 재신청 및 승인
        signIn(parent);
        assertNull(readOwnMembership(parent));
        await(repository.requestEnrollment(childId, kgId, classId, INVITE));
        signIn(teacher);
        await(repository.approveChildEnrollment(childId));
        Child approved = await(repository.getChild(childId));
        assertEquals(ChildStatus.APPROVED, approved.status);
        assertEquals(kgId, approved.kg_id);
        assertEquals(classId, approved.class_id);
        assertEquals(teacher.uid, approved.decided_by);
        expectFunctionError(repository.approveChildEnrollment(childId),
                FirebaseFunctionsException.Code.FAILED_PRECONDITION);
        assertEquals(2, await(db.collection("users").document(teacher.uid)
                .collection("notifications").whereEqualTo("ref_id", childId)
                .get(Source.SERVER)).size());

        // 7. 승인 후 보호자의 소속 원 연결 및 추가 아이 등록
        // 테스트
        signIn(parent);
        assertEquals(kgId, readOwnMembership(parent));
        String secondRequestId = ChildRepository.newRequestId();
        fixturePaths.add("children/" + parent.uid + "_" + secondRequestId);
        String secondId = await(repository.addChild(child, "Mother", secondRequestId));
        await(repository.requestEnrollment(secondId, kgId, classId, null));
        assertEquals(ChildStatus.PENDING, await(repository.getChild(secondId)).status);
        assertEquals(2, await(repository.getChildrenByGuardian(parent.uid)).size());
    }

    private Account createAccount(String name, String role, String membership)
            throws Exception {
        auth.signOut();
        String email = name + "-" + runId + "@example.com";
        FirebaseUser user = await(auth.createUserWithEmailAndPassword(email, PASSWORD))
                .getUser();
        assertNotNull(user);
        Account account = new Account(user.getUid(), email);
        accounts.add(account);
        seed("users/" + account.uid, new JSONObject()
                .put("name", stringValue(name))
                .put("role", stringValue(role))
                .put("kg_id", membership == null
                        ? new JSONObject().put("nullValue", JSONObject.NULL)
                        : stringValue(membership)));
        return account;
    }

    private void signIn(Account account) throws Exception {
        auth.signOut();
        FirebaseUser user = await(auth.signInWithEmailAndPassword(account.email, PASSWORD))
                .getUser();
        assertNotNull(user);
        assertEquals(account.uid, user.getUid());
    }

    private String readOwnMembership(Account account) throws Exception {
        return await(db.collection("users").document(account.uid)
                .get(Source.SERVER)).getString("kg_id");
    }

    private static JSONObject stringValue(String value) throws Exception {
        return new JSONObject().put("stringValue", value);
    }

    private static String futureTimestamp() {
        SimpleDateFormat format = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(System.currentTimeMillis() + 3600000));
    }

    private void seed(String path, JSONObject fields) throws Exception {
        fixturePaths.add(path);
        JSONObject document = new JSONObject()
                .put("name", "projects/" + PROJECT + "/databases/(default)/documents/" + path)
                .put("fields", fields);
        JSONObject body = new JSONObject().put("writes", new JSONArray()
                .put(new JSONObject().put("update", document)));
        emulatorDocument("POST", path, body);
    }

    // 관리자 토큰은 Firestore Emulator 전용이다. 실제 서버 주소로 요청하지 않는다.
    private static void emulatorDocument(String method, String path, JSONObject body)
            throws Exception {
        String endpoint = "http://" + HOST + ":8080/v1/projects/" + PROJECT
                + "/databases/(default)/documents";
        URL url = new URL("POST".equals(method)
                ? endpoint + ":commit" : endpoint + "/" + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", "Bearer owner");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                if (!("DELETE".equals(method) && status == 404)) {
                    throw new IOException("Emulator fixture " + method + " " + path
                            + " failed: HTTP " + status);
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private static void expectFirestoreDenied(Task<?> task) throws Exception {
        try {
            await(task);
            fail("Expected Firestore permission denial");
        } catch (ExecutionException e) {
            assertTrue(String.valueOf(e.getCause()),
                    e.getCause() instanceof FirebaseFirestoreException);
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    ((FirebaseFirestoreException) e.getCause()).getCode());
        }
    }

    private static void expectFunctionError(Task<?> task, FirebaseFunctionsException.Code code)
            throws Exception {
        try {
            await(task);
            fail("Expected Functions error: " + code);
        } catch (ExecutionException e) {
            assertTrue(String.valueOf(e.getCause()),
                    e.getCause() instanceof FirebaseFunctionsException);
            assertEquals(code, ((FirebaseFunctionsException) e.getCause()).getCode());
        }
    }

    @After
    public void tearDown() throws Exception {
        // 테스트에 사용한 로컬 문서와 계정만 정리한다. 전체 DB 삭제 금지.
        List<Exception> failures = new ArrayList<>();
        if (teacher != null && auth != null && db != null) {
            try {
                signIn(teacher);
                for (DocumentSnapshot notification : await(db.collection("users")
                        .document(teacher.uid).collection("notifications")
                        .get(Source.SERVER)).getDocuments()) {
                    fixturePaths.add(notification.getReference().getPath());
                }
            } catch (Exception e) {
                failures.add(e);
            }
        }
        for (Account account : accounts) {
            fixturePaths.add("invite_attempts/" + account.uid);
        }
        Collections.reverse(fixturePaths);
        for (String path : fixturePaths) {
            try {
                emulatorDocument("DELETE", path, null);
            } catch (Exception e) {
                failures.add(e);
            }
        }
        if (auth != null) {
            for (Account account : accounts) {
                try {
                    signIn(account);
                    FirebaseUser user = auth.getCurrentUser();
                    if (user != null && account.uid.equals(user.getUid())) {
                        await(user.delete());
                    }
                } catch (Exception e) {
                    failures.add(e);
                }
            }
            auth.signOut();
        }
        if (db != null) {
            try {
                await(db.terminate());
            } catch (Exception e) {
                failures.add(e);
            }
        }
        if (app != null) app.delete();
        if (!failures.isEmpty()) {
            Exception error = new Exception("Local emulator fixture cleanup failed");
            for (Exception failure : failures) error.addSuppressed(failure);
            throw error;
        }
    }
}