package com.example.naga.data.pickup;

import android.location.Location;
import android.util.Log;

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildGuardian;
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
import com.google.firebase.Timestamp;
import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.location.RouteFinder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.HashMap;

/**
 * 하원 요청 (파트 B, 3단계).
 * daily_pickups/{pickupId} 의 request_status 와 targets/{uid} 문서를 읽고 쓴다.
 * 요청은 같은 반 보호자에게 거리순 목록에서 한 명씩 보낸다.
 * 오늘부터 REQUEST_DAYS_AHEAD 일 뒤까지의 하원만 요청할 수 있다.
 */
public class PickupRequestRepository {

    private static final String TAG = "PickupRequestRepo";
    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    /** 오늘부터 며칠 뒤 하원까지 요청할 수 있는지 */
    public static final int REQUEST_DAYS_AHEAD = 6;     // 오늘 포함 7일 (오늘 ~ 6일 뒤)


    /** 요청 후 이 시간(분) 동안 수락이 없으면 만료. 서버 함수(functions/index.js)와 같은 값 */
    public static final int REQUEST_EXPIRE_MINUTES = 60;


    /** 근처 보호자 중 도보·차량 시간을 Tmap으로 계산할 인원 (가까운 순). 호출 한도 때문에 제한 */
    public static final int NEARBY_ROUTE_LIMIT = 5;


    /** 도우미별 "오늘 맡은 대리 하원" 표시 문서 (helper_locks/{uid}_{yyyyMMdd}) */
    private static final String HELPER_LOCKS = "helper_locks";

    /** 요청 중인데 시간이 지나 만료돼야 하는 요청인지 (서버가 처리하기 전 몇 분 사이용) */
    public static boolean isRequestTimedOut(DailyPickup p) {
        return p.requested_at != null
                && Timestamp.now().getSeconds() - p.requested_at.getSeconds() > REQUEST_EXPIRE_MINUTES * 60L;
    }

    /** 근처 보호자 후보 (화면 표시용) */
    public static class NearbyGuardian {
        public User user;
        public int distance_m;      // 요청한 보호자 집 ↔ 후보 집 거리
        public Integer walk_min;    // Tmap 결과 (연동 전에는 null)
        public Integer drive_min;

        public String pickup_id;    // 후보가 그날 직접 데려가는 하원 ID (요청 대상자 검증용)
    }

    /** 받은 하원 요청 (화면 표시용): 내 targets 문서 + 그 하원 문서 */
    public static class ReceivedRequest {
        public PickupTarget target;
        public DailyPickup pickup;
    }

    /** 트랜잭션이 끝난 뒤 보낼 알림 한 건 */
    private static class Noti {
        final String toUid;
        final String title;
        final String body;

        Noti(String toUid, String title, String body) {
            this.toUid = toUid;
            this.title = title;
            this.body = body;
        }
    }

    /** 수락 결과: 채팅 상대(요청한 보호자)와 보낼 알림들 */
    private static class AcceptResult {
        String requester;
        final List<Noti> notis = new ArrayList<>();
    }

    private final FirebaseFirestore db;
    private final NotificationSender notificationSender;
    private final ChatRepository chatRepository;
    private final RouteFinder routeFinder;      // Tmap. null 이면 도보·차량 시간을 비워 둔다

