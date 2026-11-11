package com.example.naga.data.pickup;

import com.example.naga.data.common.FirestorePaths;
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

    /** 오늘 날짜 "2026-11-11" (pickup_date 필드용) */
    public static String today() {
        return format("yyyy-MM-dd");
    }

    /** 오늘 날짜 "20261111" (문서 ID용) */
    public static String todayCompact() {
        return format("yyyyMMdd");
    }

    private static String format(String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(new Date());
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    // ── 1. 오늘 하원 일정 생성 ─────────────────────────

    /**
     * 오늘 하원 문서가 없으면 만들고, 있으면 그대로 돌려준다.
     * 앱을 열 때 호출한다. 문서 ID가 고정이라 여러 번 불러도 하나만 생긴다.
     *
     * @param childId       아이 ID
     * @param scheduledTime 오늘 예정 하원 시각
     */
    public Task<DailyPickup> ensureTodayPickup(String childId, Timestamp scheduledTime) {
        String pickupId = FirestorePaths.pickupId(childId, todayCompact());
        DocumentReference ref = pickupRef(pickupId);
        DocumentReference childRef = db.collection(FirestorePaths.CHILDREN).document(childId);

        return db.runTransaction(tx -> {
            DocumentSnapshot existing = tx.get(ref);
            if (existing.exists()) {
                return existing.toObject(DailyPickup.class);
            }

            DocumentSnapshot child = tx.get(childRef);
            if (!child.exists()) {
                throw new FirebaseFirestoreException("아이 문서가 없어요: " + childId,
                        FirebaseFirestoreException.Code.NOT_FOUND);
            }
            String primaryGuardian = findPrimaryGuardian(child);
            if (primaryGuardian == null) {
                throw new FirebaseFirestoreException("주 보호자가 없어요: " + childId,
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }

            DailyPickup p = new DailyPickup();
            p.child_id = childId;
            p.kg_id = child.getString("kg_id");
            p.class_id = child.getString("class_id");
            p.pickup_date = today();
            p.scheduled_time = scheduledTime;
            p.status = PickupStatus.WAITING;
            p.guardian_id = primaryGuardian;
            p.request_status = null;    // 근처 보호자 조회(request_status == null)를 위해 null로 저장

            tx.set(ref, p);
            p.pickup_id = pickupId;
            return p;
        });
    }

    /** children.guardians 에서 is_primary = true 인 보호자 UID */
    @SuppressWarnings("unchecked")
    private static String findPrimaryGuardian(DocumentSnapshot child) {
        Object raw = child.get("guardians");
        if (!(raw instanceof Map)) return null;
        for (Map.Entry<String, Object> e : ((Map<String, Object>) raw).entrySet()) {
            Object info = e.getValue();
            if (info instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) info).get("is_primary"))) {
                return e.getKey();
            }
        }
        return null;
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
                    List<DailyPickup> list = new ArrayList<>();
                    if (snap != null) {
                        for (QueryDocumentSnapshot doc : snap) {
                            list.add(doc.toObject(DailyPickup.class));
                        }
                    }
                    listener.onChanged(list);
                });
    }

    // ── 4. 결석 처리 ────────────────────────────────

    public Task<Void> markAbsent(String pickupId) {
        return pickupRef(pickupId).update("status", PickupStatus.ABSENT);
    }

    // ── 5. 인계 완료 (교사) ──────────────────────────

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
                    String childId = pickupSnap.getString("child_id");
                    String guardianId = pickupSnap.getString("guardian_id");
                    return db.collection(FirestorePaths.CHILDREN).document(childId).get()
                            .onSuccessTask(childSnap -> notifyHandover(pickupId, guardianId, childSnap));
                });
    }

    @SuppressWarnings("unchecked")
    private Task<Void> notifyHandover(String pickupId, String guardianId, DocumentSnapshot child) {
        Set<String> receivers = new LinkedHashSet<>();
        Object ids = child.get("guardian_ids");
        if (ids instanceof List) {
            receivers.addAll((List<String>) ids);
        }
        if (guardianId != null) {
            receivers.add(guardianId);  // 도우미가 데려가는 경우도 포함
        }

        String name = child.getString("name");
        List<Task<Void>> sends = new ArrayList<>();
        for (String uid : receivers) {
            sends.add(notificationSender.send(uid, NotiType.HANDOVER,
                    "하원 인계 완료", name + " 하원 인계가 완료됐어요",
                    RefType.PICKUP, pickupId));
        }
        return Tasks.whenAll(sends);
    }
}