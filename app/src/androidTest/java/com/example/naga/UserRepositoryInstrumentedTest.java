package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.User;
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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class UserRepositoryInstrumentedTest {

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

    private DocumentSnapshot read(DocumentReference ref)
            throws Exception {
        return await(ref.get(Source.SERVER));
    }

    @Test(timeout = 180000)
    public void userInformationUpdate_works() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        String testEmail =
                "naga-user-" + testId + "@example.com";

        String testUid = null;
        boolean testPassed = false;

        List<String> cleanupErrors = new ArrayList<>();

        try {

            // 1. 테스트 계정 생성
            auth.signOut();

            AuthResult result = await(
                    auth.createUserWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    )
            );

            FirebaseUser testUser = result.getUser();

            assertNotNull(testUser);

            testUid = testUser.getUid();

            DocumentReference userRef =
                    db.collection(FirestorePaths.USERS)
                            .document(testUid);

            DocumentReference privateRef =
                    FirestorePaths.privateInfo(db, testUid);

            // Seed an existing member locally; registration itself is tested separately.
            String addressId = UUID.randomUUID().toString();
            GeoPoint initialGeo = new GeoPoint(0.0, 0.0);
            Map<String, Object> userData = new HashMap<>();
            userData.put("name", "테스트보호자");
            userData.put("role", UserRole.PARENT.name());
            userData.put("accepts_requests", false);
            userData.put("home_geo", initialGeo);
            Map<String, Object> address = new HashMap<>();
            address.put("nickname", "집");
            address.put("road_address", "테스트 주소");
            address.put("detail", "101호");
            address.put("geo", initialGeo);
            address.put("is_primary", true);
            Map<String, Object> addresses = new HashMap<>();
            addresses.put(addressId, address);
            Map<String, Object> privateData = new HashMap<>();
            privateData.put("email", testEmail);
            privateData.put("phone", "");
            privateData.put("addresses", addresses);
            privateData.put("notification_settings", new HashMap<String, Object>());
            privateData.put("consents", new HashMap<String, Object>());
            KindergartenTestEmulator.seed(userRef.getPath(), userData);
            KindergartenTestEmulator.seed(privateRef.getPath(), privateData);

            // 3. 현재 로그인한 사용자 UID 조회
            assertEquals(
                    testUid,
                    repository.getCurrentUserId()
            );

            // 4. 회원 기본정보 조회
            User loadedUser = await(
                    repository.getUser(testUid)
            );

            assertEquals(
                    "테스트보호자",
                    loadedUser.name
            );

            User currentUser = await(
                    repository.getCurrentUserInfo()
            );

            assertEquals(
                    testUid,
                    currentUser.user_id
            );

            // 5. 회원 개인정보 조회
            UserPrivate loadedPrivate = await(
                    repository.getUserPrivate(testUid)
            );

            assertEquals(
                    testEmail,
                    loadedPrivate.email
            );

            UserPrivate currentPrivate = await(
                    repository.getCurrentUserPrivate()
            );

            assertNotNull(currentPrivate.addresses);
            assertEquals(1, currentPrivate.addresses.size());
            assertEquals(
                    "101호",
                    currentPrivate.addresses.get(addressId).detail
            );
            assertTrue(currentPrivate.addresses.get(addressId).is_primary);

            // 6. 회원 이름 변경
            await(
                    repository.updateUserName(
                            testUid,
                            "수정된보호자"
                    )
            );

            assertEquals(
                    "수정된보호자",
                    read(userRef).getString("name")
            );

            // 7. 프로필 이미지 참조 변경
            String profileRef =
                    "test/profiles/" + testId + ".jpg";

            await(
                    repository.updateProfileImage(
                            testUid,
                            profileRef
                    )
            );

            assertEquals(
                    profileRef,
                    read(userRef).getString("profile_img")
            );

            // 8. 주소 변경
            await(
                    repository.updateAddress(
                            testUid,
                            "테스트 도로명 주소",
                            "202호"
                    )
            );

            UserPrivate afterAddressUpdate = await(
                    repository.getCurrentUserPrivate()
            );
            assertNotNull(afterAddressUpdate.addresses);
            assertEquals(
                    "테스트 도로명 주소",
                    afterAddressUpdate.addresses.get(addressId).road_address
            );
            assertEquals(
                    "202호",
                    afterAddressUpdate.addresses.get(addressId).detail
            );
            assertTrue(afterAddressUpdate.addresses.get(addressId).is_primary);
            assertEquals(initialGeo, read(userRef).getGeoPoint("home_geo"));

            // 9. 집주소와 좌표 동시 변경
            // 실제 집 위치가 아닌 가상 좌표
            GeoPoint testGeo =
                    new GeoPoint(0.0, 0.0);

            await(
                    repository.updateHomeAddress(
                            "변경된 테스트 주소",
                            "303호",
                            testGeo
                    )
            );

            assertEquals(
                    testGeo,
                    read(userRef).getGeoPoint("home_geo")
            );

            UserPrivate afterHomeAddressUpdate = await(
                    repository.getCurrentUserPrivate()
            );
            assertNotNull(afterHomeAddressUpdate.addresses);
            assertEquals(1, afterHomeAddressUpdate.addresses.size());
            assertEquals(
                    "변경된 테스트 주소",
                    afterHomeAddressUpdate.addresses.get(addressId).road_address
            );
            assertEquals(
                    "303호",
                    afterHomeAddressUpdate.addresses.get(addressId).detail
            );
            assertEquals(
                    testGeo,
                    afterHomeAddressUpdate.addresses.get(addressId).geo
            );
            assertTrue(afterHomeAddressUpdate.addresses.get(addressId).is_primary);

            // 10. 알림 설정 변경
            Map<String, Boolean> settings =
                    new HashMap<>();

            settings.put("pickup", true);
            settings.put("chat", false);

            await(
                    repository.updateNotificationSettings(
                            testUid,
                            settings
                    )
            );

            UserPrivate updatedPrivate = await(
                    repository.getCurrentUserPrivate()
            );

            assertEquals(
                    Boolean.TRUE,
                    updatedPrivate.notification_settings
                            .get("pickup")
            );

            assertEquals(
                    Boolean.FALSE,
                    updatedPrivate.notification_settings
                            .get("chat")
            );

            // 11. 대리 하원 요청 수락 설정
            await(
                    repository.updateAcceptsRequests(
                            testUid,
                            true
                    )
            );

            assertEquals(
                    Boolean.TRUE,
                    read(userRef).getBoolean(
                            "accepts_requests"
                    )
            );

            // 12. 허용된 회원 필드 변경
            Map<String, Object> allowedFields =
                    new HashMap<>();

            allowedFields.put(
                    "name",
                    "최종테스트보호자"
            );

            await(
                    repository.updateUserFields(
                            testUid,
                            allowedFields
                    )
            );

            assertEquals(
                    "최종테스트보호자",
                    read(userRef).getString("name")
            );

            // 13. 중요 필드 임의 수정 차단 확인
            Map<String, Object> forbiddenFields =
                    new HashMap<>();

            forbiddenFields.put(
                    "role",
                    UserRole.TEACHER.name()
            );

            assertTaskFails(
                    repository.updateUserFields(
                            testUid,
                            forbiddenFields
                    ),
                    "수정할 수 없는 회원 정보"
            );

            // 실제 role이 유지됐는지 확인
            assertEquals(
                    UserRole.PARENT.name(),
                    read(userRef).getString("role")
            );

            // 14. 다른 사용자 UID 수정 차단 확인
            assertTaskFails(
                    repository.updateUserName(
                            "another_test_uid",
                            "변경시도"
                    ),
                    "본인의 회원정보"
            );

            // 15. 인증되지 않은 전화번호 변경 차단 확인
            assertTaskFails(
                    repository.updateMyInfo(
                            "변경시도",
                            "test/profile.jpg",
                            "+16505553434"
                    ),
                    "전화번호 인증을 먼저 완료"
            );

            testPassed = true;

        } finally {

            // 테스트 문서 및 계정 정리
            if (testUid != null) {

                DocumentReference userRef =
                        db.collection(FirestorePaths.USERS)
                                .document(testUid);

                safeDelete(
                        FirestorePaths.privateInfo(
                                db,
                                testUid
                        ),
                        cleanupErrors
                );

                safeDelete(
                        userRef,
                        cleanupErrors
                );

                try {

                    FirebaseUser currentUser =
                            auth.getCurrentUser();

                    if (currentUser == null
                            || !testUid.equals(
                            currentUser.getUid()
                    )) {

                        AuthResult loginResult = await(
                                auth.signInWithEmailAndPassword(
                                        testEmail,
                                        PASSWORD
                                )
                        );

                        currentUser =
                                loginResult.getUser();
                    }

                    if (currentUser == null
                            || !testUid.equals(
                            currentUser.getUid()
                    )) {

                        cleanupErrors.add(
                                "테스트 계정 UID 불일치"
                        );

                    } else {

                        await(currentUser.delete());
                    }

                } catch (Exception e) {

                    cleanupErrors.add(
                            "Auth 계정 삭제 실패: "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            if (testPassed && !cleanupErrors.isEmpty()) {

                fail(
                        "회원정보 테스트는 통과했으나 "
                                + "데이터 정리에 실패했습니다: "
                                + cleanupErrors
                );
            }
        }
    }

    private void assertTaskFails(
            Task<?> task,
            String expectedMessage) throws Exception {

        try {

            await(task);

            fail(
                    "실패해야 하는 작업이 성공했습니다: "
                            + expectedMessage
            );

        } catch (ExecutionException e) {

            Throwable cause = e.getCause();

            assertNotNull(cause);

            assertNotNull(
                    cause.getMessage()
            );

            assertTrue(
                    "예상과 다른 오류: "
                            + cause.getMessage(),
                    cause.getMessage().contains(
                            expectedMessage
                    )
            );
        }
    }

    private void safeDelete(
            DocumentReference reference,
            List<String> errors) {

        try {

            KindergartenTestEmulator.delete(reference.getPath());

        } catch (Exception e) {

            errors.add(
                    reference.getPath()
                            + ": "
                            + e.getMessage()
            );
        }
    }
}
