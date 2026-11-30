package com.example.naga.data.kindergarten;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.TeacherRequest;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.RefType;

import com.google.firebase.Timestamp;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/**
 * 교사의 원 가입 신청 및 승인 관리.
 *
 * 회원가입(AuthRepository)과 별도로 동작한다.
 *
 * Firestore:
 * kindergartens/{kgId}/teacher_requests/{uid}
 *
 * 상태:
 * 0 = 승인 대기
 * 1 = 승인
 * 2 = 거절
 *
 * 승인 전에는 users/{uid}.kg_id를 변경하지 않는다.
 */
public class TeacherEnrollmentRepository {

    public static final int PENDING = 0;
    public static final int APPROVED = 1;
    public static final int REJECTED = 2;

    // 교사 가입 결과 알림 문구 (firestore.rules의 validTeacherResultNoti와 정확히 같아야 함)
    static final String RESULT_TITLE_APPROVED = "원 가입 승인";
    static final String RESULT_TITLE_REJECTED = "원 가입 거절";
    static final String RESULT_BODY_APPROVED = "원 가입 신청이 승인됐어요. 이제 우리 원 기능을 쓸 수 있어요";
    static final String RESULT_BODY_REJECTED = "원 가입 신청이 거절됐어요. 초대코드로 다시 신청할 수 있어요";

    private final FirebaseAuth auth;
    private final FirebaseFirestore db;
    private final FirebaseFunctions functions;

