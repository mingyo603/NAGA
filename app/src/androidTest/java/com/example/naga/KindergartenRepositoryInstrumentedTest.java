package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.kindergarten.KindergartenRepository;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import com.google.firebase.functions.FirebaseFunctionsException;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class KindergartenRepositoryInstrumentedTest {

    private static final String PASSWORD = "Test123456!";

    private final KindergartenTestEmulator emulator = new KindergartenTestEmulator();
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private KindergartenRepository repository;

    @Before public void setUp() {
        emulator.open();
        auth = emulator.auth;
        db = emulator.db;
        repository = new KindergartenRepository(auth, db, emulator.functions);
    }

    @After public void tearDown() throws Exception { emulator.close(); }

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    @Test(timeout = 180000)
    public void kindergartenQueries_work() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        String testEmail =
                "naga-kindergarten-" + testId + "@example.com";

        String kgId = "part_a_test_kg_" + testId;
        String classId = "part_a_test_class_" + testId;
        String inviteCode = "A" + String.format(java.util.Locale.US, "%05d", new java.security.SecureRandom().nextInt(100000));

        String testUid = null;
        boolean testPassed = false;

        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference kgRef =
                db.collection(FirestorePaths.KINDERGARTENS)
                        .document(kgId);

        DocumentReference classRef =
                kgRef.collection(FirestorePaths.CLASSES)
                        .document(classId);

        try {

            // 1. 테스트용 Firebase 계정 생성
            auth.signOut();

            FirebaseUser testUser = await(
                    auth.createUserWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    )
            ).getUser();

            assertNotNull(testUser);
            testUid = testUser.getUid();
            Map<String, Object> member = new HashMap<>();
            member.put("role", UserRole.TEACHER.name());
            member.put("name", "조회 테스트 교사");
            member.put("kg_id", kgId);
            KindergartenTestEmulator.seed("users/" + testUid, member);

            // 2. 테스트용 유치원 등록
            Map<String, Object> kgData = new HashMap<>();

            kgData.put("name", "Part A 테스트 유치원");
            kgData.put("address", "가상 테스트 주소");
            kgData.put("invite_code", inviteCode);

            kgData.put(
                    "invite_code_expires_at",
                    new Timestamp(
                            new Date(
                                    System.currentTimeMillis()
                                            + 3600000L
                            )
                    )
            );

            KindergartenTestEmulator.seed(kgRef.getPath(), kgData);

            // 3. 테스트용 반 등록
            Map<String, Object> classData = new HashMap<>();

            classData.put("name", "테스트반");
            classData.put("teacher_id", testUid);

            KindergartenTestEmulator.seed(classRef.getPath(), classData);

            // 4. 유치원 조회
            Kindergarten kindergarten = await(
                    repository.getKindergarten(kgId)
            );

            assertNotNull(kindergarten);
            assertEquals(kgId, kindergarten.kg_id);
            assertEquals(
                    "Part A 테스트 유치원",
                    kindergarten.name
            );

            // 5. 전체 반 목록 조회
            List<KindergartenClass> classes = await(
                    repository.getClasses(kgId)
            );

            assertEquals(1, classes.size());
            assertEquals(
                    classId,
                    classes.get(0).class_id
            );

            // 6. 특정 반 조회
            KindergartenClass kindergartenClass = await(
                    repository.getClass(kgId, classId)
            );

            assertNotNull(kindergartenClass);
            assertEquals(
                    "테스트반",
                    kindergartenClass.name
            );
            assertEquals(
                    testUid,
                    kindergartenClass.teacher_id
            );

            // 7. 담당 교사의 반 목록 조회
            List<KindergartenClass> teacherClasses = await(
                    repository.getClassesByTeacher(
                            kgId,
                            testUid
                    )
            );

            assertEquals(1, teacherClasses.size());
            assertEquals(
                    classId,
                    teacherClasses.get(0).class_id
            );

            // 8. 유효한 초대 코드 확인
            Kindergarten invitedKindergarten = await(
                    repository.getKindergartenByInviteCode(
                            inviteCode
                    )
            );

            assertNotNull(invitedKindergarten);
            assertEquals(
                    kgId,
                    invitedKindergarten.kg_id
            );

            // 9. 초대 코드 만료 처리
            kgData.put("invite_code_expires_at", new Timestamp(new Date(System.currentTimeMillis() - 3600000L)));
            KindergartenTestEmulator.seed(kgRef.getPath(), kgData);

            // 10. 만료된 초대 코드 거부 확인
            boolean expiredCodeRejected = false;

            try {
                await(
                        repository.getKindergartenByInviteCode(
                                inviteCode
                        )
                );

            } catch (ExecutionException e) {

                Throwable cause = e.getCause();

                if (cause instanceof FirebaseFunctionsException
                        && ((FirebaseFunctionsException) cause).getCode() == FirebaseFunctionsException.Code.FAILED_PRECONDITION) {

                    expiredCodeRejected = true;
                }
            }

            assertTrue(
                    "만료된 초대 코드가 거부되지 않았습니다.",
                    expiredCodeRejected
            );

            testPassed = true;

        } finally {

            safeDelete(classRef, cleanupErrors);
            safeDelete(kgRef, cleanupErrors);
            if (testUid != null) {
                safeDelete(db.document("users/" + testUid), cleanupErrors);
                safeDelete(db.document("invite_attempts/" + testUid), cleanupErrors);
            }

            FirebaseUser currentUser =
                    auth.getCurrentUser();

            if (currentUser != null
                    && testUid != null
                    && testUid.equals(currentUser.getUid())) {

                try {
                    await(currentUser.delete());

                } catch (Exception e) {
                    cleanupErrors.add(
                            "Auth 계정 삭제 실패: "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            if (testPassed && !cleanupErrors.isEmpty()) {
                fail(
                        "테스트 데이터 정리 실패: "
                                + cleanupErrors
                );
            }
        }
    }

    @Test(timeout = 180000)
    public void createClass_createsAndReadsClass() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        String testEmail =
                "naga-create-class-" + testId + "@example.com";

        String kgId = "part_a_class_create_kg_" + testId;
        String testUid = null;

        boolean testPassed = false;

        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference kgRef =
                db.collection(FirestorePaths.KINDERGARTENS)
                        .document(kgId);

        DocumentReference userRef = null;
        DocumentReference createdClassRef = null;

        try {

            // 1. 테스트용 교사 계정 생성
            auth.signOut();

            FirebaseUser testUser = await(
                    auth.createUserWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    )
            ).getUser();

            assertNotNull(testUser);

            testUid = testUser.getUid();

            // 2. 테스트 교사 users 문서 등록
            userRef = db.collection(FirestorePaths.USERS)
                    .document(testUid);

            Map<String, Object> userData = new HashMap<>();
            userData.put("role", UserRole.TEACHER.name());
            userData.put("name", "반 생성 테스트 교사");
            userData.put("kg_id", kgId);

            KindergartenTestEmulator.seed(userRef.getPath(), userData);

            // 3. 테스트용 유치원 생성
            Map<String, Object> kgData = new HashMap<>();
            kgData.put("name", "반 생성 테스트 유치원");
            kgData.put("address", "테스트 전용 주소");

            KindergartenTestEmulator.seed(kgRef.getPath(), kgData);

            // 4. Repository API로 반 생성
            String createdClassId = await(
                    repository.createClass(
                            kgId,
                            "햇살반"
                    )
            );

            assertNotNull(createdClassId);
            assertFalse(createdClassId.trim().isEmpty());

            createdClassRef =
                    kgRef.collection(FirestorePaths.CLASSES)
                            .document(createdClassId);

            // 5. 반 문서가 Firebase에 저장됐는지 확인
            assertTrue(
                    "Firebase에 반 문서가 생성되지 않았습니다.",
                    await(createdClassRef.get()).exists()
            );

            // 6. 생성된 반 조회
            KindergartenClass createdClass = await(
                    repository.getClass(
                            kgId,
                            createdClassId
                    )
            );

            assertNotNull(createdClass);
            assertEquals(createdClassId, createdClass.class_id);
            assertEquals("햇살반", createdClass.name);
            assertEquals(testUid, createdClass.teacher_id);

            // 7. 반 목록 조회
            List<KindergartenClass> classes = await(
                    repository.getClasses(kgId)
            );

            assertEquals(1, classes.size());
            assertEquals(createdClassId, classes.get(0).class_id);

            // 8. 동일한 이름은 공백을 포함해 다시 생성할 수 없어야 한다.
            assertCreateClassFails(kgId, "  햇살반  ");
            assertEquals(1, await(repository.getClasses(kgId)).size());

            // 예전 자동 ID 방식으로 저장된 반도 중복 생성하면 안 된다.
            DocumentReference legacyRef = kgRef.collection(FirestorePaths.CLASSES)
                    .document("legacy_" + testId);
            Map<String, Object> legacyData = new HashMap<>();
            legacyData.put("name", "별님반");
            legacyData.put("teacher_id", testUid);
            await(legacyRef.set(legacyData));
            try {
                assertCreateClassFails(kgId, "별님반");
            } finally {
                safeDelete(legacyRef, cleanupErrors);
            }

            // 8. 담당 교사 반 목록 조회
            List<KindergartenClass> teacherClasses = await(
                    repository.getClassesByTeacher(
                            kgId,
                            testUid
                    )
            );

            assertEquals(1, teacherClasses.size());
            assertEquals(
                    createdClassId,
                    teacherClasses.get(0).class_id
            );

            // 9. 우리 원 교사 목록 조회
            List<User> teachers = await(
                    repository.getTeachers(kgId)
            );

            assertEquals(
                    "우리 원 교사 목록에서 테스트 교사가 조회돼야 합니다.",
                    1,
                    teachers.size()
            );

            assertEquals(testUid, teachers.get(0).user_id);
            assertEquals("반 생성 테스트 교사", teachers.get(0).name);
            assertEquals(UserRole.TEACHER.name(), teachers.get(0).role);
            assertEquals(kgId, teachers.get(0).kg_id);

            testPassed = true;

        } finally {

            // 테스트용 반 삭제
            if (createdClassRef != null) {
                safeDelete(createdClassRef, cleanupErrors);
            }

            // 테스트 유치원 삭제
            safeDelete(kgRef, cleanupErrors);

            // 테스트 교사 문서 삭제
            if (userRef != null) {
                safeDelete(userRef, cleanupErrors);
            }

            // 테스트 Auth 계정 삭제
            FirebaseUser currentUser = auth.getCurrentUser();

            if (currentUser != null
                    && testUid != null
                    && testUid.equals(currentUser.getUid())) {

                try {
                    await(currentUser.delete());

                } catch (Exception e) {
                    cleanupErrors.add(
                            "테스트 Auth 계정 삭제 실패: "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            if (testPassed && !cleanupErrors.isEmpty()) {
                fail(
                        "테스트 데이터 정리 실패: "
                                + cleanupErrors
                );
            }
        }
    }

    private void assertCreateClassFails(String kgId, String name) throws Exception {
        try {
            await(repository.createClass(kgId, name));
            fail("같은 이름의 반 생성이 차단되어야 합니다: " + name);
        } catch (ExecutionException e) {
            assertNotNull(e.getCause());
            assertTrue("예상과 다른 오류: " + e.getCause(),
                    e.getCause().getMessage() != null
                            && e.getCause().getMessage().contains("같은 이름의 반"));
        }
    }

    // 테스트 데이터 정리
    private void safeDelete(
            DocumentReference reference,
            List<String> errors) {

        try {
            KindergartenTestEmulator.delete(reference.getPath());

        } catch (Exception e) {
            errors.add(
                    reference.getPath()
                            + ": "
                            + e.getMessage()
            );
        }
    }
}