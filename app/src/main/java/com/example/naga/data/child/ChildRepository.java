package com.example.naga.data.child;

import android.util.Log;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.noti.FirestoreNotificationSender;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChildRepository {

    private static final String TAG = "ChildRepository";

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
        // 등록 시에는 아직 저장된 사진이 없으므로 임의의 대표 사진 ID를 허용하지 않는다.
        data.put("main_photo_id", null);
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

    // ── 새 흐름: 아이 등록과 원 가입을 분리 ─────────────────
    // 1. 회원가입 때 아이 1명 등록 (AuthRepository.registerWithVerifiedPhone) 또는 가입 후 addChild()
    //    → 원 미가입(3), kg_id·class_id 없음
    // 2. 초대 코드 → 반 선택 → requestEnrollment(아이별) → 승인 대기(0)
    // 3. 교사가 승인(1) 또는 거절(2). 거절된 아이는 다시 requestEnrollment 가능

    /** 새 아이 입력값 확인 (회원가입·아이 추가 공용). 잘못되면 IllegalArgumentException */
    public static void validateNewChild(Child child, String relation) {
        if (child == null) {
            throw new IllegalArgumentException("아이 정보가 필요합니다.");
        }
        if (blank(child.name) || blank(child.birth_date) || blank(child.gender)) {
            throw new IllegalArgumentException("아이 이름, 생년월일, 성별이 필요합니다.");
        }
        if (blank(relation)) {
            throw new IllegalArgumentException("아이와의 관계가 필요합니다.");
        }
    }

    /**
     * 새 아이 문서 데이터 (회원가입·아이 추가 공용). 원 미가입(3) 상태, 등록한 보호자가 주 보호자.
     * Firestore: children/{childId}
     */
    public static Map<String, Object> newChildData(String guardianUid, Child child, String relation) {
        Map<String, Object> guardian = new HashMap<>();
        guardian.put("relation", relation.trim());
        guardian.put("is_primary", true);
        Map<String, Object> guardians = new HashMap<>();
        guardians.put(guardianUid, guardian);

        Map<String, Object> data = new HashMap<>();
        data.put("kg_id", null);
        data.put("class_id", null);
        data.put("name", child.name.trim());
        data.put("birth_date", child.birth_date.trim());
        data.put("gender", child.gender.trim());
        data.put("main_photo_id", null);
        data.put("status", ChildStatus.NOT_ENROLLED);
        data.put("decided_at", null);
        data.put("decided_by", null);
        data.put("created_at", FieldValue.serverTimestamp());
        data.put("guardians", guardians);
        data.put("guardian_ids", Collections.singletonList(guardianUid));
        return data;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    // 보호자: 아이 추가 (회원가입 이후 마이페이지에서). 원 미가입(3) 상태로 만든다.
    // child: 이름·생년월일·성별, relation: 아이와의 관계 (예: "MOTHER")
    public Task<String> addChild(Child child, String relation) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        try {
            validateNewChild(child, relation);
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }
        String uid = currentUser.getUid();
        return db.collection(FirestorePaths.USERS).document(uid).get()
                .onSuccessTask(userSnapshot -> {
                    User user = userSnapshot.toObject(User.class);
                    if (user == null || !UserRole.PARENT.name().equals(user.role)) {
                        return error("보호자 계정만 아이를 등록할 수 있습니다.");
                    }
                    DocumentReference childRef = childrenCollection().document();
                    return childRef.set(newChildData(uid, child, relation))
                            .onSuccessTask(unused -> Tasks.forResult(childRef.getId()));
                });
    }

    // 보호자: 원 가입 신청 (아이별). 초대 코드로 찾은 원과 고른 반으로 신청한다.
    // 원 미가입(3) 또는 거절(2)인 아이만 가능. 신청하면 승인 대기(0)가 되고 반 담당 교사에게 알림이 간다.
    public Task<Void> requestEnrollment(String childId, String kgId, String classId) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(childId) || isBlank(kgId) || isBlank(classId)) {
            return error("아이 ID, 기관 ID, 반 ID가 필요합니다.");
        }
        String uid = currentUser.getUid();
        DocumentReference childRef = childrenCollection().document(childId);
        DocumentReference userRef = db.collection(FirestorePaths.USERS).document(uid);
        DocumentReference classRef = db.collection(FirestorePaths.KINDERGARTENS)
                .document(kgId).collection(FirestorePaths.CLASSES).document(classId);

        return db.<String>runTransaction(tx -> {
            // ── 읽기 ──
            Child child = tx.get(childRef).toObject(Child.class);
            User user = tx.get(userRef).toObject(User.class);
            DocumentSnapshot classSnapshot = tx.get(classRef);

            if (child == null) {
                throw new IllegalStateException("아이 정보를 찾을 수 없습니다.");
            }
            if (child.guardian_ids == null || !child.guardian_ids.contains(uid)) {
                throw new IllegalStateException("해당 아이의 보호자만 원 가입을 신청할 수 있습니다.");
            }
            if (user == null || !UserRole.PARENT.name().equals(user.role)) {
                throw new IllegalStateException("보호자 계정만 원 가입을 신청할 수 있습니다.");
            }
            if (!isBlank(user.kg_id) && !user.kg_id.equals(kgId)) {
                throw new IllegalStateException("이미 다른 원에 소속된 보호자입니다.");
            }
            if (child.status == ChildStatus.PENDING) {
                throw new IllegalStateException("이미 승인을 기다리고 있는 아이입니다.");
            }
            if (child.status == ChildStatus.APPROVED) {
                throw new IllegalStateException("이미 원에 가입된 아이입니다.");
            }
            if (!classSnapshot.exists()) {
                throw new IllegalStateException("가입할 반이 존재하지 않습니다.");
            }

            // ── 쓰기 ──
            Map<String, Object> updates = new HashMap<>();
            updates.put("kg_id", kgId);
            updates.put("class_id", classId);
            updates.put("status", ChildStatus.PENDING);
            updates.put("decided_at", null);
            updates.put("decided_by", null);
            tx.update(childRef, updates);
            return child.name;
        }).onSuccessTask(childName ->
                notifyTeacherJoinRequest(kgId, classId, childName, childId));   // 알림 실패해도 신청은 성공
    }

    // [예전 흐름] 아이 생성 + 원 가입 신청을 한 번에 하는 방식. 새 화면에서는 쓰지 않는다.
    // 새 흐름: 회원가입 때 아이 등록 또는 addChild() → requestEnrollment()
    // 기존 테스트 호환을 위해 남겨 둔다.
    @Deprecated
    public Task<String> requestChildEnrollment(Child child) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (child == null) return error("아이 정보가 필요합니다.");
        if (isBlank(child.name) || isBlank(child.kg_id) || isBlank(child.class_id)) {
            return error("아이 이름, 기관 ID, 반 ID가 필요합니다.");
        }
        String uid = currentUser.getUid();
        if (child.guardian_ids == null || child.guardian_ids.isEmpty()
                || !child.guardian_ids.contains(uid)
                || child.guardians == null || child.guardians.isEmpty()) {
            return error("가입 요청자가 보호자 목록과 상세 정보에 포함되어야 합니다.");
        }
        Set<String> uniqueIds = new LinkedHashSet<>();
        int primaryCount = 0;
        for (String guardianId : child.guardian_ids) {
            if (isBlank(guardianId) || !uniqueIds.add(guardianId)) {
                return error("보호자 UID가 비어 있거나 중복되어 있습니다.");
            }
            ChildGuardian guardian = child.guardians.get(guardianId);
            if (guardian == null || isBlank(guardian.relation)) {
                return error("보호자 관계 정보가 누락되어 있습니다.");
            }
            if (guardian.is_primary) primaryCount++;
        }
        if (child.guardians.size() != uniqueIds.size() || primaryCount != 1) {
            return error("보호자 정보가 일치하지 않거나 주 보호자가 하나가 아닙니다.");
        }

        DocumentReference userRef = db.collection(FirestorePaths.USERS).document(uid);
        DocumentReference classRef = db.collection(FirestorePaths.KINDERGARTENS)
                .document(child.kg_id).collection(FirestorePaths.CLASSES)
                .document(child.class_id);
        return userRef.get().onSuccessTask(userSnapshot -> {
            User user = userSnapshot.toObject(User.class);
            if (user == null || !UserRole.PARENT.name().equals(user.role)) {
                return error("보호자 계정만 원생 가입을 신청할 수 있습니다.");
            }
            if (!isBlank(user.kg_id) && !user.kg_id.equals(child.kg_id)) {
                return error("이미 다른 원에 소속된 보호자입니다.");
            }
            return classRef.get().onSuccessTask(classSnapshot -> {
                if (!classSnapshot.exists()) {
                    return error("가입할 반이 존재하지 않습니다.");
                }
                Child requestChild = new Child();
                requestChild.kg_id = child.kg_id;
                requestChild.class_id = child.class_id;
                requestChild.name = child.name;
                requestChild.birth_date = child.birth_date;
                requestChild.gender = child.gender;
                requestChild.main_photo_id = null;
                requestChild.guardians = new HashMap<>(child.guardians);
                requestChild.guardian_ids = new ArrayList<>(uniqueIds);
                return createChild(requestChild).onSuccessTask(childId ->
                        notifyTeacherJoinRequest(requestChild.kg_id, requestChild.class_id,
                                requestChild.name, childId)
                                .continueWith(t -> childId));   // 알림이 실패해도 가입 요청은 성공
            });
        });
    }

    /** 반 담당 교사에게 원생 가입 요청 알림. 실패해도 로그만 남긴다 */
    private Task<Void> notifyTeacherJoinRequest(String kgId, String classId, String childName, String childId) {
        return db.collection(FirestorePaths.KINDERGARTENS).document(kgId)
                .collection(FirestorePaths.CLASSES).document(classId).get()
                .onSuccessTask(snap -> {
                    KindergartenClass kc = snap.toObject(KindergartenClass.class);
                    if (kc == null || isBlank(kc.teacher_id)) return Tasks.<Void>forResult(null);
                    return new FirestoreNotificationSender(db)
                            .send(kc.teacher_id, NotiType.JOIN_REQUEST,
                                    "원생 가입 요청", childName + " 보호자가 원생 가입을 요청했어요",
                                    RefType.CHILD, childId);
                })
                .continueWith(t -> {
                    if (!t.isSuccessful()) Log.w(TAG, "원생 가입 요청 알림 실패", t.getException());
                    return (Void) null;
                });
    }

    // 아이 조회: 보호자 또는 해당 반 담당 교사만 가능하다.
    public Task<Child> getChild(String childId) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(childId)) return error("아이 ID가 필요합니다.");
        String uid = currentUser.getUid();
        return childrenCollection().document(childId).get().onSuccessTask(snapshot -> {
            Child child = snapshot.toObject(Child.class);
            if (child == null) return error("아이 정보를 찾을 수 없습니다.");
            if (child.guardian_ids != null && child.guardian_ids.contains(uid)) {
                return Tasks.forResult(child);
            }
            return verifyClassTeacher(uid, child.kg_id, child.class_id)
                    .onSuccessTask(unused -> Tasks.forResult(child));
        });
    }

    // 자신의 보호자 UID로만 조회할 수 있다.
    public Task<QuerySnapshot> getChildrenByGuardian(String guardianUid) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(guardianUid)) return error("보호자 UID가 필요합니다.");
        if (!currentUser.getUid().equals(guardianUid)) {
            return error("본인의 원생 목록만 조회할 수 있습니다.");
        }
        return childrenCollection().whereArrayContains("guardian_ids", guardianUid).get();
    }

    // 교사는 자신의 소속 원에서 담당하는 반의 목록만 조회할 수 있다.
    public Task<QuerySnapshot> getPendingChildrenByClass(String classId) {
        return getChildrenByClassAndStatus(classId, ChildStatus.PENDING);
    }

    public Task<QuerySnapshot> getApprovedChildrenByClass(String classId) {
        return getChildrenByClassAndStatus(classId, ChildStatus.APPROVED);
    }

    private Task<QuerySnapshot> getChildrenByClassAndStatus(String classId, int status) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(classId)) return error("반 ID가 필요합니다.");
        String uid = currentUser.getUid();
        return db.collection(FirestorePaths.USERS).document(uid).get()
                .onSuccessTask(userSnapshot -> {
                    User user = userSnapshot.toObject(User.class);
                    if (user == null || !UserRole.TEACHER.name().equals(user.role)
                            || isBlank(user.kg_id)) {
                        return error("소속된 원의 교사만 조회할 수 있습니다.");
                    }
                    return verifyClassTeacher(uid, user.kg_id, classId)
                            .onSuccessTask(unused -> childrenCollection()
                                    .whereEqualTo("class_id", classId)
                                    .whereEqualTo("status", status)
                                    .get());
                });
    }

    private Task<Void> verifyClassTeacher(String uid, String kgId, String classId) {
        if (isBlank(kgId) || isBlank(classId)) return error("기관 또는 반 정보가 없습니다.");
        DocumentReference userRef = db.collection(FirestorePaths.USERS).document(uid);
        DocumentReference classRef = db.collection(FirestorePaths.KINDERGARTENS)
                .document(kgId).collection(FirestorePaths.CLASSES).document(classId);
        return userRef.get().onSuccessTask(userSnapshot -> {
            User user = userSnapshot.toObject(User.class);
            if (user == null || !UserRole.TEACHER.name().equals(user.role)
                    || !kgId.equals(user.kg_id)) {
                return error("해당 원에 소속된 교사만 조회할 수 있습니다.");
            }
            return classRef.get().onSuccessTask(classSnapshot -> {
                KindergartenClass kindergartenClass = classSnapshot.toObject(KindergartenClass.class);
                if (kindergartenClass == null || !uid.equals(kindergartenClass.teacher_id)) {
                    return error("해당 반의 담당 교사만 조회할 수 있습니다.");
                }
                return Tasks.forResult(null);
            });
        });
    }

    // 원생 기본정보 변경은 해당 아이 보호자만 가능하다.
    public Task<Void> updateChildInfo(String childId, String name,
                                      String birthDate, String gender) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(childId)) return error("아이 ID가 필요합니다.");
        if (isBlank(name) || isBlank(birthDate) || isBlank(gender)) {
            return error("이름, 생년월일, 성별 정보가 필요합니다.");
        }
        String uid = currentUser.getUid();
        DocumentReference childRef = childrenCollection().document(childId);
        return db.<Void>runTransaction(tx -> {
            Child child = tx.get(childRef).toObject(Child.class);
            if (child == null) throw new IllegalStateException("아이 정보가 없습니다.");
            if (child.guardian_ids == null || !child.guardian_ids.contains(uid)) {
                throw new IllegalStateException("해당 아이의 보호자만 수정할 수 있습니다.");
            }
            Map<String, Object> updates = new HashMap<>();
            updates.put("name", name.trim());
            updates.put("birth_date", birthDate.trim());
            updates.put("gender", gender.trim());
            tx.update(childRef, updates);
            return null;
        });
    }

    // 사진 문서가 실제로 존재하는 경우에만 대표 사진으로 지정한다.
    public Task<Void> updateMainPhoto(String childId, String photoId) {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser == null) return error("로그인이 필요합니다.");
        if (isBlank(childId) || isBlank(photoId)) {
            return error("아이 ID와 사진 ID가 필요합니다.");
        }
        String uid = currentUser.getUid();
        DocumentReference childRef = childrenCollection().document(childId);
        DocumentReference photoRef = childRef.collection(FirestorePaths.PHOTOS).document(photoId);
        return db.<Void>runTransaction(tx -> {
            DocumentSnapshot childSnapshot = tx.get(childRef);
            DocumentSnapshot photoSnapshot = tx.get(photoRef);
            Child child = childSnapshot.toObject(Child.class);
            if (child == null) throw new IllegalStateException("아이 정보가 없습니다.");
            if (child.guardian_ids == null || !child.guardian_ids.contains(uid)) {
                throw new IllegalStateException("해당 아이의 보호자만 대표 사진을 지정할 수 있습니다.");
            }
            if (!photoSnapshot.exists()) {
                throw new IllegalStateException("존재하지 않는 사진을 대표 사진으로 지정할 수 없습니다.");
            }
            tx.update(childRef, "main_photo_id", photoId);
            return null;
        });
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

            // 2. 소속 원의 교사인지와 해당 반의 담당자인지 확인
            DocumentReference teacherRef = db.collection(FirestorePaths.USERS)
                    .document(teacherUid);
            User actingTeacher = transaction.get(teacherRef).toObject(User.class);
            if (actingTeacher == null || !UserRole.TEACHER.name().equals(actingTeacher.role)
                    || !child.kg_id.equals(actingTeacher.kg_id)) {
                throw new IllegalStateException("해당 원 소속 교사만 승인·거절할 수 있습니다.");
            }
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

                    User guardian = transaction.get(guardianRef).toObject(User.class);
                    if (guardian == null || !UserRole.PARENT.name().equals(guardian.role)
                            || (!isBlank(guardian.kg_id) && !child.kg_id.equals(guardian.kg_id))) {
                        throw new IllegalStateException(
                                "보호자 회원정보 또는 소속 원이 올바르지 않습니다: " + guardianUid);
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