    public TeacherEnrollmentRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance(), FirebaseFunctions.getInstance("asia-northeast3"));
    }

    public TeacherEnrollmentRepository(FirebaseAuth auth, FirebaseFirestore db, FirebaseFunctions functions) {
        this.auth = auth;
        this.db = db;
        this.functions = functions;
    }

    private DocumentReference userRef(String uid) {
        return db.collection(FirestorePaths.USERS)
                .document(uid);
    }

    private DocumentReference requestRef(
            String kgId,
            String uid) {

        return FirestorePaths.teacherRequest(db, kgId, uid);
    }

    /**
     * 초대코드 확인 후 교사 원 가입 신청.
     *
     * 초대코드 검증 및 가입 신청 문서 생성은
     * Cloud Functions에서 처리한다.
     *
     * 원 가입 승인이 완료되기 전까지 users.kg_id는 유지한다.
     */
    public Task<Void> requestJoinByInviteCode(String inviteCode) {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(inviteCode)) {
            return error("초대코드를 입력해주세요.");
        }

        String code = inviteCode.trim();

        if (!code.matches("[A-Z0-9]{6}")) {
            return error("초대코드는 영문 대문자와 숫자로 구성된 6자리여야 합니다.");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("invite_code", code);

        return functions
                .getHttpsCallable("requestTeacherEnrollment")
                .call(data)
                .onSuccessTask(result ->
                        Tasks.<Void>forResult(null)
                );
    }

    /** 본인의 승인 대기 중인 교사 가입 신청 취소. */
    public Task<Void> cancelTeacherEnrollment(String kgId) {

        if (auth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("원 ID가 필요합니다.");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kg_id", kgId);

        return functions
                .getHttpsCallable("cancelTeacherEnrollment")
                .call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    /**
     * 특정 원에 들어온 교사 가입 신청 목록.
     *
     * 승인 대기(status=0)인 신청만 반환한다.
     */
    public Task<List<TeacherRequest>> getTeacherRequests(String kgId) {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId)) {
            return error("원 ID가 필요합니다.");
        }

        String myUid = currentUser.getUid();

        return userRef(myUid).get()
                .onSuccessTask(userSnapshot -> {

                    User user = userSnapshot.toObject(User.class);

                    if (user == null
                            || !UserRole.TEACHER.name().equals(user.role)
                            || !kgId.equals(user.kg_id)) {

                        return error("소속 원의 교사만 신청 목록을 볼 수 있습니다.");
                    }

                    return FirestorePaths.teacherRequests(db, kgId)
                            .whereEqualTo("status", PENDING)
                            .get()
                            .onSuccessTask(snapshot -> {

                                List<TeacherRequest> requests =
                                        snapshot.toObjects(TeacherRequest.class);

                                return Tasks.forResult(requests);
                            });
                });
    }

    /**
     * 현재 로그인한 교사의 가입 신청 상태 조회.
     *
     * 반환값:
     * Map<원 ID, TeacherRequest>
     *
     * user_id 필드를 기준으로 collectionGroup 검색한다.
     */
    public Task<Map<String, TeacherRequest>> getMyTeacherRequests() {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        String uid = currentUser.getUid();

        return db.collectionGroup(FirestorePaths.TEACHER_REQUESTS)
                .whereEqualTo("user_id", uid)
                .get()
                .onSuccessTask(snapshot -> {

                    Map<String, TeacherRequest> result =
                            new LinkedHashMap<>();

                    for (QueryDocumentSnapshot document : snapshot) {

                        DocumentReference kgDocument =
                                document.getReference()
                                        .getParent()
                                        .getParent();

                        if (kgDocument == null) {
                            continue;
                        }

                        TeacherRequest request =
                                document.toObject(TeacherRequest.class);

                        if (request != null) {
                            result.put(kgDocument.getId(), request);
                        }
                    }

                    return Tasks.forResult(result);
                });
    }

    /**
     * 교사 원 가입 승인·거절.
     *
     * 처리 권한:
     * 해당 원에 소속된 교사.
     *
     * 승인:
     * teacher_requests.status = 1
     * users/{teacherUid}.kg_id = kgId
     *
     * 거절:
     * teacher_requests.status = 2
     * users.kg_id 변경 없음
     *
     * 두 문서는 트랜잭션으로 처리한다.
     */
    public Task<Void> decideTeacherRequest(
            String kgId,
            String teacherUid,
            boolean approve) {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(kgId) || isBlank(teacherUid)) {
            return error("원 ID와 신청 교사 UID가 필요합니다.");
        }

        String approverUid = currentUser.getUid();

        if (approverUid.equals(teacherUid)) {
            return error("본인의 가입 신청은 직접 승인하거나 거절할 수 없습니다.");
        }

        DocumentReference approverDocument = userRef(approverUid);
        DocumentReference applicantDocument = userRef(teacherUid);
        DocumentReference requestDocument =
                requestRef(kgId, teacherUid);

        return db.<Void>runTransaction(tx -> {

            DocumentSnapshot approverSnapshot =
                    tx.get(approverDocument);

            DocumentSnapshot applicantSnapshot =
                    tx.get(applicantDocument);

            DocumentSnapshot requestSnapshot =
                    tx.get(requestDocument);

            User approver =
                    approverSnapshot.toObject(User.class);

            User applicant =
                    applicantSnapshot.toObject(User.class);

            TeacherRequest request =
                    requestSnapshot.toObject(TeacherRequest.class);

            if (approver == null
                    || !UserRole.TEACHER.name().equals(approver.role)
                    || !kgId.equals(approver.kg_id)) {

                throw failure("해당 원에 소속된 교사만 승인·거절할 수 있습니다.");
            }

            if (applicant == null
                    || !UserRole.TEACHER.name().equals(applicant.role)) {

                throw failure("신청 교사의 회원정보가 올바르지 않습니다.");
            }

            if (request == null) {
                throw failure("가입 신청 정보가 없습니다.");
            }

            if (!teacherUid.equals(request.user_id)) {
                throw failure("가입 신청자 정보가 일치하지 않습니다.");
            }

            if (request.status != PENDING) {
                throw failure("승인 대기 중인 신청만 처리할 수 있습니다.");
            }

            if (approve && !isBlank(applicant.kg_id)) {
                throw failure("신청 교사가 이미 다른 원에 소속되어 있습니다.");
            }

            tx.update(
                    requestDocument,
                    "status", approve ? APPROVED : REJECTED,
                    "decided_at", FieldValue.serverTimestamp(),
                    "decided_by", approverUid
            );

            if (approve) {
                tx.update(
                        applicantDocument,
                        "kg_id", kgId
                );
            }

            // 신청한 교사에게 가입 결과 알림 (결정과 같은 트랜잭션)
            // 알림 ID를 신청 1건당 하나로 고정한다: join_result_{kgId}_{신청 시각 ms}
            // (보안 규칙이 같은 ID·실제 결정과 맞는 제목일 때만 허용)
            Timestamp requestedAt = requestSnapshot.getTimestamp("requested_at");

            if (requestedAt == null) {
                throw failure("가입 신청 시각 정보가 없습니다.");
            }

            long requestedMillis = requestedAt.getSeconds() * 1000L
                    + requestedAt.getNanoseconds() / 1_000_000;

            Map<String, Object> noti = new HashMap<>();
            noti.put("noti_type", NotiType.JOIN_RESULT.name());
            noti.put("title", approve ? RESULT_TITLE_APPROVED : RESULT_TITLE_REJECTED);
            noti.put("body", approve ? RESULT_BODY_APPROVED : RESULT_BODY_REJECTED);
            noti.put("ref_type", RefType.KINDERGARTEN.name());
            noti.put("ref_id", kgId);
            noti.put("is_read", false);
            noti.put("created_at", FieldValue.serverTimestamp());

            tx.set(
                    FirestorePaths.notifications(db, teacherUid)
                            .document("join_result_" + kgId + "_" + requestedMillis),
                    noti
            );

            return null;
        });
    }

    /** 가입 승인 */
    public Task<Void> approveTeacher(
            String kgId,
            String teacherUid) {

        return decideTeacherRequest(kgId, teacherUid, true);
    }

    /** 가입 거절 */
    public Task<Void> rejectTeacher(
            String kgId,
            String teacherUid) {

        return decideTeacherRequest(kgId, teacherUid, false);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static FirebaseFirestoreException failure(String message) {
        return new FirebaseFirestoreException(
                message,
                FirebaseFirestoreException.Code.FAILED_PRECONDITION
        );
    }

    private static <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}