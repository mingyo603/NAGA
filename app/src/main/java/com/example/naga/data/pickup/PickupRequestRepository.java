package com.example.naga.data.pickup;

import android.location.Location;
import android.util.Log;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.PickupTarget;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.repository.NotificationSender;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Transaction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 하원 요청 (파트 B, 3단계).
 * daily_pickups/{pickupId} 의 request_status 와 targets/{uid} 문서를 읽고 쓴다.
 * 요청은 같은 반 보호자에게 거리순 목록에서 한 명씩 보낸다.
 */
public class PickupRequestRepository {

    private static final String TAG = "PickupRequestRepo";

    /** 근처 보호자 후보 (화면 표시용) */
    public static class NearbyGuardian {
        public User user;
        public int distance_m;      // 요청한 보호자 집 ↔ 후보 집 거리
        public Integer walk_min;    // Tmap 결과 (연동 전에는 null)
        public Integer drive_min;
    }

    /** 받은 하원 요청 (화면 표시용): 내 targets 문서 + 그 하원 문서 */
    public static class ReceivedRequest {
        public PickupTarget target;
        public DailyPickup pickup;
    }

    private final FirebaseFirestore db;
    private final NotificationSender notificationSender;

    public PickupRequestRepository(FirebaseFirestore db, NotificationSender notificationSender) {
        this.db = db;
        this.notificationSender = notificationSender;
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    private CollectionReference targetsRef(String pickupId) {
        return pickupRef(pickupId).collection(FirestorePaths.TARGETS);
    }

    // ── 1. 근처 보호자 조회 ───────────────────────────

    /**
     * 같은 반 오늘 하원 중 요청이 없는 건의 guardian_id 를 모아,
     * accepts_requests = true 이고 집 좌표가 있는 사람만 거리순으로 돌려준다. 본인은 뺀다.
     * (복합 인덱스: class_id + pickup_date + request_status)
     *
     * @param myPickup 요청할 하원 문서
     * @param myUid    요청하는 보호자 UID
     * @param myHome   요청하는 보호자 집 좌표 (users.home_geo). null 이면 오류
     */
    public Task<List<NearbyGuardian>> findNearbyGuardians(DailyPickup myPickup, String myUid, GeoPoint myHome) {
        if (myPickup == null) {
            return Tasks.forException(new IllegalArgumentException("하원 정보가 없어요"));
        }
        if (myHome == null) {
            return Tasks.forException(new IllegalStateException("집 주소를 먼저 등록해 주세요"));
        }
        return db.collection(FirestorePaths.DAILY_PICKUPS)
                .whereEqualTo("class_id", myPickup.class_id)
                .whereEqualTo("pickup_date", myPickup.pickup_date)
                .whereEqualTo("request_status", null)
                .get()
                .onSuccessTask(snap -> {
                    Set<String> uids = new LinkedHashSet<>();
                    for (QueryDocumentSnapshot doc : snap) {
                        String gid = doc.getString("guardian_id");
                        if (gid != null && !gid.equals(myUid)) {
                            uids.add(gid);
                        }
                    }
                    List<Task<DocumentSnapshot>> reads = new ArrayList<>();
                    for (String uid : uids) {
                        reads.add(db.collection(FirestorePaths.USERS).document(uid).get());
                    }
                    return Tasks.whenAllSuccess(reads);
                })
                .onSuccessTask(results -> {
                    List<NearbyGuardian> list = new ArrayList<>();
                    for (Object o : results) {
                        User u = ((DocumentSnapshot) o).toObject(User.class);
                        if (u == null || !u.accepts_requests || u.home_geo == null) continue;
                        NearbyGuardian g = new NearbyGuardian();
                        g.user = u;
                        g.distance_m = distanceM(myHome, u.home_geo);
                        list.add(g);
                    }
                    list.sort((a, b) -> Integer.compare(a.distance_m, b.distance_m));
                    return Tasks.forResult(list);
                });
    }

    private static int distanceM(GeoPoint a, GeoPoint b) {
        float[] result = new float[1];
        Location.distanceBetween(a.getLatitude(), a.getLongitude(),
                b.getLatitude(), b.getLongitude(), result);
        return Math.round(result[0]);
    }

    // ── 2. 하원 요청 보내기 (한 명씩) ──────────────────

    /**
     * 근처 보호자 목록에서 고른 한 명에게 요청을 보낸다. 아이의 보호자만 보낼 수 있다.
     * - 첫 요청이면 request_status 10, request_message, requested_by(나) 를 저장한다.
     *   (취소·만료된 지난 요청이 있으면 그 targets 를 지우고 새로 시작한다)
     * - 이미 요청 중(10)이면 그 사람의 targets 만 추가한다. 메시지는 첫 요청 것을 쓴다.
     * - 같은 사람에게 두 번 보낼 수 없고, 수락된 요청이 있으면 더 보낼 수 없다.
     * 보낸 뒤 그 사람에게 PICKUP_REQUEST 알림을 보낸다. (알림 실패는 요청 실패로 보지 않음)
     *
     * @param myUid 요청을 보내는 보호자 UID
     */
    public Task<Void> sendRequest(String pickupId, String myUid, String message, NearbyGuardian candidate) {
        if (myUid == null) {
            return Tasks.forException(new IllegalArgumentException("로그인이 필요해요"));
        }
        if (candidate == null || candidate.user == null || candidate.user.user_id == null) {
            return Tasks.forException(new IllegalArgumentException("요청을 보낼 보호자를 골라 주세요"));
        }
        String toUid = candidate.user.user_id;
        if (toUid.equals(myUid)) {
            return Tasks.forException(new IllegalArgumentException("나에게는 요청할 수 없어요"));
        }
        DocumentReference ref = pickupRef(pickupId);
        DocumentReference targetRef = targetsRef(pickupId).document(toUid);

        return targetsRef(pickupId).get()
                .onSuccessTask(oldTargets -> db.<String>runTransaction(tx -> {
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    DocumentSnapshot existingTarget = tx.get(targetRef);

                    if (p == null) {
                        throw new FirebaseFirestoreException("하원 문서가 없어요",
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    Child child = tx.get(db.collection(FirestorePaths.CHILDREN).document(p.child_id))
                            .toObject(Child.class);
                    if (child == null || child.guardian_ids == null || !child.guardian_ids.contains(myUid)) {
                        throw new FirebaseFirestoreException("아이의 보호자만 요청할 수 있어요",
                                FirebaseFirestoreException.Code.PERMISSION_DENIED);
                    }
                    if (p.status != PickupStatus.WAITING) {
                        throw new FirebaseFirestoreException("이미 진행 중이거나 끝난 하원이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (p.request_status != null && p.request_status == PickupStatus.REQUEST_ACCEPTED) {
                        throw new FirebaseFirestoreException("이미 수락된 요청이 있어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    boolean pending = p.request_status != null
                            && p.request_status == PickupStatus.REQUEST_PENDING;
                    if (pending && existingTarget.exists()) {
                        throw new FirebaseFirestoreException("이미 요청을 보낸 보호자예요",
                                FirebaseFirestoreException.Code.ALREADY_EXISTS);
                    }

                    String usedMessage = message;
                    if (pending) {
                        usedMessage = p.request_message;    // 진행 중인 요청의 메시지를 그대로 사용
                    } else {
                        // 새 요청 시작: 지난 요청의 targets 를 지운다
                        for (QueryDocumentSnapshot doc : oldTargets) {
                            if (!doc.getId().equals(toUid)) {
                                tx.delete(doc.getReference());
                            }
                        }
                        tx.update(ref,
                                "request_status", PickupStatus.REQUEST_PENDING,
                                "request_message", message,
                                "requested_by", myUid);
                    }

                    PickupTarget t = new PickupTarget();
                    t.user_id = toUid;
                    t.pickup_date = p.pickup_date;
                    t.distance_m = candidate.distance_m;
                    t.walk_min = candidate.walk_min;
                    t.drive_min = candidate.drive_min;
                    t.response = PickupStatus.RESPONSE_WAITING;
                    t.responded_at = null;
                    tx.set(targetRef, t);
                    return usedMessage;
                }))
                .onSuccessTask(usedMessage -> notificationSender.send(toUid, NotiType.PICKUP_REQUEST,
                                "하원 요청이 도착했어요",
                                usedMessage != null ? usedMessage : "하원을 도와줄 수 있는지 확인해 주세요",
                                RefType.PICKUP, pickupId)
                        .continueWith(t -> {
                            if (!t.isSuccessful()) Log.w(TAG, "요청 알림 실패: " + toUid, t.getException());
                            return (Void) null;
                        }));
    }

    // ── 2-2. 보낸 요청 상태 (요청한 보호자 화면) ─────────

    /**
     * 이 하원 건에서 요청을 보낸 사람들의 targets 를 실시간 구독한다.
     * 근처 보호자 목록에서 "요청 보냄 · 수락 대기 중" 표시, 수락·거절 확인에 쓴다.
     */
    public ListenerRegistration listenSentTargets(String pickupId,
                                                  PickupRepository.Listener<List<PickupTarget>> listener) {
        return targetsRef(pickupId).addSnapshotListener((snap, e) -> {
            if (e != null) {
                listener.onError(e);
                return;
            }
            List<PickupTarget> list = new ArrayList<>();
            if (snap != null) {
                for (QueryDocumentSnapshot doc : snap) {
                    list.add(doc.toObject(PickupTarget.class));
                }
            }
            listener.onChanged(list);
        });
    }

    // ── 3. 받은 하원 요청 목록 ─────────────────────────

    /**
     * 나에게 온 오늘 요청(targets)을 실시간 구독하고, 각 하원 문서를 같이 읽어 넘긴다.
     * (컬렉션 그룹 인덱스: targets 의 user_id + pickup_date)
     */
    public ListenerRegistration listenReceivedRequests(String myUid,
                                                       PickupRepository.Listener<List<ReceivedRequest>> listener) {
        return db.collectionGroup(FirestorePaths.TARGETS)
                .whereEqualTo("user_id", myUid)
                .whereEqualTo("pickup_date", PickupRepository.today())
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    List<PickupTarget> targets = new ArrayList<>();
                    List<Task<DocumentSnapshot>> parents = new ArrayList<>();
                    if (snap != null) {
                        for (QueryDocumentSnapshot doc : snap) {
                            targets.add(doc.toObject(PickupTarget.class));
                            parents.add(doc.getReference().getParent().getParent().get());
                        }
                    }
                    Tasks.whenAllSuccess(parents)
                            .addOnSuccessListener(results -> {
                                List<ReceivedRequest> list = new ArrayList<>();
                                for (int i = 0; i < targets.size(); i++) {
                                    ReceivedRequest r = new ReceivedRequest();
                                    r.target = targets.get(i);
                                    r.pickup = ((DocumentSnapshot) results.get(i)).toObject(DailyPickup.class);
                                    list.add(r);
                                }
                                listener.onChanged(list);
                            })
                            .addOnFailureListener(listener::onError);
                });
    }

    // ── 4. 하원 요청 수락 ─────────────────────────────

    /**
     * 하원이 대기(10)이고 요청 중(10)이며 내 응답이 대기(0)일 때만 수락한다.
     * guardian_id = 나, request_status 20, 내 response 1, 나머지 대기 중 후보 response 3.
     * 여러 명이 동시에 눌러도 한 명만 수락된다.
     * 요청을 보낸 보호자(requested_by)에게 PICKUP_ACCEPTED 알림을 보낸다. (알림 실패는 수락 실패로 보지 않음)
     */
    public Task<Void> acceptRequest(String pickupId, String myUid) {
        DocumentReference ref = pickupRef(pickupId);

        return targetsRef(pickupId).get()
                .onSuccessTask(targetsSnap -> db.<String>runTransaction(tx -> {
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    Map<String, PickupTarget> targets = readTargets(tx, targetsSnap);

                    if (p == null || p.request_status == null
                            || p.request_status != PickupStatus.REQUEST_PENDING) {
                        throw new FirebaseFirestoreException("이미 마감된 요청이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (p.status != PickupStatus.WAITING) {
                        throw new FirebaseFirestoreException("이미 진행 중이거나 끝난 하원이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    PickupTarget mine = targets.get(myUid);
                    if (mine == null || mine.response != PickupStatus.RESPONSE_WAITING) {
                        throw new FirebaseFirestoreException("응답할 수 없는 요청이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    // 알림 받을 사람: 요청을 보낸 보호자 (예전 문서처럼 비어 있으면 원래 담당자)
                    String requester = p.requested_by != null ? p.requested_by : p.guardian_id;

                    tx.update(ref,
                            "guardian_id", myUid,
                            "request_status", PickupStatus.REQUEST_ACCEPTED);
                    for (Map.Entry<String, PickupTarget> e : targets.entrySet()) {
                        if (e.getKey().equals(myUid)) {
                            tx.update(targetsRef(pickupId).document(e.getKey()),
                                    "response", PickupStatus.RESPONSE_ACCEPTED,
                                    "responded_at", FieldValue.serverTimestamp());
                        } else if (e.getValue().response == PickupStatus.RESPONSE_WAITING) {
                            tx.update(targetsRef(pickupId).document(e.getKey()),
                                    "response", PickupStatus.RESPONSE_EXPIRED,
                                    "responded_at", FieldValue.serverTimestamp());
                        }
                    }
                    return requester;
                }))
                .onSuccessTask(requester -> notificationSender.send(requester, NotiType.PICKUP_ACCEPTED,
                                "하원 요청이 수락됐어요", "도우미가 아이를 데리러 가요",
                                RefType.PICKUP, pickupId)
                        .continueWith(t -> {
                            if (!t.isSuccessful()) Log.w(TAG, "수락 알림 실패: " + requester, t.getException());
                            return (Void) null;
                        }));
    }

    // ── 5. 하원 요청 거절 ─────────────────────────────

    /** 요청 중(10)이고 내 응답이 대기(0)일 때만 내 response 2, responded_at 을 저장한다. */
    public Task<Void> rejectRequest(String pickupId, String myUid) {
        DocumentReference ref = pickupRef(pickupId);
        DocumentReference myTargetRef = targetsRef(pickupId).document(myUid);

        return db.<Void>runTransaction(tx -> {
            DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
            PickupTarget mine = tx.get(myTargetRef).toObject(PickupTarget.class);

            if (p == null || p.request_status == null
                    || p.request_status != PickupStatus.REQUEST_PENDING) {
                throw new FirebaseFirestoreException("이미 마감된 요청이에요",
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            if (mine == null || mine.response != PickupStatus.RESPONSE_WAITING) {
                throw new FirebaseFirestoreException("응답할 수 없는 요청이에요",
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.update(myTargetRef,
                    "response", PickupStatus.RESPONSE_REJECTED,
                    "responded_at", FieldValue.serverTimestamp());
            return null;
        });
    }

    // ── 6. 하원 요청 취소 ─────────────────────────────

    /**
     * 요청 중(10)일 때만 취소할 수 있다. 수락(20)된 뒤에는 취소할 수 없다.
     * request_status 80, 대기 중 후보 response 3 으로 바꾼다.
     */
    public Task<Void> cancelRequest(String pickupId) {
        DocumentReference ref = pickupRef(pickupId);

        return targetsRef(pickupId).get()
                .onSuccessTask(targetsSnap -> db.<Void>runTransaction(tx -> {
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    Map<String, PickupTarget> targets = readTargets(tx, targetsSnap);

                    if (p == null || p.request_status == null
                            || p.request_status != PickupStatus.REQUEST_PENDING) {
                        throw new FirebaseFirestoreException("요청 중일 때만 취소할 수 있어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (p.status != PickupStatus.WAITING) {
                        throw new FirebaseFirestoreException("이미 출발했거나 끝난 하원은 취소할 수 없어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    tx.update(ref, "request_status", PickupStatus.REQUEST_CANCELED);
                    for (Map.Entry<String, PickupTarget> e : targets.entrySet()) {
                        if (e.getValue().response == PickupStatus.RESPONSE_WAITING) {
                            tx.update(targetsRef(pickupId).document(e.getKey()),
                                    "response", PickupStatus.RESPONSE_EXPIRED,
                                    "responded_at", FieldValue.serverTimestamp());
                        }
                    }
                    return null;
                }));
    }

    // ── 내부 공용 ────────────────────────────────────

    /** 트랜잭션 안에서 targets 문서를 다시 읽는다 (쓰기 전에 읽기를 끝내야 함) */
    private static Map<String, PickupTarget> readTargets(Transaction tx, QuerySnapshot targetsSnap)
            throws FirebaseFirestoreException {
        Map<String, PickupTarget> map = new LinkedHashMap<>();
        for (QueryDocumentSnapshot doc : targetsSnap) {
            PickupTarget t = tx.get(doc.getReference()).toObject(PickupTarget.class);
            if (t != null) {
                map.put(doc.getId(), t);
            }
        }
        return map;
    }
}