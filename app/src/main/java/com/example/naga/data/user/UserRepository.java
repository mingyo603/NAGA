package com.example.naga.data.user;

import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.Map;

public class UserRepository {

    private static final int DELETE_BATCH_SIZE = 100;

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public UserRepository() {
        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    // 현재 로그인한 사용자 UID 확인
    public String getCurrentUserId() {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return null;
        }

        return currentUser.getUid();
    }

    // 회원 기본 정보 조회
    // Firestore: users/{uid}
    public Task<User> getUser(String uid) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .get()
                .onSuccessTask(snapshot -> {

                    if (!snapshot.exists()) {
                        return Tasks.forException(
                                new IllegalStateException(
                                        "회원 정보를 찾을 수 없습니다."
                                )
                        );
                    }

                    User user = snapshot.toObject(User.class);

                    if (user == null) {
                        return Tasks.forException(
                                new IllegalStateException(
                                        "회원 정보를 불러올 수 없습니다."
                                )
                        );
                    }

                    return Tasks.forResult(user);
                });
    }

    // 현재 로그인한 회원 기본 정보 조회
    public Task<User> getCurrentUserInfo() {

        String uid = getCurrentUserId();

        if (uid == null) {
            return notLoggedInTask();
        }

        return getUser(uid);
    }

    // 회원 개인정보 조회
    // Firestore: users/{uid}/private/info
    public Task<UserPrivate> getUserPrivate(String uid) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        return FirestorePaths.privateInfo(db, uid)
                .get()
                .onSuccessTask(snapshot -> {

                    if (!snapshot.exists()) {
                        return Tasks.forException(
                                new IllegalStateException(
                                        "회원 개인정보를 찾을 수 없습니다."
                                )
                        );
                    }

                    UserPrivate userPrivate =
                            snapshot.toObject(UserPrivate.class);

                    if (userPrivate == null) {
                        return Tasks.forException(
                                new IllegalStateException(
                                        "회원 개인정보를 불러올 수 없습니다."
                                )
                        );
                    }

                    return Tasks.forResult(userPrivate);
                });
    }

    // 현재 로그인한 회원 개인정보 조회
    public Task<UserPrivate> getCurrentUserPrivate() {

        String uid = getCurrentUserId();

        if (uid == null) {
            return notLoggedInTask();
        }

        return getUserPrivate(uid);
    }

    // 회원 이름 수정
    public Task<Void> updateUserName(
            String uid,
            String name) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        if (name == null || name.trim().isEmpty()) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "이름을 입력해주세요."
                    )
            );
        }

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .update("name", name.trim());
    }

    // 회원 프로필 이미지 경로 수정
    public Task<Void> updateProfileImage(
            String uid,
            String profileImage) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        if (profileImage == null) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "프로필 이미지 정보가 필요합니다."
                    )
            );
        }

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .update("profile_img", profileImage);
    }

    // 기존 주소 수정 메서드 유지
    // Firestore: users/{uid}/private/info
    public Task<Void> updateAddress(
            String uid,
            String roadAddress,
            String detail) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        if (roadAddress == null ||
                roadAddress.trim().isEmpty()) {

            return Tasks.forException(
                    new IllegalArgumentException(
                            "도로명 주소를 입력해주세요."
                    )
            );
        }

        Map<String, Object> updates = new HashMap<>();

        updates.put(
                "address.road_address",
                roadAddress.trim()
        );

        updates.put(
                "address.detail",
                detail == null ? "" : detail.trim()
        );

        return FirestorePaths.privateInfo(db, uid)
                .update(updates);
    }

    // 집주소와 위치 좌표 일괄 수정
    // users/{uid}, users/{uid}/private/info
    public Task<Void> updateHomeAddress(
            String roadAddress,
            String detail,
            GeoPoint homeGeo) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return notLoggedInTask();
        }

        if (roadAddress == null ||
                roadAddress.trim().isEmpty()) {

            return Tasks.forException(
                    new IllegalArgumentException(
                            "도로명 주소를 입력해주세요."
                    )
            );
        }

        if (homeGeo == null) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "집 위치 좌표가 필요합니다."
                    )
            );
        }

        String uid = currentUser.getUid();

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS)
                        .document(uid);

        DocumentReference privateRef =
                FirestorePaths.privateInfo(db, uid);

        return userRef.get().onSuccessTask(userSnapshot -> {

            if (!userSnapshot.exists()) {
                return Tasks.forException(
                        new IllegalStateException(
                                "회원 정보를 찾을 수 없습니다."
                        )
                );
            }

            return privateRef.get()
                    .onSuccessTask(privateSnapshot -> {

                        if (!privateSnapshot.exists()) {
                            return Tasks.forException(
                                    new IllegalStateException(
                                            "회원 개인정보를 찾을 수 없습니다."
                                    )
                            );
                        }

                        WriteBatch batch = db.batch();

                        batch.update(
                                userRef,
                                "home_geo",
                                homeGeo
                        );

                        Map<String, Object> addressUpdates =
                                new HashMap<>();

                        addressUpdates.put(
                                "address.road_address",
                                roadAddress.trim()
                        );

                        addressUpdates.put(
                                "address.detail",
                                detail == null ? "" : detail.trim()
                        );

                        batch.update(
                                privateRef,
                                addressUpdates
                        );

                        return batch.commit();
                    });
        });
    }

    // 내 정보 수정
    // 이름, 프로필 사진, 인증된 전화번호 일괄 수정
    public Task<Void> updateMyInfo(
            String name,
            String profileImage,
            String phoneNumber) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return notLoggedInTask();
        }

        if (name == null || name.trim().isEmpty()) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "이름을 입력해주세요."
                    )
            );
        }

        if (profileImage == null) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "프로필 이미지 정보가 필요합니다."
                    )
            );
        }

        if (phoneNumber == null ||
                phoneNumber.trim().isEmpty()) {

            return Tasks.forException(
                    new IllegalArgumentException(
                            "전화번호가 필요합니다."
                    )
            );
        }

        String verifiedPhone = currentUser.getPhoneNumber();

        // Firebase의 국제번호와 사용자 입력번호를 같은 형식으로 비교
        if (!AuthRepository.isSamePhoneNumber(
                verifiedPhone, phoneNumber)) {

            return Tasks.forException(
                    new IllegalStateException(
                            "전화번호 인증을 먼저 완료해주세요."
                    )
            );
        }

        // Firestore에는 숫자만 저장 (한국 번호는 010으로 시작)
        final String normalizedPhone;
        try {
            normalizedPhone = AuthRepository.normalizePhoneForStorage(
                    verifiedPhone
            );
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        String uid = currentUser.getUid();

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS)
                        .document(uid);

        DocumentReference privateRef =
                FirestorePaths.privateInfo(db, uid);

        WriteBatch batch = db.batch();

        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("name", name.trim());
        userUpdates.put("profile_img", profileImage.trim());

        Map<String, Object> privateUpdates = new HashMap<>();
        privateUpdates.put("phone", normalizedPhone);

        batch.update(userRef, userUpdates);
        batch.update(privateRef, privateUpdates);

        return batch.commit();
    }

    // 회원 알림 설정 수정
    public Task<Void> updateNotificationSettings(
            String uid,
            Map<String, Boolean> notificationSettings) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        if (notificationSettings == null) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "알림 설정 정보가 필요합니다."
                    )
            );
        }

        Map<String, Object> updates = new HashMap<>();

        updates.put(
                "notification_settings",
                notificationSettings
        );

        return FirestorePaths.privateInfo(db, uid)
                .update(updates);
    }

    // 대리 하원 요청 수락 여부 수정
    public Task<Void> updateAcceptsRequests(
            String uid,
            boolean acceptsRequests) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .update(
                        "accepts_requests",
                        acceptsRequests
                );
    }

    // 회원 기본 정보 일부 수정
    // 허용된 필드만 변경 가능
    public Task<Void> updateUserFields(
            String uid,
            Map<String, Object> fields) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }

        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }

        if (fields == null || fields.isEmpty()) {
            return Tasks.forException(
                    new IllegalArgumentException(
                            "수정할 회원 정보가 없습니다."
                    )
            );
        }

        // 역할 및 소속 기관 등 중요 필드는
        // 임의로 수정할 수 없도록 제한
        for (String field : fields.keySet()) {

            if (!"name".equals(field)
                    && !"profile_img".equals(field)
                    && !"accepts_requests".equals(field)) {

                return Tasks.forException(
                        new IllegalArgumentException(
                                "수정할 수 없는 회원 정보가 포함되어 있습니다."
                        )
                );
            }
        }

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .update(fields);
    }

    // 회원 탈퇴
    // 현재 비밀번호 재인증 후 하위 문서와 Auth 계정 삭제
    // 주의: 삭제 중 실패 시 일부 데이터만 삭제될 수 있음
    // 실제 서비스에 연결하기 전에 별도 검증 필요
    public Task<Void> deleteCurrentAccount(
            String currentPassword) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return notLoggedInTask();
        }

        String email = currentUser.getEmail();

        if (email == null || email.trim().isEmpty()) {
            return Tasks.forException(
                    new IllegalStateException(
                            "이메일 계정 정보를 확인할 수 없습니다."
                    )
            );
        }

        if (currentPassword == null ||
                currentPassword.isEmpty()) {

            return Tasks.forException(
                    new IllegalArgumentException(
                            "현재 비밀번호를 입력해주세요."
                    )
            );
        }

        AuthCredential credential =
                EmailAuthProvider.getCredential(
                        email,
                        currentPassword
                );

        String uid = currentUser.getUid();

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS)
                        .document(uid);

        CollectionReference privateCollection =
                userRef.collection(FirestorePaths.PRIVATE);

        CollectionReference notificationCollection =
                userRef.collection(FirestorePaths.NOTIFICATIONS);

        return currentUser.reauthenticate(credential)
                .onSuccessTask(unused ->
                        deleteCollectionDocuments(
                                privateCollection
                        )
                )
                .onSuccessTask(unused ->
                        deleteCollectionDocuments(
                                notificationCollection
                        )
                )
                .onSuccessTask(unused ->
                        userRef.delete()
                )
                .onSuccessTask(unused ->
                        currentUser.delete()
                );
    }

    // 하위 컬렉션 문서 나누어 삭제
    private Task<Void> deleteCollectionDocuments(
            CollectionReference collection) {

        return collection.limit(DELETE_BATCH_SIZE)
                .get()
                .onSuccessTask(querySnapshot -> {

                    if (querySnapshot.isEmpty()) {
                        return Tasks.forResult(null);
                    }

                    WriteBatch batch = db.batch();

                    for (DocumentSnapshot snapshot
                            : querySnapshot.getDocuments()) {

                        batch.delete(snapshot.getReference());
                    }

                    return batch.commit()
                            .onSuccessTask(unused ->
                                    deleteCollectionDocuments(
                                            collection
                                    )
                            );
                });
    }

    // 로그인한 사용자와 요청 UID가 일치하는지 확인
    private boolean isCurrentUser(String uid) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        return currentUser != null
                && uid != null
                && currentUser.getUid().equals(uid);
    }

    // UID 입력값 확인
    private boolean isInvalidUid(String uid) {
        return uid == null || uid.trim().isEmpty();
    }

    // UID가 없는 경우
    private <T> Task<T> invalidUidTask() {
        return Tasks.forException(
                new IllegalArgumentException(
                        "사용자 UID가 필요합니다."
                )
        );
    }

    // 로그인하지 않은 경우
    private <T> Task<T> notLoggedInTask() {
        return Tasks.forException(
                new IllegalStateException(
                        "로그인된 사용자가 없습니다."
                )
        );
    }

    // 본인이 아닌 사용자 정보에 접근한 경우
    private <T> Task<T> accessDeniedTask() {
        return Tasks.forException(
                new SecurityException(
                        "본인의 회원정보만 조회하거나 수정할 수 있습니다."
                )
        );
    }
}
