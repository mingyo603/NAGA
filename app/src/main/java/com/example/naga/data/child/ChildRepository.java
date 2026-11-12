package com.example.naga.data.child;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.KindergartenClass;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChildRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public ChildRepository() {
        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    // 로그인 여부 확인
    private boolean isLoggedIn() {
        return firebaseAuth.getCurrentUser() != null;
    }

    // Firestore 아이 컬렉션
    private CollectionReference childrenCollection() {
        return db.collection(FirestorePaths.CHILDREN);
    }

    // 가입 요청 내부에서만 아이 생성 (외부 직접 호출 금지)
    // Firestore: children/{childId}
    private Task<String> createChild(Child child) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (child == null) {
            return error("아이 정보가 필요합니다.");
        }

        if (isBlank(child.name)) {
            return error("아이 이름을 입력해주세요.");
        }

        if (isBlank(child.kg_id)) {
            return error("기관 ID가 필요합니다.");
        }

        if (isBlank(child.class_id)) {
            return error("반 ID가 필요합니다.");
        }

        DocumentReference childRef =
                childrenCollection().document();

        Map<String, Object> data = new HashMap<>();

        data.put("kg_id", child.kg_id);
        data.put("class_id", child.class_id);
        data.put("name", child.name.trim());
        data.put("birth_date", child.birth_date);
        data.put("gender", child.gender);
        data.put("main_photo_id", child.main_photo_id);
        data.put("status", ChildStatus.PENDING);
        data.put("decided_at", null);
        data.put("decided_by", null);
        data.put("created_at", FieldValue.serverTimestamp());
        data.put("guardians", child.guardians);
        data.put("guardian_ids", child.guardian_ids);

        return childRef.set(data)
                .onSuccessTask(unused ->
                        Tasks.forResult(childRef.getId())
                );
    }

    // 보호자: 원 가입 요청
    // 최초 상태는 승인 대기
    public Task<String> requestChildEnrollment(Child child) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (child == null) {
            return error("아이 정보가 필요합니다.");
        }

        String guardianUid = currentUser.getUid();

        if (child.guardian_ids == null
                || !child.guardian_ids.contains(guardianUid)) {
            return error(
                    "가입 요청자 UID가 보호자 목록에 포함되어야 합니다."
            );
        }

        Child requestChild = new Child();

        requestChild.kg_id = child.kg_id;
        requestChild.class_id = child.class_id;
        requestChild.name = child.name;
        requestChild.birth_date = child.birth_date;
        requestChild.gender = child.gender;
        requestChild.main_photo_id = child.main_photo_id;
        requestChild.guardians = child.guardians;
        requestChild.guardian_ids = child.guardian_ids;

        requestChild.status = ChildStatus.PENDING;
        requestChild.decided_at = null;
        requestChild.decided_by = null;

        return createChild(requestChild);
    }

    // 아이 정보 조회
    public Task<Child> getChild(String childId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        return childrenCollection()
                .document(childId)
                .get()
                .onSuccessTask(snapshot -> {

                    if (!snapshot.exists()) {
                        return error(
                                "아이 정보를 찾을 수 없습니다."
                        );
                    }

                    Child child = snapshot.toObject(Child.class);

                    if (child == null) {
                        return error(
                                "아이 정보를 불러올 수 없습니다."
                        );
                    }

                    return Tasks.forResult(child);
                });
    }

    // 보호자 ID 기준 아이 목록 조회
    public Task<QuerySnapshot> getChildrenByGuardian(
            String guardianUid) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(guardianUid)) {
            return error("보호자 UID가 필요합니다.");
        }

        return childrenCollection()
                .whereArrayContains(
                        "guardian_ids",
                        guardianUid
                )
                .get();
    }

    // 교사: 가입 요청 목록 조회
    public Task<QuerySnapshot> getPendingChildrenByClass(
            String classId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(classId)) {
            return error("반 ID가 필요합니다.");
        }

        return childrenCollection()
                .whereEqualTo("class_id", classId)
                .whereEqualTo(
                        "status",
                        ChildStatus.PENDING
                )
                .get();
    }

    // 교사: 승인된 원생 목록 조회
    public Task<QuerySnapshot> getApprovedChildrenByClass(
            String classId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(classId)) {
            return error("반 ID가 필요합니다.");
        }

        return childrenCollection()
                .whereEqualTo("class_id", classId)
                .whereEqualTo(
                        "status",
                        ChildStatus.APPROVED
                )
                .get();
    }

    // 아이 기본정보 수정
    public Task<Void> updateChildInfo(
            String childId,
            String name,
            String birthDate,
            String gender) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (isBlank(name)) {
            return error("아이 이름을 입력해주세요.");
        }

        if (birthDate == null || gender == null) {
            return error(
                    "생년월일과 성별 정보가 필요합니다."
            );
        }

        Map<String, Object> updates = new HashMap<>();

        updates.put("name", name.trim());
        updates.put("birth_date", birthDate);
        updates.put("gender", gender);

        return childrenCollection()
                .document(childId)
                .update(updates);
    }

    // 아이 대표 사진 ID 변경
    public Task<Void> updateMainPhoto(
            String childId,
            String photoId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (isBlank(photoId)) {
            return error("사진 ID가 필요합니다.");
        }

        return childrenCollection()
                .document(childId)
                .update(
                        "main_photo_id",
                        photoId
                );
    }

    // 교사: 아이 가입 승인
    // 승인 대상은 아이 문서의 guardian_ids 전체
    public Task<Void> approveChildEnrollment(String childId) {
        return decideChildEnrollment(childId, ChildStatus.APPROVED);
    }

    // 교사: 아이 가입 거절
    public Task<Void> rejectChildEnrollment(String childId) {
        return decideChildEnrollment(childId, ChildStatus.REJECTED);
    }

    // 교사: 가입 승인 및 거절 처리
    // 모든 문서를 먼저 읽은 뒤 하나의 트랜잭션에서 수정
    private Task<Void> decideChildEnrollment(
            String childId,
            int decisionStatus) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (decisionStatus != ChildStatus.APPROVED
                && decisionStatus != ChildStatus.REJECTED) {
            return error("올바르지 않은 승인 상태입니다.");
        }

        String teacherUid = currentUser.getUid();
        DocumentReference childRef =
                childrenCollection().document(childId);

        return db.runTransaction(transaction -> {

            // 1. 아이 정보와 현재 상태 확인
            Child child = transaction.get(childRef)
                    .toObject(Child.class);

            if (child == null) {
                throw new IllegalStateException(
                        "아이 정보를 찾을 수 없습니다."
                );
            }

            if (child.status != ChildStatus.PENDING) {
                throw new IllegalStateException(
                        "승인 대기 중인 아이만 처리할 수 있습니다."
                );
            }

            if (isBlank(child.kg_id) || isBlank(child.class_id)) {
                throw new IllegalStateException(
                        "아이의 기관 또는 반 정보가 없습니다."
                );
            }

            // 2. 해당 반을 담당하는 교사인지 확인
            DocumentReference classRef = db
                    .collection(FirestorePaths.KINDERGARTENS)
                    .document(child.kg_id)
                    .collection(FirestorePaths.CLASSES)
                    .document(child.class_id);

            KindergartenClass kindergartenClass =
                    transaction.get(classRef)
                            .toObject(KindergartenClass.class);

            if (kindergartenClass == null) {
                throw new IllegalStateException(
                        "반 정보를 찾을 수 없습니다."
                );
            }

            if (!teacherUid.equals(
                    kindergartenClass.teacher_id)) {
                throw new IllegalStateException(
                        "해당 반의 담당 교사만 처리할 수 있습니다."
                );
            }

            // 3. 승인 시 guardian_ids 전원의 회원 문서 조회
            // 중복 UID는 한 번만 처리
            List<DocumentReference> guardianRefs =
                    new ArrayList<>();

            if (decisionStatus == ChildStatus.APPROVED) {

                if (child.guardian_ids == null
                        || child.guardian_ids.isEmpty()) {
                    throw new IllegalStateException(
                            "아이의 보호자 목록이 비어 있습니다."
                    );
                }

                Set<String> uniqueGuardianIds =
                        new LinkedHashSet<>();

                for (String guardianUid : child.guardian_ids) {

                    if (isBlank(guardianUid)) {
                        throw new IllegalStateException(
                                "보호자 목록에 잘못된 UID가 포함되어 있습니다."
                        );
                    }

                    uniqueGuardianIds.add(guardianUid);
                }

                for (String guardianUid : uniqueGuardianIds) {

                    DocumentReference guardianRef = db
                            .collection(FirestorePaths.USERS)
                            .document(guardianUid);

                    if (!transaction.get(guardianRef).exists()) {
                        throw new IllegalStateException(
                                "보호자 회원 정보를 찾을 수 없습니다: "
                                        + guardianUid
                        );
                    }

                    guardianRefs.add(guardianRef);
                }
            }

            // 4. 모든 읽기 이후 아이 상태 변경
            Map<String, Object> childUpdates =
                    new HashMap<>();

            childUpdates.put("status", decisionStatus);
            childUpdates.put(
                    "decided_at",
                    FieldValue.serverTimestamp()
            );
            childUpdates.put("decided_by", teacherUid);

            transaction.update(childRef, childUpdates);

            // 5. 승인 시 보호자 전원에게 같은 kg_id 저장
            for (DocumentReference guardianRef : guardianRefs) {
                transaction.update(
                        guardianRef,
                        "kg_id",
                        child.kg_id
                );
            }

            return null;
        });
    }

    // 빈 문자열 확인
    private boolean isBlank(String value) {
        return value == null
                || value.trim().isEmpty();
    }

    // 오류를 Task 형태로 반환
    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}
