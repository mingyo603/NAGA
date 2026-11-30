package com.example.naga.data.auth;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ConsentType;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.noti.PushTokenRepository;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.Map;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class AuthRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public AuthRepository() {
        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    // 현재 로그인한 사용자 확인
    public FirebaseUser getCurrentUser() {
        return firebaseAuth.getCurrentUser();
    }

    // FCM 토큰 해제를 시도한 후 로그아웃한다.
    // 토큰 해제가 지연되더라도 최대 5초 후에는 Firebase 인증을 해제한다.
    // 반환된 Task는 signOut() 실행 후 완료되므로 화면에서는 완료 후 이동할 수 있다.
    public Task<Void> logout() {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) {
            firebaseAuth.signOut();
            return Tasks.forResult(null);
        }

        TaskCompletionSource<Void> completion = new TaskCompletionSource<>();
        AtomicBoolean finished = new AtomicBoolean(false);

        Runnable finishLogout = () -> {
            if (finished.compareAndSet(false, true)) {
                try {
                    firebaseAuth.signOut();
                    completion.setResult(null);
                } catch (Exception e) {
                    completion.setException(e);
                }
            }
        };

        // Firestore가 오프라인이면 토큰 해제 작업이 완료되지 않을 수 있다.
        // 시간 제한을 먼저 설정하여 로그아웃이 무기한 지연되지 않게 한다.
        new Handler(Looper.getMainLooper()).postDelayed(finishLogout, 5000);

        try {
            new PushTokenRepository(db)
                    .unregisterCurrentToken(currentUser.getUid())
                    .addOnCompleteListener(task -> {
                        if (!task.isSuccessful()) {
                            Log.w("AuthRepository", "FCM 토큰 해제 실패", task.getException());
                        }
                        finishLogout.run();
                    });
        } catch (Exception e) {
            Log.w("AuthRepository", "FCM 토큰 해제 요청 실패", e);
            finishLogout.run();
        }

        return completion.getTask();
    }

    // 이메일과 비밀번호로 로그인: 성공 시 FCM 토큰 등록
    public Task<AuthResult> login(String email, String password) {
        return firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser signedInUser = result.getUser();
                    if (signedInUser != null) {
                        registerPushTokenBestEffort(signedInUser.getUid());
                    }
                });
    }

    // 이메일과 비밀번호로 Firebase 계정 생성
    // 단독 호출 시 Firestore 회원정보는 저장되지 않음
    public Task<AuthResult> register(String email, String password) {
        return firebaseAuth.createUserWithEmailAndPassword(
                email, password
        );
    }

    // 전화번호를 Firestore 저장 형식으로 정규화
    // 한국 번호: 01012345678
    // 해외 번호: 국가번호를 포함한 숫자만 저장
    // 예: +16505553434 -> 16505553434
    public static String normalizePhoneForStorage(
            String phoneNumber) {

        if (phoneNumber == null
                || phoneNumber.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "전화번호를 입력해주세요."
            );
        }

        String cleaned = phoneNumber.trim()
                .replaceAll("[\\s()\\-]", "");

        // 한국 국제번호
        if (cleaned.startsWith("+82")) {
            String nationalNumber = cleaned.substring(3);

            if (!nationalNumber.matches("10\\d{8}")) {
                throw new IllegalArgumentException(
                        "올바른 한국 휴대폰 번호를 입력해주세요."
                );
            }

            return "0" + nationalNumber;
        }

        // + 기호 없는 한국 국제번호
        if (cleaned.startsWith("82")
                && cleaned.length() == 12) {

            String nationalNumber = cleaned.substring(2);

            if (!nationalNumber.matches("10\\d{8}")) {
                throw new IllegalArgumentException(
                        "올바른 한국 휴대폰 번호를 입력해주세요."
                );
            }

            return "0" + nationalNumber;
        }

        // 한국 국내번호
        if (cleaned.startsWith("010")) {

            if (!cleaned.matches("010\\d{8}")) {
                throw new IllegalArgumentException(
                        "올바른 한국 휴대폰 번호를 입력해주세요."
                );
            }

            return cleaned;
        }

        // 기타 국가의 국제번호
        if (cleaned.startsWith("+")) {

            String digits = cleaned.substring(1);

            if (!digits.matches("[1-9]\\d{7,14}")) {
                throw new IllegalArgumentException(
                        "국가번호를 포함한 전화번호를 입력해주세요."
                );
            }

            return digits;
        }

        // 미국 테스트 번호 등 국제번호 숫자만 전달된 경우
        if (cleaned.matches("1\\d{10}")) {
            return cleaned;
        }

        throw new IllegalArgumentException(
                "지원하지 않는 전화번호 형식입니다. " +
                        "한국 번호는 010으로, " +
                        "해외 번호는 +국가번호 형식으로 입력해주세요."
        );
    }

    // Firebase 인증용 국제번호(E.164)로 변환
    public static String toFirebasePhoneNumber(
            String phoneNumber) {

        String normalized =
                normalizePhoneForStorage(phoneNumber);

        if (normalized.matches("010\\d{8}")) {
            return "+82" + normalized.substring(1);
        }

        return "+" + normalized;
    }

    // Firebase 번호와 입력 번호를 동일한 기준으로 비교
    public static boolean isSamePhoneNumber(
            String first,
            String second) {

        try {
            String normalizedFirst =
                    normalizePhoneForStorage(first);

            String normalizedSecond =
                    normalizePhoneForStorage(second);

            return normalizedFirst.equals(normalizedSecond);

        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // 사용자 기본 정보 및 개인정보 일괄 저장
    // users/{uid}
    // users/{uid}/private/info
    public Task<Void> saveUserInfo(
            String uid,
            User user,
            UserPrivate userPrivate) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(uid)) {
            return error("사용자 UID가 필요합니다.");
        }

        if (!uid.equals(currentUser.getUid())) {
            return error(
                    "로그인된 사용자와 UID가 일치하지 않습니다."
            );
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        // Firestore에 저장하기 전 역할 상수와 일치하는지 확인
        if (!isValidUserRole(user.role)) {
            return error("올바른 사용자 역할을 선택해주세요.");
        }

        if (user.user_id != null
                && !uid.equals(user.user_id)) {
            return error(
                    "회원정보의 UID가 일치하지 않습니다."
            );
        }

        if (!isMatchingEmail(currentUser, userPrivate)) {
            return error(
                    "계정 이메일과 회원정보 이메일이 다릅니다."
            );
        }

        try {
            validateRequiredConsents(userPrivate);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        // 계정에 휴대폰 인증이 연결되어 있어야 저장 가능
        String linkedPhone = currentUser.getPhoneNumber();

        if (isBlank(linkedPhone)) {
            return error(
                    "휴대폰 인증 연결이 완료되지 않았습니다."
            );
        }

        // 국제번호와 국내번호를 정규화하여 비교
        if (!isSamePhoneNumber(
                linkedPhone,
                userPrivate.phone)) {

            return error(
                    "인증된 전화번호와 회원정보가 다릅니다."
            );
        }

        // Firestore에는 숫자만 저장
        // 한국 번호는 01012345678 형식
        try {
            userPrivate.phone =
                    normalizePhoneForStorage(
                            linkedPhone
                    );

        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        // 첫 주소를 대표 주소로 지정하고 대표 좌표를 users.home_geo와 동기화
        try {
            syncPrimaryAddress(user, userPrivate);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        // 인증 계정의 이메일을 저장 형식의 기준으로 사용한다.
        userPrivate.email = currentUser.getEmail();

        WriteBatch batch = db.batch();

        batch.set(
                db.collection(FirestorePaths.USERS)
                        .document(uid),
                user
        );

        batch.set(
                FirestorePaths.privateInfo(db, uid),
                userPrivate
        );

        // 휴대폰 연결 직후 및 저장 재시도 시 최신 인증 정보를 사용한다.
        return currentUser.getIdToken(true)
                .onSuccessTask(token -> {
                    FirebaseUser activeUser = firebaseAuth.getCurrentUser();
                    if (activeUser == null || !uid.equals(activeUser.getUid())) {
                        return error("로그인 계정이 변경되었습니다.");
                    }
                    return batch.commit();
                });
    }

    // 기존 메서드 시그니처 유지
    // 휴대폰 인증 없이 가입을 완료하는 방식은 차단
    @Deprecated
    public Task<Void> registerAndSaveUserInfo(
            String email,
            String password,
            User user,
            UserPrivate userPrivate) {

        return error(
                "휴대폰 인증 정보가 필요합니다. " +
                        "registerWithVerifiedPhone()을 사용해주세요."
        );
    }

    // 팀원과 확정한 회원가입 흐름
    //
    // 1. 휴대폰 인증 정보 준비 (호출 전 완료)
    // 2. 이메일·비밀번호 계정 생성
    // 3. 휴대폰 인증 정보 연결
    // 4. Firestore 회원정보 및 약관 동의 일괄 저장
    // 5. (보호자) 아이 1명 등록 - 서버 registerChild, 원 미가입(3) 상태
    //
    // 연결 실패 시 새 계정 삭제 시도
    // Firestore 저장 실패 시 계정은 유지하여 재시도 가능
    //
    // 교사 가입용 (아이 없음). 기존 테스트 호환을 위해 보호자도 아이 없이 허용한다.
    public Task<Void> registerWithVerifiedPhone(
            String email,
            String password,
            PhoneAuthCredential phoneCredential,
            User user,
            UserPrivate userPrivate) {
        return registerInternal(email, password, phoneCredential,
                user, userPrivate, null, null, false);
    }

    // 회의 결정: 보호자 회원가입 = 회원정보 + 아이 1명 등록 (원 가입은 별도)
    // child: 이름·생년월일(yyyy-MM-dd)·성별(M/F, 선택), relation: 아이와의 관계 (예: "Mother")
    // 보호자는 child 필수, 교사는 5인자 버전을 쓴다
    //
    // 아이 생성은 보안 규칙상 서버(registerChild)에서만 가능해서 회원정보 저장 뒤에 따로 호출한다.
    // 아이 등록만 실패하면 SignupChildException이 나고, 계정·회원정보는 그대로 남는다.
    // → retrySignupChild(child, relation)로 아이 등록만 다시 시도 (여러 번 불러도 아이는 1명만 생긴다)
    public Task<Void> registerWithVerifiedPhone(
            String email,
            String password,
            PhoneAuthCredential phoneCredential,
            User user,
            UserPrivate userPrivate,
            Child child,
            String relation) {
        return registerInternal(email, password, phoneCredential,
                user, userPrivate, child, relation, true);
    }

    private Task<Void> registerInternal(
            String email,
            String password,
            PhoneAuthCredential phoneCredential,
            User user,
            UserPrivate userPrivate,
            Child child,
            String relation,
            boolean childRequired) {

        if (isBlank(email)) {
            return error("이메일을 입력해주세요.");
        }

        if (password == null || password.length() < 6) {
            return error(
                    "비밀번호는 6자 이상이어야 합니다."
            );
        }

        if (phoneCredential == null) {
            return error("휴대폰 인증 정보가 필요합니다.");
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        if (isBlank(user.name) || isBlank(user.role)) {
            return error(
                    "이름과 사용자 역할이 필요합니다."
            );
        }

        // 계정 생성 전에 유효한 역할인지 검사
        if (!isValidUserRole(user.role)) {
            return error("올바른 사용자 역할을 선택해주세요.");
        }

        // 계정 생성 전에 아이 정보 검사 (보호자는 아이 1명 필수, 교사는 아이 없음)
        boolean isParent = UserRole.PARENT.name().equals(user.role);
        if (child == null) {
            if (isParent && childRequired) {
                return error("보호자 회원가입에는 아이 정보가 필요합니다.");
            }
        } else {
            if (!isParent) {
                return error("보호자 계정만 아이를 등록할 수 있습니다.");
            }
            try {
                ChildRepository.validateNewChild(child, relation);
            } catch (IllegalArgumentException e) {
                return Tasks.forException(e);
            }
        }

        try {
            validateRequiredConsents(userPrivate);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        if (isBlank(userPrivate.email)
                || !email.trim().equalsIgnoreCase(
                userPrivate.email.trim())) {

            return error(
                    "이메일과 회원정보의 이메일이 다릅니다."
            );
        }

        // 계정 생성 전에 입력 전화번호 형식 확인
        // 잘못된 형식 때문에 불필요한 계정이 생기지 않게 함
        try {
            normalizePhoneForStorage(userPrivate.phone);

        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        // 계정 생성 전에 주소 형식을 검증해 불완전한 계정 생성을 방지
        try {
            syncPrimaryAddress(user, userPrivate);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        // 1. 이메일 계정 생성
        return register(email.trim(), password)
                .onSuccessTask(authResult -> {

                    FirebaseUser createdUser =
                            authResult.getUser();

                    if (createdUser == null) {
                        return error(
                                "생성된 계정을 확인할 수 없습니다."
                        );
                    }

                    // 2. 휴대폰 인증 정보 연결
                    return createdUser
                            .linkWithCredential(phoneCredential)
                            .continueWithTask(linkTask -> {

                                if (!linkTask.isSuccessful()) {

                                    Exception linkError =
                                            linkTask.getException();

                                    return deleteNewAccountAfterFailure(
                                            createdUser,
                                            "휴대폰 인증 연결에 실패했습니다.",
                                            linkError
                                    );
                                }

                                // 3. 연결된 전화번호 확인
                                AuthResult linkedResult =
                                        linkTask.getResult();

                                FirebaseUser linkedUser =
                                        linkedResult == null
                                                ? null
                                                : linkedResult.getUser();

                                if (linkedUser == null) {
                                    return error(
                                            "휴대폰 인증 연결 결과를 " +
                                                    "확인할 수 없습니다. " +
                                                    "계정 상태를 확인해주세요."
                                    );
                                }

                                String verifiedPhone =
                                        linkedUser.getPhoneNumber();

                                if (isBlank(verifiedPhone)) {
                                    return error(
                                            "연결된 전화번호를 확인할 수 없습니다. " +
                                                    "회원정보 저장을 다시 진행해야 합니다."
                                    );
                                }

                                // 정규화된 전화번호끼리 비교
                                if (!isSamePhoneNumber(
                                        verifiedPhone,
                                        userPrivate.phone)) {

                                    // 불일치 시 방금 만든 계정 정리
                                    // Firestore 회원정보는 아직 저장 전
                                    return deleteNewAccountAfterFailure(
                                            createdUser,
                                            "인증된 전화번호와 입력한 번호가 다릅니다.",
                                            null
                                    );
                                }

                                // 4. Firestore 저장
                                // saveUserInfo 내부에서 저장 형식을 통일
                                return saveUserInfo(
                                        createdUser.getUid(),
                                        user,
                                        userPrivate
                                ).continueWithTask(saveTask -> {

                                    if (!saveTask.isSuccessful()) {

                                        return Tasks.forException(
                                                new IllegalStateException(
                                                        "Firebase 계정과 휴대폰 연결은 " +
                                                                "완료됐지만 회원정보 저장에 실패했습니다. " +
                                                                "기존 계정을 유지하고 저장을 재시도해주세요.",
                                                        saveTask.getException()
                                                )
                                        );
                                    }

                                    // 계정 및 개인정보 저장 성공 후에만 푸시 토큰 등록
                                    registerPushTokenBestEffort(createdUser.getUid());

                                    if (child == null) {
                                        return Tasks.<Void>forResult(null);
                                    }

                                    // 5. 보호자: 아이 1명 등록 (서버)
                                    return registerSignupChild(child, relation);
                                });
                            });
                });
    }

    // 가입 과정에서 인증 연결 또는 번호 불일치 발생 시
    // 새로 생성한 계정만 삭제 시도
    private Task<Void> deleteNewAccountAfterFailure(
            FirebaseUser createdUser,
            String message,
            Exception originalError) {

        return createdUser.delete()
                .continueWithTask(deleteTask -> {

                    if (!deleteTask.isSuccessful()) {

                        IllegalStateException failure =
                                new IllegalStateException(
                                        message + " " +
                                                "생성된 계정 삭제도 실패했습니다. " +
                                                "계정 복구가 필요합니다.",
                                        originalError
                                );

                        if (deleteTask.getException() != null) {
                            failure.addSuppressed(
                                    deleteTask.getException()
                            );
                        }

                        return Tasks.forException(failure);
                    }

                    return Tasks.forException(
                            new IllegalStateException(
                                    message + " " +
                                            "생성된 계정은 삭제했습니다.",
                                    originalError
                            )
                    );
                });
    }

    // Firestore 저장 실패 시 기존 계정의 정보 다시 저장
    // 이메일 계정을 새로 만들지 않음
    public Task<Void> retrySaveCurrentUserInfo(
            User user,
            UserPrivate userPrivate) {
        return retrySaveCurrentUserInfo(user, userPrivate, null, null);
    }

    // 보호자 회원가입에서 회원정보 저장이 실패했을 때의 재시도. 아이도 같이 넘긴다
    // (회원정보는 저장됐고 아이 등록만 실패한 경우에는 retrySignupChild를 쓴다)
    public Task<Void> retrySaveCurrentUserInfo(
            User user,
            UserPrivate userPrivate,
            Child child,
            String relation) {

        FirebaseUser currentUser =
                firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        if (!isMatchingEmail(currentUser, userPrivate)) {
            return error(
                    "로그인 계정과 회원정보의 이메일이 다릅니다."
            );
        }

        if (user.user_id != null
                && !user.user_id.equals(
                currentUser.getUid())) {

            return error(
                    "회원정보 UID가 로그인 사용자와 다릅니다."
            );
        }

        return saveUserInfo(
                currentUser.getUid(),
                user,
                userPrivate
        ).onSuccessTask(unused -> {
            registerPushTokenBestEffort(currentUser.getUid());

            if (child == null) {
                return Tasks.<Void>forResult(null);
            }

            return registerSignupChild(child, relation);
        });
    }

    // 회원정보는 저장됐는데 아이 등록만 실패했을 때(SignupChildException) 아이 등록만 재시도
    public Task<Void> retrySignupChild(Child child, String relation) {
        return retrySignupChildWithId(child, relation)
                .onSuccessTask(id -> Tasks.<Void>forResult(null));
    }

    // 사진 저장 등 후속 처리에 필요한 서버 발급 아이 ID를 반환한다.
    public Task<String> retrySignupChildWithId(Child child, String relation) {
        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        try {
            ChildRepository.validateNewChild(child, relation);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        return registerSignupChildWithId(child, relation);
    }

    // 기존 회원가입 호출의 반환 타입은 유지한다.
    private Task<Void> registerSignupChild(Child child, String relation) {
        return registerSignupChildWithId(child, relation)
                .onSuccessTask(id -> Tasks.<Void>forResult(null));
    }

    // 같은 signup 요청 ID를 재사용하므로 아이가 중복 생성되지 않는다.
    private Task<String> registerSignupChildWithId(Child child, String relation) {
        return new ChildRepository()
                .addChild(child, relation, ChildRepository.SIGNUP_REQUEST_ID)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        return Tasks.forException(
                                new SignupChildException(task.getException())
                        );
                    }

                    return Tasks.forResult(task.getResult());
                });
    }

    // 회원가입에서 계정·회원정보는 저장됐고 아이 등록만 실패한 경우
    // 화면에서는 이 예외일 때 retrySignupChild(child, relation)를 부른다
    public static class SignupChildException extends IllegalStateException {
        public SignupChildException(Throwable cause) {
            super("회원정보는 저장됐지만 아이 등록에 실패했습니다. " +
                    "아이 등록을 다시 시도해주세요.", cause);
        }
    }

    // A2. 휴대폰 인증번호 발송
    public void sendPhoneVerificationCode(
            Activity activity,
            String phoneNumber,
            PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks) {

        if (activity == null) {
            throw new IllegalArgumentException(
                    "Activity가 필요합니다."
            );
        }

        if (isBlank(phoneNumber)) {
            throw new IllegalArgumentException(
                    "전화번호를 입력해주세요."
            );
        }

        if (callbacks == null) {
            throw new IllegalArgumentException(
                    "인증 결과 콜백이 필요합니다."
            );
        }

        // 010 번호를 +82 국제번호로 변환
        String firebasePhoneNumber =
                toFirebasePhoneNumber(phoneNumber);

        PhoneAuthOptions options =
                PhoneAuthOptions.newBuilder(firebaseAuth)
                        .setPhoneNumber(firebasePhoneNumber)
                        .setTimeout(60L, TimeUnit.SECONDS)
                        .setActivity(activity)
                        .setCallbacks(callbacks)
                        .build();

        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    // A3. 인증번호로 휴대폰 인증 정보 생성
    public PhoneAuthCredential createPhoneCredential(
            String verificationId,
            String verificationCode) {

        if (isBlank(verificationId)) {
            throw new IllegalArgumentException(
                    "휴대폰 인증 요청 정보가 없습니다."
            );
        }

        if (verificationCode == null
                || !verificationCode.matches("\\d{6}")) {

            throw new IllegalArgumentException(
                    "6자리 인증번호를 입력해주세요."
            );
        }

        return PhoneAuthProvider.getCredential(
                verificationId,
                verificationCode
        );
    }

    // 기존 이메일 계정에 휴대폰 인증 연결
    public Task<AuthResult> linkPhoneCredential(
            PhoneAuthCredential credential) {

        FirebaseUser currentUser =
                firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error(
                    "로그인된 사용자가 없습니다."
            );
        }

        if (credential == null) {
            return error(
                    "휴대폰 인증 정보가 없습니다."
            );
        }

        return currentUser.linkWithCredential(credential);
    }

    // 인증번호 확인 후 기존 계정에 연결
    public Task<AuthResult> verifyAndLinkPhone(
            String verificationId,
            String verificationCode) {

        FirebaseUser currentUser =
                firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error(
                    "로그인된 사용자가 없습니다."
            );
        }

        try {
            PhoneAuthCredential credential =
                    createPhoneCredential(
                            verificationId,
                            verificationCode
                    );

            return linkPhoneCredential(credential);

        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }
    }

    // 비밀번호 재설정 이메일 발송
    public Task<Void> sendPasswordResetEmail(
            String email) {

        if (isBlank(email)) {
            return error(
                    "이메일을 입력해주세요."
            );
        }

        return firebaseAuth.sendPasswordResetEmail(
                email.trim()
        );
    }

    // 현재 비밀번호 확인 후 새 비밀번호로 변경
    public Task<Void> changePassword(
            String currentPassword,
            String newPassword) {

        FirebaseUser currentUser =
                firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        String email = currentUser.getEmail();

        if (isBlank(email)) {
            return error(
                    "이메일 계정 정보를 확인할 수 없습니다."
            );
        }

        if (isBlank(currentPassword)) {
            return error(
                    "현재 비밀번호를 입력해주세요."
            );
        }

        if (newPassword == null
                || newPassword.length() < 6) {

            return error(
                    "새 비밀번호는 6자 이상이어야 합니다."
            );
        }

        AuthCredential credential =
                EmailAuthProvider.getCredential(
                        email,
                        currentPassword
                );

        return currentUser.reauthenticate(credential)
                .onSuccessTask(unused ->
                        currentUser.updatePassword(
                                newPassword
                        )
                );
    }

    // 회원가입 명세의 필수 동의 4종과 동의 기록 확인
    private void validateRequiredConsents(UserPrivate userPrivate) {
        if (userPrivate == null || userPrivate.consents == null) {
            throw new IllegalArgumentException("약관 동의 정보가 필요합니다.");
        }

        for (ConsentType type : ConsentType.values()) {
            UserPrivate.Consent consent = userPrivate.consents.get(type.name());
            if (consent == null) {
                throw new IllegalArgumentException(type.name() + " 동의 정보가 필요합니다.");
            }
            if (!consent.agreed) {
                throw new IllegalArgumentException(type.name() + " 필수 동의가 필요합니다.");
            }
            if (consent.responded_at == null) {
                throw new IllegalArgumentException(type.name() + " 동의 시각이 필요합니다.");
            }
            if (isBlank(consent.terms_version)) {
                throw new IllegalArgumentException(type.name() + " 약관 버전이 필요합니다.");
            }
        }
    }

    // 보호자는 첫 주소 필수, 교사는 주소 생략 가능. 주소가 있으면 대표 좌표 동기화
    private void syncPrimaryAddress(User user, UserPrivate userPrivate) {
        if (user == null || userPrivate == null) {
            throw new IllegalArgumentException("사용자 정보가 필요합니다.");
        }

        Map<String, UserPrivate.Address> addresses = userPrivate.addresses;
        if (addresses == null || addresses.isEmpty()) {
            if (UserRole.TEACHER.name().equals(user.role)) {
                user.home_geo = null;
                return;
            }
            throw new IllegalArgumentException("최초 주소를 입력해주세요.");
        }

        UserPrivate.Address primary = null;
        int primaryCount = 0;

        for (Map.Entry<String, UserPrivate.Address> entry : addresses.entrySet()) {
            String addressId = entry.getKey();
            UserPrivate.Address address = entry.getValue();

            if (isBlank(addressId) || addressId.contains(".")) {
                throw new IllegalArgumentException("주소 ID가 올바르지 않습니다.");
            }
            if (address == null) {
                throw new IllegalArgumentException("주소 정보가 필요합니다.");
            }
            if (isBlank(address.nickname) || address.nickname.length() > 20) {
                throw new IllegalArgumentException("주소 별칭은 1~20자여야 합니다.");
            }
            if (isBlank(address.road_address)) {
                throw new IllegalArgumentException("도로명 주소를 입력해주세요.");
            }
            if (address.geo == null) {
                throw new IllegalArgumentException("주소 좌표가 필요합니다.");
            }

            if (addresses.size() == 1) {
                // 회원가입 시 최초 주소는 항상 대표 주소
                address.is_primary = true;
            }

            if (address.is_primary) {
                primaryCount++;
                primary = address;
            }
        }

        if (primaryCount != 1 || primary == null) {
            throw new IllegalArgumentException("대표 주소는 반드시 하나만 지정해야 합니다.");
        }

        // users.home_geo는 대표 주소의 좌표와 항상 동일
        user.home_geo = primary.geo;
    }

    // 역할은 UserRole enum에 정의된 정확한 대문자 상수만 허용
    private boolean isValidUserRole(String role) {
        if (isBlank(role)) {
            return false;
        }

        try {
            UserRole.valueOf(role);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // 이메일 일치 여부 확인
    private boolean isMatchingEmail(
            FirebaseUser currentUser,
            UserPrivate userPrivate) {

        return currentUser != null
                && !isBlank(currentUser.getEmail())
                && userPrivate != null
                && !isBlank(userPrivate.email)
                && currentUser.getEmail().equalsIgnoreCase(
                userPrivate.email.trim()
        );
    }

    // 빈 문자열 검사
    private boolean isBlank(String value) {
        return value == null
                || value.trim().isEmpty();
    }

    // 푸시 토큰 등록 오류는 인증 성공/회원가입 성공에 영향을 주지 않음
    private void registerPushTokenBestEffort(String uid) {
        new PushTokenRepository(db)
                .registerCurrentToken(uid)
                .addOnFailureListener(e ->
                        Log.w("AuthRepository", "FCM 토큰 등록 실패", e)
                );
    }

    // 오류 반환
    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}