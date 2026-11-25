package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.UserRole;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ChildRepositoryInstrumentedTest {

    private static final String PASSWORD = "Test123456!";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final ChildRepository repository =
            new ChildRepository();

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentSnapshot read(DocumentReference ref)
            throws Exception {
        return await(ref.get(Source.SERVER));
    }

    @Test(timeout = 240000)
    public void enrollmentRequestApproveReject_works()
            throws Exception {

        String testId =
                UUID.randomUUID().toString().replace("-", "");

        String guardianEmail =
                "naga-guardian-" + testId + "@example.com";

        String teacherEmail =
                "naga-teacher-" + testId + "@example.com";

        String secondGuardianEmail =
                "naga-guardian2-" + testId + "@example.com";

        String kgId = "part_a_test_kg_" + testId;
        String classId = "part_a_test_class_" + testId;

        String guardianUid = null;
        String secondGuardianUid = null;
        String teacherUid = null;

        String approvedChildId = null;
        String rejectedChildId = null;

        boolean testPassed = false;
        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference kgRef =
                db.collection(FirestorePaths.KINDERGARTENS)
                        .document(kgId);

        DocumentReference classRef =
                kgRef.collection(FirestorePaths.CLASSES)
                        .document(classId);

        try {
            auth.signOut();

            // 1. 가상 보호자 계정 생성
            AuthResult guardianResult = await(
                    auth.createUserWithEmailAndPassword(
                            guardianEmail,
                            PASSWORD
                    )
            );

            assertNotNull(guardianResult.getUser());

            guardianUid =
                    guardianResult.getUser().getUid();

            DocumentReference guardianRef =
                    db.collection(FirestorePaths.USERS)
                            .document(guardianUid);

            Map<String, Object> guardianData =
                    new HashMap<>();

            guardianData.put("name", "테스트보호자");
            guardianData.put("role", UserRole.PARENT.name());
            guardianData.put("accepts_requests", false);

            await(guardianRef.set(guardianData));

            // 2. 두 번째 보호자 계정과 회원 문서 생성
            auth.signOut();

            AuthResult secondGuardianResult = await(
                    auth.createUserWithEmailAndPassword(
                            secondGuardianEmail,
                            PASSWORD
                    )
            );
            assertNotNull(secondGuardianResult.getUser());
            secondGuardianUid = secondGuardianResult.getUser().getUid();

            DocumentReference secondGuardianRef =
                    db.collection(FirestorePaths.USERS)
                            .document(secondGuardianUid);

            Map<String, Object> secondGuardianData = new HashMap<>();
            secondGuardianData.put("name", "테스트보호자2");
            secondGuardianData.put("role", UserRole.PARENT.name());
            secondGuardianData.put("accepts_requests", false);
            await(secondGuardianRef.set(secondGuardianData));

            // 3. 가상 교사 계정 생성
            auth.signOut();

            AuthResult teacherResult = await(
                    auth.createUserWithEmailAndPassword(
                            teacherEmail,
                            PASSWORD
                    )
            );

            assertNotNull(teacherResult.getUser());

            teacherUid = teacherResult.getUser().getUid();

            DocumentReference teacherRef =
                    db.collection(FirestorePaths.USERS)
                            .document(teacherUid);

            Map<String, Object> teacherData =
                    new HashMap<>();

            teacherData.put("name", "테스트교사");
            teacherData.put("role", UserRole.TEACHER.name());
            teacherData.put("kg_id", kgId);

            await(teacherRef.set(teacherData));

            // 4. 테스트 유치원과 반 생성
            Map<String, Object> kgData = new HashMap<>();
            kgData.put("name", "Part A 테스트 유치원");
            kgData.put("invite_code", "test-" + testId);

            await(kgRef.set(kgData));

            Map<String, Object> classData =
                    new HashMap<>();

            classData.put("name", "테스트반");
            classData.put("teacher_id", teacherUid);

            await(classRef.set(classData));

            // 5. 보호자로 다시 로그인
            auth.signOut();

            await(auth.signInWithEmailAndPassword(
                    guardianEmail,
                    PASSWORD
            ));

            // 5. 가입 승인용 아이 등록 요청
            Child firstChild = createTestChild(
                    kgId,
                    classId,
                    guardianUid,
                    "승인테스트아이",
                    secondGuardianUid
            );

            approvedChildId = await(
                    repository.requestChildEnrollment(firstChild)
            );

            // 본인 외 보호자의 목록 조회는 차단한다.
            assertTaskFails(repository.getChildrenByGuardian(secondGuardianUid));

            // 존재하지 않는 사진을 대표 사진으로 지정할 수 없다.
            assertTaskFails(repository.updateMainPhoto(approvedChildId, "missing_photo"));

            // 6. 가입 거절용 아이 등록 요청
            Child secondChild = createTestChild(
                    kgId,
                    classId,
                    guardianUid,
                    "거절테스트아이"
            );

            rejectedChildId = await(
                    repository.requestChildEnrollment(secondChild)
            );

            DocumentReference approvedRef =
                    db.collection(FirestorePaths.CHILDREN)
                            .document(approvedChildId);

            DocumentReference rejectedRef =
                    db.collection(FirestorePaths.CHILDREN)
                            .document(rejectedChildId);

            // 두 아이 모두 승인 대기 상태인지 확인
            assertEquals(
                    ChildStatus.PENDING,
                    read(approvedRef).getLong("status").intValue()
            );

            assertEquals(
                    ChildStatus.PENDING,
                    read(rejectedRef).getLong("status").intValue()
            );

            // 7. 교사로 로그인
            auth.signOut();

            await(auth.signInWithEmailAndPassword(
                    teacherEmail,
                    PASSWORD
            ));

            // 8. 가입 대기 목록 조회
            QuerySnapshot pendingChildren = await(
                    repository.getPendingChildrenByClass(classId)
            );

            assertTrue(
                    containsDocument(pendingChildren, approvedChildId)
            );

            assertTrue(
                    containsDocument(pendingChildren, rejectedChildId)
            );

            // 9. 첫 번째 아이 승인
            await(repository.approveChildEnrollment(approvedChildId));

            DocumentSnapshot approvedSnapshot =
                    read(approvedRef);

            assertEquals(
                    ChildStatus.APPROVED,
                    approvedSnapshot.getLong("status").intValue()
            );

            assertEquals(
                    teacherUid,
                    approvedSnapshot.getString("decided_by")
            );

            assertNotNull(
                    approvedSnapshot.getTimestamp("decided_at")
            );

            // 승인된 아이의 두 보호자 모두 기관 ID가 갱신돼야 함
            assertEquals(
                    kgId,
                    read(guardianRef).getString("kg_id")
            );
            assertEquals(
                    kgId,
                    read(secondGuardianRef).getString("kg_id")
            );

            // 교사는 보호자 전용 정보 수정 작업을 수행할 수 없다.
            assertTaskFails(repository.updateChildInfo(
                    approvedChildId, "변경불가", "2020-01-01", "F"));

            // 10. 두 번째 아이 거절
            await(repository.rejectChildEnrollment(
                    rejectedChildId
            ));

            DocumentSnapshot rejectedSnapshot =
                    read(rejectedRef);

            assertEquals(
                    ChildStatus.REJECTED,
                    rejectedSnapshot.getLong("status").intValue()
            );

            assertEquals(
                    teacherUid,
                    rejectedSnapshot.getString("decided_by")
            );

            // 11. 승인된 원생 목록 확인
            QuerySnapshot approvedChildren = await(
                    repository.getApprovedChildrenByClass(classId)
            );

            assertTrue(
                    containsDocument(
                            approvedChildren,
                            approvedChildId
                    )
            );

            assertFalse(
                    containsDocument(
                            approvedChildren,
                            rejectedChildId
                    )
            );

            // 보호자는 자신의 아이를 조회하고 기본정보를 수정할 수 있다.
            auth.signOut();
            await(auth.signInWithEmailAndPassword(guardianEmail, PASSWORD));
            assertEquals(approvedChildId, await(repository.getChild(approvedChildId)).child_id);
            await(repository.updateChildInfo(
                    approvedChildId, "정보수정아이", "2020-01-01", "F"));
            assertEquals("정보수정아이", read(approvedRef).getString("name"));

            // 존재하는 사진은 대표 사진으로 설정 가능하다.
            DocumentReference photoRef = approvedRef.collection(FirestorePaths.PHOTOS)
                    .document("test_main_photo");
            Map<String, Object> photoData = new HashMap<>();
            photoData.put("image_ref", "test/photo.jpg");
            await(photoRef.set(photoData));
            await(repository.updateMainPhoto(approvedChildId, photoRef.getId()));
            assertEquals(photoRef.getId(), read(approvedRef).getString("main_photo_id"));

            testPassed = true;

        } finally {

            // 대표 사진 테스트 문서 정리
            if (approvedChildId != null) {
                safeDelete(db.collection(FirestorePaths.CHILDREN)
                        .document(approvedChildId).collection(FirestorePaths.PHOTOS)
                        .document("test_main_photo"), cleanupErrors);
            }

            // 테스트용으로 생성한 문서만 삭제
            if (approvedChildId != null) {
                safeDelete(
                        db.collection(FirestorePaths.CHILDREN)
                                .document(approvedChildId),
                        cleanupErrors
                );
            }

            if (rejectedChildId != null) {
                safeDelete(
                        db.collection(FirestorePaths.CHILDREN)
                                .document(rejectedChildId),
                        cleanupErrors
                );
            }

            safeDelete(classRef, cleanupErrors);
            safeDelete(kgRef, cleanupErrors);

            if (guardianUid != null) {
                safeDelete(
                        db.collection(FirestorePaths.USERS)
                                .document(guardianUid),
                        cleanupErrors
                );
            }

            if (secondGuardianUid != null) {
                safeDelete(
                        db.collection(FirestorePaths.USERS)
                                .document(secondGuardianUid),
                        cleanupErrors
                );
            }

            if (teacherUid != null) {
                safeDelete(
                        db.collection(FirestorePaths.USERS)
                                .document(teacherUid),
                        cleanupErrors
                );
            }

            // 테스트용 Firebase Auth 계정 삭제
            if (teacherUid != null) {
                safeDeleteAuthAccount(
                        teacherEmail,
                        teacherUid,
                        cleanupErrors
                );
            }

            if (secondGuardianUid != null) {
                safeDeleteAuthAccount(
                        secondGuardianEmail,
                        secondGuardianUid,
                        cleanupErrors
                );
            }

            if (guardianUid != null) {
                safeDeleteAuthAccount(
                        guardianEmail,
                        guardianUid,
                        cleanupErrors
                );
            }

            auth.signOut();

            // 성공 테스트라도 정리 실패 시 통과 처리하지 않음
            if (testPassed && !cleanupErrors.isEmpty()) {
                fail(
                        "테스트는 성공했지만 데이터 정리가 실패했습니다: "
                                + cleanupErrors
                );
            }
        }
    }

    private Child createTestChild(
            String kgId,
            String classId,
            String guardianUid,
            String name) {
        return createTestChild(kgId, classId, guardianUid, name, null);
    }

    private Child createTestChild(
            String kgId,
            String classId,
            String guardianUid,
            String name,
            String secondGuardianUid) {

        Child child = new Child();

        child.kg_id = kgId;
        child.class_id = classId;
        child.name = name;
        child.birth_date = "2020-01-01";
        child.gender = "F";

        child.guardian_ids = secondGuardianUid == null
                ? Arrays.asList(guardianUid)
                : Arrays.asList(guardianUid, secondGuardianUid);

        ChildGuardian guardian = new ChildGuardian();
        guardian.relation = "mother";
        guardian.is_primary = true;

        child.guardians = new HashMap<>();
        child.guardians.put(guardianUid, guardian);

        if (secondGuardianUid != null) {
            ChildGuardian secondGuardian = new ChildGuardian();
            secondGuardian.relation = "father";
            secondGuardian.is_primary = false;
            child.guardians.put(secondGuardianUid, secondGuardian);
        }

        return child;
    }

    private boolean containsDocument(
            QuerySnapshot snapshot,
            String documentId) {

        for (DocumentSnapshot document
                : snapshot.getDocuments()) {

            if (document.getId().equals(documentId)) {
                return true;
            }
        }

        return false;
    }

    private void assertTaskFails(Task<?> task) throws Exception {
        try {
            await(task);
            fail("권한 또는 데이터 검증이 필요한 작업이 성공했습니다.");
        } catch (java.util.concurrent.ExecutionException expected) {
            assertNotNull(expected.getCause());
        }
    }

    private void safeDelete(
            DocumentReference reference,
            List<String> errors) {

        try {
            await(reference.delete());
        } catch (Exception e) {
            errors.add(
                    reference.getPath() + ": " + e.getMessage()
            );
        }
    }

    private void safeDeleteAuthAccount(
            String email,
            String expectedUid,
            List<String> errors) {

        try {
            auth.signOut();

            AuthResult result = await(
                    auth.signInWithEmailAndPassword(
                            email,
                            PASSWORD
                    )
            );

            FirebaseUser user = result.getUser();

            if (user == null
                    || !expectedUid.equals(user.getUid())) {

                errors.add(
                        "Auth 계정 UID 불일치: " + email
                );

                return;
            }

            await(user.delete());

        } catch (Exception e) {
            errors.add(
                    "Auth 계정 삭제 실패: "
                            + email + " / " + e.getMessage()
            );
        }
    }
}