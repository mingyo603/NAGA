package com.example.naga.data.location;

import android.location.Location;
import android.util.Log;
import androidx.annotation.VisibleForTesting;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.LiveLocation;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.repository.HelperStatsRecorder;
import com.example.naga.data.pickup.PickupRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 이동·위치 (파트 B, 4단계). 대리 하원(요청 수락, request_status 20)일 때만 위치를 공유한다.
 * 출발 → 위치 갱신 → (교사 인계) → 귀가 완료 흐름에서
 * daily_pickups 상태와 live_locations/{uid} 문서를 읽고 쓴다.
 * 실제 GPS 좌표는 화면(앱) 쪽에서 구해서 넘겨준다.
 * - 위치 전송: 출발부터
 * - 도착 예상 시간(ETA): 교사가 인계 완료(30)를 누른 뒤부터, 목적지(기본: 요청한 보호자 집)까지 Tmap으로 계산
 * - Tmap 호출: 1분마다 또는 마지막 Tmap 호출 위치에서 100m 이상 움직였을 때만
 */
public class LocationRepository {

    private static final String TAG = "LocationRepository";

    /** Tmap ETA 재계산 간격 (1분) */
    public static final long ETA_INTERVAL_MS = 60_000L;
    /** 마지막 Tmap 호출 위치에서 이만큼(m) 움직이면 1분이 안 돼도 다시 계산 */
    public static final float ETA_MIN_MOVE_M = 100f;

    private final FirebaseFirestore db;
    private final HelperStatsRecorder helperStatsRecorder;
    private final RouteFinder routeFinder;      // Tmap. null 이면 ETA를 계산하지 않는다

    // 이 기기에서 위치를 보내는 사람 기준: 마지막 Tmap 호출 위치와 마지막 확인 시각
    private GeoPoint lastRouteGeo;
    private long lastRouteCheckMs;

    // Tmap 호출 중이면 새로 부르지 않음
    private boolean routeInFlight;


    // 호출 번호. 가장 최근 호출 결과만 저장
    private int routeSeq;

    // Tmap 재계산 간격. 테스트에서만 바꾼다
    private long etaIntervalMs = ETA_INTERVAL_MS;

    // 호출 번호. 가장 최근 호출 결과만 저장

