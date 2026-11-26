package com.example.naga;

import static org.junit.Assert.assertEquals;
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
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Part A - 로그인, 회원가입, 로그아웃과 FCM 토큰 연동 검증.
 *
 * 실제 Firebase 프로젝트를 사용한다.
 * 테스트가 생성한 계정과 Firestore 문서만 정리한다.
 *
 * Google Play Services가 있는 에뮬레이터와 네트워크가 필요하다.
 */
@RunWith(AndroidJUnit4.class)
public class AuthFcmTokenInstrumentedTest {

    private static final String TEST_PHONE = "+16505553434";
    private static final String TEST_CODE = "123456";
    private static final String TEST_PASSWORD = "Test123456!";

    private static final String TAG = "AuthFcmTokenTest";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final AuthRepository repository = new AuthRepository();

    @Test(timeout = 240000)
    public void signupLoginLogout_registersAndRemovesDeviceToken()
            throws Exception {

        String email = "naga-fcm-"
                + UUID.randomUUID()
                + "@example.com";

        String createdUid = null;

        try {
            assertEquals(
                    "naga-e328c",
                    FirebaseApp.getInstance()
                            .getOptions()
                            .getProjectId()
            );

            auth.signOut();

            // 테스트 번호 인증 시 Play Integrity 및 reCAPTCHA 앱 검증 비활성화
            auth.getFirebaseAuthSettings()
                    .setAppVerificationDisabledForTesting(true);

            auth.getFirebaseAuthSettings()
                    .setAutoRetrievedSmsCodeForPhoneNumber(
                            TEST_PHONE,
                            TEST_CODE
                    );

            PhoneAuthCredential phoneCredential =
                    obtainTestPhoneCredential();

            User user = new User();
            user.name = "FCM테스트보호자";
            user.role = UserRole.PARENT.name();
            user.accepts_requests = false;

            UserPrivate privateInfo = new UserPrivate();
            privateInfo.email = email;
            privateInfo.phone = TEST_PHONE;
            privateInfo.notification_settings = new HashMap<>();

            // 신규 회원가입 정책에 맞게 필수 동의 4종을 모두 설정
            privateInfo.consents = new HashMap<>();
            for (ConsentType type : ConsentType.values()) {
                UserPrivate.Consent consent = new UserPrivate.Consent();
                consent.agreed = true;
                consent.responded_at = Timestamp.now();
                consent.terms_version = "test-v1";
                privateInfo.consents.put(type.name(), consent);
            }

            // 신규 회원가입에 필요한 최초 주소 설정
            UserPrivate.Address address = new UserPrivate.Address();
            address.nickname = "집";
            address.road_address = "테스트 주소";
            address.geo = new GeoPoint(37.5665, 126.9780);
            address.is_primary = true;
            privateInfo.addresses = new HashMap<>();
            privateInfo.addresses.put("first_home", address);

            Task<Void> signup =
                    repository.registerWithVerifiedPhone(
                            email,
                            TEST_PASSWORD,
                            phoneCredential,
                            user,
                            privateInfo
                    );

            try {
                waitFor(signup);
            } finally {
                FirebaseUser maybeCreated =
                        auth.getCurrentUser();

                if (maybeCreated != null
                        && email.equalsIgnoreCase(
                        maybeCreated.getEmail())) {

                    createdUid = maybeCreated.getUid();
                }
            }

            assertNotNull(
                    "회원가입 후 UID가 없습니다.",
                    createdUid
            );

            /*
             * 1. 회원가입 후 FCM 토큰 등록 확인
             */
            assertTrue(
                    "회원가입 후 FCM 토큰이 등록되지 않았습니다.",
                    waitForTokenCount(createdUid, true)
            );

            /*
             * 2. 기존 토큰 삭제 후 로그인 재등록 확인
             */
            waitFor(
                    FirestorePaths.privateInfo(db, createdUid)
                            .update(
                                    "device_tokens",
                                    FieldValue.delete()
                            )
            );

            auth.signOut();

            waitFor(
                    repository.login(
                            email,
                            TEST_PASSWORD
                    )
            );

            assertNotNull(
                    "로그인에 실패했습니다.",
                    auth.getCurrentUser()
            );

            assertTrue(
                    "로그인 후 FCM 토큰이 등록되지 않았습니다.",
                    waitForTokenCount(createdUid, true)
            );

            /*
             * 3. 비동기 로그아웃 완료 확인
             *
             * logout()의 Task가 완료된 뒤에는
             * FirebaseAuth 세션이 종료되어 있어야 한다.
             */
            waitFor(repository.logout());

            assertNull(
                    "로그아웃 완료 후에도 사용자가 남아 있습니다.",
                    auth.getCurrentUser()
            );

            /*
             * 4. 로그아웃 시 토큰 제거 여부 확인
             *
             * repository.login()을 사용하면 토큰이
             * 재등록되므로 FirebaseAuth로만 로그인한다.
             */
            waitFor(
                    auth.signInWithEmailAndPassword(
                            email,
                            TEST_PASSWORD
                    )
            );

            assertTrue(
                    "로그아웃 후 FCM 토큰이 제거되지 않았습니다.",
                    waitForTokenCount(createdUid, false)
            );

        } finally {

            /*
             * 테스트 중 로그아웃 상태에서 실패하더라도
             * 테스트 계정으로 다시 로그인하여 정리를 시도한다.
             *
             * 다른 사용자의 계정은 삭제하지 않는다.
             */
            if (createdUid != null) {

                try {
                    FirebaseUser current =
                            auth.getCurrentUser();

                    if (current == null
                            || !createdUid.equals(
                            current.getUid())) {

                        auth.signOut();

                        waitFor(
                                auth.signInWithEmailAndPassword(
                                        email,
                                        TEST_PASSWORD
                                )
                        );

                        current = auth.getCurrentUser();
                    }

                    if (current != null
                            && createdUid.equals(
                            current.getUid())) {

                        waitFor(
                                FirestorePaths.privateInfo(
                                        db,
                                        createdUid
                                ).delete()
                        );

                        waitFor(
                                db.collection(FirestorePaths.USERS)
                                        .document(createdUid)
                                        .delete()
                        );

                        waitFor(current.delete());

                        android.util.Log.d(
                                TAG,
                                "테스트 데이터 정리 완료. UID="
                                        + createdUid
                        );
                    }

                } catch (Exception cleanupError) {

                    android.util.Log.e(
                            TAG,
                            "테스트 데이터 정리 실패. UID="
                                    + createdUid,
                            cleanupError
                    );
                }
            }

            // 테스트 종료 후 앱 검증 설정 복원
            auth.getFirebaseAuthSettings()
                    .setAppVerificationDisabledForTesting(false);
            auth.signOut();
        }
    }

