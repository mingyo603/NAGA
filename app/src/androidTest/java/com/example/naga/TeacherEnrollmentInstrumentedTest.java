package com.example.naga;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.TeacherRequest;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.kindergarten.KindergartenManagementRepository;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.TeacherEnrollmentRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;

import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class TeacherEnrollmentInstrumentedTest {

    private static final String TAG = "TeacherEnrollmentTest";
    private static final String PASSWORD = "Test123456!";

    private final KindergartenTestEmulator emulator = new KindergartenTestEmulator();
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private KindergartenManagementRepository management;
    private KindergartenRepository kindergartenRepository;
    private TeacherEnrollmentRepository enrollment;

    @Before public void setUp() {
        emulator.open();
        auth = emulator.auth;
        db = emulator.db;
        management = new KindergartenManagementRepository(auth, emulator.functions);
        kindergartenRepository = new KindergartenRepository(auth, db, emulator.functions);
        enrollment = new TeacherEnrollmentRepository(auth, db, emulator.functions);
    }

    @After public void tearDown() throws Exception { emulator.close(); }

    private static class TestAccount {

        final String email;
        String uid;

        TestAccount(String email) {
            this.email = email;
        }
    }

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentReference userRef(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid);
    }

    private DocumentReference kindergartenRef(String kgId) {
        return db.collection(FirestorePaths.KINDERGARTENS)
                .document(kgId);
    }

    private DocumentReference requestRef(String kgId, String uid) {
        return FirestorePaths.teacherRequest(db, kgId, uid);
    }

    private void createTeacher(TestAccount account) throws Exception {

        auth.signOut();

        FirebaseUser created = await(
                auth.createUserWithEmailAndPassword(
                        account.email,
                        PASSWORD
                )
        ).getUser();

        assertNotNull("테스트 계정 생성 실패", created);

        account.uid = created.getUid();

        Map<String, Object> userData = new HashMap<>();
        userData.put("role", UserRole.TEACHER.name());
        userData.put("name", "원 가입 테스트 교사");
        userData.put("kg_id", null);
        userData.put("accepts_requests", false);
        userData.put("home_geo", null);
        userData.put("profile_img", null);

        KindergartenTestEmulator.seed(userRef(account.uid).getPath(), userData);
    }

    private void signIn(TestAccount account) throws Exception {

        assertNotNull("계정 UID가 없습니다.", account.uid);

        auth.signOut();

        FirebaseUser signedIn = await(
                auth.signInWithEmailAndPassword(
                        account.email,
                        PASSWORD
                )
        ).getUser();

        assertNotNull("로그인 실패", signedIn);
        assertEquals(account.uid, signedIn.getUid());
    }

    private User getUser(String uid) throws Exception {

        User user = await(userRef(uid).get())
                .toObject(User.class);

        assertNotNull("회원정보가 없습니다: " + uid, user);

        return user;
    }

    private TeacherRequest findRequest(
            List<TeacherRequest> requests,
            String uid) {

        for (TeacherRequest request : requests) {

            if (request != null && uid.equals(request.user_id)) {
                return request;
            }
        }

        return null;
    }

    @Test(timeout = 300000)
    public void kindergartenEnrollment_fullFlow() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        TestAccount owner = new TestAccount(
                "naga-owner-" + testId + "@example.com"
        );

        TestAccount approvedTeacher = new TestAccount(
                "naga-approved-" + testId + "@example.com"
        );

        TestAccount rejectedTeacher = new TestAccount(
                "naga-rejected-" + testId + "@example.com"
        );

        List<TestAccount> accounts = new ArrayList<>();
        accounts.add(owner);
        accounts.add(approvedTeacher);
        accounts.add(rejectedTeacher);

        List<String> cleanupErrors = new ArrayList<>();

        String kgId = null;
        String firstCode = null;
        String renewedCode = null;
        boolean testPassed = false;

        try {

            // 1. 원을 생성할 교사 계정 준비
            createTeacher(owner);

            assertNull(getUser(owner.uid).kg_id);

            // 2. 새 원 만들기
            kgId = await(
                    management.createKindergarten(
                            "Part A 원 가입 테스트 " + testId,
                            "테스트용 가상 주소",
                            new GeoPoint(37.5665, 126.9780)
                    )
            );

            assertNotNull("생성된 원 ID가 없습니다.", kgId);
            assertFalse(kgId.trim().isEmpty());

            // 3. 원 생성 후 소속 연결 확인
            assertEquals(kgId, getUser(owner.uid).kg_id);

            Kindergarten kindergarten = await(
                    kindergartenRepository.getKindergarten(kgId)
            );

            assertNotNull(kindergarten);
            assertEquals(kgId, kindergarten.kg_id);

            firstCode = kindergarten.invite_code;

            assertNotNull("초대코드가 없습니다.", firstCode);
            assertTrue(
                    "초대코드는 영문 대문자와 숫자를 포함한 6자리여야 합니다.",
                    firstCode.matches("(?=.*[A-Z])(?=.*[0-9])[A-Z0-9]{6}")
            );

            assertNotNull(
                    "초대코드 만료 시각이 없습니다.",
                    kindergarten.invite_code_expires_at
            );

            // 4. 초대코드 재발급
            renewedCode = await(
                    management.regenerateInviteCode()
            );

            assertNotNull(renewedCode);
            assertTrue(renewedCode.matches("(?=.*[A-Z])(?=.*[0-9])[A-Z0-9]{6}"));

            Kindergarten renewedKindergarten = await(
                    kindergartenRepository.getKindergarten(kgId)
            );

            assertEquals(
                    renewedCode,
                    renewedKindergarten.invite_code
            );

            // 5. 두 번째 교사 계정 생성
            createTeacher(approvedTeacher);

            assertNull(getUser(approvedTeacher.uid).kg_id);

            // 6. 초대코드로 원 가입 신청
            await(
                    enrollment.requestJoinByInviteCode(renewedCode)
            );

            // 7. 가입 신청 상태 확인
            TeacherRequest pending = await(
                    requestRef(kgId, approvedTeacher.uid).get()
            ).toObject(TeacherRequest.class);

            assertNotNull(pending);
            assertEquals(approvedTeacher.uid, pending.user_id);
            assertEquals(TeacherEnrollmentRepository.PENDING,
                    pending.status);
            assertNotNull(pending.requested_at);

            // 가입 신청만으로는 원 소속이 지정되지 않음
            assertNull(getUser(approvedTeacher.uid).kg_id);

            // 8. 내 원 가입 신청 상태 조회
            Map<String, TeacherRequest> myRequests = await(
                    enrollment.getMyTeacherRequests()
            );

            assertTrue(myRequests.containsKey(kgId));
            assertEquals(
                    TeacherEnrollmentRepository.PENDING,
                    myRequests.get(kgId).status
            );

            // 9. 원 소속 교사로 로그인
            signIn(owner);

            // 10. 가입 요청 목록에서 신청자 확인
            List<TeacherRequest> requests = await(
                    enrollment.getTeacherRequests(kgId)
            );

            TeacherRequest requestedTeacher = findRequest(
                    requests,
                    approvedTeacher.uid
            );

            assertNotNull(
                    "가입 요청 목록에 신청자가 없습니다.",
                    requestedTeacher
            );

            // 11. 교사 원 가입 승인
            await(
                    enrollment.approveTeacher(
                            kgId,
                            approvedTeacher.uid
                    )
            );

            // 12. 신청 상태가 승인으로 변경됐는지 확인
            TeacherRequest approved = await(
                    requestRef(kgId, approvedTeacher.uid).get()
            ).toObject(TeacherRequest.class);

            assertNotNull(approved);
            assertEquals(
                    TeacherEnrollmentRepository.APPROVED,
                    approved.status
            );
            assertNotNull(approved.decided_at);
            assertEquals(owner.uid, approved.decided_by);

            // 승인된 신청은 승인 대기 목록에서 제외되어야 한다.
            List<TeacherRequest> afterApproval = await(
                    enrollment.getTeacherRequests(kgId)
            );
            assertNull(findRequest(afterApproval, approvedTeacher.uid));

            // 13. 승인된 교사로 로그인해 소속 원 확인
            signIn(approvedTeacher);

            assertEquals(
                    kgId,
                    getUser(approvedTeacher.uid).kg_id
            );

            // 14. 세 번째 교사 계정 생성
            createTeacher(rejectedTeacher);

            // 15. 별도 가입 신청
            await(
                    enrollment.requestJoinByInviteCode(renewedCode)
            );

            assertNull(getUser(rejectedTeacher.uid).kg_id);

            // 16. 원 소속 교사가 가입 거절
            signIn(owner);

            await(
                    enrollment.rejectTeacher(
                            kgId,
                            rejectedTeacher.uid
                    )
            );

            // 17. 거절 상태 확인
            TeacherRequest rejected = await(
                    requestRef(kgId, rejectedTeacher.uid).get()
            ).toObject(TeacherRequest.class);

            assertNotNull(rejected);
            assertEquals(
                    TeacherEnrollmentRepository.REJECTED,
                    rejected.status
            );
            assertNotNull(rejected.decided_at);
            assertEquals(owner.uid, rejected.decided_by);

            // 승인·거절된 신청은 모두 승인 대기 목록에 없어야 한다.
            List<TeacherRequest> afterRejection = await(
                    enrollment.getTeacherRequests(kgId)
            );
            assertTrue("승인 대기 신청이 없어야 합니다.", afterRejection.isEmpty());

            // 18. 거절된 교사의 원 소속은 없어야 함
            signIn(rejectedTeacher);

            assertNull(getUser(rejectedTeacher.uid).kg_id);

            // 19. 테스트 완료
            testPassed = true;

        } finally {

            // 테스트 전용 원과 신청 문서 삭제
            // 가능하면 원 생성자 계정으로 정리
            if (owner.uid != null) {

                try {
                    signIn(owner);

                    if (kgId != null) {

                        if (approvedTeacher.uid != null) {
                            safeDelete(
                                    requestRef(
                                            kgId,
                                            approvedTeacher.uid
                                    ),
                                    cleanupErrors
                            );
                        }

                        if (rejectedTeacher.uid != null) {
                            safeDelete(
                                    requestRef(
                                            kgId,
                                            rejectedTeacher.uid
                                    ),
                                    cleanupErrors
                            );
                        }

                        if (firstCode != null) safeDelete(db.document("invite_codes/" + firstCode), cleanupErrors);
                        if (renewedCode != null) safeDelete(db.document("invite_codes/" + renewedCode), cleanupErrors);
                        safeDelete(
                                kindergartenRef(kgId),
                                cleanupErrors
                        );
                    }

                } catch (Exception e) {

                    cleanupErrors.add(
                            "원 및 가입 신청 정리 실패: "
                                    + e.getMessage()
                    );
                }
            }

            // 테스트 전용 회원 문서와 Auth 계정 정리
            for (TestAccount account : accounts) {

                if (account.uid == null) {
                    continue;
                }

                try {

                    signIn(account);
                    KindergartenTestEmulator.deleteNotifications(account.uid);
                    safeDelete(db.document("invite_attempts/" + account.uid), cleanupErrors);

                    safeDelete(
                            userRef(account.uid),
                            cleanupErrors
                    );

                    FirebaseUser current = auth.getCurrentUser();

                    if (current != null
                            && account.uid.equals(current.getUid())) {

                        await(current.delete());
                    }

                } catch (Exception e) {

                    cleanupErrors.add(
                            "계정 정리 실패 (" + account.uid + "): "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            if (!cleanupErrors.isEmpty()) {

                Log.e(
                        TAG,
                        "테스트 데이터 정리 문제: " + cleanupErrors
                );

                if (testPassed) {
                    fail(
                            "기능 검증은 통과했지만 "
                                    + "테스트 데이터 정리에 실패했습니다: "
                                    + cleanupErrors
                    );
                }
            }
        }
    }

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