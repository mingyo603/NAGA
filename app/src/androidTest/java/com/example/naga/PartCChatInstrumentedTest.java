package com.example.naga;

import static com.example.naga.PartCTestUtils.assertServerQueryWorks;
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

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChatMessage;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.model.MsgType;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * 파트 C 채팅 통합 테스트 (실제 Firestore 사용).
 * listenMyRooms는 복합 인덱스(participants + last_msg_at desc)가 필요하다.
 * 없으면 실패 메시지에 인덱스 생성 링크가 나온다.
 */
@RunWith(AndroidJUnit4.class)
public class PartCChatInstrumentedTest {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final ChatRepository repo = new ChatRepository(db, new FirestoreNotificationSender(db));

    private final String uidA = testId("a");
    private final String uidB = testId("b");
    private final String roomId = FirestorePaths.chatRoomId(uidA, uidB);

    @After
    public void cleanUp() throws Exception {
        deleteAll(db, FirestorePaths.messages(db, roomId));
        await(FirestorePaths.chatRoom(db, roomId).delete());
        deleteAll(db, FirestorePaths.notifications(db, uidA));
        deleteAll(db, FirestorePaths.notifications(db, uidB));
    }

    private ChatRoom readRoom() throws Exception {
        return await(FirestorePaths.chatRoom(db, roomId).get()).toObject(ChatRoom.class);
    }

    @Test(timeout = 60000)
    public void openRoom_sameIdBothWays_andNoDuplicate() throws Exception {
        String id1 = await(repo.openRoom(uidA, uidB));
        String id2 = await(repo.openRoom(uidB, uidA));

        assertEquals(roomId, id1);
        assertEquals("누가 먼저 열어도 같은 방이어야 해요", id1, id2);

        ChatRoom room = readRoom();
        assertNotNull(room);
        assertEquals(roomId, room.room_id);
        assertTrue(room.participants.contains(uidA));
        assertTrue(room.participants.contains(uidB));
        assertEquals(2, room.participants.size());
        assertNull("메시지가 없으면 last_msg_at은 null", room.last_msg_at);
        assertEquals(uidB, room.otherUid(uidA));

        awaitFailure(repo.openRoom(uidA, uidA));
    }

    @Test(timeout = 120000)
    public void sendText_updatesRoom_createsNotification_andRead() throws Exception {
        await(repo.openRoom(uidA, uidB));

        await(repo.sendText(readRoom(), uidA, "민준 엄마", "  오늘 하원 부탁드려요  "));

        // 메시지
        QuerySnapshot msgs = await(FirestorePaths.messages(db, roomId).get());
        assertEquals(1, msgs.size());
        DocumentSnapshot msg = msgs.getDocuments().get(0);
        assertEquals(uidA, msg.getString("sender_id"));
        assertEquals("TEXT", msg.getString("msg_type"));
        assertEquals("앞뒤 공백은 지워져야 해요", "오늘 하원 부탁드려요", msg.getString("content"));
        assertNotNull(msg.getTimestamp("created_at"));

        // 방 정보
        ChatRoom room = readRoom();
        assertEquals("오늘 하원 부탁드려요", room.last_msg);
        assertNotNull(room.last_msg_at);
        assertEquals(msg.getId(), room.last_msg_id);
        assertEquals("보낸 사람은 자기 메시지를 읽은 상태", msg.getId(), room.last_read.get(uidA));
        assertFalse(room.hasUnreadFor(uidA));
        assertTrue(room.hasUnreadFor(uidB));

        // 상대에게 CHAT 알림
        QuerySnapshot notis = await(FirestorePaths.notifications(db, uidB).get());
        assertEquals(1, notis.size());
        DocumentSnapshot noti = notis.getDocuments().get(0);
        assertEquals("CHAT", noti.getString("noti_type"));
        assertEquals("민준 엄마", noti.getString("title"));
        assertEquals("CHAT_ROOM", noti.getString("ref_type"));
        assertEquals(roomId, noti.getString("ref_id"));
        assertTrue("보낸 사람에게는 알림이 없어야 해요",
                await(FirestorePaths.notifications(db, uidA).get()).isEmpty());

        // 상대가 읽음
        await(repo.markRead(roomId, uidB, room.last_msg_id));
        assertFalse(readRoom().hasUnreadFor(uidB));
    }

    @Test(timeout = 60000)
    public void sendText_rejectsBlank() throws Exception {
        await(repo.openRoom(uidA, uidB));
        awaitFailure(repo.sendText(readRoom(), uidA, "민준 엄마", "   "));
        assertTrue(await(FirestorePaths.messages(db, roomId).get()).isEmpty());
    }

    @Test(timeout = 120000)
    public void sendSystem_noNotification_andMessagesInOrder() throws Exception {
        await(repo.openRoom(uidA, uidB));
        await(repo.sendText(readRoom(), uidA, "민준 엄마", "첫 메시지"));
        Thread.sleep(1500);
        await(repo.sendSystem(roomId, uidB, "하원 요청이 수락됐어요"));

        List<ChatMessage> list = waitUntil(l -> repo.listenMessages(roomId, l), v -> v.size() == 2, 20);
        assertEquals("오래된 메시지가 먼저", "첫 메시지", list.get(0).content);
        assertEquals(MsgType.SYSTEM.name(), list.get(1).msg_type);
        assertNotNull(list.get(1).msg_id);

        assertEquals("SYSTEM 메시지는 알림을 만들지 않아요 (TEXT 1건만)",
                1, await(FirestorePaths.notifications(db, uidB).get()).size());
        assertEquals("하원 요청이 수락됐어요", readRoom().last_msg);
    }

    @Test(timeout = 120000)
    public void listenMyRooms_showsRoomAfterFirstMessage() throws Exception {
        await(repo.openRoom(uidA, uidB));
        await(repo.sendText(readRoom(), uidA, "민준 엄마", "안녕하세요"));

        List<ChatRoom> rooms = waitUntil(l -> repo.listenMyRooms(uidB, l),
                v -> {
                    for (ChatRoom r : v) if (roomId.equals(r.room_id)) return true;
                    return false;
                }, 20);
        assertFalse(rooms.isEmpty());

        // 서버에서도 같은 쿼리가 되는지 (인덱스 확인)
        QuerySnapshot server = assertServerQueryWorks(db.collection(FirestorePaths.CHAT_ROOMS)
                .whereArrayContains("participants", uidB)
                .orderBy("last_msg_at", Query.Direction.DESCENDING));
        boolean found = false;
        for (DocumentSnapshot d : server.getDocuments()) {
            if (roomId.equals(d.getId())) found = true;
        }
        assertTrue("서버 결과에도 방이 있어야 해요", found);
    }

    @Test(timeout = 120000)
    public void readThenNewMessage_isUnreadAgain() throws Exception {
        await(repo.openRoom(uidA, uidB));
        await(repo.sendText(readRoom(), uidA, "민준 엄마", "첫 메시지"));

        ChatRoom room = readRoom();
        await(repo.markRead(roomId, uidB, room.last_msg_id));
        assertFalse(readRoom().hasUnreadFor(uidB));

        await(repo.sendText(readRoom(), uidA, "민준 엄마", "두 번째 메시지"));
        assertTrue("읽은 뒤 새 메시지가 오면 다시 안 읽음", readRoom().hasUnreadFor(uidB));

        // 늦게 도착한 예전 읽음 처리가 덮어써도 여전히 안 읽음으로 보여야 함
        await(repo.markRead(roomId, uidB, room.last_msg_id));
        assertTrue(readRoom().hasUnreadFor(uidB));
    }
}
