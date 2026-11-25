package com.example.naga.data.kindergarten;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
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

    // 초대 코드로 유치원 확인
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

                    Timestamp expiresAt =
                            kindergarten.invite_code_expires_at;

                    if (expiresAt != null &&
                            expiresAt.toDate().before(new Date())) {

                        return error("만료된 초대 코드입니다.");
                    }

                    return Tasks.forResult(kindergarten);
                });
    }

    // 반 만들기 (교사)
    // kindergartens/{kgId}/classes/{classId}
    public Task<String> createClass(String kgId, String className) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        if (isBlank(className)) {
            return error("반 이름을 입력해주세요.");
        }

        String uid = currentUser.getUid();
        String trimmedKgId = kgId.trim();
        String trimmedName = className.trim();

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS).document(uid);

        DocumentReference kgRef =
                kindergartensCollection().document(trimmedKgId);

        // 신규 반은 정규화된 이름으로 결정적인 문서 ID를 사용한다.
        // 같은 원에서 동시에 생성해도 트랜잭션이 하나만 성공하도록 한다.
        String classDocumentId = classIdForName(trimmedName);
        DocumentReference classRef =
                classesCollection(trimmedKgId).document(classDocumentId);

        // 과거 자동 생성 ID로 저장한 반과의 중복도 사전에 확인한다.
        // 이 조회만으로 동시 요청을 차단할 수는 없으므로,
        // 신규 반은 아래의 결정적 ID와 트랜잭션으로 별도 보호한다.
        return classesCollection(trimmedKgId)
                .whereEqualTo("name", trimmedName)
                .limit(1)
                .get()
                .onSuccessTask(existing -> {
                    if (!existing.isEmpty()) {
                        return error("같은 이름의 반이 이미 존재합니다.");
                    }

                    return db.runTransaction(transaction -> {
                        User user = transaction.get(userRef).toObject(User.class);

                        if (user == null) {
                            throw new FirebaseFirestoreException(
                                    "사용자 정보를 찾을 수 없습니다.",
                                    FirebaseFirestoreException.Code.NOT_FOUND
                            );
                        }

                        if (!UserRole.TEACHER.name().equals(user.role)) {
                            throw new FirebaseFirestoreException(
                                    "교사만 반을 만들 수 있습니다.",
                                    FirebaseFirestoreException.Code.PERMISSION_DENIED
                            );
                        }

                        if (!trimmedKgId.equals(user.kg_id)) {
                            throw new FirebaseFirestoreException(
                                    "소속된 유치원에만 반을 만들 수 있습니다.",
                                    FirebaseFirestoreException.Code.PERMISSION_DENIED
                            );
                        }

                        if (!transaction.get(kgRef).exists()) {
                            throw new FirebaseFirestoreException(
                                    "유치원 정보를 찾을 수 없습니다.",
                                    FirebaseFirestoreException.Code.NOT_FOUND
                            );
                        }

                        if (transaction.get(classRef).exists()) {
                            throw new FirebaseFirestoreException(
                                    "같은 이름의 반이 이미 존재합니다.",
                                    FirebaseFirestoreException.Code.ALREADY_EXISTS
                            );
                        }

                        KindergartenClass kindergartenClass =
                                new KindergartenClass();
                        kindergartenClass.name = trimmedName;
                        kindergartenClass.teacher_id = uid;
                        transaction.set(classRef, kindergartenClass);
                        return classRef.getId();
                    });
                });
    }

    // Firestore 문서 ID는 반 이름의 SHA-256 해시로 결정한다.
    // 새 반의 동시 생성 요청이 같은 문서에 충돌하도록 하기 위함이다.
    private static String classIdForName(String name) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(
                    name.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
            );
            StringBuilder id = new StringBuilder("class_name_");
            for (byte b : bytes) {
                id.append(Character.forDigit((b >>> 4) & 0xF, 16));
                id.append(Character.forDigit(b & 0xF, 16));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }

    // 우리 원 교사 목록 조회
    // users 중 kg_id가 일치하고 role이 TEACHER인 사용자
    public Task<List<User>> getTeachers(String kgId) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        String trimmedKgId = kgId.trim();
        String uid = currentUser.getUid();

        return db.collection(FirestorePaths.USERS)
                .document(uid)
                .get()
                .onSuccessTask(snapshot -> {

                    User current = snapshot.toObject(User.class);

                    if (current == null) {
                        return error("사용자 정보를 찾을 수 없습니다.");
                    }

                    if (!UserRole.TEACHER.name().equals(current.role)) {
                        return error("교사만 교사 목록을 조회할 수 있습니다.");
                    }

                    if (!trimmedKgId.equals(current.kg_id)) {
                        return error("소속된 유치원의 교사만 조회할 수 있습니다.");
                    }

                    return db.collection(FirestorePaths.USERS)
                            .whereEqualTo("kg_id", trimmedKgId)
                            .whereEqualTo(
                                    "role",
                                    UserRole.TEACHER.name()
                            )
                            .get()
                            .onSuccessTask(querySnapshot ->
                                    Tasks.forResult(
                                            querySnapshot.toObjects(User.class)
                                    )
                            );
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