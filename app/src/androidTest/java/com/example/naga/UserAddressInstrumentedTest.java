package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.user.UserRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.Source;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class UserAddressInstrumentedTest {

    private static final String PASSWORD = "Test123456!";

    private final KindergartenTestEmulator emulator = new KindergartenTestEmulator();
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private UserRepository repository;

    @org.junit.Before
    public void setUp() {
        emulator.open();
        auth = emulator.auth;
        db = emulator.db;
        repository = new UserRepository(auth, db);
    }

    @org.junit.After
    public void tearDown() throws Exception {
        emulator.close();
    }

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentSnapshot read(DocumentReference reference) throws Exception {
        return await(reference.get(Source.SERVER));
    }

    @Test(timeout = 180000)
    public void addressCrudAndPrimaryAddress_works() throws Exception {
        String testId = UUID.randomUUID().toString().replace("-", "");
        String email = "naga-address-" + testId + "@example.com";
        String uid = null;
        List<String> cleanupErrors = new ArrayList<>();
        boolean testPassed = false;

        try {
            auth.signOut();
            AuthResult result = await(auth.createUserWithEmailAndPassword(email, PASSWORD));
            assertNotNull(result.getUser());
            uid = result.getUser().getUid();

            DocumentReference userRef = db.collection(FirestorePaths.USERS).document(uid);
            DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);

            Map<String, Object> userData = new HashMap<>();
            userData.put("name", "주소테스트보호자");
            userData.put("role", UserRole.PARENT.name());
            userData.put("accepts_requests", false);
            KindergartenTestEmulator.seed(userRef.getPath(), userData);

            Map<String, Object> privateData = new HashMap<>();
            privateData.put("email", email);
            privateData.put("phone", "");
            privateData.put("addresses", new HashMap<String, Object>());
            // Legacy empty-address fixture: verifies first-address initialization, not signup.
            KindergartenTestEmulator.seed(privateRef.getPath(), privateData);

            GeoPoint firstGeo = new GeoPoint(37.5665, 126.9780);
            String firstId = await(repository.addAddress(
                    uid, "집", "서울시 테스트로 1", "101호", firstGeo));
            assertNotNull(firstId);
            assertEquals(firstGeo, read(userRef).getGeoPoint("home_geo"));

            UserPrivate afterFirst = await(repository.getUserPrivate(uid));
            assertNotNull(afterFirst.addresses);
            assertEquals(1, afterFirst.addresses.size());
            assertTrue(afterFirst.addresses.get(firstId).is_primary);

            GeoPoint secondGeo = new GeoPoint(37.5700, 126.9900);
            String secondId = await(repository.addAddress(
                    uid, "회사", "서울시 테스트로 2", "202호", secondGeo));
            UserPrivate afterSecond = await(repository.getUserPrivate(uid));
            assertEquals(2, afterSecond.addresses.size());
            assertFalse(afterSecond.addresses.get(secondId).is_primary);
            assertEquals(firstGeo, read(userRef).getGeoPoint("home_geo"));

            GeoPoint revisedGeo = new GeoPoint(37.5750, 126.9950);
            await(repository.updateAddress(uid, secondId,
                    "회사 수정", "서울시 테스트로 3", "303호", revisedGeo));
            UserPrivate afterUpdate = await(repository.getUserPrivate(uid));
            assertEquals("회사 수정", afterUpdate.addresses.get(secondId).nickname);
            assertEquals("303호", afterUpdate.addresses.get(secondId).detail);
            assertEquals(revisedGeo, afterUpdate.addresses.get(secondId).geo);
            assertEquals(firstGeo, read(userRef).getGeoPoint("home_geo"));

            await(repository.setPrimaryAddress(uid, secondId));
            UserPrivate afterPrimary = await(repository.getUserPrivate(uid));
            assertFalse(afterPrimary.addresses.get(firstId).is_primary);
            assertTrue(afterPrimary.addresses.get(secondId).is_primary);
            assertEquals(revisedGeo, read(userRef).getGeoPoint("home_geo"));

            await(repository.deleteAddress(uid, firstId));
            UserPrivate afterDelete = await(repository.getUserPrivate(uid));
            assertEquals(1, afterDelete.addresses.size());
            assertFalse(afterDelete.addresses.containsKey(firstId));
            assertTrue(afterDelete.addresses.get(secondId).is_primary);

            try {
                await(repository.deleteAddress(uid, secondId));
                fail("마지막 주소 삭제는 실패해야 합니다.");
            } catch (java.util.concurrent.ExecutionException expected) {
                assertNotNull(expected.getCause());
            }

            assertEquals(UserRole.PARENT.name(), read(userRef).getString("role"));
            testPassed = true;
        } finally {
            if (uid != null) {
                safeDelete(FirestorePaths.privateInfo(db, uid), cleanupErrors);
                safeDelete(db.collection(FirestorePaths.USERS).document(uid), cleanupErrors);
                try {
                    FirebaseUser current = auth.getCurrentUser();
                    if (current == null || !uid.equals(current.getUid())) {
                        AuthResult signedIn = await(auth.signInWithEmailAndPassword(email, PASSWORD));
                        current = signedIn.getUser();
                    }
                    if (current == null || !uid.equals(current.getUid())) {
                        cleanupErrors.add("테스트 계정 UID가 일치하지 않습니다.");
                    } else {
                        await(current.delete());
                    }
                } catch (Exception e) {
                    cleanupErrors.add("Auth 테스트 계정 정리 실패: " + e.getMessage());
                }
            }
            auth.signOut();
            if (testPassed && !cleanupErrors.isEmpty()) {
                fail("테스트 성공 후 정리 실패: " + cleanupErrors);
            }
        }
    }

    private void safeDelete(DocumentReference ref, List<String> errors) {
        try {
            KindergartenTestEmulator.delete(ref.getPath());
        } catch (Exception e) {
            errors.add(ref.getPath() + ": " + e.getMessage());
        }
    }
}
