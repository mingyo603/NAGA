package com.example.naga;

import static org.junit.Assert.*;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ConsentType;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.common.model.UserPrivate;

import com.example.naga.ui.auth.LoginActivity;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class AuthRepositoryInstrumentedTest {

    private static final String TAG = "NAGA_AUTH_TEST";

    // Firebase 콘솔에 등록된 가상 테스트 번호
    private static final String TEST_PHONE = "+16505553434";
    private static final String TEST_CODE = "123456";

    // 실제 개인정보가 아닌 테스트 데이터만 사용
    private static final String TEST_PASSWORD = "Test123456!";

    private static final String FIRST_ADDRESS_ID = "first_home";
    private static final GeoPoint FIRST_ADDRESS_GEO =
            new GeoPoint(37.5665, 126.9780);

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final AuthRepository repository =
            new AuthRepository();

    @Test(timeout = 30000)
    public void invalidRegistrationData_isRejectedBeforeAccountCreation() throws Exception {
        String email = "naga-preflight-" + UUID.randomUUID() + "@example.com";
        PhoneAuthCredential placeholderCredential =
                PhoneAuthProvider.getCredential("preflight-verification-id", "123456");

        User user = new User();
        user.name = "테스트보호자";
        user.role = UserRole.PARENT.name();

        UserPrivate userPrivate = new UserPrivate();
        userPrivate.email = email;
        userPrivate.phone = TEST_PHONE;
        userPrivate.consents = new HashMap<>();
        userPrivate.addresses = new HashMap<>();

        for (ConsentType type : ConsentType.values()) {
            UserPrivate.Consent consent = new UserPrivate.Consent();
            consent.agreed = true;
            consent.responded_at = Timestamp.now();
            consent.terms_version = "test-v1";
            userPrivate.consents.put(type.name(), consent);
        }

        UserPrivate.Address address = new UserPrivate.Address();
        address.nickname = "집";
        address.road_address = "테스트 주소";
        address.geo = FIRST_ADDRESS_GEO;
        userPrivate.addresses.put(FIRST_ADDRESS_ID, address);

        UserPrivate.Consent removed = userPrivate.consents.remove(ConsentType.LOCATION.name());
        assertRegistrationRejected(email, placeholderCredential, user, userPrivate);
        userPrivate.consents.put(ConsentType.LOCATION.name(), removed);

        removed.agreed = false;
        assertRegistrationRejected(email, placeholderCredential, user, userPrivate);
        removed.agreed = true;

        removed.responded_at = null;
        assertRegistrationRejected(email, placeholderCredential, user, userPrivate);
        removed.responded_at = Timestamp.now();

        removed.terms_version = " ";
        assertRegistrationRejected(email, placeholderCredential, user, userPrivate);
        removed.terms_version = "test-v1";

        userPrivate.addresses.clear();
        assertRegistrationRejected(email, placeholderCredential, user, userPrivate);
    }

    private void assertRegistrationRejected(String email,
                                            PhoneAuthCredential credential,
                                            User user,
                                            UserPrivate userPrivate) throws Exception {
        try {
            Tasks.await(repository.registerWithVerifiedPhone(
                            email, TEST_PASSWORD, credential, user, userPrivate),
                    10, TimeUnit.SECONDS);
            fail("검증되지 않은 회원가입 데이터가 허용됐습니다.");
        } catch (java.util.concurrent.ExecutionException expected) {
            assertTrue(expected.getCause() instanceof IllegalArgumentException);
        }
    }

    @Test(timeout = 180000)
    public void fullRegistrationFlow_works() throws Exception {

        String testEmail =
                "naga-test-" + UUID.randomUUID().toString()
                        + "@example.com";

        String createdUid = null;

        try {
            // 1. Firebase 프로젝트 설정 확인
            FirebaseApp app = FirebaseApp.getInstance();

            assertEquals(
                    "naga-e328c",
                    app.getOptions().getProjectId()
            );

            // 기존 로그인 세션 종료
            auth.signOut();

            // 2. 테스트 번호 자동 인증 설정
            auth.getFirebaseAuthSettings()
                    .setAutoRetrievedSmsCodeForPhoneNumber(
                            TEST_PHONE,
                            TEST_CODE
                    );

            AtomicReference<PhoneAuthCredential> credentialRef =
                    new AtomicReference<>();

            AtomicReference<Exception> verificationError =
                    new AtomicReference<>();

            CountDownLatch verificationLatch =
                    new CountDownLatch(1);

            // 3. 테스트 전화번호 인증
            try (ActivityScenario<LoginActivity> scenario =
                         ActivityScenario.launch(LoginActivity.class)) {

                scenario.onActivity(activity -> {

                    repository.sendPhoneVerificationCode(
                            activity,
                            TEST_PHONE,
                            new PhoneAuthProvider
                                    .OnVerificationStateChangedCallbacks() {

                                @Override
                                public void onVerificationCompleted(
                                        @NonNull PhoneAuthCredential credential) {

                                    credentialRef.set(credential);
                                    verificationLatch.countDown();
                                }

                                @Override
                                public void onVerificationFailed(
                                        @NonNull FirebaseException exception) {

                                    verificationError.set(exception);
                                    verificationLatch.countDown();
                                }

                                @Override
                                public void onCodeSent(
                                        @NonNull String verificationId,
                                        @NonNull PhoneAuthProvider
                                                .ForceResendingToken token) {

                                    try {
                                        PhoneAuthCredential credential =
                                                repository.createPhoneCredential(
                                                        verificationId,
                                                        TEST_CODE
                                                );

                                        credentialRef.set(credential);
                                    } catch (Exception e) {
                                        verificationError.set(e);
                                    }

                                    verificationLatch.countDown();
                                }
                            }
                    );
                });

                boolean callbackReceived =
                        verificationLatch.await(
                                75,
                                TimeUnit.SECONDS
                        );

                assertTrue(
                        "휴대폰 인증 응답을 받지 못했습니다.",
                        callbackReceived
                );

                if (verificationError.get() != null) {
                    throw verificationError.get();
                }

                PhoneAuthCredential phoneCredential =
                        credentialRef.get();

                assertNotNull(
                        "휴대폰 인증 정보가 없습니다.",
                        phoneCredential
                );

                Log.d(TAG, "휴대폰 인증 정보 준비 완료");

                // 4. 회원정보 준비
                User user = new User();
                user.name = "테스트보호자";
                user.role = UserRole.PARENT.name();
                user.accepts_requests = false;

                UserPrivate userPrivate = new UserPrivate();
                userPrivate.email = testEmail;
                userPrivate.phone = TEST_PHONE;

                userPrivate.notification_settings =
                        new HashMap<>();

                Map<String, UserPrivate.Consent> consents =
                        new HashMap<>();

                for (ConsentType type : ConsentType.values()) {
                    UserPrivate.Consent consent = new UserPrivate.Consent();
                    consent.agreed = true;
                    consent.responded_at = Timestamp.now();
                    consent.terms_version = "test-v1";
                    consents.put(type.name(), consent);
                }

                userPrivate.consents = consents;

                // 회원가입 첫 주소: 대표 설정을 false로 전달해도
                // AuthRepository가 자동으로 true로 변경해야 함
                UserPrivate.Address firstAddress =
                        new UserPrivate.Address();
                firstAddress.nickname = "집";
                firstAddress.road_address = "서울특별시 중구 세종대로";
                firstAddress.detail = "101호";
                firstAddress.geo = FIRST_ADDRESS_GEO;
                firstAddress.is_primary = false;

                userPrivate.addresses = new HashMap<>();
                userPrivate.addresses.put(
                        FIRST_ADDRESS_ID,
                        firstAddress
                );

                // 5. 실제 회원가입 통합 메서드 호출
                // 이메일 계정 생성 → 전화번호 연결 → Firestore 저장
                try {
                    Tasks.await(
                            repository.registerWithVerifiedPhone(
                                    testEmail,
                                    TEST_PASSWORD,
                                    phoneCredential,
                                    user,
                                    userPrivate
                            ),
                            90,
                            TimeUnit.SECONDS
                    );
                } finally {
                    FirebaseUser createdUser =
                            auth.getCurrentUser();

                    if (createdUser != null
                            && testEmail.equalsIgnoreCase(
                            createdUser.getEmail())) {

                        createdUid = createdUser.getUid();
                    }
                }

                assertNotNull(
                        "생성된 계정 UID가 없습니다.",
                        createdUid
                );

                // 6. Authentication 계정 확인
                FirebaseUser currentUser =
                        auth.getCurrentUser();

                assertNotNull(currentUser);

                assertEquals(
                        testEmail,
                        currentUser.getEmail()
                );

                assertEquals(
                        TEST_PHONE,
                        currentUser.getPhoneNumber()
                );

                Log.d(TAG, "Firebase 계정 생성 및 연결 성공");

                // 7. Firestore 기본 회원 문서 조회
                DocumentSnapshot userSnapshot = Tasks.await(
                        db.collection(FirestorePaths.USERS)
                                .document(createdUid)
                                .get(Source.SERVER),
                        30,
                        TimeUnit.SECONDS
                );

                assertTrue(userSnapshot.exists());

                assertEquals(
                        "테스트보호자",
                        userSnapshot.getString("name")
                );

                // 회원가입 첫 주소 좌표가 기본 회원정보에도 저장되는지 확인
                assertEquals(
                        FIRST_ADDRESS_GEO,
                        userSnapshot.getGeoPoint("home_geo")
                );

                // 8. Firestore 개인정보 문서 조회
                DocumentSnapshot privateSnapshot = Tasks.await(
                        FirestorePaths.privateInfo(
                                db,
                                createdUid
                        ).get(Source.SERVER),
                        30,
                        TimeUnit.SECONDS
                );

                assertTrue(privateSnapshot.exists());

                assertEquals(
                        testEmail,
                        privateSnapshot.getString("email")
                );

                assertEquals(
                        AuthRepository.normalizePhoneForStorage(TEST_PHONE),
                        privateSnapshot.getString("phone")
                );

                for (ConsentType type : ConsentType.values()) {
                    assertNotNull(privateSnapshot.get("consents." + type.name()));
                }

                // Firestore private/info의 addresses Map 확인
                UserPrivate savedPrivate =
                        privateSnapshot.toObject(UserPrivate.class);
                assertNotNull(savedPrivate);
                assertNotNull(savedPrivate.addresses);
                assertEquals(1, savedPrivate.addresses.size());

                UserPrivate.Address savedFirstAddress =
                        savedPrivate.addresses.get(FIRST_ADDRESS_ID);
                assertNotNull(savedFirstAddress);
                assertEquals("집", savedFirstAddress.nickname);
                assertEquals(
                        "서울특별시 중구 세종대로",
                        savedFirstAddress.road_address
                );
                assertEquals("101호", savedFirstAddress.detail);
                assertEquals(FIRST_ADDRESS_GEO, savedFirstAddress.geo);
                assertTrue(
                        "첫 주소가 자동으로 대표 주소로 지정되어야 합니다.",
                        savedFirstAddress.is_primary
                );

                // 이전 단일 주소 필드는 저장하지 않아야 함
                assertFalse(privateSnapshot.contains("address"));

                Log.d(TAG, "Firestore 두 문서 저장 및 조회 성공");
                Log.d(TAG, "NAGA Part A 회원가입 통합 테스트 성공");

            }

        } finally {

            // 이번 테스트에서 생성한 계정만 정리
            // users·private 문서는 보안 규칙상 앱에서 지울 수 없을 수 있으니(delete: false) 각각 따로 시도하고,
            // 결과와 관계없이 Auth 계정은 항상 삭제한다 (같은 테스트 전화번호를 다음 실행에서 다시 쓰기 위해)
            if (createdUid != null) {

                try {
                    Tasks.await(
                            FirestorePaths.privateInfo(db, createdUid).delete(),
                            15,
                            TimeUnit.SECONDS
                    );
                } catch (Exception e) {
                    Log.w(TAG, "개인정보 문서 정리 실패(무시): " + createdUid, e);
                }

                try {
                    Tasks.await(
                            db.collection(FirestorePaths.USERS)
                                    .document(createdUid)
                                    .delete(),
                            15,
                            TimeUnit.SECONDS
                    );
                } catch (Exception e) {
                    Log.w(TAG, "회원 문서 정리 실패(무시): " + createdUid, e);
                }

                try {
                    FirebaseUser currentUser = auth.getCurrentUser();

                    if (currentUser != null
                            && createdUid.equals(currentUser.getUid())) {

                        Tasks.await(
                                currentUser.delete(),
                                15,
                                TimeUnit.SECONDS
                        );

                        Log.d(TAG, "테스트 계정 삭제 완료: " + createdUid);
                    } else {
                        Log.e(TAG, "로그인 세션이 달라 테스트 계정을 지우지 못했습니다: " + createdUid);
                    }
                } catch (Exception cleanupError) {
                    Log.e(TAG, "테스트 계정 삭제 실패: " + createdUid, cleanupError);
                }
            }

            auth.signOut();
        }
    }
}