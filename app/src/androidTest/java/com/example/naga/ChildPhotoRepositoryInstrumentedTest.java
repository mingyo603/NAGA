package com.example.naga;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.child.ChildPhotoRepository;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildPhoto;
import com.example.naga.data.common.model.ChildStatus;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.Source;
import com.google.firebase.functions.FirebaseFunctions;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ChildPhotoRepositoryInstrumentedTest {

    private static final String HOST = "10.0.2.2";
    private static final String PROJECT = "demo-naga";
    private static final String PASSWORD = "Test123456!";
    private FirebaseApp app;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ChildRepository childRepository;
    private ChildPhotoRepository repository;
    private String testId;
    private String uid;
    private String email;
    private final List<String> fixturePaths = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        testId = UUID.randomUUID().toString().replace("-", "");
        email = "naga-photo-" + testId + "@example.com";
        FirebaseOptions options = new FirebaseOptions.Builder()
                .setProjectId(PROJECT)
                .setApplicationId("1:1234567890:android:1234567890abcdef")
                // Unique fake key isolates Auth emulator state from deleted FirebaseApp instances.
                .setApiKey("AIza" + testId + "000")
                .build();
        app = FirebaseApp.initializeApp(ApplicationProvider.getApplicationContext(),
                options, "photo-test-" + testId);
        assertEquals(PROJECT, app.getOptions().getProjectId());
        auth = FirebaseAuth.getInstance(app);
        auth.useEmulator(HOST, 9099);
        db = FirebaseFirestore.getInstance(app);
        db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(false).build());
        db.useEmulator(HOST, 8080);
        FirebaseFunctions functions = FirebaseFunctions.getInstance(app, "asia-northeast3");
        functions.useEmulator(HOST, 5001);
        childRepository = new ChildRepository(auth, db, functions);
        repository = new ChildPhotoRepository(auth, db, childRepository, functions);
        FirebaseUser user = await(auth.createUserWithEmailAndPassword(email, PASSWORD)).getUser();
        assertNotNull(user);
        uid = user.getUid();
        // 보호자 프로필만 Emulator 관리자 권한으로 준비한다.
        String path = "users/" + uid;
        fixturePaths.add(path);
        JSONObject fields = new JSONObject()
                .put("name", new JSONObject().put("stringValue", "Photo Parent"))
                .put("role", new JSONObject().put("stringValue", "PARENT"))
                .put("kg_id", new JSONObject().put("nullValue", JSONObject.NULL));
        JSONObject document = new JSONObject()
                .put("name", "projects/" + PROJECT + "/databases/(default)/documents/" + path)
                .put("fields", fields);
        emulatorDocument("POST", path, new JSONObject().put("writes", new JSONArray()
                .put(new JSONObject().put("update", document))));
    }

    @Test(timeout = 180000)
    public void childPhotoSinglePhotoPolicy_works() throws Exception {
        Child child = new Child();
        child.name = "사진테스트아이";
        child.birth_date = "2021-03-04";
        child.gender = "F";
        String requestId = ChildRepository.newRequestId();
        String expectedId = uid + "_" + requestId;
        fixturePaths.add("children/" + expectedId);
        String childId = await(childRepository.addChild(child, "Mother", requestId));
        assertEquals(expectedId, childId);
        assertEquals(ChildStatus.NOT_ENROLLED, await(childRepository.getChild(childId)).status);
        DocumentReference childRef = db.collection(FirestorePaths.CHILDREN).document(childId);
        CollectionReference photosRef = childRef.collection(FirestorePaths.PHOTOS);

        byte[] image = android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMwSpkGAAH4AS3k7SvZAAAAAElFTkSuQmCC", android.util.Base64.DEFAULT);
        await(repository.saveStoredChildPhoto(childId, image));
        String firstId = read(childRef).getString("main_photo_id");
        assertNotNull(firstId);
        fixturePaths.add(photosRef.document(firstId).getPath());
        assertEquals(1, await(repository.getChildPhotos(childId)).size());
        assertSamePixels(image, await(repository.readParentProfilePhoto(uid)));
        assertTaskFails(repository.addChildPhoto(childId, "test/other.jpg"));
        await(repository.saveStoredChildPhoto(childId, image));
        assertEquals(1, await(repository.getChildPhotos(childId)).size());
        await(repository.setStoredChildPhotoAsProfile(childId, false));
        assertNull(await(repository.readParentProfilePhoto(uid)));
        assertSamePixels(image, await(repository.readStoredChildPhoto(childId)));
        await(repository.setStoredChildPhotoAsProfile(childId, true));
        assertSamePixels(image, await(repository.readParentProfilePhoto(uid)));
        await(repository.deleteStoredChildPhoto(childId));
        assertNull(read(childRef).getString("main_photo_id"));
        assertTrue(await(repository.getChildPhotos(childId)).isEmpty());
        assertNull(await(repository.readParentProfilePhoto(uid)));
        assertTaskFails(repository.saveStoredChildPhoto("missing_child_" + testId, image));

    }

    private static void assertSamePixels(byte[] expected, byte[] actual) {
        assertNotNull(actual);
        Bitmap a = BitmapFactory.decodeByteArray(expected, 0, expected.length);
        Bitmap b = BitmapFactory.decodeByteArray(actual, 0, actual.length);
        assertNotNull(a);
        assertNotNull(b);
        try {
            assertEquals(a.getWidth(), b.getWidth());
            assertEquals(a.getHeight(), b.getHeight());
            for (int y = 0; y < a.getHeight(); y++) {
                for (int x = 0; x < a.getWidth(); x++) {
                    assertEquals(a.getPixel(x, y), b.getPixel(x, y));
                }
            }
        } finally {
            a.recycle();
            b.recycle();
        }
    }

    private static <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentSnapshot read(DocumentReference ref) throws Exception {
        return await(ref.get(Source.SERVER));
    }

    private void assertTaskFails(Task<?> task) throws Exception {
        try {
            await(task);
        } catch (ExecutionException e) {
            assertNotNull(e.getCause());
            return;
        }
        fail("실패해야 하는 작업이 성공했습니다.");
    }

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

    @After
    public void tearDown() throws Exception {
        List<Exception> failures = new ArrayList<>();
        // 보안 규칙을 우회하는 정리는 로컬 Emulator의 테스트 문서에만 수행한다.
        Collections.reverse(fixturePaths);
        for (String path : fixturePaths) {
            try {
                emulatorDocument("DELETE", path, null);
            } catch (Exception e) {
                failures.add(e);
            }
        }
        if (auth != null) {
            try {
                FirebaseUser user = auth.getCurrentUser();
                if (uid != null && (user == null || !uid.equals(user.getUid()))) {
                    user = await(auth.signInWithEmailAndPassword(email, PASSWORD)).getUser();
                }
                if (uid != null && user != null && uid.equals(user.getUid())) {
                    await(user.delete());
                }
            } catch (Exception e) {
                failures.add(e);
            } finally {
                auth.signOut();
            }
        }
        if (db != null) {
            try { await(db.terminate()); } catch (Exception e) { failures.add(e); }
        }
        if (app != null) app.delete();
        if (!failures.isEmpty()) {
            Exception error = new Exception("Local emulator fixture cleanup failed");
            for (Exception failure : failures) error.addSuppressed(failure);
            throw error;
        }
    }
}
