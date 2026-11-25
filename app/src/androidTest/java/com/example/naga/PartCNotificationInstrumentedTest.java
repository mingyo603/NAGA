package com.example.naga;

import static com.example.naga.PartCTestUtils.await;
import static com.example.naga.PartCTestUtils.awaitFailure;
import static com.example.naga.PartCTestUtils.deleteAll;
import static com.example.naga.PartCTestUtils.testId;
import static com.example.naga.PartCTestUtils.waitUntil;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.common.repository.NotificationSender;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.noti.NotificationRepository;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 파트 C 알림 통합 테스트 (실제 Firestore 사용).
 * Firestore가 테스트 모드일 때 동작한다. 보안 규칙을 켠 뒤에는 로그인 계정으로 바꿔야 한다.
 */
@RunWith(AndroidJUnit4.class)
public class PartCNotificationInstrumentedTest {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final NotificationSender sender = new FirestoreNotificationSender(db);
    private final NotificationRepository repo = new NotificationRepository(db);

    private final String uid = testId("user");

    @After
    public void cleanUp() throws Exception {
        deleteAll(db, FirestorePaths.notifications(db, uid));
        await(FirestorePaths.privateInfo(db, uid).delete());
    }

    @Test(timeout = 120000)
    public void send_savesNotificationDocument() throws Exception {
        await(sender.send(uid, NotiType.PICKUP_REQUEST, "하원 요청이 도착했어요", "민준이 하원 부탁드려요",
                RefType.PICKUP, "child1_20261116"));

        QuerySnapshot snap = await(FirestorePaths.notifications(db, uid).get());
        assertEquals(1, snap.size());

        DocumentSnapshot doc = snap.getDocuments().get(0);
        assertEquals("PICKUP_REQUEST", doc.getString("noti_type"));
        assertEquals("하원 요청이 도착했어요", doc.getString("title"));
        assertEquals("민준이 하원 부탁드려요", doc.getString("body"));
        assertEquals("PICKUP", doc.getString("ref_type"));
        assertEquals("child1_20261116", doc.getString("ref_id"));
        assertEquals(Boolean.FALSE, doc.getBoolean("is_read"));
        assertNotNull("created_at은 서버 시각으로 채워져야 해요", doc.getTimestamp("created_at"));
        assertNull("noti_id는 문서 ID라서 필드로 저장되면 안 돼요", doc.get("noti_id"));
    }

    @Test(timeout = 60000)
    public void send_withoutRefType_savesNullRef() throws Exception {
        await(sender.send(uid, NotiType.CHAT, "제목", null, null, "무시돼야 하는 ID"));

        DocumentSnapshot doc = await(FirestorePaths.notifications(db, uid).get()).getDocuments().get(0);
        assertNull(doc.get("ref_type"));
        assertNull("ref_type이 없으면 ref_id도 저장하지 않아요", doc.get("ref_id"));
    }

    @Test(timeout = 60000)
    public void send_rejectsMissingValues() throws Exception {
        awaitFailure(sender.send(uid, NotiType.CHAT, "", "본문", null, null));
        awaitFailure(sender.send(null, NotiType.CHAT, "제목", "본문", null, null));
        awaitFailure(sender.send(uid, null, "제목", "본문", null, null));
        awaitFailure("이동 대상(refType)이 있으면 refId도 필요",
                sender.send(uid, NotiType.PICKUP_REQUEST, "제목", "본문", RefType.PICKUP, " "));

        assertTrue(await(FirestorePaths.notifications(db, uid).get()).isEmpty());
    }

    @Test(timeout = 120000)
    public void unreadCount_markRead_markAllRead() throws Exception {
        await(sender.send(uid, NotiType.PICKUP_REQUEST, "1", null, null, null));
        await(sender.send(uid, NotiType.HANDOVER, "2", null, null, null));
        await(sender.send(uid, NotiType.CHAT, "3", null, null, null));

        PartCTestUtils.<Integer>waitUntil(l -> repo.listenUnreadCount(uid, l), count -> count == 3, 20);

        String firstId = await(FirestorePaths.notifications(db, uid).get()).getDocuments().get(0).getId();
        await(repo.markRead(uid, firstId));
        PartCTestUtils.<Integer>waitUntil(l -> repo.listenUnreadCount(uid, l), count -> count == 2, 20);

        await(repo.markAllRead(uid));
        PartCTestUtils.<Integer>waitUntil(l -> repo.listenUnreadCount(uid, l), count -> count == 0, 20);
    }

