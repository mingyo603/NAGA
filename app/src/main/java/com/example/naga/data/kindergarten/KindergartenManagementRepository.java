package com.example.naga.data.kindergarten;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.GeoPoint;

import java.security.SecureRandom;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * 원 생성 및 초대코드 관리.
 *
 * 회원가입(AuthRepository)과 별도로 실행한다.
 *
 * 원 생성:
 * 1. 교사 계정 확인
 * 2. 6자리 초대코드 생성 및 중복 조회
 * 3. Firestore 트랜잭션에서 users.kg_id 재확인
 * 4. 원 생성과 users.kg_id 변경을 원자적으로 처리
 *
 * 동일 교사의 동시 원 생성 요청은 트랜잭션으로 방지한다.
 */
public class KindergartenManagementRepository {

    // 초대코드 유효기간: 7일
    private static final long INVITE_VALIDITY_MS =
            7L * 24L * 60L * 60L * 1000L;

    // 초대코드 충돌 시 최대 재시도 횟수
    private static final int MAX_CODE_ATTEMPTS = 15;

    private final FirebaseAuth auth;
    private final FirebaseFirestore db;
    private final SecureRandom secureRandom;

    public KindergartenManagementRepository() {
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        secureRandom = new SecureRandom();
    }

    private CollectionReference kindergartens() {
        return db.collection(FirestorePaths.KINDERGARTENS);
    }