    public LocationRepository(FirebaseFirestore db, HelperStatsRecorder helperStatsRecorder,
                              RouteFinder routeFinder) {
        this.db = db;
        this.helperStatsRecorder = helperStatsRecorder;
        this.routeFinder = routeFinder;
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
     * 유치원에서 아이를 인계받은 뒤 "출발"할 때 부른다. 위치 공유는 유치원 → 목적지 구간만 한다.
     * 내가 도우미로 맡은(요청 수락 20) 오늘 하원 중 교사가 인계 확인(30)을 누른 것이 있으면
     * live_locations/{나} 문서를 만들어 위치 공유를 시작한다. 하원 문서 상태는 바꾸지 않는다(30 그대로).
     * 자기 아이 하원은 위치를 공유하지 않으므로 대상이 아니다.
     * 위치를 볼 수 있는 사람(viewer_ids) = 데려가는 아이의 보호자 전원 + 그 반 담당 교사.
     * 출발 성공 후 화면에서 LocationTrackingService.start(context, myUid) 를 부른다.
     *
     * @param start 출발 위치 (보통 유치원)
     * @param mode  이동 수단 (TravelMode.WALK / CAR). ETA 계산에도 쓴다
     * @return 위치 공유를 시작한 하원 건 수
     */
    public Task<Integer> depart(String myUid, GeoPoint start, TravelMode mode) {
        DocumentReference locRef = locationRef(myUid);

        return myTodayPickups(myUid)
                .onSuccessTask(snap -> db.<Integer>runTransaction(tx -> {
                    // ── 읽기 ──
                    boolean alreadyMoving = tx.get(locRef).exists();
                    List<DocumentReference> toMove = new ArrayList<>();
                    List<DailyPickup> movePickups = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snap) {
                        DailyPickup p = tx.get(doc.getReference()).toObject(DailyPickup.class);
                        if (p == null || p.status != PickupStatus.HANDED_OVER || !isProxy(p)) continue;
                        toMove.add(doc.getReference());
                        movePickups.add(p);
                    }
                    if (toMove.isEmpty()) {
                        throw new FirebaseFirestoreException(
                                "출발할 대리 하원이 없어요. 선생님이 인계 확인을 누른 뒤에 출발할 수 있어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    // 위치를 볼 수 있는 사람: 아이 보호자 전원 + 담당 교사
                    Set<String> viewers = collectViewers(tx, movePickups);

                    // ── 쓰기 ── (하원 문서는 건드리지 않고 위치 문서만)
                    Map<String, Object> loc = new HashMap<>();
                    loc.put("geo", start);
                    loc.put("travel_mode", mode.name());
                    loc.put("updated_at", FieldValue.serverTimestamp());
                    loc.put("pickup_id", toMove.get(0).getId());   // 보안 규칙이 이 하원으로 위치 볼 수 있는 사람을 확인
                    if (alreadyMoving) {
                        // 처음 출발 시각·ETA는 유지, 볼 수 있는 사람만 추가
                        loc.put("viewer_ids", FieldValue.arrayUnion(viewers.toArray()));
                        tx.update(locRef, loc);
                    } else {
                        loc.put("eta_min", null);           // 첫 위치 전송 때 Tmap으로 계산
                        loc.put("remaining_m", null);
                        loc.put("departed_at", FieldValue.serverTimestamp());
                        loc.put("viewer_ids", new ArrayList<>(viewers));
                        tx.set(locRef, loc);
                    }
                    return toMove.size();
                }))
                .onSuccessTask(n -> {
                    // 결과를 돌려주기 전에 초기화 (바로 이어지는 위치 전송의 ETA가 버려지지 않게)
                    resetRouteState();
                    return Tasks.forResult(n);
                });
    }

    // ── 2. 위치 갱신 (+ 인계 후 ETA) ──────────────────

    /**
     * 내 현재 위치를 저장한다. 출발 후 10~30초 간격으로 호출한다.
     * 교사가 인계 완료(30)를 누른 대리 하원이 있으면, 1분마다 또는 마지막 Tmap 호출 위치에서
     * 100m 이상 움직였을 때 목적지까지 Tmap으로 eta_min, remaining_m 을 계산해 저장한다.
     * ETA 계산이 실패해도 위치 저장은 성공으로 본다.
     * 출발하지 않았거나 귀가 완료로 위치 문서가 지워졌으면 실패한다 (화면에서 전송을 멈출 것).
     */
    public Task<Void> updateLocation(String myUid, GeoPoint geo) {
        if (geo == null) {
            return Tasks.forException(new IllegalArgumentException("현재 위치가 필요해요"));
        }
        Map<String, Object> update = new HashMap<>();
        update.put("geo", geo);
        update.put("updated_at", FieldValue.serverTimestamp());
        Task<Void> save = locationRef(myUid).update(update);

        if (routeFinder == null || routeInFlight || !isRouteDue(geo)) {
            return save;
        }
        routeInFlight = true;
        lastRouteCheckMs = System.currentTimeMillis();
        final int seq = ++routeSeq;
        return save.onSuccessTask(v -> updateEta(myUid, geo, seq)
                        .continueWith(t -> {
                            if (!t.isSuccessful()) Log.w(TAG, "ETA 계산 실패", t.getException());
                            return (Void) null;
                        }))
                .addOnCompleteListener(t -> routeInFlight = false);
    }


    /** 테스트용: Tmap 재계산 간격을 바꾼다 (앱에서는 쓰지 않음, 기본 1분) */
    @VisibleForTesting
    public void setEtaIntervalMs(long ms) {
        this.etaIntervalMs = ms;
    }

    /**
     * ETA를 아직 계산한 적이 없으면(인계 전) 위치를 보낼 때마다 확인해서, 인계 직후 바로 계산한다.
     * 계산을 시작한 뒤에는 1분이 지났거나, 마지막 Tmap 호출 위치에서 100m 이상 움직였을 때만 다시 부른다.
     */
    private boolean isRouteDue(GeoPoint here) {
        if (lastRouteGeo == null) return true;
        if (System.currentTimeMillis() - lastRouteCheckMs >= etaIntervalMs) return true;
        return distanceM(lastRouteGeo, here) >= ETA_MIN_MOVE_M;
    }
    /** 인계 완료(30)된 대리 하원이 있으면 목적지까지 Tmap으로 ETA·남은 거리를 계산해 저장한다 */
    private Task<Void> updateEta(String myUid, GeoPoint here, int seq) {
        return myTodayPickups(myUid).onSuccessTask(snap -> {
            DailyPickup handed = null;
            for (QueryDocumentSnapshot doc : snap) {
                DailyPickup p = doc.toObject(DailyPickup.class);
                if (p != null && p.status == PickupStatus.HANDED_OVER && isProxy(p)) {
                    handed = p;
                    break;
                }
            }
            if (handed == null) {
                return Tasks.<Void>forResult(null);         // 인계 전: ETA 없음
            }
            final DailyPickup p = handed;
            return Tasks.whenAllSuccess(destinationOf(p), locationRef(myUid).get())
                    .onSuccessTask(results -> {
                        GeoPoint dest = (GeoPoint) results.get(0);
                        DocumentSnapshot loc = (DocumentSnapshot) results.get(1);
                        if (dest == null || loc == null || !loc.exists()) {
                            return Tasks.<Void>forResult(null);
                        }
                        TravelMode mode = travelModeOf(loc.getString("travel_mode"));
                        lastRouteGeo = here;                // 100m 기준 = 마지막 Tmap 호출 위치
                        return routeFinder.findRoute(here, dest, mode)
                                .onSuccessTask(route -> {
                                    if (seq != routeSeq) {
                                        return Tasks.<Void>forResult(null);    // 더 새로운 호출이 있으면 버림
                                    }
                                    return locationRef(myUid).update(
                                            "eta_min", route.etaMinutes(),
                                            "remaining_m", route.total_distance_m);
                                });
                    });
        });
    }

    /** 목적지: 요청할 때 정한 곳(dest_geo), 없으면 요청한 보호자의 집 */
    private Task<GeoPoint> destinationOf(DailyPickup p) {
        if (p.dest_geo != null) {
            return Tasks.forResult(p.dest_geo);
        }
        String owner = p.requested_by != null ? p.requested_by : p.original_guardian_id;
        if (owner == null) {
            return Tasks.forResult(null);
        }
        return db.collection(FirestorePaths.USERS).document(owner).get()
                .continueWith(t -> {
                    if (!t.isSuccessful() || t.getResult() == null) return null;
                    User u = t.getResult().toObject(User.class);
                    return u != null ? u.home_geo : null;
                });
    }

    // ── 3. 실시간 위치 조회 ───────────────────────────

    /**
     * 데리러 가는 사람(하원 문서의 guardian_id)의 위치를 실시간 구독한다.
     * 볼 수 있는 사람은 그 위치 문서의 viewer_ids(아이 보호자 + 담당 교사)와 본인뿐이다. (보안 규칙)
     * 아직 출발 전이거나 귀가가 끝나 문서가 없으면 null을 넘긴다.
     * eta_min, remaining_m 은 인계 완료 전에는 null 이다.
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
     * - 내가 도우미로 맡은 오늘 하원 중 이동 중·인계 완료인 건이 더 없으면 위치 문서를 지운다.
     * - 아직 진행 중인 대리 하원이 있으면, 그 하원들 기준으로 viewer_ids 를 다시 계산한다.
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
                        // 위치 공유는 대리 하원만이라, 진행 중인 '대리 하원'만 센다
                        if (other != null && isProxy(other) && (other.status == PickupStatus.MOVING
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

                    // 진행 중인 대리 하원이 남아 있으면, 그 하원들 기준으로 볼 수 있는 사람을 다시 계산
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
                        tx.update(locRef,
                                "viewer_ids", new ArrayList<>(viewers),
                                "pickup_id", others.get(0).pickup_id);   // 남은 대리 하원으로 바꿈
                    }
                    return p;
                }))
                .onSuccessTask(p -> {
                    resetRouteState();      // 남은 대리 하원이 있으면 다음 위치 갱신 때 바로 ETA 다시 계산
                    return recordHelpIfHelper(p, myUid);
                });
    }

    /** 도우미로 맡은 건이면 명예의 전당에 반영한다. 실패는 로그만 남긴다. */
    private Task<Void> recordHelpIfHelper(DailyPickup p, String myUid) {
        if (!isProxy(p)) {
            return Tasks.forResult(null);
        }
        return helperStatsRecorder.recordHelp(p.kg_id, myUid, p.pickup_id)
                .continueWith(t -> {
                    if (!t.isSuccessful()) {
                        Log.w(TAG, "명예의 전당 반영 실패: " + myUid, t.getException());
                    }
                    return (Void) null;
                });
    }

    // ── 내부 공용 ────────────────────────────────────

    /** 대리 하원(요청 수락 20)인지 */
    private static boolean isProxy(DailyPickup p) {
        return p.request_status != null && p.request_status == PickupStatus.REQUEST_ACCEPTED;
    }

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

    /** 출발·귀가 때 Tmap 호출 기준을 초기화한다 (진행 중이던 호출 결과는 버림) */
    private void resetRouteState() {
        lastRouteGeo = null;
        lastRouteCheckMs = 0L;
        routeSeq++;
    }
    private static TravelMode travelModeOf(String name) {
        try {
            return name != null ? TravelMode.valueOf(name) : TravelMode.WALK;
        } catch (IllegalArgumentException e) {
            return TravelMode.WALK;
        }
    }

    private static float distanceM(GeoPoint a, GeoPoint b) {
        float[] result = new float[1];
        Location.distanceBetween(a.getLatitude(), a.getLongitude(),
                b.getLatitude(), b.getLongitude(), result);
        return result[0];
    }
}