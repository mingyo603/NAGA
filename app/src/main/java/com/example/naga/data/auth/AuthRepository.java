package com.example.naga.data.auth;

import android.app.Activity;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;

import com.google.android.gms.tasks.Task;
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

import java.util.concurrent.TimeUnit;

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

    // 로그아웃
    public void logout() {
        firebaseAuth.signOut();
    }

    // 이메일과 비밀번호로 로그인
    public Task<AuthResult> login(String email, String password) {
        return firebaseAuth.signInWithEmailAndPassword(
                email, password
        );
    }

    // 이메일과 비밀번호로 Firebase 계정 생성
    // 단독 호출 시 Firestore 회원정보는 저장되지 않음
    public Task<AuthResult> register(String email, String password) {
        return firebaseAuth.createUserWithEmailAndPassword(
                email, password
        );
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
            return error("로그인된 사용자와 UID가 일치하지 않습니다.");
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        if (user.user_id != null
                && !uid.equals(user.user_id)) {
            return error("회원정보의 UID가 일치하지 않습니다.");
        }

        if (!isMatchingEmail(currentUser, userPrivate)) {
            return error("계정 이메일과 회원정보 이메일이 다릅니다.");
        }

        if (userPrivate.consents == null
                || userPrivate.consents.isEmpty()) {
            return error("약관 동의 정보가 필요합니다.");
        }

        // 계정에 휴대폰 인증이 연결되어 있어야 저장 가능
        String linkedPhone = currentUser.getPhoneNumber();

        if (isBlank(linkedPhone)) {
            return error("휴대폰 인증 연결이 완료되지 않았습니다.");
        }

        if (!linkedPhone.equals(userPrivate.phone)) {
            return error("인증된 전화번호와 회원정보가 다릅니다.");
        }

        WriteBatch batch = db.batch();

        batch.set(
                db.collection(FirestorePaths.USERS).document(uid),
                user
        );

        batch.set(
                FirestorePaths.privateInfo(db, uid),
                userPrivate
        );

        return batch.commit();
    }

    // 기존 메서드 시그니처 유지
    // 휴대폰 인증 없이 가입을 완료하는 기존 방식은 차단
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
    //
    // 연결 실패 시 새 계정 삭제 시도
    // Firestore 저장 실패 시 계정은 유지하여 재시도 가능
    public Task<Void> registerWithVerifiedPhone(
            String email,
            String password,
            PhoneAuthCredential phoneCredential,
            User user,
            UserPrivate userPrivate) {

        if (isBlank(email)) {
            return error("이메일을 입력해주세요.");
        }

        if (password == null || password.length() < 6) {
            return error("비밀번호는 6자 이상이어야 합니다.");
        }

        if (phoneCredential == null) {
            return error("휴대폰 인증 정보가 필요합니다.");
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        if (isBlank(user.name) || isBlank(user.role)) {
            return error("이름과 사용자 역할이 필요합니다.");
        }

        if (userPrivate.consents == null
                || userPrivate.consents.isEmpty()) {
            return error("약관 동의 정보가 필요합니다.");
        }

        if (!email.trim().equalsIgnoreCase(userPrivate.email)) {
            return error("이메일과 회원정보의 이메일이 다릅니다.");
        }

        // 1. 이메일 계정 생성
        return register(email.trim(), password)
                .onSuccessTask(authResult -> {

                    FirebaseUser createdUser = authResult.getUser();

                    if (createdUser == null) {
                        return error("생성된 계정을 확인할 수 없습니다.");
                    }

                    // 2. 휴대폰 인증 연결
                    return createdUser
                            .linkWithCredential(phoneCredential)
                            .continueWithTask(linkTask -> {

                                if (!linkTask.isSuccessful()) {

                                    Exception linkError =
                                            linkTask.getException();

                                    // 연결 실패 시 방금 만든 계정 삭제
                                    return createdUser.delete()
                                            .continueWithTask(deleteTask -> {

                                                if (!deleteTask.isSuccessful()) {

                                                    IllegalStateException failure =
                                                            new IllegalStateException(
                                                                    "휴대폰 인증 연결에 실패했고 " +
                                                                            "생성된 계정 삭제도 실패했습니다. " +
                                                                            "계정 복구가 필요합니다.",
                                                                    linkError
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
                                                                "휴대폰 인증 연결에 실패했습니다. " +
                                                                        "생성된 계정은 삭제했습니다.",
                                                                linkError
                                                        )
                                                );
                                            });
                                }

                                // 3. 연결된 계정의 전화번호 확인
                                AuthResult linkedResult = linkTask.getResult();

                                FirebaseUser linkedUser =
                                        linkedResult == null
                                                ? null
                                                : linkedResult.getUser();

                                if (linkedUser == null) {
                                    return error(
                                            "휴대폰 인증 연결 결과를 확인할 수 없습니다. " +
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

                                if (!verifiedPhone.equals(userPrivate.phone)) {
                                    return error(
                                            "인증된 전화번호와 입력한 번호가 다릅니다. " +
                                                    "회원정보를 확인해주세요."
                                    );
                                }

                                // 4. Firestore 저장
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

                                    return Tasks.forResult(null);
                                });
                            });
                });
    }

    // Firestore 저장 실패 시 기존 계정의 정보 다시 저장
    // 이메일 계정을 새로 만들지 않음
    public Task<Void> retrySaveCurrentUserInfo(
            User user,
            UserPrivate userPrivate) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (user == null || userPrivate == null) {
            return error("사용자 정보가 필요합니다.");
        }

        if (!isMatchingEmail(currentUser, userPrivate)) {
            return error("로그인 계정과 회원정보의 이메일이 다릅니다.");
        }

        if (user.user_id != null
                && !user.user_id.equals(currentUser.getUid())) {
            return error("회원정보 UID가 로그인 사용자와 다릅니다.");
        }

        return saveUserInfo(
                currentUser.getUid(),
                user,
                userPrivate
        );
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

        PhoneAuthOptions options =
                PhoneAuthOptions.newBuilder(firebaseAuth)
                        .setPhoneNumber(phoneNumber.trim())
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

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인된 사용자가 없습니다.");
        }

        if (credential == null) {
            return error("휴대폰 인증 정보가 없습니다.");
        }

        return currentUser.linkWithCredential(credential);
    }

    // 인증번호 확인 후 기존 계정에 연결
    public Task<AuthResult> verifyAndLinkPhone(
            String verificationId,
            String verificationCode) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인된 사용자가 없습니다.");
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
    public Task<Void> sendPasswordResetEmail(String email) {

        if (isBlank(email)) {
            return error("이메일을 입력해주세요.");
        }

        return firebaseAuth.sendPasswordResetEmail(
                email.trim()
        );
    }

    // 현재 비밀번호 확인 후 새 비밀번호로 변경
    public Task<Void> changePassword(
            String currentPassword,
            String newPassword) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        String email = currentUser.getEmail();

        if (isBlank(email)) {
            return error("이메일 계정 정보를 확인할 수 없습니다.");
        }

        if (isBlank(currentPassword)) {
            return error("현재 비밀번호를 입력해주세요.");
        }

        if (newPassword == null || newPassword.length() < 6) {
            return error("새 비밀번호는 6자 이상이어야 합니다.");
        }

        AuthCredential credential =
                EmailAuthProvider.getCredential(
                        email,
                        currentPassword
                );

        return currentUser.reauthenticate(credential)
                .onSuccessTask(unused ->
                        currentUser.updatePassword(newPassword)
                );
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
        return value == null || value.trim().isEmpty();
    }

    // 오류 반환
    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}
