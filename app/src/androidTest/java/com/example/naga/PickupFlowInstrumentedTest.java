package com.example.naga;

import static com.example.naga.PartCTestUtils.await;
import static com.example.naga.PartCTestUtils.awaitFailure;
import static com.example.naga.PartCTestUtils.testId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.example.naga.data.location.TmapClient;
import org.junit.Assume;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.PickupTarget;
import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.common.repository.HelperStatsRecorder;
import com.example.naga.data.common.repository.NotificationSender;
import com.example.naga.data.location.LocationRepository;
import com.example.naga.data.location.Route;
import com.example.naga.data.location.RouteFinder;
import com.example.naga.data.pickup.PickupRepository;
import com.example.naga.data.pickup.PickupRequestRepository;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.android.gms.tasks.Task;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 파트 B 통합 테스트: 대리 하원 흐름 (실제 Firestore, 가짜 UID 사용)
 * 알림·Tmap·명예의 전당은 가짜로 바꿔 끼운다. 채팅방은 실제로 만들고 끝나면 지운다.
 */
@RunWith(AndroidJUnit4.class)
public class PickupFlowInstrumentedTest {

    private static final GeoPoint KG_GEO = new GeoPoint(37.5665, 126.9780);
    private static final GeoPoint MOM_HOME = new GeoPoint(37.5700, 126.9820);
    private static final GeoPoint HELPER_HOME = new GeoPoint(37.5680, 126.9800);
    private static final GeoPoint MOM2_HOME = new GeoPoint(37.5650, 126.9760);

    private FirebaseFirestore db;
    private PickupRepository pickupRepo;
    private PickupRequestRepository requestRepo;
    private LocationRepository locationRepo;
    private final AtomicInteger helpCount = new AtomicInteger();

    private String kgId, classId, teacher, mom, helper, mom2;
    private String childA, childB, childC;     // A: 엄마 아이, B: 도우미 자기 아이, C: 엄마2 아이
    private final List<DocumentReference> created = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        db = FirebaseFirestore.getInstance();

        NotificationSender fakeSender = (toUid, type, title, body, refType, refId) -> Tasks.forResult(null);
        // 가짜 Tmap: 항상 300초(5분), 1200m
        RouteFinder fakeRoutes = (from, to, mode) ->
                Tasks.forResult(new Route(300, 1200, Collections.emptyList()));
        HelperStatsRecorder fakeStats = (kg, uid, pickupId) -> {
            helpCount.incrementAndGet();
            return Tasks.forResult(null);
        };

        pickupRepo = new PickupRepository(db, fakeSender);
        requestRepo = new PickupRequestRepository(db, fakeSender, new ChatRepository(db, fakeSender), fakeRoutes);
        locationRepo = new LocationRepository(db, fakeStats, fakeRoutes);

        kgId = testId("kg");
        classId = testId("class");
        teacher = testId("teacher");
        mom = testId("mom");
        helper = testId("helper");
        mom2 = testId("mom2");
        childA = testId("childA");
        childB = testId("childB");
        childC = testId("childC");

