package com.example.naga.data.kindergarten;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.functions.FirebaseFunctions;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.regex.Pattern;

public class KindergartenRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;
    private final FirebaseFunctions functions;

    /** 반 이름 최대 길이 (서버 MAX_CLASS_NAME_LENGTH, 보안 규칙과 같음) */
    public static final int MAX_CLASS_NAME_LENGTH = 30;

    // JS 정규식 \s 와 같은 범위: ASCII 공백 + 유니코드 Z 분류(전각 공백 등) + U+FEFF
    private static final Pattern CLASS_NAME_SPACES =
            Pattern.compile("[\\s\\p{Z}\\uFEFF]+");

    /** 반 이름 정규화: 연속 공백 → 한 칸, 앞뒤 공백 제거. 비면 null (서버 normalizeClassName과 같은 규칙) */
    static String normalizeClassName(String value) {
        if (value == null) {
            return null;
        }
        String name = CLASS_NAME_SPACES.matcher(value).replaceAll(" ").trim();
        return name.isEmpty() ? null : name;
    }

    /** 중복 비교용 키: 정규화 + 소문자 */
    static String classNameKey(String value) {
        String name = normalizeClassName(value);
        return name == null ? null : name.toLowerCase(Locale.ROOT);
    }

    /** 반 목록에 같은 이름이 있는지 (대소문자·공백 차이 무시, 자동 ID로 만든 예전 반 포함) */
    static boolean containsClassName(QuerySnapshot classes, String name) {
        String key = classNameKey(name);
        if (key == null) {
            return false;
        }
        for (DocumentSnapshot c : classes.getDocuments()) {
            if (key.equals(classNameKey(c.getString("name")))) {
                return true;
            }
        }
        return false;
    }

    public KindergartenRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance(), FirebaseFunctions.getInstance("asia-northeast3"));
    }

    public KindergartenRepository(FirebaseAuth firebaseAuth, FirebaseFirestore db, FirebaseFunctions functions) {
        this.firebaseAuth = firebaseAuth;
        this.db = db;
        this.functions = functions;
    }

    private boolean isLoggedIn() {
        return firebaseAuth.getCurrentUser() != null;
    }

    private CollectionReference kindergartensCollection() {
        return db.collection(FirestorePaths.KINDERGARTENS);
    }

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

    // 서버에서 초대코드 검증
    private Task<Map<?, ?>> verifyInviteCode(String inviteCode) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(inviteCode)) {
            return error("초대코드를 입력해주세요.");
        }

        String code = inviteCode.trim();

        if (!code.matches("[A-Z0-9]{6}")) {
            return error("초대코드는 영문 대문자와 숫자로 구성된 6자리여야 합니다.");
        }

        return functions
                .getHttpsCallable("verifyKindergartenInviteCode")
                .call(Collections.singletonMap("invite_code", code))
                .onSuccessTask(result -> {

                    Object data = result.getData();

                    if (!(data instanceof Map)) {
                        return error("기관 정보를 불러올 수 없습니다.");
                    }

                    Map<?, ?> response = (Map<?, ?>) data;

                    Object kgId = response.get("kg_id");

                    if (!(kgId instanceof String)
                            || isBlank((String) kgId)) {

                        return error("기관 ID를 확인할 수 없습니다.");
                    }

                    return Tasks.<Map<?, ?>>forResult(response);
                });
    }

    // 초대코드로 유치원 확인
    public Task<Kindergarten> getKindergartenByInviteCode(
            String inviteCode) {

        return verifyInviteCode(inviteCode)
                .onSuccessTask(data -> {

                    Kindergarten kindergarten = new Kindergarten();

                    kindergarten.kg_id =
                            (String) data.get("kg_id");

                    kindergarten.name =
                            stringValue(data.get("name"));

                    kindergarten.address =
                            stringValue(data.get("address"));

                    return Tasks.forResult(kindergarten);
                });
    }

    // 가입 전 초대코드를 이용한 반 목록 조회
    public Task<List<KindergartenClass>> getClassesByInviteCode(
            String inviteCode) {

        return verifyInviteCode(inviteCode)
                .onSuccessTask(data -> {

                    Object classes = data.get("classes");

                    if (!(classes instanceof List)) {
                        return error("반 목록을 불러올 수 없습니다.");
                    }

                    List<KindergartenClass> result =
                            new ArrayList<>();

                    for (Object item : (List<?>) classes) {

                        if (!(item instanceof Map)) {
                            continue;
                        }

                        Map<?, ?> classData = (Map<?, ?>) item;

                        String classId =
                                stringValue(classData.get("class_id"));

                        if (isBlank(classId)) {
                            continue;
                        }

                        KindergartenClass kindergartenClass =
                                new KindergartenClass();

                        kindergartenClass.class_id = classId;
                        kindergartenClass.name =
                                stringValue(classData.get("name"));

                        result.add(kindergartenClass);
                    }

                    return Tasks.forResult(result);
                });
    }

    // 반 만들기 (담임 = 본인)
    // 기존 화면 호환용. 담임을 지정하는 아래 함수를 본인 UID로 호출한다.
    public Task<String> createClass(String kgId, String className) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        return createClass(kgId, className, currentUser.getUid());
    }

    // 반 만들기 (담임 지정)
    // 같은 원 교사가 반을 만들고, 담임은 같은 원 교사 중 한 명(본인 또는 다른 교사)으로 지정한다.
    // 담임 후보 목록은 getTeachers(kgId)로 받는다.
    // 보안 규칙에서도 같은 조건(isKgTeacherUid)을 검사한다.
    public Task<String> createClass(
            String kgId,
            String className,
            String teacherUid) {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        // 기존: if (isBlank(className)) { ... }  → 교체
        String trimmedName = normalizeClassName(className);

        if (trimmedName == null) {
            return error("반 이름을 입력해주세요.");
        }

        if (trimmedName.length() > MAX_CLASS_NAME_LENGTH) {
            return error("반 이름은 " + MAX_CLASS_NAME_LENGTH + "자 이내로 입력해주세요.");
        }

        if (!isValidDocumentId(teacherUid)) {
            return error("담임 교사를 선택해주세요.");
        }

        String uid = currentUser.getUid();
        String trimmedKgId = kgId.trim();
        String trimmedTeacherUid = teacherUid.trim();
        boolean assignsOtherTeacher = !uid.equals(trimmedTeacherUid);

        DocumentReference userRef =
                db.collection(FirestorePaths.USERS).document(uid);

        DocumentReference teacherRef =
                db.collection(FirestorePaths.USERS).document(trimmedTeacherUid);

        DocumentReference kgRef =
                kindergartensCollection().document(trimmedKgId);

        String classDocumentId = classIdForName(trimmedName);

        DocumentReference classRef =
                classesCollection(trimmedKgId).document(classDocumentId);

        return classesCollection(trimmedKgId)
                .get()
                .onSuccessTask(existing -> {

                    if (containsClassName(existing, trimmedName)) {
                        return error("같은 이름의 반이 이미 존재합니다.");
                    }

                    return db.runTransaction(transaction -> {

                        // 1. 만드는 사람: 이 원의 교사
                        User user =
                                transaction.get(userRef).toObject(User.class);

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

                        // 2. 담임: 다른 교사를 지정하면 같은 원 교사인지 확인
                        // 다른 원 사용자·없는 사용자는 보안 규칙상 읽기 자체가 거부되므로 같은 안내로 처리한다.
                        if (assignsOtherTeacher) {

                            User teacher;

                            try {
                                teacher = transaction.get(teacherRef)
                                        .toObject(User.class);
                            } catch (FirebaseFirestoreException e) {
                                if (e.getCode()
                                        != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                    throw e;
                                }
                                teacher = null;
                            }

                            if (teacher == null
                                    || !UserRole.TEACHER.name().equals(teacher.role)
                                    || !trimmedKgId.equals(teacher.kg_id)) {

                                throw new FirebaseFirestoreException(
                                        "같은 원에 소속된 교사만 담임으로 지정할 수 있습니다.",
                                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                                );
                            }
                        }

                        // 3. 유치원·반 이름 중복 확인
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
                        kindergartenClass.teacher_id = trimmedTeacherUid;

                        transaction.set(classRef, kindergartenClass);

                        return classRef.getId();
                    });
                });
    }

    // 반 이름을 기반으로 결정적인 문서 ID 생성
    static String classIdForName(String name) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] bytes = digest.digest(
                    name.toLowerCase(Locale.ROOT)
                            .getBytes(StandardCharsets.UTF_8)
            );

            StringBuilder id = new StringBuilder("class_name_");

            for (byte b : bytes) {
                id.append(Character.forDigit((b >>> 4) & 0xF, 16));
                id.append(Character.forDigit(b & 0xF, 16));
            }

            return id.toString();

        } catch (NoSuchAlgorithmException e) {

            throw new IllegalStateException(
                    "SHA-256을 사용할 수 없습니다.", e
            );
        }
    }

    // 우리 원 교사 목록 조회
    // 서버에서 소속과 역할을 검증하고 필요한 정보만 반환한다.
    public Task<List<User>> getTeachers(String kgId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("기관 ID가 필요합니다.");
        }

        return functions
                .getHttpsCallable("getKindergartenTeachers")
                .call(Collections.singletonMap("kg_id", kgId.trim()))
                .onSuccessTask(result -> {

                    Object data = result.getData();

                    if (!(data instanceof Map)) {
                        return error("교사 목록을 불러올 수 없습니다.");
                    }

                    Map<?, ?> response = (Map<?, ?>) data;

                    Object teachers = response.get("teachers");

                    if (!(teachers instanceof List)) {
                        return error("교사 목록 형식이 올바르지 않습니다.");
                    }

                    List<User> users = new ArrayList<>();

                    for (Object item : (List<?>) teachers) {

                        if (!(item instanceof Map)) {
                            return error("교사 정보 형식이 올바르지 않습니다.");
                        }

                        Map<?, ?> teacher = (Map<?, ?>) item;

                        String userId =
                                stringValue(teacher.get("user_id"));

                        if (isBlank(userId)) {
                            return error("교사 UID를 확인할 수 없습니다.");
                        }

                        User user = new User();

                        user.user_id = userId;
                        user.name = stringValue(teacher.get("name"));
                        user.role = stringValue(teacher.get("role"));
                        user.kg_id = stringValue(teacher.get("kg_id"));

                        Object profileImage = teacher.get("profile_img");

                        user.profile_img =
                                profileImage instanceof String
                                        ? (String) profileImage
                                        : null;

                        users.add(user);
                    }

                    return Tasks.forResult(users);
                });
    }

    private String stringValue(Object value) {
        return value instanceof String ? (String) value : "";
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    // 문서 ID로 쓸 수 있는 값인지 (빈 값, 경로 구분자 등 제외)
    private boolean isValidDocumentId(String value) {
        if (isBlank(value)) {
            return false;
        }

        String trimmed = value.trim();

        return !trimmed.contains("/")
                && !".".equals(trimmed)
                && !"..".equals(trimmed)
                && trimmed.length() <= 128;
    }

    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}