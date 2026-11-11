package com.example.naga.data.pickup;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.repository.NotificationSender;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.Transaction;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * daily_pickups 읽기·쓰기 (파트 B).
 * 화면에서는 이 클래스의 함수만 호출한다.
 * 캘린더 일정도 daily_pickups/{childId}_{yyyyMMdd} 문서로 저장한다 (미래 날짜 포함).
 */
public class PickupRepository {

    /** 실시간 구독 결과를 화면에 넘겨줄 때 쓰는 콜백 */
    public interface Listener<T> {
        void onChanged(T value);
        void onError(Exception e);
    }

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    private final FirebaseFirestore db;
    private final NotificationSender notificationSender;

    public PickupRepository(FirebaseFirestore db, NotificationSender notificationSender) {
        this.db = db;
        this.notificationSender = notificationSender;
    }

    // ── 날짜 ─────────────────────────────────────────

    /** 오늘 날짜 "2026-11-12" (pickup_date 필드용) */
    public static String today() {
        return format("yyyy-MM-dd", new Date());
    }

    /** 오늘 날짜 "20261112" (문서 ID용) */
    public static String todayCompact() {
        return format("yyyyMMdd", new Date());
    }

    private static String format(String pattern, Date date) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(date);
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    private DocumentReference childRef(String childId) {
        return db.collection(FirestorePaths.CHILDREN).document(childId);
    }

    // ── 1. 오늘 하원 일정 생성 ─────────────────────────

    /**
     * 오늘 하원 문서가 없으면 만들고, 있으면 그대로 돌려준다.
     * 앱을 열 때 호출한다. 캘린더에 미리 등록한 일정이 있으면 그 문서를 그대로 쓴다.
     * 등록하지 않은 날은 scheduled_time을 비워 두고, 데려갈 사람은 주 보호자로 한다.
     * 가입 승인된 아이만 만든다.
     */
    public Task<DailyPickup> ensureTodayPickup(String childId) {
        Date now = new Date();
        String pickupId = FirestorePaths.pickupId(childId, format("yyyyMMdd", now));
        DocumentReference ref = pickupRef(pickupId);

        return db.runTransaction(tx -> {
            DocumentSnapshot existing = tx.get(ref);
            if (existing.exists()) {
                return existing.toObject(DailyPickup.class);
            }

            Child child = readApprovedChild(tx, childId);
            DailyPickup p = newPickup(childId, child, now);
            p.scheduled_time = null;    // 보호자가 캘린더·홈에서 입력
            p.guardian_id = requirePrimaryGuardian(child, childId);

            tx.set(ref, p);
            p.pickup_id = pickupId;
            return p;
        });
    }

    // ── 2. 오늘 하원 현황 (학부모 홈) ──────────────────

    /** 아이의 오늘 하원 문서를 실시간 구독한다. 아직 문서가 없으면 null을 넘긴다. */
    public ListenerRegistration listenTodayPickup(String childId, Listener<DailyPickup> listener) {
        String pickupId = FirestorePaths.pickupId(childId, todayCompact());
        return pickupRef(pickupId).addSnapshotListener((snap, e) -> {
            if (e != null) {
                listener.onError(e);
                return;
            }
            listener.onChanged(snap != null && snap.exists() ? snap.toObject(DailyPickup.class) : null);
        });
    }

    // ── 3. 오늘 하원 명단 (교사 홈) ────────────────────

