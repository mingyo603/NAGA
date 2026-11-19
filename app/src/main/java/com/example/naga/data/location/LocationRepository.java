package com.example.naga.data.location;

import android.util.Log;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.LiveLocation;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.common.repository.HelperStatsRecorder;
import com.example.naga.data.pickup.PickupRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Transaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.KindergartenClass;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 이동·위치 (파트 B, 4단계).
 * 출발 → 위치 갱신 → (교사 인계) → 귀가 완료 흐름에서
 * daily_pickups 상태와 live_locations/{uid} 문서를 읽고 쓴다.
 * 실제 GPS 좌표는 화면(앱) 쪽에서 구해서 넘겨준다.
 */
public class LocationRepository {

    private static final String TAG = "LocationRepository";

    private final FirebaseFirestore db;
    private final HelperStatsRecorder helperStatsRecorder;

    public LocationRepository(FirebaseFirestore db, HelperStatsRecorder helperStatsRecorder) {
        this.db = db;
        this.helperStatsRecorder = helperStatsRecorder;
    }

    private DocumentReference locationRef(String uid) {
        return db.collection(FirestorePaths.LIVE_LOCATIONS).document(uid);
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    /** 내가 맡은(guardian_id = 나) 오늘 하원 문서들 (인덱스: guardian_id + pickup_date) */
    private Task<QuerySnapshot> myTodayPickups(String myUid) {
        return db.collection(FirestorePaths.DAILY_PICKUPS)
                .whereEqualTo("guardian_id", myUid)
                .whereEqualTo("pickup_date", PickupRepository.today())
                .get();
    }

    // ── 1. 출발 ─────────────────────────────────────

    /**
     * 내가 맡은 오늘 하원 건 중 대기(10)인 것을 전부 이동 중(20)으로 바꾸고
     * live_locations/{나} 문서를 만든다. 하원 요청 중(request_status 10)인 건은 빼고 바꾼다.
     * 위치를 볼 수 있는 사람(viewer_ids) = 데려가는 아이들의 보호자 전원 + 그 반 담당 교사.
     * 이미 출발해서 위치 문서가 있으면(예: 이동 중에 새 요청을 수락) 처음 출발 시각은 그대로 두고
     * 새 하원의 보호자·교사를 viewer_ids 에 추가한다.
     *
     * @param start 출발 위치
     * @param mode  이동 수단 (TravelMode.WALK / CAR)
     * @return 이동 중으로 바뀐 하원 건 수
     */
    public Task<Integer> depart(String myUid, GeoPoint start, TravelMode mode) {
        DocumentReference locRef = locationRef(myUid);

        return myTodayPickups(myUid)
                .onSuccessTask(snap -> db.<Integer>runTransaction(tx -> {
                    // ── 읽기 ──
                    boolean alreadyMoving = tx.get(locRef).exists();
                    List<DocumentReference> toMove = new ArrayList<>();
                    List<DailyPickup> movePickups = new ArrayList<>();
                    boolean blockedByRequest = false;
                    for (QueryDocumentSnapshot doc : snap) {
                        DailyPickup p = tx.get(doc.getReference()).toObject(DailyPickup.class);
                        if (p == null || p.status != PickupStatus.WAITING) continue;
                        if (isRequestPending(p)) {
                            blockedByRequest = true;
                            continue;
                        }
                        toMove.add(doc.getReference());
                        movePickups.add(p);
                    }
                    if (toMove.isEmpty()) {
                        throw new FirebaseFirestoreException(
                                blockedByRequest
                                        ? "하원 요청 중이에요. 요청이 수락되거나 취소된 뒤 출발해 주세요"
                                        : "출발할 하원이 없어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    // 위치를 볼 수 있는 사람: 아이 보호자 전원 + 담당 교사
                    Set<String> viewers = collectViewers(tx, movePickups);

                    // ── 쓰기 ──
                    for (DocumentReference ref : toMove) {
                        tx.update(ref, "status", PickupStatus.MOVING);
                    }
                    Map<String, Object> loc = new HashMap<>();
                    loc.put("geo", start);
                    loc.put("travel_mode", mode.name());
                    loc.put("updated_at", FieldValue.serverTimestamp());
                    if (alreadyMoving) {
                        // 처음 출발 시각·ETA는 유지, 볼 수 있는 사람만 추가
                        loc.put("viewer_ids", FieldValue.arrayUnion(viewers.toArray()));
                        tx.update(locRef, loc);
                    } else {
                        loc.put("eta_min", null);           // Tmap 응답 전
                        loc.put("remaining_m", null);
                        loc.put("departed_at", FieldValue.serverTimestamp());
                        loc.put("viewer_ids", new ArrayList<>(viewers));
                        tx.set(locRef, loc);
                    }
                    return toMove.size();
                }));
    }

    // ── 2. 위치 갱신 ─────────────────────────────────

    /**
     * 내 현재 위치를 저장한다. 10~30초 간격으로 호출한다. (무료 요금제 쓰기 한도 주의)
     * 출발하지 않아 위치 문서가 없으면 실패한다.
     *
     * @param etaMin     Tmap 도착 예정 시간(분). 모르면 null
     * @param remainingM Tmap 남은 거리(m). 모르면 null
     */
    public Task<Void> updateLocation(String myUid, GeoPoint geo, Integer etaMin, Integer remainingM) {
        Map<String, Object> update = new HashMap<>();
        update.put("geo", geo);
        update.put("eta_min", etaMin);
        update.put("remaining_m", remainingM);
        update.put("updated_at", FieldValue.serverTimestamp());
        return locationRef(myUid).update(update);
    }

    // ── 3. 실시간 위치 조회 ───────────────────────────

    /**
     * 데리러 가는 사람(하원 문서의 guardian_id)의 위치를 실시간 구독한다.
     * 아직 출발 전이거나 귀가가 끝나 문서가 없으면 null을 넘긴다.
     * 볼 수 있는 사람은 그 위치 문서의 viewer_ids(아이 보호자 + 담당 교사)와 본인뿐이다. (보안 규칙)
     */
    public ListenerRegistration listenLiveLocation(String guardianUid,
                                                   PickupRepository.Listener<LiveLocation> listener) {
        return locationRef(guardianUid).addSnapshotListener((snap, e) -> {
            if (e != null) {
                listener.onError(e);
                return;
            }
            listener.onChanged(snap != null && snap.exists() ? snap.toObject(LiveLocation.class) : null);
        });
    }

    // ── 4. 귀가 완료 ─────────────────────────────────

    /**
     * 인계 완료(30)된 내 하원 건을 귀가 완료(40)로 바꾸고 arrived_home_at 을 저장한다.
     * - 내가 맡은 오늘 하원 중 이동 중·인계 완료인 건이 더 없으면 위치 문서를 지운다.
     * - 아직 진행 중인 하원이 있으면, 그 하원들 기준으로 viewer_ids 를 다시 계산한다.
     *   (먼저 귀가한 아이의 보호자·교사는 더 이상 위치를 볼 수 없다)
     * - 도우미로 맡은 건(request_status 20)이면 명예의 전당에 반영한다.
     *   반영이 실패해도 귀가 완료는 성공으로 본다.
     */
    public Task<Void> arriveHome(String pickupId, String myUid) {
        DocumentReference ref = pickupRef(pickupId);
        DocumentReference locRef = locationRef(myUid);

        return myTodayPickups(myUid)
                .onSuccessTask(snap -> db.<DailyPickup>runTransaction(tx -> {
                    // ── 읽기 ──
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    List<DailyPickup> others = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snap) {
                        if (doc.getId().equals(pickupId)) continue;
                        DailyPickup other = tx.get(doc.getReference()).toObject(DailyPickup.class);
                        if (other != null && (other.status == PickupStatus.MOVING
                                || other.status == PickupStatus.HANDED_OVER)) {
                            others.add(other);
                        }
                    }

                    if (p == null) {
                        throw new FirebaseFirestoreException("하원 문서가 없어요",
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    if (!myUid.equals(p.guardian_id)) {
                        throw new FirebaseFirestoreException("내가 맡은 하원이 아니에요",
                                FirebaseFirestoreException.Code.PERMISSION_DENIED);
                    }
                    if (p.status != PickupStatus.HANDED_OVER) {
                        throw new FirebaseFirestoreException("인계 완료된 하원만 귀가 완료할 수 있어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    // 진행 중인 하원이 남아 있으면, 그 하원들 기준으로 볼 수 있는 사람을 다시 계산
                    boolean keepLocation = !others.isEmpty();
                    boolean hasLocation = keepLocation && tx.get(locRef).exists();
                    Set<String> viewers = keepLocation ? collectViewers(tx, others) : null;

                    // ── 쓰기 ──
                    tx.update(ref,
                            "status", PickupStatus.ARRIVED_HOME,
                            "arrived_home_at", FieldValue.serverTimestamp());
                    if (!keepLocation) {
                        tx.delete(locRef);
                    } else if (hasLocation) {
                        tx.update(locRef, "viewer_ids", new ArrayList<>(viewers));
                    }
                    return p;
                }))
                .onSuccessTask(p -> recordHelpIfHelper(p, myUid));
    }

    /** 도우미로 맡은 건이면 명예의 전당에 반영한다. 실패는 로그만 남긴다. */
    private Task<Void> recordHelpIfHelper(DailyPickup p, String myUid) {
        boolean helped = p.request_status != null && p.request_status == PickupStatus.REQUEST_ACCEPTED;
        if (!helped) {
            return Tasks.forResult(null);
        }
        return helperStatsRecorder.recordHelp(p.kg_id, myUid)
                .continueWith(t -> {
                    if (!t.isSuccessful()) {
                        Log.w(TAG, "명예의 전당 반영 실패: " + myUid, t.getException());
                    }
                    return (Void) null;
                });
    }

    // ── 내부 공용 ────────────────────────────────────


    /** 하원들의 아이 보호자 전원 + 담당 교사 = 위치를 볼 수 있는 사람 (트랜잭션 안에서 읽음) */
    private Set<String> collectViewers(Transaction tx, List<DailyPickup> pickups)
            throws FirebaseFirestoreException {
        Set<String> viewers = new LinkedHashSet<>();
        for (DailyPickup p : pickups) {
            Child child = tx.get(db.collection(FirestorePaths.CHILDREN).document(p.child_id))
                    .toObject(Child.class);
            if (child != null && child.guardian_ids != null) {
                viewers.addAll(child.guardian_ids);
            }
            if (p.kg_id != null && p.class_id != null) {
                KindergartenClass kc = tx.get(db.collection(FirestorePaths.KINDERGARTENS)
                                .document(p.kg_id)
                                .collection(FirestorePaths.CLASSES)
                                .document(p.class_id))
                        .toObject(KindergartenClass.class);
                if (kc != null && kc.teacher_id != null) {
                    viewers.add(kc.teacher_id);
                }
            }
        }
        return viewers;
    }

    private static boolean isRequestPending(DailyPickup p) {
        return p.request_status != null && p.request_status == PickupStatus.REQUEST_PENDING;
    }
}