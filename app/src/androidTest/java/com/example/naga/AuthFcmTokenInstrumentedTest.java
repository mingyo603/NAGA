package com.example.naga;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ConsentType;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.model.UserRole;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Part A - 로그인/회원가입/로그아웃과 FCM 토큰 연동 검증.
 * 실제 Firebase 프로젝트를 사용하고 테스트가 만든 계정과 문서만 정리한다.
 * Google Play Services가 있는 에뮬레이터와 네트워크가 필요하다.
 */
@RunWith(AndroidJUnit4.class)
public class AuthFcmTokenInstrumentedTest {

    private static final String TEST_PHONE = "+16505553434";
    private static final String TEST_CODE = "123456";
    private static final String TEST_PASSWORD = "Test123456!";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final AuthRepository repository = new AuthRepository();

    @Test(timeout = 240000)
    public void signupLoginLogout_registersAndRemovesDeviceToken() throws Exception {
        String email = "naga-fcm-" + UUID.randomUUID() + "@example.com";
        String createdUid = null;

        try {
            assertEquals("naga-e328c", com.google.firebase.FirebaseApp.getInstance()
                    .getOptions().getProjectId());
            auth.signOut();
            auth.getFirebaseAuthSettings().setAutoRetrievedSmsCodeForPhoneNumber(
                    TEST_PHONE, TEST_CODE);

            PhoneAuthCredential phoneCredential = obtainTestPhoneCredential();

            User user = new User();
            user.name = "FCM테스트보호자";
            user.role = UserRole.PARENT.name();
            user.accepts_requests = false;

            UserPrivate privateInfo = new UserPrivate();
            privateInfo.email = email;
            privateInfo.phone = TEST_PHONE;
            privateInfo.notification_settings = new HashMap<>();

            UserPrivate.Consent consent = new UserPrivate.Consent();
            consent.agreed = true;
            consent.responded_at = Timestamp.now();
            consent.terms_version = "test-v1";
            Map<String, UserPrivate.Consent> consents = new HashMap<>();
            consents.put(ConsentType.TERMS.name(), consent);
            privateInfo.consents = consents;

            // 주소 미입력 테스트의 호환성을 유지한다.
            // 실제 신규 회원가입 UI에서는 주소를 필수로 전달한다.
            Task<Void> signup = repository.registerWithVerifiedPhone(
                    email, TEST_PASSWORD, phoneCredential, user, privateInfo);
            try {
                waitFor(signup);
            } finally {
                FirebaseUser maybeCreated = auth.getCurrentUser();
                if (maybeCreated != null && email.equalsIgnoreCase(maybeCreated.getEmail())) {
                    createdUid = maybeCreated.getUid();
                }
            }
            assertNotNull("회원가입 후 UID가 없습니다.", createdUid);
            assertTrue("회원가입 후 FCM 토큰이 등록되지 않았습니다.",
                    waitForTokenCount(createdUid, true));

            // 기존 토큰을 제거한 뒤, 로그인 호출이 토큰을 재등록하는지 확인한다.
            waitFor(FirestorePaths.privateInfo(db, createdUid)
                    .update("device_tokens", FieldValue.delete()));
            auth.signOut();
            waitFor(repository.login(email, TEST_PASSWORD));
            assertNotNull("로그인에 실패했습니다.", auth.getCurrentUser());
            assertTrue("로그인 후 FCM 토큰이 등록되지 않았습니다.",
                    waitForTokenCount(createdUid, true));

            // logout()은 void이므로 FirebaseAuth 세션 종료를 대기한다.
            repository.logout();
            assertTrue("로그아웃이 완료되지 않았습니다.", waitForSignOut());
            assertNull(auth.getCurrentUser());

            // 토큰을 읽기 위해 FirebaseAuth로만 재로그인한다.
            // repository.login()을 쓰면 다시 토큰이 등록되어 검사할 수 없다.
            waitFor(auth.signInWithEmailAndPassword(email, TEST_PASSWORD));
            assertTrue("로그아웃 후 FCM 토큰이 제거되지 않았습니다.",
                    waitForTokenCount(createdUid, false));

        } finally {
            if (createdUid != null) {
                // 현재 인증 상태가 해당 테스트 계정인 경우에만 문서와 계정을 삭제한다.
                FirebaseUser current = auth.getCurrentUser();
                if (current != null && createdUid.equals(current.getUid())) {
                    try {
                        waitFor(FirestorePaths.privateInfo(db, createdUid).delete());
                        waitFor(db.collection(FirestorePaths.USERS)
                                .document(createdUid).delete());
                        waitFor(current.delete());
                    } catch (Exception cleanupError) {
                        android.util.Log.e("AuthFcmTokenTest",
                                "테스트 데이터 정리 실패. UID=" + createdUid,
                                cleanupError);
                    }
                }
            }
            auth.signOut();
        }
    }

    private PhoneAuthCredential obtainTestPhoneCredential() throws Exception {
        AtomicReference<PhoneAuthCredential> result = new AtomicReference<>();
        AtomicReference<Exception> error = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> repository.sendPhoneVerificationCode(
                    activity, TEST_PHONE,
                    new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                        @Override
                        public void onVerificationCompleted(
                                @NonNull PhoneAuthCredential credential) {
                            result.set(credential);
                            latch.countDown();
                        }

                        @Override
                        public void onVerificationFailed(@NonNull FirebaseException e) {
                            error.set(e);
                            latch.countDown();
                        }

                        @Override
                        public void onCodeSent(@NonNull String verificationId,
                                               @NonNull PhoneAuthProvider.ForceResendingToken token) {
                            try {
                                result.set(repository.createPhoneCredential(
                                        verificationId, TEST_CODE));
                            } catch (Exception e) {
                                error.set(e);
                            }
                            latch.countDown();
                        }
                    }));

            assertTrue("가상 번호 인증 응답이 없습니다.",
                    latch.await(75, TimeUnit.SECONDS));
            if (error.get() != null) {
                throw error.get();
            }
            assertNotNull("휴대폰 인증 credential이 없습니다.", result.get());
            return result.get();
        }
    }

    private boolean waitForTokenCount(String uid, boolean shouldHaveToken)
            throws Exception {
        long deadline = System.currentTimeMillis() + 45000;
        do {
            DocumentSnapshot doc = waitFor(FirestorePaths.privateInfo(db, uid)
                    .get(Source.SERVER));
            Object raw = doc.get("device_tokens");
            boolean hasToken = raw instanceof List && !((List<?>) raw).isEmpty();
            if (hasToken == shouldHaveToken) {
                return true;
            }
            Thread.sleep(750);
        } while (System.currentTimeMillis() < deadline);
        return false;
    }

    private boolean waitForSignOut() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 45000;
        do {
            if (auth.getCurrentUser() == null) {
                return true;
            }
            Thread.sleep(200);
        } while (System.currentTimeMillis() < deadline);
        return false;
    }

    private static <T> T waitFor(Task<T> task) throws Exception {
        return Tasks.await(task, 45, TimeUnit.SECONDS);
    }
}