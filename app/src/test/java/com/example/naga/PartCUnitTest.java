package com.example.naga;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChatMessage;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.model.MsgType;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.hof.HofDates;
import com.example.naga.data.noti.NotificationRepository;

import org.junit.Test;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** 파트 C 단위 테스트 (Firebase 연결 없이 바로 실행) */
public class PartCUnitTest {

    // ── 문서 ID 규칙 ──

    @Test
    public void chatRoomId_isSameRegardlessOfOrder() {
        assertEquals(FirestorePaths.chatRoomId("uidB", "uidA"), FirestorePaths.chatRoomId("uidA", "uidB"));
        assertEquals("uidA_uidB", FirestorePaths.chatRoomId("uidB", "uidA"));
    }

    @Test
    public void helperStatId_format() {
        assertEquals("202611_uid1", FirestorePaths.helperStatId("202611", "uid1"));
    }

    // ── 명예의 전당 월 (한국 시간 기준) ──

    @Test
    public void hofDates_useKoreanTime() {
        // UTC 2026-11-30 15:30 = 한국 2026-12-01 00:30 → 12월로 잡혀야 함
        Date date = new Date(1796052600000L);
        assertEquals("2026-12", HofDates.yearMonth(date));
        assertEquals("202612", HofDates.compactMonth(date));
    }

    // ── 팝업 판단 ──

    @Test
    public void shouldPopup_defaultsToTrue() {
        assertTrue(NotificationRepository.shouldPopup(null, "CHAT"));
        assertTrue(NotificationRepository.shouldPopup(new HashMap<>(), "CHAT"));
    }

    @Test
    public void shouldPopup_respectsSetting() {
        Map<String, Boolean> settings = new HashMap<>();
        settings.put("CHAT", false);
        settings.put("HANDOVER", true);
        assertFalse(NotificationRepository.shouldPopup(settings, "CHAT"));
        assertTrue(NotificationRepository.shouldPopup(settings, "HANDOVER"));
    }

    @Test
    public void defaultSettings_allTypesOn() {
        Map<String, Boolean> settings = NotificationRepository.defaultSettings();
        assertEquals(NotiType.values().length, settings.size());
        for (NotiType t : NotiType.values()) {
            assertEquals(Boolean.TRUE, settings.get(t.name()));
        }
    }

    // ── 모델 생성 ──

    @Test
    public void notificationCreate_convertsEnums() {
        Notification n = Notification.create(NotiType.PICKUP_ACCEPTED, "제목", "본문", RefType.PICKUP, "p1");
        assertEquals("PICKUP_ACCEPTED", n.noti_type);
        assertEquals("PICKUP", n.ref_type);
        assertEquals("p1", n.ref_id);
        assertFalse(n.is_read);
        assertNull("created_at은 서버가 채움", n.created_at);
    }

    @Test
    public void notificationCreate_nullRefType() {
        Notification n = Notification.create(NotiType.CHAT, "제목", null, null, null);
        assertNull(n.ref_type);
    }

    @Test
    public void chatMessageCreate_convertsEnum() {
        ChatMessage m = ChatMessage.create("uidA", MsgType.SYSTEM, "안내");
        assertEquals("SYSTEM", m.msg_type);
        assertEquals("uidA", m.sender_id);
    }

    // ── 채팅방 안 읽음 판단 ──

    @Test
    public void chatRoom_unreadAndOtherUid() {
        ChatRoom room = ChatRoom.create("uidA", "uidB");
        assertFalse("메시지가 없으면 안 읽음 없음", room.hasUnreadFor("uidA"));
        assertEquals("uidB", room.otherUid("uidA"));
        assertEquals("uidA", room.otherUid("uidB"));

        room.last_msg_id = "m1";
        room.last_read.put("uidA", "m1");
        assertFalse(room.hasUnreadFor("uidA"));
        assertTrue(room.hasUnreadFor("uidB"));

        room.last_read.put("uidB", "m1");
        assertFalse(room.hasUnreadFor("uidB"));
    }
}