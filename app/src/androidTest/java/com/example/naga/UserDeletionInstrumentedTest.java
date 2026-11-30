package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.user.UserRepository;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;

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
public class UserDeletionInstrumentedTest {

    private static final String PASSWORD = "Test123456!";
    private static final String WRONG_PASSWORD = "WrongPassword123!";

    private final KindergartenTestEmulator emulator = new KindergartenTestEmulator();
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private UserRepository repository;

    @org.junit.Before
    public void setUp() {
        emulator.open();
        auth = emulator.auth;
        db = emulator.db;
        repository = new UserRepository(auth, db, emulator.functions);
    }

    @org.junit.After
    public void tearDown() throws Exception {
        emulator.close();
    }

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    @Test(timeout = 180000)
    public void deleteCurrentAccount_works() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        String testEmail =
                "naga-deletion-" + testId + "@example.com";

        String testUid = null;

        boolean deletionCompleted = false;
        boolean testPassed = false;

        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference userRef = null;
        DocumentReference privateRef = null;

        DocumentReference firstNotificationRef = null;
        DocumentReference secondNotificationRef = null;

        try {

            // 1. 기존 로그인 상태 종료
            auth.signOut();

            // 2. 테스트 전용 계정 생성
            AuthResult authResult = await(
                    auth.createUserWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    )
            );

            FirebaseUser testUser = authResult.getUser();

            assertNotNull(testUser);

            testUid = testUser.getUid();

            assertNotNull(testUid);

            // 3. 테스트용 Firestore 문서 경로
            userRef =
                    db.collection(FirestorePaths.USERS)
                            .document(testUid);

            privateRef =
                    FirestorePaths.privateInfo(
                            db,
                            testUid
                    );

            CollectionReference notificationsRef =
                    userRef.collection(
                            FirestorePaths.NOTIFICATIONS
                    );

            firstNotificationRef =
                    notificationsRef.document(
                            "test_notification_1"
                    );

            secondNotificationRef =
                    notificationsRef.document(
                            "test_notification_2"
                    );

            // 4. 회원 기본정보 생성
            Map<String, Object> userData =
                    new HashMap<>();

            userData.put("name", "탈퇴테스트회원");
            userData.put("role", UserRole.PARENT.name());
            userData.put("accepts_requests", false);
            userData.put("home_geo", new GeoPoint(0.0, 0.0));

            // 5. 회원 개인정보 생성
            Map<String, Object> privateData =
                    new HashMap<>();

            privateData.put("email", testEmail);
            privateData.put("phone", "01012345678");
            Map<String, Object> address = new HashMap<>();
            address.put("nickname", "집");
            address.put("road_address", "테스트 주소");
            address.put("detail", "");
            address.put("geo", new GeoPoint(0.0, 0.0));
            address.put("is_primary", true);
            Map<String, Object> addresses = new HashMap<>();
            addresses.put("test_address", address);
            privateData.put("addresses", addresses);
            privateData.put("consents", new HashMap<String, Object>());

            Map<String, Boolean> notificationSettings =
                    new HashMap<>();

            notificationSettings.put("pickup", true);
            notificationSettings.put("chat", true);

            privateData.put(
                    "notification_settings",
                    notificationSettings
            );

            // 6. 테스트용 알림 문서 생성
            Map<String, Object> firstNotification =
                    new HashMap<>();

            firstNotification.put(
                    "title",
                    "탈퇴 테스트 알림 1"
            );

            firstNotification.put(
                    "is_read",
                    false
            );

            Map<String, Object> secondNotification =
                    new HashMap<>();

            secondNotification.put(
                    "title",
                    "탈퇴 테스트 알림 2"
            );

            secondNotification.put(
                    "is_read",
                    true
            );

            // 7. 서버에서 생성된 기존 회원 및 알림을 로컬 fixture로 준비한다.
            KindergartenTestEmulator.seed(userRef.getPath(), userData);
            KindergartenTestEmulator.seed(privateRef.getPath(), privateData);
            KindergartenTestEmulator.seed(firstNotificationRef.getPath(), firstNotification);
            KindergartenTestEmulator.seed(secondNotificationRef.getPath(), secondNotification);

            // 8. 테스트 데이터 생성 확인
            assertTrue(
                    await(userRef.get(Source.SERVER))
                            .exists()
            );

            assertTrue(
                    await(privateRef.get(Source.SERVER))
                            .exists()
            );

            assertTrue(
                    await(
                            firstNotificationRef.get(
                                    Source.SERVER
                            )
                    ).exists()
            );

            assertTrue(
                    await(
                            secondNotificationRef.get(
                                    Source.SERVER
                            )
                    ).exists()
            );