    /** 반의 오늘 하원 목록을 실시간 구독한다. (복합 인덱스: class_id + pickup_date) */
    public ListenerRegistration listenClassPickups(String classId, Listener<List<DailyPickup>> listener) {
        return db.collection(FirestorePaths.DAILY_PICKUPS)
                .whereEqualTo("class_id", classId)
                .whereEqualTo("pickup_date", today())
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    listener.onChanged(toPickups(snap));
                });
    }

    // ── 4. 캘린더 월별 조회 (학부모 하원 일정 탭) ────────

    /**
     * 아이의 한 달치 하원 일정을 날짜순으로 실시간 구독한다.
     * (복합 인덱스: child_id + pickup_date)
     *
     * @param month 1~12
     */
    public ListenerRegistration listenMonthPickups(String childId, int year, int month,
                                                   Listener<List<DailyPickup>> listener) {
        String ym = String.format(Locale.KOREA, "%04d-%02d", year, month);
        return db.collection(FirestorePaths.DAILY_PICKUPS)
                .whereEqualTo("child_id", childId)
                .whereGreaterThanOrEqualTo("pickup_date", ym + "-01")
                .whereLessThanOrEqualTo("pickup_date", ym + "-31")
                .orderBy("pickup_date")
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    listener.onChanged(toPickups(snap));
                });
    }

    // ── 5. 캘린더 일정 추가·수정 (학부모) ───────────────

    /**
     * 하원 일정을 등록하거나 수정한다. 날짜는 scheduledTime에서 정해진다.
     * 그 날짜 문서가 없으면 새로 만들고, 있으면 scheduled_time과 guardian_id만 바꾼다.
     * 이미 진행됐거나(status 10이 아님) 하원 요청 중·수락된 일정은 수정할 수 없다.
     *
     * @param scheduledTime 하원 예정 날짜·시각
     * @param guardianId    데려갈 사람 UID. null이면 새 문서는 주 보호자, 기존 문서는 그대로 둔다
     */
    public Task<DailyPickup> saveSchedule(String childId, Timestamp scheduledTime, String guardianId) {
        Date date = scheduledTime.toDate();
        String pickupId = FirestorePaths.pickupId(childId, format("yyyyMMdd", date));
        DocumentReference ref = pickupRef(pickupId);

        return db.runTransaction(tx -> {
            DocumentSnapshot existing = tx.get(ref);
            if (existing.exists()) {
                DailyPickup p = existing.toObject(DailyPickup.class);
                if (p.status != PickupStatus.WAITING) {
                    throw new FirebaseFirestoreException("이미 진행됐거나 결석 처리된 하원은 수정할 수 없어요",
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                }
                if (p.request_status != null
                        && (p.request_status == PickupStatus.REQUEST_PENDING
                        || p.request_status == PickupStatus.REQUEST_ACCEPTED)) {
                    throw new FirebaseFirestoreException("하원 요청 중이거나 수락된 일정은 요청을 먼저 취소해 주세요",
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                }

                String newGuardian = guardianId != null ? guardianId : p.guardian_id;
                tx.update(ref,
                        "scheduled_time", scheduledTime,
                        "guardian_id", newGuardian);
                p.scheduled_time = scheduledTime;
                p.guardian_id = newGuardian;
                return p;
            }

            Child child = readApprovedChild(tx, childId);
            DailyPickup p = newPickup(childId, child, date);
            p.scheduled_time = scheduledTime;
            p.guardian_id = guardianId != null ? guardianId : requirePrimaryGuardian(child, childId);

            tx.set(ref, p);
            p.pickup_id = pickupId;
            return p;
        });
    }

    // ── 6. 결석 처리 ────────────────────────────────

    public Task<Void> markAbsent(String pickupId) {
        return pickupRef(pickupId).update("status", PickupStatus.ABSENT);
    }

    // ── 7. 인계 완료 (교사) ──────────────────────────

    /**
     * status 30, teacher_id, handed_at 을 저장하고
     * 아이의 보호자들과 인계받은 사람(guardian_id)에게 알림을 보낸다.
     */
    public Task<Void> completeHandover(String pickupId, String teacherUid) {
        DocumentReference ref = pickupRef(pickupId);
        return ref.update(
                        "status", PickupStatus.HANDED_OVER,
                        "teacher_id", teacherUid,
                        "handed_at", FieldValue.serverTimestamp())
                .onSuccessTask(v -> ref.get())
                .onSuccessTask(pickupSnap -> {
                    DailyPickup pickup = pickupSnap.toObject(DailyPickup.class);
                    return childRef(pickup.child_id).get()
                            .onSuccessTask(childSnap -> notifyHandover(
                                    pickup, childSnap.toObject(Child.class)));
                });
    }

    private Task<Void> notifyHandover(DailyPickup pickup, Child child) {
        Set<String> receivers = new LinkedHashSet<>();
        if (child != null && child.guardian_ids != null) {
            receivers.addAll(child.guardian_ids);
        }
        if (pickup.guardian_id != null) {
            receivers.add(pickup.guardian_id);  // 도우미가 데려가는 경우도 포함
        }

        String name = child != null ? child.name : "아이";
        List<Task<Void>> sends = new ArrayList<>();
        for (String uid : receivers) {
            sends.add(notificationSender.send(uid, NotiType.HANDOVER,
                    "하원 인계 완료", name + " 하원 인계가 완료됐어요",
                    RefType.PICKUP, pickup.pickup_id));
        }
        return Tasks.whenAll(sends);
    }

    // ── 내부 공용 ────────────────────────────────────

    /** 새 하원 문서의 기본값. scheduled_time, guardian_id는 부르는 쪽에서 채운다. */
    private static DailyPickup newPickup(String childId, Child child, Date date) {
        DailyPickup p = new DailyPickup();
        p.child_id = childId;
        p.kg_id = child.kg_id;
        p.class_id = child.class_id;
        p.pickup_date = format("yyyy-MM-dd", date);
        p.status = PickupStatus.WAITING;
        p.request_status = null;    // 근처 보호자 조회(request_status == null)를 위해 null로 저장
        return p;
    }

    /** 아이 문서를 읽는다. 없거나 가입 승인 전이면 예외 */
    private Child readApprovedChild(Transaction tx, String childId) throws FirebaseFirestoreException {
        Child child = tx.get(childRef(childId)).toObject(Child.class);
        if (child == null) {
            throw new FirebaseFirestoreException("아이 문서가 없어요: " + childId,
                    FirebaseFirestoreException.Code.NOT_FOUND);
        }
        if (child.status != ChildStatus.APPROVED) {
            throw new FirebaseFirestoreException("가입 승인된 아이만 하원 일정을 만들 수 있어요: " + childId,
                    FirebaseFirestoreException.Code.FAILED_PRECONDITION);
        }
        return child;
    }

    /** guardians 중 is_primary = true 인 보호자 UID. 없으면 예외 */
    private static String requirePrimaryGuardian(Child child, String childId)
            throws FirebaseFirestoreException {
        if (child.guardians != null) {
            for (Map.Entry<String, ChildGuardian> e : child.guardians.entrySet()) {
                if (e.getValue() != null && e.getValue().is_primary) {
                    return e.getKey();
                }
            }
        }
        throw new FirebaseFirestoreException("주 보호자가 없어요: " + childId,
                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
    }

    private static List<DailyPickup> toPickups(Iterable<QueryDocumentSnapshot> snap) {
        List<DailyPickup> list = new ArrayList<>();
        if (snap != null) {
            for (QueryDocumentSnapshot doc : snap) {
                list.add(doc.toObject(DailyPickup.class));
            }
        }
        return list;
    }
}