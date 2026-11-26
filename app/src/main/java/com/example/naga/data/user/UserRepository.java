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
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.UUID;
import java.util.Map;

public class UserRepository {

    private static final int DELETE_BATCH_SIZE = 100;

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public UserRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance());
    }

    // Allows integration tests to supply isolated local Firebase instances.
    public UserRepository(FirebaseAuth firebaseAuth, FirebaseFirestore db) {
        this.firebaseAuth = firebaseAuth;
        this.db = db;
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

    // 주소 목록은 users/{uid}/private/info 의 addresses Map에 저장한다.
    // Firestore의 필드 경로 문제가 없도록 addressId는 UUID로 생성한다.
    // 사용자 문서의 home_geo는 항상 대표 주소의 좌표와 동기화한다.

    // 주소 추가: 첫 번째 주소만 대표 주소로 자동 설정
    // 반환값: 새 주소 ID
    public Task<String> addAddress(
            String uid,
            String nickname,
            String roadAddress,
            String detail,
            GeoPoint geo) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }
        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }
        if (isBlank(nickname) || isBlank(roadAddress) || geo == null) {
            return error("주소 별칭, 도로명 주소, 좌표가 필요합니다.");
        }
        if (nickname.trim().length() > 20) {
            return error("주소 별칭은 20자 이내로 입력해주세요.");
        }

        String addressId = UUID.randomUUID().toString();
        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);

        return db.runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            UserPrivate userPrivate = privateSnapshot.toObject(UserPrivate.class);
            Map<String, UserPrivate.Address> addresses = copyAddresses(userPrivate);
            String currentPrimary = findPrimaryAddressId(addresses);
            boolean isFirst = addresses.isEmpty();
            if (!isFirst && currentPrimary == null) {
                throw new IllegalStateException("대표 주소가 지정되어 있지 않습니다.");
            }

            UserPrivate.Address address = newAddress(
                    nickname, roadAddress, detail, geo, isFirst);
            addresses.put(addressId, address);
            updateAddressMap(transaction, privateRef, addresses);
            if (isFirst) {
                transaction.update(userRef, "home_geo", geo);
            }
            return addressId;
        });
    }

    // 주소 ID를 지정해 주소 수정; 대표 주소의 좌표 변경 시 home_geo도 변경
    public Task<Void> updateAddress(
            String uid,
            String addressId,
            String nickname,
            String roadAddress,
            String detail,
            GeoPoint geo) {

        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }
        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }
        if (isBlank(addressId) || isBlank(nickname)
                || isBlank(roadAddress) || geo == null) {
            return error("주소 ID, 별칭, 도로명 주소, 좌표가 필요합니다.");
        }
        if (nickname.trim().length() > 20) {
            return error("주소 별칭은 20자 이내로 입력해주세요.");
        }

        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);

        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            Map<String, UserPrivate.Address> addresses =
                    copyAddresses(privateSnapshot.toObject(UserPrivate.class));
            UserPrivate.Address oldAddress = addresses.get(addressId);
            if (oldAddress == null) {
                throw new IllegalStateException("수정할 주소를 찾을 수 없습니다.");
            }
            // 변경 전 대표 주소 상태를 검증한다.
            String primaryId = findPrimaryAddressId(addresses);
            if (primaryId == null) {
                throw new IllegalStateException("대표 주소가 지정되어 있지 않습니다.");
            }
            boolean isPrimary = addressId.equals(primaryId);
            addresses.put(addressId, newAddress(
                    nickname, roadAddress, detail, geo, isPrimary));
            updateAddressMap(transaction, privateRef, addresses);
            if (isPrimary) {
                transaction.update(userRef, "home_geo", geo);
            }
            return null;
        });
    }

    // 대표 주소 변경: 변경 전 대표 주소를 false, 새 대표 주소를 true로 설정
    public Task<Void> setPrimaryAddress(String uid, String addressId) {
        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }
        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }
        if (isBlank(addressId)) {
            return error("대표 주소로 설정할 주소 ID가 필요합니다.");
        }

        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);

        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            Map<String, UserPrivate.Address> addresses =
                    copyAddresses(privateSnapshot.toObject(UserPrivate.class));
            UserPrivate.Address nextPrimary = addresses.get(addressId);
            if (nextPrimary == null || nextPrimary.geo == null) {
                throw new IllegalStateException("대표 주소로 설정할 주소가 없습니다.");
            }
            // 손상된 다중 대표 상태는 조용히 덮어쓰지 않고 오류로 알린다.
            findPrimaryAddressId(addresses);
            for (Map.Entry<String, UserPrivate.Address> entry : addresses.entrySet()) {
                entry.getValue().is_primary = addressId.equals(entry.getKey());
            }
            updateAddressMap(transaction, privateRef, addresses);
            transaction.update(userRef, "home_geo", nextPrimary.geo);
            return null;
        });
    }

    // 주소 삭제: 대표 주소 또는 마지막 주소는 삭제 불가
    public Task<Void> deleteAddress(String uid, String addressId) {
        if (isInvalidUid(uid)) {
            return invalidUidTask();
        }
        if (!isCurrentUser(uid)) {
            return accessDeniedTask();
        }
        if (isBlank(addressId)) {
            return error("삭제할 주소 ID가 필요합니다.");
        }

        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);
        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            Map<String, UserPrivate.Address> addresses =
                    copyAddresses(privateSnapshot.toObject(UserPrivate.class));
            UserPrivate.Address address = addresses.get(addressId);
            if (address == null) {
                throw new IllegalStateException("삭제할 주소를 찾을 수 없습니다.");
            }
            if (addresses.size() <= 1) {
                throw new IllegalStateException("마지막 남은 주소는 삭제할 수 없습니다.");
            }
            String primaryId = findPrimaryAddressId(addresses);
            if (primaryId == null) {
                throw new IllegalStateException("대표 주소가 지정되어 있지 않습니다.");
            }
            if (addressId.equals(primaryId)) {
                throw new IllegalStateException("대표 주소는 삭제할 수 없습니다.");
            }
            addresses.remove(addressId);
            updateAddressMap(transaction, privateRef, addresses);
            return null;
        });
    }

    // 이전 3인자 API 호환: 기존 대표 주소의 별칭과 좌표는 유지
    // 신규 화면에서는 6인자 updateAddress()를 사용한다.
    @Deprecated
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
        if (isBlank(roadAddress)) {
            return error("도로명 주소를 입력해주세요.");
        }

        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);
        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            Map<String, UserPrivate.Address> addresses =
                    copyAddresses(privateSnapshot.toObject(UserPrivate.class));
            String primaryId = findPrimaryAddressId(addresses);
            if (primaryId == null) {
                throw new IllegalStateException("수정할 대표 주소가 없습니다.");
            }
            UserPrivate.Address primary = addresses.get(primaryId);
            primary.road_address = roadAddress.trim();
            primary.detail = normalizeDetail(detail);
            updateAddressMap(transaction, privateRef, addresses);
            return null;
        });
    }

    // 기존 홈 주소 API 호환: 대표 주소를 수정하거나 첫 주소를 생성
    public Task<Void> updateHomeAddress(
            String roadAddress,
            String detail,
            GeoPoint homeGeo) {
        String uid = getCurrentUserId();
        if (uid == null) {
            return notLoggedInTask();
        }
        if (isBlank(roadAddress) || homeGeo == null) {
            return error("도로명 주소와 위치 좌표가 필요합니다.");
        }

        DocumentReference userRef = userDocument(uid);
        DocumentReference privateRef = FirestorePaths.privateInfo(db, uid);
        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot userSnapshot = transaction.get(userRef);
            DocumentSnapshot privateSnapshot = transaction.get(privateRef);
            requireExistingDocuments(userSnapshot, privateSnapshot);
            Map<String, UserPrivate.Address> addresses =
                    copyAddresses(privateSnapshot.toObject(UserPrivate.class));
            String primaryId = findPrimaryAddressId(addresses);
            if (primaryId == null && !addresses.isEmpty()) {
                throw new IllegalStateException("대표 주소가 지정되어 있지 않습니다.");
            }
            if (primaryId == null) {
                primaryId = UUID.randomUUID().toString();
                addresses.put(primaryId, newAddress(
                        "집", roadAddress, detail, homeGeo, true));
            } else {
                UserPrivate.Address primary = addresses.get(primaryId);
                primary.road_address = roadAddress.trim();
                primary.detail = normalizeDetail(detail);
                primary.geo = homeGeo;
            }
            updateAddressMap(transaction, privateRef, addresses);
            transaction.update(userRef, "home_geo", homeGeo);
            return null;
        });
    }

    // 주소 데이터 공통 처리
    private DocumentReference userDocument(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid);
    }

    private UserPrivate.Address newAddress(
            String nickname, String roadAddress, String detail,
            GeoPoint geo, boolean isPrimary) {
        UserPrivate.Address address = new UserPrivate.Address();
        address.nickname = nickname.trim();
        address.road_address = roadAddress.trim();
        address.detail = normalizeDetail(detail);
        address.geo = geo;
        address.is_primary = isPrimary;
        return address;
    }

    private String normalizeDetail(String detail) {
        return detail == null ? null : detail.trim();
    }

    private boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }

    private void requireExistingDocuments(
            DocumentSnapshot userSnapshot, DocumentSnapshot privateSnapshot) {
        if (!userSnapshot.exists()) {
            throw new IllegalStateException("회원 정보를 찾을 수 없습니다.");
        }
        if (!privateSnapshot.exists()) {
            throw new IllegalStateException("회원 개인정보를 찾을 수 없습니다.");
        }
    }

    private Map<String, UserPrivate.Address> copyAddresses(UserPrivate userPrivate) {
        Map<String, UserPrivate.Address> addresses = new HashMap<>();
        if (userPrivate != null && userPrivate.addresses != null) {
            addresses.putAll(userPrivate.addresses);
        }
        for (UserPrivate.Address address : addresses.values()) {
            if (address == null) {
                throw new IllegalStateException("잘못된 주소 데이터가 포함되어 있습니다.");
            }
        }
        return addresses;
    }

    // 대표 주소가 둘 이상이면 데이터 손상으로 취급
    private String findPrimaryAddressId(Map<String, UserPrivate.Address> addresses) {
        String primaryId = null;
        for (Map.Entry<String, UserPrivate.Address> entry : addresses.entrySet()) {
            if (entry.getValue().is_primary) {
                if (primaryId != null) {
                    throw new IllegalStateException("대표 주소가 중복되어 있습니다.");
                }
                primaryId = entry.getKey();
            }
        }
        return primaryId;
    }

    private void updateAddressMap(
            com.google.firebase.firestore.Transaction transaction,
            DocumentReference privateRef,
            Map<String, UserPrivate.Address> addresses) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("addresses", addresses);
        // 더 이상 사용하지 않는 단일 주소 필드 정리
        updates.put("address", FieldValue.delete());
        transaction.update(privateRef, updates);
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

    private <T> Task<T> error(String message) {
        return Tasks.forException(new IllegalArgumentException(message));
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