    private PhoneAuthCredential obtainTestPhoneCredential()
            throws Exception {

        AtomicReference<PhoneAuthCredential> result =
                new AtomicReference<>();

        AtomicReference<Exception> error =
                new AtomicReference<>();

        CountDownLatch latch =
                new CountDownLatch(1);

        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(
                             MainActivity.class
                     )) {

            scenario.onActivity(activity ->
                    repository.sendPhoneVerificationCode(
                            activity,
                            TEST_PHONE,
                            new PhoneAuthProvider
                                    .OnVerificationStateChangedCallbacks() {

                                @Override
                                public void onVerificationCompleted(
                                        @NonNull PhoneAuthCredential credential) {

                                    result.set(credential);
                                    latch.countDown();
                                }

                                @Override
                                public void onVerificationFailed(
                                        @NonNull FirebaseException e) {

                                    error.set(e);
                                    latch.countDown();
                                }

                                @Override
                                public void onCodeSent(
                                        @NonNull String verificationId,
                                        @NonNull PhoneAuthProvider
                                                .ForceResendingToken token) {

                                    try {
                                        result.set(
                                                repository.createPhoneCredential(
                                                        verificationId,
                                                        TEST_CODE
                                                )
                                        );

                                    } catch (Exception e) {
                                        error.set(e);
                                    }

                                    latch.countDown();
                                }
                            }
                    )
            );

            assertTrue(
                    "가상 번호 인증 응답이 없습니다.",
                    latch.await(
                            75,
                            TimeUnit.SECONDS
                    )
            );

            if (error.get() != null) {
                throw error.get();
            }

            assertNotNull(
                    "휴대폰 인증 credential이 없습니다.",
                    result.get()
            );

            return result.get();
        }
    }

    private boolean waitForTokenCount(
            String uid,
            boolean shouldHaveToken
    ) throws Exception {

        long deadline =
                System.currentTimeMillis() + 45000;

        do {
            DocumentSnapshot doc =
                    waitFor(
                            FirestorePaths.privateInfo(db, uid)
                                    .get(Source.SERVER)
                    );

            Object raw = doc.get("device_tokens");

            boolean hasToken =
                    raw instanceof List
                            && !((List<?>) raw).isEmpty();

            if (hasToken == shouldHaveToken) {
                return true;
            }

            Thread.sleep(750);

        } while (System.currentTimeMillis() < deadline);

        return false;
    }

    private static <T> T waitFor(Task<T> task)
            throws Exception {

        return Tasks.await(
                task,
                45,
                TimeUnit.SECONDS
        );
    }
}