    public PickupRequestRepository(FirebaseFirestore db, NotificationSender notificationSender,
                                   ChatRepository chatRepository, RouteFinder routeFinder) {
        this.db = db;
        this.notificationSender = notificationSender;
        this.chatRepository = chatRepository;
        this.routeFinder = routeFinder;
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    private CollectionReference targetsRef(String pickupId) {
        return pickupRef(pickupId).collection(FirestorePaths.TARGETS);
    }

    // ── 날짜 ─────────────────────────────────────────

    /** 요청할 수 있는 마지막 날짜 "yyyy-MM-dd" (오늘 + REQUEST_DAYS_AHEAD 일) */
    public static String lastRequestableDate() {
        Calendar cal = Calendar.getInstance(KST);
        cal.add(Calendar.DAY_OF_MONTH, REQUEST_DAYS_AHEAD);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(cal.getTime());
    }

    /** 오늘 ~ 오늘+7일 사이 하원인지 */
    public static boolean isRequestableDate(String pickupDate) {
        return pickupDate != null
                && pickupDate.compareTo(PickupRepository.today()) >= 0
                && pickupDate.compareTo(lastRequestableDate()) <= 0;
    }

    // ── 1. 근처 보호자 조회 ───────────────────────────

    /**
     * 같은 반, 같은 날짜 하원의 담당자(guardian_id) 중
     * accepts_requests = true 이고 집 좌표가 있는 사람만 거리순으로 돌려준다.
     * - 요청 중(10)·수락(20)인 하원의 담당자는 뺀다 (그 집은 다른 사람이 데려가거나 정해지는 중)
     * - 요청 없음(null)·취소(80)·만료(90)인 하원의 담당자는 직접 데리러 가니 후보에 넣는다
     * - 결석(status 90)인 하원의 담당자는 오지 않으니 뺀다
     * - 나와 이 아이의 보호자들(guardian_ids)은 뺀다
     * (복합 인덱스: class_id + pickup_date)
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
        // 나와 이 아이의 보호자들은 후보에서 뺀다 (엄마가 요청하면 아빠가 목록에 뜨지 않게)
        Set<String> exclude = new HashSet<>();
        Map<String, String> pickupOf = new HashMap<>();   // 후보 uid → 그 사람이 맡은 하원 ID
        exclude.add(myUid);

        return db.collection(FirestorePaths.CHILDREN).document(myPickup.child_id).get()
                .onSuccessTask(childSnap -> {
                    Child child = childSnap.toObject(Child.class);
                    if (child != null && child.guardian_ids != null) {
                        exclude.addAll(child.guardian_ids);
                    }
                    // kg_id 조건은 보안 규칙(같은 기관만 조회)을 통과하는 데 필요
                    return db.collection(FirestorePaths.DAILY_PICKUPS)
                            .whereEqualTo("kg_id", myPickup.kg_id)
                            .whereEqualTo("class_id", myPickup.class_id)
                            .whereEqualTo("pickup_date", myPickup.pickup_date)
                            .get();
                })
                .onSuccessTask(snap -> {
                    // 이미 대리 하원을 맡아 진행 중인(수락 20, 귀가 전) 도우미는 후보에서 뺀다 (한 번에 한 곳만)
                    // 귀가 완료(40)했거나 결석(90)이면 다시 후보에 나온다
                    for (QueryDocumentSnapshot doc : snap) {
                        Long rs = doc.getLong("request_status");
                        Long st = doc.getLong("status");
                        boolean busy = rs != null && rs.intValue() == PickupStatus.REQUEST_ACCEPTED
                                && (st == null || (st.intValue() != PickupStatus.ARRIVED_HOME
                                && st.intValue() != PickupStatus.ABSENT));
                        if (busy) {
                            String helper = doc.getString("guardian_id");
                            if (helper != null) exclude.add(helper);
                        }
                    }
                    Set<String> uids = new LinkedHashSet<>();
                    for (QueryDocumentSnapshot doc : snap) {
                        // 요청 중(10)·수락(20)인 하원은 빼고, 요청 없음·취소·만료만 후보로
                        Long rs = doc.getLong("request_status");
                        if (rs != null && (rs.intValue() == PickupStatus.REQUEST_PENDING
                                || rs.intValue() == PickupStatus.REQUEST_ACCEPTED)) {
                            continue;
                        }
                        // 결석인 하원의 담당자는 오지 않는다
                        Long st = doc.getLong("status");
                        if (st != null && st.intValue() == PickupStatus.ABSENT) {
                            continue;
                        }
                        String gid = doc.getString("guardian_id");
                        if (gid != null && !exclude.contains(gid)) {
                            uids.add(gid);
                            pickupOf.putIfAbsent(gid, doc.getId());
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
                        g.pickup_id = pickupOf.get(((DocumentSnapshot) o).getId());
                        list.add(g);
                    }
                    list.sort((a, b) -> Integer.compare(a.distance_m, b.distance_m));
                    return fillRouteTimes(myHome, list);
                });
    }

    private static int distanceM(GeoPoint a, GeoPoint b) {
        float[] result = new float[1];
        Location.distanceBetween(a.getLatitude(), a.getLongitude(),
                b.getLatitude(), b.getLongitude(), result);
        return Math.round(result[0]);
    }


    /**
     * 가까운 NEARBY_ROUTE_LIMIT 명만 Tmap으로 도보·차량 시간을 채운다 (요청자 집 → 후보 집).
     * Tmap 호출이 실패하거나 키가 없으면 그 값은 null 로 둔다. 목록 자체는 항상 돌려준다.
     */
    private Task<List<NearbyGuardian>> fillRouteTimes(GeoPoint from, List<NearbyGuardian> list) {
        if (routeFinder == null || list.isEmpty()) {
            return Tasks.forResult(list);
        }
        List<Task<Void>> calls = new ArrayList<>();
        int n = Math.min(NEARBY_ROUTE_LIMIT, list.size());
        for (int i = 0; i < n; i++) {
            NearbyGuardian g = list.get(i);
            calls.add(routeFinder.findRoute(from, g.user.home_geo, TravelMode.WALK)
                    .continueWith(t -> {
                        if (t.isSuccessful() && t.getResult() != null) g.walk_min = t.getResult().etaMinutes();
                        else Log.w(TAG, "도보 시간 계산 실패", t.getException());
                        return (Void) null;
                    }));
            calls.add(routeFinder.findRoute(from, g.user.home_geo, TravelMode.CAR)
                    .continueWith(t -> {
                        if (t.isSuccessful() && t.getResult() != null) g.drive_min = t.getResult().etaMinutes();
                        else Log.w(TAG, "차량 시간 계산 실패", t.getException());
                        return (Void) null;
                    }));
        }
        return Tasks.whenAllComplete(calls).continueWith(t -> list);
    }
    // ── 2. 하원 요청 보내기 (한 명씩) ──────────────────

    /**
     * 근처 보호자 목록에서 고른 한 명에게 요청을 보낸다. 아이의 보호자만 보낼 수 있다.
     * 오늘부터 7일 뒤까지의 하원만 요청할 수 있다.
     * - 첫 요청이면 request_status 10, request_message, requested_by(나) 를 저장한다.
     *   (취소·만료된 지난 요청이 있으면 그 targets 를 지우고 새로 시작한다)
     * - 이미 요청 중(10)이면 그 사람의 targets 만 추가한다. 메시지는 첫 요청 것을 쓴다.
     * - 같은 사람에게 두 번 보낼 수 없고, 수락된 요청이 있으면 더 보낼 수 없다.
     * 보낸 뒤 그 사람에게 PICKUP_REQUEST 알림을 보낸다. (알림 실패는 요청 실패로 보지 않음)
     *
     * @param myUid 요청을 보내는 보호자 UID
     */
    public Task<Void> sendRequest(String pickupId, String myUid, String message, NearbyGuardian candidate) {
        return sendRequest(pickupId, myUid, message, candidate, null, null);
    }

    /**
     * 목적지를 직접 정해서 요청한다. destGeo 가 null 이면 요청한 보호자의 집(기본값).
     * 목적지는 첫 요청 때만 저장하고, 요청 중에 다른 후보를 추가할 때는 첫 요청의 목적지를 그대로 쓴다.
     *
     * @param destGeo   목적지 좌표 (null 이면 요청한 보호자 집)
     * @param destLabel 목적지 이름 (화면 표시용, null 가능)
     */
    public Task<Void> sendRequest(String pickupId, String myUid, String message, NearbyGuardian candidate,
                                  GeoPoint destGeo, String destLabel) {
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
                    if (!isRequestableDate(p.pickup_date)) {
                        throw new FirebaseFirestoreException(
                                "오늘 포함 7일 이내의 하원만 요청할 수 있어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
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
                            && p.request_status == PickupStatus.REQUEST_PENDING
                            && !isRequestTimedOut(p);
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
                                "requested_by", myUid,
                                "requested_at", FieldValue.serverTimestamp(),
                                "dest_geo", destGeo,
                                "dest_label", destLabel);
                    }

                    PickupTarget t = new PickupTarget();
                    t.user_id = toUid;
                    t.pickup_date = p.pickup_date;
                    t.distance_m = candidate.distance_m;
                    t.walk_min = candidate.walk_min;
                    t.drive_min = candidate.drive_min;
                    t.helper_pickup_id = candidate.pickup_id;
                    t.response = PickupStatus.RESPONSE_WAITING;
                    t.responded_at = null;
                    tx.set(targetRef, t);
                    return usedMessage;
                }))
                .onSuccessTask(usedMessage -> sendQuietly(new Noti(toUid,
                                "하원 요청이 도착했어요",
                                usedMessage != null ? usedMessage : "하원을 도와줄 수 있는지 확인해 주세요"),
                        NotiType.PICKUP_REQUEST, pickupId));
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
     * 나에게 온 요청 중 오늘 ~ 7일 뒤 하원 건을 날짜순으로 실시간 구독하고, 각 하원 문서를 같이 읽어 넘긴다.
     * 취소·만료된 건도 같이 오니 화면에서 pickup.request_status, target.response 로 걸러 쓴다.
     * 날짜 범위는 구독을 시작할 때 정해진다. 화면에 들어올 때마다 새로 구독하고 나갈 때 remove() 한다.
     * (컬렉션 그룹 인덱스: targets 의 user_id + pickup_date)
     */
    public ListenerRegistration listenReceivedRequests(String myUid,
                                                       PickupRepository.Listener<List<ReceivedRequest>> listener) {
        // 스냅샷마다 번호를 붙여, 늦게 끝난 예전 읽기 결과가 새 목록을 덮어쓰지 않게 한다
        final int[] latest = {0};

        return db.collectionGroup(FirestorePaths.TARGETS)
                .whereEqualTo("user_id", myUid)
                .whereGreaterThanOrEqualTo("pickup_date", PickupRepository.today())
                .whereLessThanOrEqualTo("pickup_date", lastRequestableDate())
                .orderBy("pickup_date")
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    final int seq = ++latest[0];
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
                                if (seq != latest[0]) return;   // 더 새로운 스냅샷이 있으면 버림
                                List<ReceivedRequest> list = new ArrayList<>();
                                for (int i = 0; i < targets.size(); i++) {
                                    ReceivedRequest r = new ReceivedRequest();
                                    r.target = targets.get(i);
                                    r.pickup = ((DocumentSnapshot) results.get(i)).toObject(DailyPickup.class);
                                    list.add(r);
                                }
                                listener.onChanged(list);
                            })
                            .addOnFailureListener(err -> {
                                if (seq == latest[0]) listener.onError(err);
                            });
                });
    }
    // ── 4. 하원 요청 수락 ─────────────────────────────

    /**
     * 하원이 대기(10)이고 요청 중(10)이며 내 응답이 대기(0)일 때만 수락한다.
     * original_guardian_id 에 원래 데려갈 사람을 저장하고, guardian_id = 나, request_status 20,
     * 내 response 1, 나머지 대기 중 후보 response 3. 여러 명이 동시에 눌러도 한 명만 수락된다.
     * 수락 뒤 알림 (PICKUP_ACCEPTED):
     * - 요청한 보호자(requested_by)
     * - 원래 담당자가 요청한 사람과 다르면 그 사람에게도 ("안 가도 돼요")
     * 그리고 요청한 보호자와의 채팅방에 "하원 요청이 수락됐어요" 안내 메시지를 남긴다.
     * (알림·채팅이 실패해도 수락은 성공)
     */

    public Task<Void> acceptRequest(String pickupId, String myUid) {
        DocumentReference ref = pickupRef(pickupId);
        // 도우미별 "오늘 맡은 대리 하원" 표시. 동시에 두 요청을 수락해도 한 건만 성공하게 트랜잭션에서 같이 읽고 쓴다
        String dateCompact = pickupId.substring(pickupId.lastIndexOf('_') + 1);
        DocumentReference lockRef = db.collection(HELPER_LOCKS).document(myUid + "_" + dateCompact);

        // 같은 날 내가 맡은 하원들 (표시 문서가 없던 예전 데이터까지 확인)
        Task<QuerySnapshot> mySameDay = ref.get().onSuccessTask(snap -> {
            String date = snap.getString("pickup_date");
            return db.collection(FirestorePaths.DAILY_PICKUPS)
                    .whereEqualTo("guardian_id", myUid)
                    .whereEqualTo("pickup_date", date != null ? date : "")
                    .get();
        });

        return Tasks.whenAllSuccess(targetsRef(pickupId).get(), mySameDay)
                .onSuccessTask(res -> db.<AcceptResult>runTransaction(tx -> {
                    QuerySnapshot targetsSnap = (QuerySnapshot) res.get(0);
                    QuerySnapshot sameDay = (QuerySnapshot) res.get(1);

                    // ── 읽기 ──
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    Map<String, PickupTarget> targets = readTargets(tx, targetsSnap);

                    // 1) 표시 문서가 가리키는 대리 하원이 아직 진행 중이면 수락 불가
                    DocumentSnapshot lock = tx.get(lockRef);
                    String lockedId = lock.exists() ? lock.getString("pickup_id") : null;
                    if (lockedId != null && !lockedId.equals(pickupId)) {
                        DailyPickup locked = tx.get(pickupRef(lockedId)).toObject(DailyPickup.class);
                        if (isActiveProxyOf(locked, myUid)) {
                            throw new FirebaseFirestoreException(
                                    "이미 같은 날 맡은 대리 하원이 있어요. 대리 하원은 한 번에 한 곳만 맡을 수 있어요",
                                    FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                        }
                    }
                    // 2) 같은 날 내가 맡은 다른 하원 중 진행 중인 대리 하원이 있으면 수락 불가
                    for (QueryDocumentSnapshot doc : sameDay) {
                        if (doc.getId().equals(pickupId)) continue;
                        DailyPickup other = tx.get(doc.getReference()).toObject(DailyPickup.class);
                        if (isActiveProxyOf(other, myUid)) {
                            throw new FirebaseFirestoreException(
                                    "이미 같은 날 맡은 대리 하원이 있어요. 대리 하원은 한 번에 한 곳만 맡을 수 있어요",
                                    FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                        }
                    }

                    if (p == null || p.request_status == null
                            || p.request_status != PickupStatus.REQUEST_PENDING) {
                        throw new FirebaseFirestoreException("이미 마감된 요청이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (isRequestTimedOut(p)) {
                        throw new FirebaseFirestoreException("시간이 지나 만료된 요청이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (p.status != PickupStatus.WAITING
                            || p.pickup_date == null || p.pickup_date.compareTo(PickupRepository.today()) < 0) {
                        throw new FirebaseFirestoreException("이미 진행 중이거나 끝난 하원이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    PickupTarget mine = targets.get(myUid);
                    if (mine == null || mine.response != PickupStatus.RESPONSE_WAITING) {
                        throw new FirebaseFirestoreException("응답할 수 없는 요청이에요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }

                    String original = p.guardian_id;
                    // 요청한 보호자 (예전 문서처럼 비어 있으면 원래 담당자)
                    String requester = p.requested_by != null ? p.requested_by : original;

                    // ── 쓰기 ──
                    tx.update(ref,
                            "original_guardian_id", original,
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
                    Map<String, Object> lockData = new HashMap<>();
                    lockData.put("user_id", myUid);
                    lockData.put("pickup_id", pickupId);
                    lockData.put("pickup_date", p.pickup_date);
                    lockData.put("updated_at", FieldValue.serverTimestamp());
                    tx.set(lockRef, lockData);

                    AcceptResult result = new AcceptResult();
                    result.requester = requester;
                    result.notis.add(new Noti(requester,
                            "하원 요청이 수락됐어요", "도우미가 아이를 데리러 가요"));
                    if (original != null && !original.equals(requester) && !original.equals(myUid)) {
                        result.notis.add(new Noti(original,
                                "하원 담당이 바뀌었어요", "도우미가 대신 데리러 가요. 데리러 가지 않아도 돼요"));
                    }
                    return result;
                }))
                .onSuccessTask(result -> {
                    Task<Void> notis = sendAllQuietly(result.notis, NotiType.PICKUP_ACCEPTED, pickupId);
                    Task<Void> chat = chatRepository.openRoom(myUid, result.requester)
                            .onSuccessTask(roomId -> chatRepository.sendSystem(roomId, myUid, "하원 요청이 수락됐어요"))
                            .continueWith(t -> {
                                if (!t.isSuccessful()) Log.w(TAG, "수락 안내 메시지 실패", t.getException());
                                return (Void) null;
                            });
                    Task<Void> teacher = PickupRepository.notifyTeacherGuardianChanged(db, notificationSender, pickupId);
                    return Tasks.whenAll(notis, chat, teacher);
                });
    }

    /** 내가 도우미로 맡아 아직 진행 중인 대리 하원인지 (수락 20, 귀가·결석 전) */
    private static boolean isActiveProxyOf(DailyPickup p, String myUid) {
        return p != null && myUid.equals(p.guardian_id)
                && p.request_status != null && p.request_status == PickupStatus.REQUEST_ACCEPTED
                && p.status != PickupStatus.ARRIVED_HOME && p.status != PickupStatus.ABSENT;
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

    // ── 6. 하원 요청 취소 (보호자·도우미 양쪽) ────────────

    /**
     * 하원이 대기(10)일 때 요청을 취소한다. request_status 80, 대기 중 후보 response 3.
     * - 아이 보호자: 요청 중(10)·수락(20) 모두 취소 가능
     * - 수락한 도우미: 수락(20)된 요청을 취소 가능
     * 수락된 요청을 취소하면 guardian_id 를 원래 담당자(original_guardian_id)로 되돌리고
     * PICKUP_CANCELED 알림을 보낸다 (취소한 본인은 빼고):
     * PICKUP_CANCELED 알림 "대리 하원이 취소됐어요" (본문에 누가 취소했는지 표시, 취소한 본인은 제외):
     * - 원래 담당자: "다시 데리러 가 주세요" (요청자와 같은 사람이어도 이 문구)
     * - 도우미: "데리러 가지 않아도 돼요" / 요청자(원래 담당자가 아닐 때): "원래 담당 보호자가 데리러 가요"
     *
     * @param myUid 취소하는 사람 UID
     */
    public Task<Void> cancelRequest(String pickupId, String myUid) {
        if (myUid == null) {
            return Tasks.forException(new IllegalArgumentException("로그인이 필요해요"));
        }
        DocumentReference ref = pickupRef(pickupId);

        return targetsRef(pickupId).get()
                .onSuccessTask(targetsSnap -> db.<List<Noti>>runTransaction(tx -> {
                    DailyPickup p = tx.get(ref).toObject(DailyPickup.class);
                    Map<String, PickupTarget> targets = readTargets(tx, targetsSnap);

                    if (p == null || !isRequestActive(p)) {
                        throw new FirebaseFirestoreException("취소할 요청이 없어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (p.status != PickupStatus.WAITING) {
                        throw new FirebaseFirestoreException("이미 출발했거나 끝난 하원은 취소할 수 없어요",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    boolean accepted = p.request_status == PickupStatus.REQUEST_ACCEPTED;
                    boolean isHelper = accepted && myUid.equals(p.guardian_id);
                    // 도우미는 남의 아이 문서를 읽을 수 없으니(보안 규칙), 되돌릴 담당자가 저장돼 있으면 읽지 않는다
                    Child child = isHelper && p.original_guardian_id != null
                            ? null
                            : tx.get(db.collection(FirestorePaths.CHILDREN).document(p.child_id))
                                    .toObject(Child.class);
                    boolean isGuardian = child != null && child.guardian_ids != null
                            && child.guardian_ids.contains(myUid);
                    if (!isHelper && !isGuardian) {
                        throw new FirebaseFirestoreException("요청한 보호자나 수락한 도우미만 취소할 수 있어요",
                                FirebaseFirestoreException.Code.PERMISSION_DENIED);
                    }

                    List<Noti> notis = new ArrayList<>();
                    if (accepted) {
                        String helper = p.guardian_id;
                        String restore = restoreGuardian(p, child);
                        tx.update(ref,
                                "request_status", PickupStatus.REQUEST_CANCELED,
                                "guardian_id", restore);

                        // 누가 취소했는지 본문에 밝힌다. 취소한 본인에게는 보내지 않고, 한 사람에게 한 번만 보낸다.
                        String who = isHelper ? "도우미가" : "보호자가";
                        String title = "대리 하원이 취소됐어요";
                        Set<String> notified = new HashSet<>();
                        notified.add(myUid);

                        // 1) 원래 담당자: 다시 데리러 가야 하니 가장 먼저 (요청자와 같은 사람이어도 이 문구를 받음)
                        if (notified.add(restore)) {
                            notis.add(new Noti(restore, title,
                                    who + " 대리 하원을 취소했어요. 다시 데리러 가 주세요"));
                        }
                        // 2) 도우미: 안 가도 됨 (보호자가 취소한 경우)
                        if (notified.add(helper)) {
                            notis.add(new Noti(helper, title,
                                    who + " 대리 하원을 취소했어요. 데리러 가지 않아도 돼요"));
                        }
                        // 3) 요청한 보호자 (원래 담당자가 아닌 경우)
                        if (p.requested_by != null && notified.add(p.requested_by)) {
                            notis.add(new Noti(p.requested_by, title,
                                    who + " 대리 하원을 취소했어요. 원래 담당 보호자가 데리러 가요"));
                        }
                    } else {
                        tx.update(ref, "request_status", PickupStatus.REQUEST_CANCELED);
                    }

                    for (Map.Entry<String, PickupTarget> e : targets.entrySet()) {
                        if (e.getValue().response == PickupStatus.RESPONSE_WAITING) {
                            tx.update(targetsRef(pickupId).document(e.getKey()),
                                    "response", PickupStatus.RESPONSE_EXPIRED,
                                    "responded_at", FieldValue.serverTimestamp());
                        }
                    }
                    return notis;
                }))
                .onSuccessTask(notis -> {
                    Task<Void> sent = sendAllQuietly(notis, NotiType.PICKUP_CANCELED, pickupId);
                    if (notis.isEmpty()) return sent;   // 수락 전 취소: 담당자 그대로
                    // 수락된 요청 취소: 담당자가 원래 사람으로 돌아감 → 교사에게도 알림
                    return Tasks.whenAll(sent,
                            PickupRepository.notifyTeacherGuardianChanged(db, notificationSender, pickupId));
                });
    }

    // ── 내부 공용 ────────────────────────────────────

    /** 요청 중(10) 또는 수락(20) 상태인지 */
    private static boolean isRequestActive(DailyPickup p) {
        return p.request_status != null
                && (p.request_status == PickupStatus.REQUEST_PENDING
                || p.request_status == PickupStatus.REQUEST_ACCEPTED);
    }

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

    /**
     * 수락 후 취소할 때 되돌릴 담당자.
     * original_guardian_id → (예전 문서면) 주 보호자 → 요청한 보호자 순서로 찾는다.
     */
    private static String restoreGuardian(DailyPickup p, Child child) throws FirebaseFirestoreException {
        if (p.original_guardian_id != null) return p.original_guardian_id;
        if (child != null && child.guardians != null) {
            for (Map.Entry<String, ChildGuardian> e : child.guardians.entrySet()) {
                if (e.getValue() != null && e.getValue().is_primary) {
                    return e.getKey();
                }
            }
        }
        if (p.requested_by != null) return p.requested_by;
        throw new FirebaseFirestoreException("되돌릴 담당자가 없어요",
                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
    }

    /** 알림 한 건. 실패해도 로그만 남기고 성공으로 끝낸다 */
    private Task<Void> sendQuietly(Noti n, NotiType type, String pickupId) {
        return notificationSender.send(n.toUid, type, n.title, n.body, RefType.PICKUP, pickupId)
                .continueWith(t -> {
                    if (!t.isSuccessful()) Log.w(TAG, type + " 알림 실패: " + n.toUid, t.getException());
                    return (Void) null;
                });
    }

    /** 알림 여러 건. 하나가 실패해도 나머지는 보낸다 */
    private Task<Void> sendAllQuietly(List<Noti> notis, NotiType type, String pickupId) {
        List<Task<Void>> sends = new ArrayList<>();
        for (Noti n : notis) {
            sends.add(sendQuietly(n, type, pickupId));
        }
        return Tasks.whenAll(sends);
    }
}