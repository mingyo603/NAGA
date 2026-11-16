package com.example.naga.data.kindergarten;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Date;
import java.util.List;

public class KindergartenRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public KindergartenRepository() {
        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    // 로그인 여부 확인
    private boolean isLoggedIn() {
        return firebaseAuth.getCurrentUser() != null;
    }

    // Firestore 기관 컬렉션
    private CollectionReference kindergartensCollection() {
        return db.collection(FirestorePaths.KINDERGARTENS);
    }

    // 특정 기관의 반 컬렉션
    private CollectionReference classesCollection(String kgId) {
        return kindergartensCollection()
                .document(kgId)
                .collection(FirestorePaths.CLASSES);
    }

    // 기관 정보 조회
    // kindergartens/{kgId}
    public Task<Kindergarten> getKindergarten(String kgId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        return kindergartensCollection()
                .document(kgId)
                .get()
                .onSuccessTask(snapshot -> {

                    if (!snapshot.exists()) {
                        return error("기관 정보를 찾을 수 없습니다.");
                    }

                    Kindergarten kindergarten =
                            snapshot.toObject(Kindergarten.class);

                    if (kindergarten == null) {
                        return error("기관 정보를 불러올 수 없습니다.");
                    }

                    return Tasks.forResult(kindergarten);
                });
    }

    // 특정 기관의 전체 반 목록 조회
    // kindergartens/{kgId}/classes
    public Task<List<KindergartenClass>> getClasses(String kgId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        return classesCollection(kgId)
                .get()
                .onSuccessTask(querySnapshot ->
                        Tasks.forResult(
                                querySnapshot.toObjects(
                                        KindergartenClass.class
                                )
                        )
                );
    }

    // 특정 반 정보 조회
    // kindergartens/{kgId}/classes/{classId}
    public Task<KindergartenClass> getClass(
            String kgId,
            String classId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        if (isBlank(classId)) {
            return error("반 ID가 필요합니다.");
        }

        return classesCollection(kgId)
                .document(classId)
                .get()
                .onSuccessTask(snapshot -> {

                    if (!snapshot.exists()) {
                        return error("반 정보를 찾을 수 없습니다.");
                    }

                    KindergartenClass kindergartenClass =
                            snapshot.toObject(KindergartenClass.class);

                    if (kindergartenClass == null) {
                        return error("반 정보를 불러올 수 없습니다.");
                    }

                    return Tasks.forResult(kindergartenClass);
                });
    }

    // 특정 교사가 담당하는 반 목록 조회
    // kindergartens/{kgId}/classes
    public Task<List<KindergartenClass>> getClassesByTeacher(
            String kgId,
            String teacherUid) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        if (isBlank(teacherUid)) {
            return error("교사 UID가 필요합니다.");
        }

        return classesCollection(kgId)
                .whereEqualTo("teacher_id", teacherUid)
                .get()
                .onSuccessTask(querySnapshot ->
                        Tasks.forResult(
                                querySnapshot.toObjects(
                                        KindergartenClass.class
                                )
                        )
                );
    }

    // 초대 코드로 유치원 확인 (노션 A5)
    // Firestore: kindergartens?invite_code={code}
    public Task<Kindergarten> getKindergartenByInviteCode(
            String inviteCode) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(inviteCode)) {
            return error("초대 코드를 입력해주세요.");
        }

        return kindergartensCollection()
                .whereEqualTo("invite_code", inviteCode.trim())
                .limit(2)
                .get()
                .onSuccessTask(querySnapshot -> {

                    if (querySnapshot.isEmpty()) {
                        return error("일치하는 유치원이 없습니다.");
                    }

                    if (querySnapshot.size() > 1) {
                        return error("중복된 초대 코드가 존재합니다.");
                    }

                    Kindergarten kindergarten =
                            querySnapshot.getDocuments()
                                    .get(0)
                                    .toObject(Kindergarten.class);

                    if (kindergarten == null) {
                        return error("유치원 정보를 불러올 수 없습니다.");
                    }

                    // 초대 코드 만료 검사
                    Timestamp expiresAt =
                            kindergarten.invite_code_expires_at;

                    if (expiresAt != null &&
                            expiresAt.toDate().before(new Date())) {

                        return error("만료된 초대 코드입니다.");
                    }

                    return Tasks.forResult(kindergarten);
                });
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
