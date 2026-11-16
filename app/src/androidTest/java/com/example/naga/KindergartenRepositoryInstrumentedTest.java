package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import org.junit.Test;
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

    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final KindergartenRepository repository =
            new KindergartenRepository();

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
        String inviteCode = "invite_" + testId;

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

            await(kgRef.set(kgData));

            // 3. 테스트용 반 등록
            Map<String, Object> classData = new HashMap<>();

            classData.put("name", "테스트반");
            classData.put("teacher_id", testUid);

            await(classRef.set(classData));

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
            await(kgRef.update(
                    "invite_code_expires_at",
                    new Timestamp(
                            new Date(
                                    System.currentTimeMillis()
                                            - 3600000L
                            )
                    )
            ));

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

                if (cause != null
                        && cause.getMessage() != null
                        && cause.getMessage().contains(
                        "만료된 초대 코드"
                )) {

                    expiredCodeRejected = true;
                }
            }

            assertTrue(
                    "만료된 초대 코드가 거부되지 않았습니다.",
                    expiredCodeRejected
            );

            testPassed = true;

        } finally {

            // 테스트용 반과 유치원 삭제
            safeDelete(classRef, cleanupErrors);
            safeDelete(kgRef, cleanupErrors);

            // 테스트 계정 삭제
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

    // 테스트 데이터 정리
    private void safeDelete(
            DocumentReference reference,
            List<String> errors) {

        try {
            await(reference.delete());

        } catch (Exception e) {
            errors.add(
                    reference.getPath()
                            + ": "
                            + e.getMessage()
            );
        }
    }
}
