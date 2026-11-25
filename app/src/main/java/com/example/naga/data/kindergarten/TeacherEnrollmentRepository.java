package com.example.naga.data.kindergarten;

import android.util.Log;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.TeacherRequest;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.repository.NotificationSender;
import com.example.naga.data.noti.FirestoreNotificationSender;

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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    private static final String TAG = "TeacherEnrollmentRepo";

    private final FirebaseAuth auth;
    private final FirebaseFirestore db;
    private final KindergartenRepository kindergartenRepository;

    public TeacherEnrollmentRepository() {
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        kindergartenRepository = new KindergartenRepository();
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

    /**
     * 초대코드 확인 후 교사 원 가입 신청.
     *
     * 신청 시:
     * user_id = 신청자 UID
     * status = 0
     * requested_at = 서버 시각
     *
     * 원 가입 승인이 완료되기 전까지 users.kg_id는 유지한다.
     *
     * 이미 승인 대기 또는 승인 상태인 신청은 중복 생성하지 않는다.
     * 이전 신청이 거절된 경우에는 다시 신청할 수 있다.
     */
    public Task<Void> requestJoinByInviteCode(String inviteCode) {

        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(inviteCode)) {
            return error("초대코드를 입력해주세요.");
        }

        String uid = currentUser.getUid();
        String code = inviteCode.trim();

        return kindergartenRepository
                .getKindergartenByInviteCode(code)
                .onSuccessTask(kindergarten -> {

                    String kgId = kindergarten.kg_id;

                    if (isBlank(kgId)) {
                        return error("원 ID를 확인할 수 없습니다.");
                    }

                    DocumentReference userDocument = userRef(uid);
                    DocumentReference kgDocument = kindergartenRef(kgId);
                    DocumentReference requestDocument = requestRef(kgId, uid);

                    return db.<Void>runTransaction(tx -> {

                        DocumentSnapshot userSnapshot =
                                tx.get(userDocument);

                        DocumentSnapshot kgSnapshot =
                                tx.get(kgDocument);

                        DocumentSnapshot requestSnapshot =
                                tx.get(requestDocument);

                        User user = userSnapshot.toObject(User.class);
                        Kindergarten currentKg =
                                kgSnapshot.toObject(Kindergarten.class);

                        if (user == null) {
                            throw failure("회원정보가 없습니다.");
                        }

                        if (!UserRole.TEACHER.name().equals(user.role)) {
                            throw failure("교사 계정만 원 가입을 신청할 수 있습니다.");
                        }

                        if (!isBlank(user.kg_id)) {
                            throw failure("이미 소속된 원이 있습니다.");
                        }

                        if (currentKg == null
                                || !code.equals(currentKg.invite_code)) {
                            throw failure("초대코드가 유효하지 않습니다.");
                        }

                        if (currentKg.invite_code_expires_at != null
                                && currentKg.invite_code_expires_at
                                .toDate().getTime()
                                <= System.currentTimeMillis()) {

                            throw failure("만료된 초대코드입니다.");
                        }

                        if (requestSnapshot.exists()) {

                            TeacherRequest existing =
                                    requestSnapshot.toObject(
                                            TeacherRequest.class);

                            if (existing == null) {
                                throw failure("기존 신청 정보를 확인할 수 없습니다.");
                            }

                            if (existing.status == PENDING) {
                                throw failure("이미 가입 승인을 기다리고 있습니다.");
                            }

                            if (existing.status == APPROVED) {
                                throw failure("이미 승인된 가입 신청입니다.");
                            }
                        }

                        Map<String, Object> request = new LinkedHashMap<>();
                        request.put("user_id", uid);
                        request.put("status", PENDING);
                        request.put("requested_at",
                                FieldValue.serverTimestamp());
                        request.put("decided_at", null);
                        request.put("decided_by", null);

                        tx.set(requestDocument, request);

                        return null;
                    }).onSuccessTask(v -> notifyTeachersJoinRequest(kgId, uid));
                });
    }

    /** 그 원의 교사 전원에게 교사 가입 신청 알림. 실패해도 로그만 남긴다 (신청은 성공) */
    private Task<Void> notifyTeachersJoinRequest(String kgId, String applicantUid) {
        NotificationSender sender = new FirestoreNotificationSender(db);
        return db.collection(FirestorePaths.USERS)
                .whereEqualTo("kg_id", kgId)
                .whereEqualTo("role", UserRole.TEACHER.name())
                .get()
                .onSuccessTask(snap -> {
                    List<Task<Void>> sends = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snap) {
                        sends.add(sender.send(doc.getId(), NotiType.JOIN_REQUEST,
                                "교사 가입 신청", "새 선생님이 원 가입을 신청했어요",
                                RefType.TEACHER_REQUEST, applicantUid));
                    }
                    return Tasks.whenAll(sends);
                })
                .continueWith(t -> {
                    if (!t.isSuccessful()) Log.w(TAG, "교사 가입 신청 알림 실패", t.getException());
                    return (Void) null;
                });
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