    @Test(timeout = 120000)
    public void listenNotifications_newestFirst() throws Exception {
        await(sender.send(uid, NotiType.PICKUP_REQUEST, "먼저", null, null, null));
        Thread.sleep(1500);   // created_at 순서가 확실히 갈리도록
        await(sender.send(uid, NotiType.HANDOVER, "나중", null, null, null));

        List<Notification> list = waitUntil(l -> repo.listenNotifications(uid, l),
                v -> v.size() == 2, 20);

        assertEquals("나중", list.get(0).title);
        assertEquals("먼저", list.get(1).title);
        assertNotNull("@DocumentId로 noti_id가 채워져야 해요", list.get(0).noti_id);
    }

    @Test(timeout = 120000)
    public void popup_onlyNewAndEnabledTypes() throws Exception {
        // 내 설정: 채팅 팝업만 끔
        Map<String, Boolean> settings = NotificationRepository.defaultSettings();
        settings.put(NotiType.CHAT.name(), false);
        Map<String, Object> info = new HashMap<>();
        info.put("notification_settings", settings);
        await(FirestorePaths.privateInfo(db, uid).set(info));

        // 구독 전에 있던 알림 (팝업되면 안 됨)
        await(sender.send(uid, NotiType.PICKUP_REQUEST, "예전 알림", null, null, null));

        List<String> popped = Collections.synchronizedList(new ArrayList<>());
        ListenerRegistration reg = repo.listenNewForPopup(uid, collector(popped));

        try {
            // 설정을 아직 못 받았을 수도 있는 시점에 꺼 둔 종류가 도착 → 팝업되면 안 됨
            await(sender.send(uid, NotiType.CHAT, "바로 온 채팅", null, null, null));
            Thread.sleep(3000);   // 설정·목록 구독이 자리 잡을 때까지
            await(sender.send(uid, NotiType.CHAT, "채팅 알림", null, null, null));
            await(sender.send(uid, NotiType.PICKUP_ACCEPTED, "수락 알림", null, null, null));
            Thread.sleep(TimeUnit.SECONDS.toMillis(5));
        } finally {
            reg.remove();
        }

        assertEquals("새 알림 중 켜진 종류(수락)만 팝업돼야 해요. 실제: " + popped,
                Collections.singletonList("수락 알림"), new ArrayList<>(popped));
    }

    @Test(timeout = 120000)
    public void popup_olderNotificationEnteringWindow_notPopped() throws Exception {
        // 알림 11개 (구독은 최근 10개만 봄)
        for (int i = 1; i <= 11; i++) {
            await(sender.send(uid, NotiType.HANDOVER, "예전 " + i, null, null, null));
            Thread.sleep(200);
        }

        List<String> popped = Collections.synchronizedList(new ArrayList<>());
        ListenerRegistration reg = repo.listenNewForPopup(uid, collector(popped));
        try {
            Thread.sleep(4000);
            // 가장 최근 알림을 지우면 11번째로 오래된 알림이 범위 안으로 들어옴 → 팝업되면 안 됨
            QuerySnapshot newest = await(FirestorePaths.notifications(db, uid)
                    .orderBy("created_at", Query.Direction.DESCENDING).limit(1).get());
            await(newest.getDocuments().get(0).getReference().delete());
            Thread.sleep(4000);
        } finally {
            reg.remove();
        }

        assertTrue("예전 알림이 다시 팝업되면 안 돼요. 실제: " + popped, popped.isEmpty());
    }

    private static DataListener<Notification> collector(List<String> popped) {
        return new DataListener<Notification>() {
            @Override
            public void onChanged(Notification value) {
                popped.add(value.title);
            }

            @Override
            public void onError(Exception e) {
                popped.add("ERROR: " + e.getMessage());
            }
        };
    }
}
