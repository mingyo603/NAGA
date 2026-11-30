package com.example.naga.data.child;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ChildRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;
    private final FirebaseFunctions functions;

    public ChildRepository() {
        this(FirebaseAuth.getInstance(),
                FirebaseFirestore.getInstance(),
                FirebaseFunctions.getInstance("asia-northeast3"));
    }

    // 테스트에서는 별도 FirebaseApp에 연결된 에뮬레이터 인스턴스를 주입한다.
    public ChildRepository(FirebaseAuth firebaseAuth,
                           FirebaseFirestore db,
                           FirebaseFunctions functions) {
        this.firebaseAuth = firebaseAuth;
        this.db = db;
        this.functions = functions;
    }

    // Firestore 아이 컬렉션
    private CollectionReference childrenCollection() {
        return db.collection(FirestorePaths.CHILDREN);
    }

    // ── 새 흐름: 아이 등록과 원 가입 신청을 분리 (회의 결정) ─────────
    // 1. 아이 등록: 회원가입 때 1명(AuthRepository) 또는 가입 후 addChild() → 원 미가입(3)
    // 2. 원 가입 신청: 초대코드로 원·반 확인 → requestEnrollment(아이별) → 승인 대기(0)
    //    반 담당 교사 알림은 서버가 신청과 같은 트랜잭션에서 만든다.
    // 3. 교사가 승인(1)·거절(2). 거절된 아이는 다시 requestEnrollment 가능
    // 아이 생성과 상태 변경은 보안 규칙상 서버(Cloud Functions)에서만 한다.

    /** 회원가입 때 등록하는 아이의 요청 ID. 회원가입 아이는 1명이라 고정값이고, 재시도해도 중복되지 않는다 */
    public static final String SIGNUP_REQUEST_ID = "signup";

    /** 아이 추가 화면을 열 때 한 번 만들어 두고, 재시도할 때 같은 값을 다시 넘긴다 */
    public static String newRequestId() {
        return UUID.randomUUID().toString();
    }

    /** 새 아이 입력값 확인 (서버 registerChild와 같은 기준). 잘못되면 IllegalArgumentException */
    public static void validateNewChild(Child child, String relation) {
        if (child == null) {
            throw new IllegalArgumentException("아이 정보가 필요합니다.");
        }

        if (child.name == null
                || child.name.trim().isEmpty()
                || child.name.trim().length() > 100) {
            throw new IllegalArgumentException("아이 이름을 확인해주세요.");
        }

        if (child.birth_date == null
                || !child.birth_date.trim().matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new IllegalArgumentException("생년월일은 yyyy-MM-dd 형식이어야 합니다.");
        }

        if (child.gender != null
                && !"M".equals(child.gender)
                && !"F".equals(child.gender)) {
            throw new IllegalArgumentException("성별은 M 또는 F여야 합니다.");
        }

        if (relation == null
                || relation.trim().isEmpty()
                || relation.trim().length() > 50) {
            throw new IllegalArgumentException("아이와의 관계를 확인해주세요.");
        }
    }

    // 보호자: 아이 등록 (원 미가입 상태). 서버 registerChild
    // child: 이름·생년월일(yyyy-MM-dd)·성별(M/F, 선택), relation: 아이와의 관계
    // requestId: 같은 값으로 다시 부르면 새로 만들지 않고 이미 만든 아이 ID를 돌려준다
    public Task<String> addChild(Child child, String relation, String requestId) {
        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        try {
            validateNewChild(child, relation);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }

        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,64}")) {
            return error("요청 ID가 올바르지 않습니다.");
        }

        Map<String, Object> data = new HashMap<>();

        data.put("name", child.name.trim());
        data.put("birth_date", child.birth_date.trim());
        data.put("gender", child.gender);
        data.put("relation", relation.trim());
        data.put("request_id", requestId);

        return functions
                .getHttpsCallable("registerChild")
                .call(data)
                .onSuccessTask(result -> readChildId(result.getData()));
    }

    // 보호자: 원 가입 신청 (아이별). 서버 requestEnrollment
    // 원 미가입(3) 또는 거절(2)인 아이만 가능. 원에 아직 소속되지 않은 보호자는 초대코드 필수
    public Task<Void> requestEnrollment(
            String childId,
            String kgId,
            String classId,
            String inviteCode) {

        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId) || isBlank(kgId) || isBlank(classId)) {
            return error("아이 ID, 기관 ID, 반 ID가 필요합니다.");
        }

        if (!isBlank(inviteCode)
                && !inviteCode.trim().matches("[A-Z0-9]{6}")) {
            return error("초대코드는 영문 대문자와 숫자로 구성된 6자리여야 합니다.");
        }

        Map<String, Object> data = new HashMap<>();

        data.put("child_id", childId);
        data.put("kg_id", kgId);
        data.put("class_id", classId);

        if (!isBlank(inviteCode)) {
            data.put("invite_code", inviteCode.trim());
        }

        return functions
                .getHttpsCallable("requestEnrollment")
                .call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    /** 보호자의 승인 대기 중인 아이 가입 신청 취소. */
    public Task<Void> cancelChildEnrollment(String childId) {

        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        Map<String, Object> data = new HashMap<>();
        data.put("child_id", childId);

        return functions
                .getHttpsCallable("cancelChildEnrollment")
                .call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    // [예전 흐름] 아이 생성 + 원생 가입 신청을 한 번에 하는 방식.
    // 새 화면에서는 addChild() → requestEnrollment()를 쓴다. 기존 테스트 호환을 위해 남겨 둔다.
    // 기존 소속 보호자의 추가 원생 가입 신청
    @Deprecated
    public Task<String> requestChildEnrollment(Child child) {
        return requestChildEnrollment(child, null);
    }

    // [예전 흐름] 보호자: 초대코드를 이용한 원생 가입 신청
    @Deprecated
    public Task<String> requestChildEnrollment(
            Child child,
            String inviteCode) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (child == null) {
            return error("아이 정보가 필요합니다.");
        }

        if (isBlank(child.name)
                || isBlank(child.kg_id)
                || isBlank(child.class_id)) {

            return error("아이 이름, 기관 ID, 반 ID가 필요합니다.");
        }

        if (isBlank(child.birth_date)) {
            return error("생년월일을 입력해주세요.");
        }

        String uid = currentUser.getUid();

        // 현재 서버는 본인 보호자 한 명의 가입 신청만 허용한다.
        if (child.guardian_ids == null
                || child.guardian_ids.size() != 1
                || !uid.equals(child.guardian_ids.get(0))
                || child.guardians == null
                || child.guardians.size() != 1) {

            return error("본인 보호자 정보로만 가입을 신청할 수 있습니다.");
        }

        ChildGuardian guardian = child.guardians.get(uid);

        if (guardian == null
                || isBlank(guardian.relation)
                || !guardian.is_primary) {

            return error("주 보호자 정보를 확인해주세요.");
        }

        if (!isBlank(inviteCode)
                && !inviteCode.trim().matches("[A-Z0-9]{6}")) {

            return error("초대코드는 영문 대문자와 숫자로 구성된 6자리여야 합니다.");
        }

        Map<String, Object> guardianData = new HashMap<>();

        guardianData.put(
                "relation",
                guardian.relation.trim()
        );

        guardianData.put(
                "is_primary",
                guardian.is_primary
        );

        Map<String, Object> guardians = new HashMap<>();
        guardians.put(uid, guardianData);

        Map<String, Object> data = new HashMap<>();

        data.put("kg_id", child.kg_id);
        data.put("class_id", child.class_id);
        data.put("name", child.name.trim());
        data.put("birth_date", child.birth_date.trim());
        data.put("gender", child.gender);
        data.put("guardians", guardians);
        data.put(
                "guardian_ids",
                new ArrayList<>(child.guardian_ids)
        );

        if (!isBlank(inviteCode)) {
            data.put("invite_code", inviteCode.trim());
        }

        return functions
                .getHttpsCallable("requestChildEnrollment")
                .call(data)
                .onSuccessTask(result -> {

                    Object response = result.getData();

                    if (!(response instanceof Map)) {
                        return error("가입 신청 결과를 확인할 수 없습니다.");
                    }

                    Map<?, ?> responseData =
                            (Map<?, ?>) response;

                    Object childId =
                            responseData.get("child_id");

                    if (!(childId instanceof String)
                            || isBlank((String) childId)) {

                        return error("아이 ID를 확인할 수 없습니다.");
                    }

                    return Tasks.forResult((String) childId);
                });
    }

    // 아이 조회: 보호자 또는 해당 반 담당 교사만 가능
    public Task<Child> getChild(String childId) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        String uid = currentUser.getUid();

        return childrenCollection()
                .document(childId)
                .get()
                .onSuccessTask(snapshot -> {

                    Child child =
                            snapshot.toObject(Child.class);

                    if (child == null) {
                        return error("아이 정보를 찾을 수 없습니다.");
                    }

                    if (child.guardian_ids != null
                            && child.guardian_ids.contains(uid)) {

                        return Tasks.forResult(child);
                    }

                    return verifyClassTeacher(
                            uid,
                            child.kg_id,
                            child.class_id
                    ).onSuccessTask(unused ->
                            Tasks.forResult(child)
                    );
                });
    }

    // 자신의 보호자 UID로만 아이 목록 조회
    public Task<QuerySnapshot> getChildrenByGuardian(
            String guardianUid) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(guardianUid)) {
            return error("보호자 UID가 필요합니다.");
        }

        if (!currentUser.getUid().equals(guardianUid)) {
            return error("본인의 원생 목록만 조회할 수 있습니다.");
        }

        return childrenCollection()
                .whereArrayContains(
                        "guardian_ids",
                        guardianUid
                )
                .get();
    }

    // 교사: 담당 반의 승인 대기 원생 목록
    public Task<QuerySnapshot> getPendingChildrenByClass(
            String classId) {

        return getChildrenByClassAndStatus(
                classId,
                ChildStatus.PENDING
        );
    }

    // 교사: 담당 반의 승인 완료 원생 목록
    public Task<QuerySnapshot> getApprovedChildrenByClass(
            String classId) {

        return getChildrenByClassAndStatus(
                classId,
                ChildStatus.APPROVED
        );
    }

    private Task<QuerySnapshot> getChildrenByClassAndStatus(
            String classId,
            int status) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(classId)) {
            return error("반 ID가 필요합니다.");
        }

        String uid = currentUser.getUid();

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .get()
                .onSuccessTask(userSnapshot -> {

                    User user =
                            userSnapshot.toObject(User.class);

                    if (user == null
                            || !UserRole.TEACHER.name().equals(user.role)
                            || isBlank(user.kg_id)) {

                        return error("소속된 원의 교사만 조회할 수 있습니다.");
                    }

                    return verifyClassTeacher(
                            uid,
                            user.kg_id,
                            classId
                    ).onSuccessTask(unused ->
                            childrenCollection()
                                    .whereEqualTo("kg_id", user.kg_id)
                                    .whereEqualTo("class_id", classId)
                                    .whereEqualTo("status", status)
                                    .get()
                    );
                });
    }

    // 소속 기관 및 담당 반 교사 확인
    private Task<Void> verifyClassTeacher(
            String uid,
            String kgId,
            String classId) {

        if (isBlank(kgId) || isBlank(classId)) {
            return error("기관 또는 반 정보가 없습니다.");
        }

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS)
                        .document(uid);

        DocumentReference classRef =
                db.collection(FirestorePaths.KINDERGARTENS)
                        .document(kgId)
                        .collection(FirestorePaths.CLASSES)
                        .document(classId);

        return userRef.get()
                .onSuccessTask(userSnapshot -> {

                    User user =
                            userSnapshot.toObject(User.class);

                    if (user == null
                            || !UserRole.TEACHER.name().equals(user.role)
                            || !kgId.equals(user.kg_id)) {

                        return error("해당 원에 소속된 교사만 조회할 수 있습니다.");
                    }

                    return classRef.get()
                            .onSuccessTask(classSnapshot -> {

                                KindergartenClass kindergartenClass =
                                        classSnapshot.toObject(
                                                KindergartenClass.class
                                        );

                                if (kindergartenClass == null
                                        || !uid.equals(
                                        kindergartenClass.teacher_id
                                )) {

                                    return error("해당 반의 담당 교사만 조회할 수 있습니다.");
                                }

                                return Tasks.<Void>forResult(null);
                            });
                });
    }

    // 원생 기본정보 변경은 해당 아이 보호자만 가능
    public Task<Void> updateChildInfo(
            String childId,
            String name,
            String birthDate,
            String gender) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (isBlank(name)
                || isBlank(birthDate)
                || isBlank(gender)) {

            return error("이름, 생년월일, 성별 정보가 필요합니다.");
        }

        String uid = currentUser.getUid();

        DocumentReference childRef =
                childrenCollection().document(childId);

        return db.<Void>runTransaction(tx -> {

            Child child =
                    tx.get(childRef).toObject(Child.class);

            if (child == null) {
                throw new IllegalStateException(
                        "아이 정보가 없습니다."
                );
            }

            if (child.guardian_ids == null
                    || !child.guardian_ids.contains(uid)) {

                throw new IllegalStateException(
                        "해당 아이의 보호자만 수정할 수 있습니다."
                );
            }

            Map<String, Object> updates = new HashMap<>();

            updates.put("name", name.trim());
            updates.put("birth_date", birthDate.trim());
            updates.put("gender", gender.trim());

            tx.update(childRef, updates);

            return null;
        });
    }

    // 실제 존재하는 사진만 대표 사진으로 지정
    public Task<Void> updateMainPhoto(
            String childId,
            String photoId) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId) || isBlank(photoId)) {
            return error("아이 ID와 사진 ID가 필요합니다.");
        }

        String uid = currentUser.getUid();

        DocumentReference childRef =
                childrenCollection().document(childId);

        DocumentReference photoRef =
                childRef.collection(FirestorePaths.PHOTOS)
                        .document(photoId);

        return db.<Void>runTransaction(tx -> {

            DocumentSnapshot childSnapshot =
                    tx.get(childRef);

            DocumentSnapshot photoSnapshot =
                    tx.get(photoRef);

            Child child =
                    childSnapshot.toObject(Child.class);

            if (child == null) {
                throw new IllegalStateException(
                        "아이 정보가 없습니다."
                );
            }

            if (child.guardian_ids == null
                    || !child.guardian_ids.contains(uid)) {

                throw new IllegalStateException(
                        "해당 아이의 보호자만 대표 사진을 지정할 수 있습니다."
                );
            }

            if (!photoSnapshot.exists()) {
                throw new IllegalStateException(
                        "존재하지 않는 사진을 대표 사진으로 지정할 수 없습니다."
                );
            }

            tx.update(
                    childRef,
                    "main_photo_id",
                    photoId
            );

            return null;
        });
    }

    // 교사: 조회한 승인 시각을 함께 보내 오래된 화면의 내보내기 요청을 차단한다.
    public Task<Void> removeChildEnrollment(String childId,
                                            com.google.firebase.Timestamp expectedDecidedAt) {
        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }
        if (isBlank(childId) || expectedDecidedAt == null) {
            return error("아이 ID와 승인 시각을 확인해주세요.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("child_id", childId);
        data.put("expected_decided_seconds", expectedDecidedAt.getSeconds());
        data.put("expected_decided_nanos", expectedDecidedAt.getNanoseconds());
        return functions.getHttpsCallable("removeChildEnrollment")
                .call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    // 교사: 아이 가입 승인
    public Task<Void> approveChildEnrollment(
            String childId) {

        return decideChildEnrollment(
                childId,
                ChildStatus.APPROVED
        );
    }

    // 교사: 아이 가입 거절
    public Task<Void> rejectChildEnrollment(
            String childId) {

        return decideChildEnrollment(
                childId,
                ChildStatus.REJECTED
        );
    }

    // 가입 승인·거절 및 보호자 소속 변경은 서버에서 처리
    private Task<Void> decideChildEnrollment(
            String childId,
            int decisionStatus) {

        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (decisionStatus != ChildStatus.APPROVED
                && decisionStatus != ChildStatus.REJECTED) {

            return error("올바르지 않은 승인 상태입니다.");
        }

        Map<String, Object> data = new HashMap<>();

        data.put("child_id", childId);
        data.put("status", decisionStatus);

        return functions
                .getHttpsCallable("decideChildEnrollment")
                .call(data)
                .onSuccessTask(result ->
                        Tasks.<Void>forResult(null)
                );
    }

    // 서버 응답에서 아이 ID 꺼내기
    private Task<String> readChildId(Object response) {
        if (!(response instanceof Map)) {
            return error("아이 등록 결과를 확인할 수 없습니다.");
        }

        Object childId = ((Map<?, ?>) response).get("child_id");

        if (!(childId instanceof String) || isBlank((String) childId)) {
            return error("아이 ID를 확인할 수 없습니다.");
        }

        return Tasks.forResult((String) childId);
    }

    // 빈 문자열 확인
    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    // 오류를 Task 형태로 반환
    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}