        // 반 (담당 교사)
        put(db.collection(FirestorePaths.KINDERGARTENS).document(kgId)
                        .collection(FirestorePaths.CLASSES).document(classId),
                map("teacher_id", teacher, "name", "테스트반"));
        // 사용자
        put(userRef(teacher), user("TEACHER", "테스트 교사", null, false));
        put(userRef(mom), user("PARENT", "요청 엄마", MOM_HOME, true));
        put(userRef(helper), user("PARENT", "도우미", HELPER_HOME, true));
        put(userRef(mom2), user("PARENT", "요청 엄마2", MOM2_HOME, true));
        // 아이 (가입 승인 상태, 1집 1아이)
        put(childRef(childA), child("아이A", mom));
        put(childRef(childB), child("아이B", helper));
        put(childRef(childC), child("아이C", mom2));
    }

    @After
    public void tearDown() {
        // 삭제 하나가 실패해도 나머지 정리는 계속한다 (실제 DB에 테스트 데이터가 남지 않게)
        String today = PickupRepository.todayCompact();
        for (String childId : new String[]{childA, childB, childC}) {
            DocumentReference p = pickupRef(FirestorePaths.pickupId(childId, today));
            quietly(() -> PartCTestUtils.deleteAll(db, p.collection(FirestorePaths.TARGETS)));
            quietly(() -> await(p.delete()));
        }
        quietly(() -> await(locRef().delete()));
        quietly(() -> await(db.collection("helper_locks").document(helper + "_" + today).delete()));
        for (String other : new String[]{mom, mom2}) {
            String roomId = FirestorePaths.chatRoomId(helper, other);
            quietly(() -> PartCTestUtils.deleteAll(db, FirestorePaths.messages(db, roomId)));
            quietly(() -> await(FirestorePaths.chatRoom(db, roomId).delete()));
        }
        for (DocumentReference ref : created) {
            quietly(() -> await(ref.delete()));
        }
    }

    private interface Cleanup {
        void run() throws Exception;
    }

    /** 정리 하나가 실패해도 로그만 남기고 다음 정리를 계속한다 */
    private static void quietly(Cleanup cleanup) {
        try {
            cleanup.run();
        } catch (Exception e) {
            android.util.Log.w("PickupFlowTest", "테스트 데이터 정리 실패", e);
        }
    }

    // ── ① 대리 하원 한 바퀴 ─────────────────────────────

    @Test
    public void proxyPickup_fullFlow() throws Exception {
        // 1. 오늘 하원 생성 (엄마 아이 + 도우미 자기 아이)
        DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
        await(pickupRepo.ensureTodayPickup(childB));

        // 2. 근처 보호자: 도우미가 나오고, 가짜 Tmap 시간(5분)이 채워진다
        PickupRequestRepository.NearbyGuardian cand =
                find(await(requestRepo.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
        assertNotNull("도우미가 근처 보호자 목록에 있어야 해요", cand);
        assertEquals(Integer.valueOf(5), cand.walk_min);
        assertEquals(Integer.valueOf(5), cand.drive_min);

        // 3. 요청 보내기
        await(requestRepo.sendRequest(pA.pickup_id, mom, "테스트 요청", cand));
        DailyPickup afterSend = read(pA.pickup_id);
        assertEquals(Integer.valueOf(PickupStatus.REQUEST_PENDING), afterSend.request_status);
        assertEquals(mom, afterSend.requested_by);
        assertNotNull(afterSend.requested_at);

        // 4. 수락: 담당이 도우미로 바뀌고, 원래 담당(엄마)이 저장된다
        await(requestRepo.acceptRequest(pA.pickup_id, helper));
        DailyPickup afterAccept = read(pA.pickup_id);
        assertEquals(helper, afterAccept.guardian_id);
        assertEquals(mom, afterAccept.original_guardian_id);
        assertEquals(Integer.valueOf(PickupStatus.REQUEST_ACCEPTED), afterAccept.request_status);
        PickupTarget target = await(pickupRef(pA.pickup_id).collection(FirestorePaths.TARGETS)
                .document(helper).get()).toObject(PickupTarget.class);
        assertEquals(PickupStatus.RESPONSE_ACCEPTED, target.response);

        // 5. 인계 전에는 출발(위치 공유)할 수 없다 — 유치원으로 가는 동안은 위치를 공유하지 않음
        awaitFailure(locationRepo.depart(helper, KG_GEO, TravelMode.WALK));
        assertFalse("인계 전에는 위치 문서가 없어야 해요", await(locRef().get()).exists());

        // 6. 교사 확인 (인계 완료 30)
        await(pickupRepo.completeHandover(pA.pickup_id, teacher));
        assertEquals(PickupStatus.HANDED_OVER, read(pA.pickup_id).status);

        // 6-2. 출발: 인계받은 대리 하원만 위치 공유 시작 (유치원 → 목적지). 하원 상태는 30 그대로
        Integer moved = await(locationRepo.depart(helper, KG_GEO, TravelMode.WALK));
        assertEquals(Integer.valueOf(1), moved);
        assertEquals(PickupStatus.HANDED_OVER, read(pA.pickup_id).status);
        DocumentSnapshot loc = await(locRef().get());
        assertTrue("출발하면 위치 문서가 생겨야 해요", loc.exists());
        assertEquals(pA.pickup_id, loc.getString("pickup_id"));
        @SuppressWarnings("unchecked")
        List<String> viewers = (List<String>) loc.get("viewer_ids");
        assertTrue("요청한 엄마는 위치를 볼 수 있어야 해요", viewers.contains(mom));
        assertTrue("담당 교사는 위치를 볼 수 있어야 해요", viewers.contains(teacher));
        assertNull("첫 위치 전송 전에는 ETA가 없어야 해요", loc.get("eta_min"));

        // 7. 위치 전송: 인계 후라 바로 ETA 계산 (가짜 Tmap: 5분, 1200m)
        await(locationRepo.updateLocation(helper, KG_GEO));
        DocumentSnapshot loc2 = await(locRef().get());
        assertEquals(Long.valueOf(5), loc2.getLong("eta_min"));
        assertEquals(Long.valueOf(1200), loc2.getLong("remaining_m"));

        // 8. 귀가 완료: 40, 위치 삭제, 명예의 전당 1회
        await(locationRepo.arriveHome(pA.pickup_id, helper));
        assertEquals(PickupStatus.ARRIVED_HOME, read(pA.pickup_id).status);
        assertFalse("귀가 완료하면 위치 문서가 지워져야 해요", await(locRef().get()).exists());
        assertEquals(1, helpCount.get());

        // 9. 귀가 완료를 한 번 더 눌러도 실패하고, 명예의 전당은 1회 그대로
        awaitFailure(locationRepo.arriveHome(pA.pickup_id, helper));
        assertEquals("중복 귀가 완료로 명예의 전당이 두 번 기록되면 안 돼요", 1, helpCount.get());
    }

    // ── ② 대리 하원은 한 번에 한 곳만 ────────────────────

    @Test
    public void helper_canAcceptOnlyOneProxyAtATime() throws Exception {
        DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
        await(pickupRepo.ensureTodayPickup(childB));
        DailyPickup pC = await(pickupRepo.ensureTodayPickup(childC));

        // 두 집이 모두 같은 도우미에게 요청
        PickupRequestRepository.NearbyGuardian candA =
                find(await(requestRepo.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
        PickupRequestRepository.NearbyGuardian candC =
                find(await(requestRepo.findNearbyGuardians(pC, mom2, MOM2_HOME)), helper);
        assertNotNull(candA);
        assertNotNull(candC);
        await(requestRepo.sendRequest(pA.pickup_id, mom, "A 요청", candA));
        await(requestRepo.sendRequest(pC.pickup_id, mom2, "C 요청", candC));

        // 첫 번째 수락은 성공, 두 번째는 실패
        await(requestRepo.acceptRequest(pA.pickup_id, helper));
        Exception e = awaitFailure(requestRepo.acceptRequest(pC.pickup_id, helper));
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        assertTrue("한 곳만 맡을 수 있다는 오류여야 해요: " + cause.getMessage(),
                String.valueOf(cause.getMessage()).contains("한 곳만"));

        // 이미 맡은 도우미는 근처 보호자 목록에서 빠진다
        assertNull("진행 중인 도우미는 목록에 없어야 해요",
                find(await(requestRepo.findNearbyGuardians(pC, mom2, MOM2_HOME)), helper));
    }

    // ── ③ 진짜 Tmap으로 시간·ETA 채우기 (키가 없으면 건너뜀) ──────

    @Test
    public void realTmap_fillsGuardianTimesAndEta() throws Exception {
        String key = BuildConfig.TMAP_APP_KEY;
        Assume.assumeTrue("Tmap 키가 없어서 건너뜀 (local.properties의 TMAP_APP_KEY)",
                key != null && !key.trim().isEmpty());

        NotificationSender fakeSender = (toUid, type, title, body, refType, refId) -> Tasks.forResult(null);
        RouteFinder realRoutes = new TmapClient(key);
        PickupRequestRepository realRequestRepo =
                new PickupRequestRepository(db, fakeSender, new ChatRepository(db, fakeSender), realRoutes);
        LocationRepository realLocationRepo =
                new LocationRepository(db, (kg, uid, pickupId) -> Tasks.forResult(null), realRoutes);

        DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
        await(pickupRepo.ensureTodayPickup(childB));

        // 근처 보호자: 진짜 Tmap 도보·차량 시간
        PickupRequestRepository.NearbyGuardian cand =
                find(await(realRequestRepo.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
        assertNotNull(cand);
        assertNotNull("도보 시간이 채워져야 해요", cand.walk_min);
        assertNotNull("차량 시간이 채워져야 해요", cand.drive_min);
        assertTrue(cand.walk_min > 0);
        assertTrue(cand.drive_min > 0);

        // 요청 → 수락 → 교사 확인 → 출발(위치 공유 시작)
        await(realRequestRepo.sendRequest(pA.pickup_id, mom, "진짜 Tmap 테스트", cand));
        await(realRequestRepo.acceptRequest(pA.pickup_id, helper));
        await(pickupRepo.completeHandover(pA.pickup_id, teacher));
        await(realLocationRepo.depart(helper, KG_GEO, TravelMode.WALK));

        // 위치 전송: 진짜 Tmap으로 유치원 → 엄마 집까지 ETA·남은 거리
        await(realLocationRepo.updateLocation(helper, KG_GEO));
        DocumentSnapshot loc = await(locRef().get());
        assertNotNull("ETA가 저장돼야 해요", loc.getLong("eta_min"));
        assertNotNull("남은 거리가 저장돼야 해요", loc.getLong("remaining_m"));
        assertTrue(loc.getLong("eta_min") > 0);
        assertTrue(loc.getLong("remaining_m") > 0);

        android.util.Log.i("PickupFlowTest", "실제 Tmap: 도보 " + cand.walk_min + "분, 차량 " + cand.drive_min
                + "분, ETA " + loc.getLong("eta_min") + "분, 남은 거리 " + loc.getLong("remaining_m") + "m");
    }


    // ── ④ 움직이며 위치 보내기: 1분/100m 규칙 ─────────────

    @Test
    public void movingLocation_callsTmapOnlyAfter100m() throws Exception {
        // 가짜 Tmap: 부를 때마다 횟수를 세고, 1번째는 10분, 2번째는 4분을 돌려준다
        AtomicInteger routeCalls = new AtomicInteger();
        RouteFinder countingRoutes = (from, to, mode) -> {
            int n = routeCalls.incrementAndGet();
            return Tasks.forResult(new Route(n == 1 ? 600 : 240, n == 1 ? 2000 : 800, Collections.emptyList()));
        };
        NotificationSender fakeSender = (toUid, type, title, body, refType, refId) -> Tasks.forResult(null);
        PickupRequestRepository req =
                new PickupRequestRepository(db, fakeSender, new ChatRepository(db, fakeSender), (f, t, m) ->
                        Tasks.forResult(new Route(300, 1200, Collections.emptyList())));
        LocationRepository loc = new LocationRepository(db, (kg, uid, pickupId) -> Tasks.forResult(null), countingRoutes);

        // 대리 하원 준비: 요청 → 수락 → 교사 확인 → 출발
        DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
        await(pickupRepo.ensureTodayPickup(childB));
        PickupRequestRepository.NearbyGuardian cand =
                find(await(req.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
        await(req.sendRequest(pA.pickup_id, mom, "움직임 테스트", cand));
        await(req.acceptRequest(pA.pickup_id, helper));
        await(pickupRepo.completeHandover(pA.pickup_id, teacher));
        await(loc.depart(helper, KG_GEO, TravelMode.WALK));

        // 1) 인계 후 첫 위치 → Tmap 1번, ETA 10분
        GeoPoint p0 = new GeoPoint(37.56650, 126.97800);
        await(loc.updateLocation(helper, p0));
        assertEquals(1, routeCalls.get());
        assertEquals(Long.valueOf(10), await(locRef().get()).getLong("eta_min"));

        // 2) 약 50m 이동 → Tmap 안 부름, 좌표만 저장
        GeoPoint p1 = new GeoPoint(37.56695, 126.97800);
        await(loc.updateLocation(helper, p1));
        assertEquals("100m 안 움직였으면 Tmap을 다시 부르면 안 돼요", 1, routeCalls.get());
        DocumentSnapshot afterSmall = await(locRef().get());
        assertEquals(p1, afterSmall.getGeoPoint("geo"));
        assertEquals(Long.valueOf(10), afterSmall.getLong("eta_min"));

        // 3) 첫 Tmap 호출 위치에서 약 150m 이동 → Tmap 다시 부름, ETA 4분으로 갱신
        GeoPoint p2 = new GeoPoint(37.56785, 126.97800);
        await(loc.updateLocation(helper, p2));
        assertEquals("100m 넘게 움직이면 Tmap을 다시 불러야 해요", 2, routeCalls.get());
        DocumentSnapshot afterMove = await(locRef().get());
        assertEquals(Long.valueOf(4), afterMove.getLong("eta_min"));
        assertEquals(Long.valueOf(800), afterMove.getLong("remaining_m"));
    }

    // ── ⑤ 진짜 동시 수락: 한 건만 성공 ──────────────────

    @Test
    public void helper_concurrentAccepts_onlyOneSucceeds() throws Exception {
        // 두 호출이 실제로 겹치지 않을 수도 있어서, 데이터를 새로 만들어 3번 반복한다
        for (int round = 1; round <= 3; round++) {
            resetPickups();

            DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
            await(pickupRepo.ensureTodayPickup(childB));
            DailyPickup pC = await(pickupRepo.ensureTodayPickup(childC));

            PickupRequestRepository.NearbyGuardian candA =
                    find(await(requestRepo.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
            PickupRequestRepository.NearbyGuardian candC =
                    find(await(requestRepo.findNearbyGuardians(pC, mom2, MOM2_HOME)), helper);
            await(requestRepo.sendRequest(pA.pickup_id, mom, "A 요청", candA));
            await(requestRepo.sendRequest(pC.pickup_id, mom2, "C 요청", candC));

            // 두 수락을 기다리지 않고 동시에 보낸다
            Task<Void> acceptA = requestRepo.acceptRequest(pA.pickup_id, helper);
            Task<Void> acceptC = requestRepo.acceptRequest(pC.pickup_id, helper);
            await(Tasks.whenAllComplete(acceptA, acceptC));

            int succeeded = (acceptA.isSuccessful() ? 1 : 0) + (acceptC.isSuccessful() ? 1 : 0);
            assertEquals(round + "회차: 동시에 눌러도 한 건만 수락돼야 해요", 1, succeeded);

            int assigned = 0;
            for (String id : new String[]{pA.pickup_id, pC.pickup_id}) {
                DailyPickup p = read(id);
                if (helper.equals(p.guardian_id) && p.request_status != null
                        && p.request_status == PickupStatus.REQUEST_ACCEPTED) {
                    assigned++;
                }
            }
            assertEquals(round + "회차: DB에도 도우미가 맡은 대리 하원은 한 건이어야 해요", 1, assigned);
        }
    }

    /** 반복 테스트용: 오늘 하원 문서·요청 대상·도우미 표시 문서를 지워 처음 상태로 */
    private void resetPickups() throws Exception {
        String today = PickupRepository.todayCompact();
        for (String childId : new String[]{childA, childB, childC}) {
            DocumentReference p = pickupRef(FirestorePaths.pickupId(childId, today));
            PartCTestUtils.deleteAll(db, p.collection(FirestorePaths.TARGETS));
            await(p.delete());
        }
        await(db.collection("helper_locks").document(helper + "_" + today).delete());
    }

    // ── ⑥ 1분 조건: 안 움직여도 시간이 지나면 Tmap 다시 호출 ──────

    @Test
    public void movingLocation_callsTmapAgainAfterInterval() throws Exception {
        AtomicInteger routeCalls = new AtomicInteger();
        RouteFinder countingRoutes = (from, to, mode) -> {
            int n = routeCalls.incrementAndGet();
            return Tasks.forResult(new Route(n == 1 ? 600 : 240, n == 1 ? 2000 : 800, Collections.emptyList()));
        };
        LocationRepository loc = new LocationRepository(db, (kg, uid, pickupId) -> Tasks.forResult(null), countingRoutes);
        loc.setEtaIntervalMs(2000);     // 테스트에서는 1분 대신 2초

        handedOverProxy(loc);

        // 1) 인계 후 첫 위치 → Tmap 1번
        GeoPoint p0 = new GeoPoint(37.56650, 126.97800);
        await(loc.updateLocation(helper, p0));
        assertEquals(1, routeCalls.get());

        // 2) 바로 다시 보냄 (안 움직임, 2초 안 지남) → 안 부름
        await(loc.updateLocation(helper, p0));
        assertEquals("시간도 안 지나고 안 움직였으면 Tmap을 다시 부르면 안 돼요", 1, routeCalls.get());

        // 3) 2초 넘게 기다린 뒤 같은 자리에서 보냄 → 시간 조건으로 다시 부름
        Thread.sleep(2500);
        await(loc.updateLocation(helper, p0));
        assertEquals("간격이 지나면 안 움직여도 Tmap을 다시 불러야 해요", 2, routeCalls.get());
        assertEquals(Long.valueOf(4), await(locRef().get()).getLong("eta_min"));
    }

    /** 요청 → 수락 → 교사 확인(30) → 출발(위치 공유 시작)까지 진행한 대리 하원 */
    private DailyPickup handedOverProxy(LocationRepository loc) throws Exception {
        DailyPickup pA = await(pickupRepo.ensureTodayPickup(childA));
        await(pickupRepo.ensureTodayPickup(childB));
        PickupRequestRepository.NearbyGuardian cand =
                find(await(requestRepo.findNearbyGuardians(pA, mom, MOM_HOME)), helper);
        await(requestRepo.sendRequest(pA.pickup_id, mom, "테스트 요청", cand));
        await(requestRepo.acceptRequest(pA.pickup_id, helper));
        await(pickupRepo.completeHandover(pA.pickup_id, teacher));
        await(loc.depart(helper, KG_GEO, TravelMode.WALK));
        return pA;
    }

    // ── 도구 ────────────────────────────────────────

    private DocumentReference userRef(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid);
    }

    private DocumentReference childRef(String childId) {
        return db.collection(FirestorePaths.CHILDREN).document(childId);
    }

    private DocumentReference pickupRef(String pickupId) {
        return db.collection(FirestorePaths.DAILY_PICKUPS).document(pickupId);
    }

    private DocumentReference locRef() {
        return db.collection(FirestorePaths.LIVE_LOCATIONS).document(helper);
    }

    private DailyPickup read(String pickupId) throws Exception {
        return await(pickupRef(pickupId).get()).toObject(DailyPickup.class);
    }

    private void put(DocumentReference ref, Map<String, Object> data) throws Exception {
        await(ref.set(data));
        created.add(ref);
    }

    private Map<String, Object> user(String role, String name, GeoPoint home, boolean acceptsRequests) {
        return map("role", role, "name", name, "kg_id", kgId,
                "accepts_requests", acceptsRequests, "home_geo", home);
    }

    private Map<String, Object> child(String name, String guardianUid) {
        return map("kg_id", kgId, "class_id", classId, "name", name,
                "status", ChildStatus.APPROVED,
                "guardian_ids", Arrays.asList(guardianUid),
                "guardians", map(guardianUid, map("relation", "MOTHER", "is_primary", true)));
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static PickupRequestRepository.NearbyGuardian find(
            List<PickupRequestRepository.NearbyGuardian> list, String uid) {
        for (PickupRequestRepository.NearbyGuardian g : list) {
            if (g.user != null && uid.equals(g.user.user_id)) return g;
        }
        return null;
    }
}