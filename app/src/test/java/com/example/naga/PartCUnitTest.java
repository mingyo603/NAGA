package com.example.naga;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChatMessage;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.model.HelperStat;
import com.example.naga.data.common.model.MsgType;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.model.User;
import com.example.naga.data.hof.HallOfFameRepository;
import com.example.naga.data.hof.HallOfFameRepository.RankEntry;
import com.example.naga.data.hof.HofDates;
import com.example.naga.data.noti.NotificationRepository;

import org.junit.Test;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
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

    @Test
    public void chatRoom_otherUid_nullForNonParticipant() {
        ChatRoom room = ChatRoom.create("uidA", "uidB");
        assertNull("참여자가 아니면 null", room.otherUid("uidC"));
        assertNull(room.otherUid(null));
    }

    @Test
    public void chatRoom_readOlderMessage_stillUnread() {
        ChatRoom room = ChatRoom.create("uidA", "uidB");
        room.last_msg_id = "m2";
        room.last_read.put("uidB", "m1");   // 새 메시지(m2)가 오기 전에 읽은 상태
        assertTrue(room.hasUnreadFor("uidB"));
    }

    // ── 명예의 전당 순위 ──

    private static HelperStat stat(String uid, int score) {
        HelperStat s = new HelperStat();
        s.user_id = uid;
        s.score = score;
        s.help_count = score;
        return s;
    }

    private static User user(String uid, Boolean hofPublic) {
        User u = new User();
        u.user_id = uid;
        u.name = uid;
        u.hof_public = hofPublic;
        return u;
    }

    private static Map<String, User> users(User... list) {
        Map<String, User> m = new HashMap<>();
        for (User u : list) m.put(u.user_id, u);
        return m;
    }

    @Test
    public void ranking_tiesShareRank_andSkipNext() {
        List<RankEntry> r = HallOfFameRepository.buildRanking(
                Arrays.asList(stat("a", 5), stat("b", 3), stat("c", 3), stat("d", 1)),
                users(user("a", null), user("b", null), user("c", null), user("d", null)), 10);

        assertEquals(4, r.size());
        assertEquals(1, r.get(0).rank);
        assertEquals(2, r.get(1).rank);
        assertEquals(2, r.get(2).rank);
        assertEquals("동점 다음 순위는 건너뜀 (1, 2, 2, 4)", 4, r.get(3).rank);
    }

    @Test
    public void ranking_top3_includesAllTiedAtThird() {
        List<RankEntry> r = HallOfFameRepository.buildRanking(
                Arrays.asList(stat("a", 9), stat("b", 7), stat("c", 5), stat("d", 5), stat("e", 1)),
                users(user("a", null), user("b", null), user("c", null), user("d", null), user("e", null)), 3);

        assertEquals("3등 동점자 2명까지 4명", 4, r.size());
        assertEquals(3, r.get(2).rank);
        assertEquals(3, r.get(3).rank);
    }

    @Test
    public void ranking_skipsHiddenAndDeletedUsers() {
        List<RankEntry> r = HallOfFameRepository.buildRanking(
                Arrays.asList(stat("hidden", 9), stat("deleted", 8), stat("a", 5), stat("b", 3)),
                users(user("hidden", false), user("a", true), user("b", null)), 10);

        assertEquals(2, r.size());
        assertEquals("a", r.get(0).stat.user_id);
        assertEquals("비공개·탈퇴를 빼고 1등부터", 1, r.get(0).rank);
        assertEquals("b", r.get(1).stat.user_id);
        assertEquals(2, r.get(1).rank);
    }
}