    private DocumentReference userRef(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid);
    }

    /**
     * 새 원 만들기.
     *
     * 교사 계정만 호출할 수 있다.
     * 이미 다른 원에 소속된 교사는 생성할 수 없다.
     *
     * 동시 요청이 발생하더라도 트랜잭션 안에서
     * users.kg_id를 다시 확인해 중복 생성을 방지한다.
     *
     * @return 생성된 원의 kgId
     */
    public Task<String> createKindergarten(
            String name,
            String address,
            GeoPoint geo) {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(name)) {
            return error("원 이름을 입력해주세요.");
        }

        if (isBlank(address)) {
            return error("원 주소를 입력해주세요.");
        }

        if (geo == null) {
            return error("원의 위치 좌표가 필요합니다.");
        }

        String uid = currentUser.getUid();
        String cleanName = name.trim();
        String cleanAddress = address.trim();

        // 빠른 사전 검증.
        // 최종 소속 여부는 아래 트랜잭션에서 다시 확인한다.
        return userRef(uid).get()
                .onSuccessTask(snapshot -> {

                    User user = snapshot.toObject(User.class);

                    if (user == null) {
                        return error("회원정보를 찾을 수 없습니다.");
                    }

                    if (!UserRole.TEACHER.name().equals(user.role)) {
                        return error("교사 계정만 원을 만들 수 있습니다.");
                    }

                    if (!isBlank(user.kg_id)) {
                        return error("이미 소속된 원이 있습니다.");
                    }

                    return generateAvailableCode(MAX_CODE_ATTEMPTS)
                            .onSuccessTask(inviteCode ->
                                    saveNewKindergarten(
                                            uid,
                                            cleanName,
                                            cleanAddress,
                                            geo,
                                            inviteCode
                                    )
                            );
                });
    }

    /**
     * 원 생성 및 사용자 소속 연결.
     *
     * 기존 WriteBatch 방식 대신 Firestore 트랜잭션 사용.
     *
     * users/{uid}를 트랜잭션 안에서 읽고,
     * 교사 역할 및 기존 원 소속 여부를 확인한 뒤,
     * 다음 두 작업을 원자적으로 처리한다.
     *
     * - kindergartens/{kgId} 생성
     * - users/{uid}.kg_id 갱신
     *
     * 같은 사용자의 동시 생성 요청이 발생하면
     * 사용자 문서의 변경을 감지해 트랜잭션이 재시도된다.
     * 재시도 시 kg_id가 이미 설정되어 있으면 생성하지 않는다.
     */
    private Task<String> saveNewKindergarten(
            String uid,
            String name,
            String address,
            GeoPoint geo,
            String inviteCode) {

        // 문서 ID는 트랜잭션 실행 전에 생성한다.
        // 트랜잭션이 재시도되어도 동일한 ID를 사용한다.
        DocumentReference kgRef = kindergartens().document();
        DocumentReference userDocument = userRef(uid);

        return db.runTransaction(tx -> {

            // 모든 읽기 작업은 쓰기 작업보다 먼저 수행한다.
            DocumentSnapshot userSnapshot = tx.get(userDocument);

            User user = userSnapshot.toObject(User.class);

            if (user == null) {
                throw failure("회원정보를 찾을 수 없습니다.");
            }

            if (!UserRole.TEACHER.name().equals(user.role)) {
                throw failure("교사 계정만 원을 만들 수 있습니다.");
            }

            if (!isBlank(user.kg_id)) {
                throw failure("이미 소속된 원이 있습니다.");
            }

            Timestamp expiresAt = new Timestamp(
                    new Date(
                            System.currentTimeMillis()
                                    + INVITE_VALIDITY_MS
                    )
            );

            Map<String, Object> kgData = new HashMap<>();

            kgData.put("name", name);
            kgData.put("address", address);
            kgData.put("geo", geo);
            kgData.put("invite_code", inviteCode);
            kgData.put("invite_code_expires_at", expiresAt);

            // 원 생성과 사용자 소속 연결을 함께 커밋한다.
            tx.set(kgRef, kgData);

            tx.update(
                    userDocument,
                    "kg_id",
                    kgRef.getId()
            );

            return kgRef.getId();
        });
    }

    /**
     * 소속 원의 초대코드 재발급.
     *
     * 기존 코드를 새 6자리 코드로 변경하고
     * 유효기간도 다시 설정한다.
     *
     * @return 새 초대코드
     */
    public Task<String> regenerateInviteCode() {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        String uid = currentUser.getUid();

        return userRef(uid).get()
                .onSuccessTask(userSnapshot -> {

                    User user = userSnapshot.toObject(User.class);

                    if (user == null) {
                        return error("회원정보를 찾을 수 없습니다.");
                    }

                    if (!UserRole.TEACHER.name().equals(user.role)) {
                        return error("교사 계정만 초대코드를 재발급할 수 있습니다.");
                    }

                    if (isBlank(user.kg_id)) {
                        return error("소속된 원이 없습니다.");
                    }

                    String kgId = user.kg_id;

                    DocumentReference kgRef =
                            kindergartens().document(kgId);

                    return kgRef.get()
                            .onSuccessTask(kgSnapshot -> {

                                if (!kgSnapshot.exists()) {
                                    return error("원 정보를 찾을 수 없습니다.");
                                }

                                return generateAvailableCode(
                                        MAX_CODE_ATTEMPTS
                                ).onSuccessTask(newCode ->
                                        updateInviteCode(
                                                kgId,
                                                uid,
                                                newCode
                                        )
                                );
                            });
                });
    }

    /**
     * 초대코드 갱신 전 교사 소속과 원 존재 여부를 재확인한다.
     */
    private Task<String> updateInviteCode(
            String kgId,
            String uid,
            String newCode) {

        DocumentReference userDocument = userRef(uid);
        DocumentReference kgDocument =
                kindergartens().document(kgId);

        Timestamp expiresAt = new Timestamp(
                new Date(
                        System.currentTimeMillis()
                                + INVITE_VALIDITY_MS
                )
        );

        return db.runTransaction(tx -> {

            // 읽기 작업
            DocumentSnapshot userSnapshot =
                    tx.get(userDocument);

            DocumentSnapshot kgSnapshot =
                    tx.get(kgDocument);

            User user = userSnapshot.toObject(User.class);

            if (user == null
                    || !UserRole.TEACHER.name().equals(user.role)
                    || !kgId.equals(user.kg_id)) {

                throw failure(
                        "현재 소속 원의 교사만 초대코드를 재발급할 수 있습니다."
                );
            }

            if (!kgSnapshot.exists()) {
                throw failure("원 정보를 찾을 수 없습니다.");
            }

            // 쓰기 작업
            tx.update(
                    kgDocument,
                    "invite_code", newCode,
                    "invite_code_expires_at", expiresAt
            );

            return newCode;
        });
    }

    /**
     * 6자리 숫자 초대코드 생성.
     *
     * 기존 원에서 사용하는 코드와 중복되는지 조회한다.
     * 중복이 발견되면 새 코드를 생성한다.
     *
     * 주의:
     * 조회 기반 중복 검사이므로 서로 다른 교사가
     * 동시에 동일한 코드를 생성하는 경우까지
     * 완전히 방지하지는 못한다.
     */
    private Task<String> generateAvailableCode(
            int attemptsRemaining) {

        if (attemptsRemaining <= 0) {
            return error(
                    "사용 가능한 초대코드를 생성하지 못했습니다. 다시 시도해주세요."
            );
        }

        String candidate = String.valueOf(
                100000 + secureRandom.nextInt(900000)
        );

        return kindergartens()
                .whereEqualTo("invite_code", candidate)
                .limit(1)
                .get()
                .onSuccessTask(snapshot -> {

                    if (snapshot.isEmpty()) {
                        return Tasks.forResult(candidate);
                    }

                    return generateAvailableCode(
                            attemptsRemaining - 1
                    );
                });
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static FirebaseFirestoreException failure(
            String message) {

        return new FirebaseFirestoreException(
                message,
                FirebaseFirestoreException.Code.FAILED_PRECONDITION
        );
    }

    private static <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}