            // 9. 잘못된 비밀번호로 탈퇴 시도
            // 비밀번호 재인증에 실패해야 정상
            assertTaskFails(
                    repository.deleteCurrentAccount(
                            WRONG_PASSWORD
                    ), FirebaseAuthInvalidCredentialsException.class
            );

            // 10. 잘못된 비밀번호일 때
            // 회원 계정과 문서가 유지되는지 확인
            assertNotNull(auth.getCurrentUser());

            assertEquals(
                    testUid,
                    auth.getCurrentUser().getUid()
            );

            assertTrue(
                    await(userRef.get(Source.SERVER))
                            .exists()
            );

            assertTrue(
                    await(privateRef.get(Source.SERVER))
                            .exists()
            );

            assertTrue(
                    await(
                            firstNotificationRef.get(
                                    Source.SERVER
                            )
                    ).exists()
            );

            assertTrue(
                    await(
                            secondNotificationRef.get(
                                    Source.SERVER
                            )
                    ).exists()
            );

            // 11. 올바른 비밀번호로 회원 탈퇴
            await(
                    repository.deleteCurrentAccount(
                            PASSWORD
                    )
            );

            deletionCompleted = true;

            // 12. Firebase Auth 로그인 상태 확인
            assertNull(
                    "회원 탈퇴 후 로그아웃 상태여야 합니다.",
                    auth.getCurrentUser()
            );

            // 13~15. 로그아웃 이후에는 로컬 관리자 REST로 실제 삭제 여부 확인.
            assertFalse(KindergartenTestEmulator.documentExists(userRef.getPath()));
            assertFalse(KindergartenTestEmulator.documentExists(privateRef.getPath()));
            assertFalse(KindergartenTestEmulator.documentExists(firstNotificationRef.getPath()));
            assertFalse(KindergartenTestEmulator.documentExists(secondNotificationRef.getPath()));

            // 16. 삭제된 계정으로 재로그인 시도
            // 정상적으로 삭제됐다면 로그인할 수 없음
            assertTaskFails(
                    auth.signInWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    ), FirebaseAuthInvalidUserException.class
            );

            assertNull(
                    "삭제된 계정으로 로그인되면 안 됩니다.",
                    auth.getCurrentUser()
            );

            testPassed = true;

        } finally {

            // 17. 테스트 실패 시 남아 있을 수 있는
            // 테스트 전용 문서 정리
            if (firstNotificationRef != null) {
                safeDelete(
                        firstNotificationRef,
                        cleanupErrors
                );
            }

            if (secondNotificationRef != null) {
                safeDelete(
                        secondNotificationRef,
                        cleanupErrors
                );
            }

            if (privateRef != null) {
                safeDelete(
                        privateRef,
                        cleanupErrors
                );
            }

            if (userRef != null) {
                safeDelete(
                        userRef,
                        cleanupErrors
                );
            }

            // 18. 테스트 계정이 삭제되지 않은 경우
            // 이번 테스트에서 생성한 계정만 추가 정리
            if (!deletionCompleted && testUid != null) {

                try {

                    FirebaseUser currentUser =
                            auth.getCurrentUser();

                    if (currentUser == null ||
                            !testUid.equals(
                                    currentUser.getUid()
                            )) {

                        AuthResult loginResult = await(
                                auth.signInWithEmailAndPassword(
                                        testEmail,
                                        PASSWORD
                                )
                        );

                        currentUser = loginResult.getUser();
                    }

                    if (currentUser == null ||
                            !testUid.equals(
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
                            "테스트 계정 정리 실패: "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            // 19. 기능 테스트 성공 후에도
            // 정리 오류가 있으면 테스트 실패 처리
            if (testPassed && !cleanupErrors.isEmpty()) {

                fail(
                        "회원 탈퇴 테스트는 통과했지만 "
                                + "정리 과정에서 오류가 발생했습니다: "
                                + cleanupErrors
                );
            }
        }
    }

    // 실패해야 하는 Firebase 작업 확인
    private void assertTaskFails(
            Task<?> task, Class<? extends Throwable> expected
    ) throws Exception {

        try {

            await(task);

        } catch (ExecutionException e) {

            assertTrue("Unexpected failure: " + e.getCause(), expected.isInstance(e.getCause()) || (expected == FirebaseAuthInvalidUserException.class && e.getCause() instanceof FirebaseAuthInvalidCredentialsException));

            return;
        }

        fail(
                "실패해야 하는 Firebase 작업이 "
                        + "성공했습니다."
        );
    }

    // 테스트 전용 문서 정리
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