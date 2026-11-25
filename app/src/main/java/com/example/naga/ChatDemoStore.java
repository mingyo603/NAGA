
package com.example.naga;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ChatDemoStore {

    // 메시지 유형
    public static final int DATE = 0;
    public static final int SYSTEM_ACCEPT = 1;
    public static final int SYSTEM_DEPARTURE = 2;
    public static final int RECEIVED = 3;
    public static final int SENT = 4;

    // 채팅방 정보
    public static class Room {

        public final String id;
        public final String name;
        public final String subtitle;
        public final String initial;

        public String lastMessage;
        public String lastTime;
        public int unreadCount;
        public boolean showHelperBadge;

        Room(
                String id,
                String name,
                String subtitle,
                String initial,
                String lastMessage,
                String lastTime,
                int unreadCount,
                boolean showHelperBadge
        ) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.initial = initial;
            this.lastMessage = lastMessage;
            this.lastTime = lastTime;
            this.unreadCount = unreadCount;
            this.showHelperBadge = showHelperBadge;
        }
    }

    // 메시지 한 건
    public static class Message {

        public final int type;
        public final String text;
        public final String time;

        Message(int type, String text, String time) {
            this.type = type;
            this.text = text;
            this.time = time;
        }
    }

    private static final List<Room> rooms =
            new ArrayList<>();

    private static final Map<String, List<Message>> messages =
            new HashMap<>();

    static {

        // Figma 확인용 테스트 채팅 상대 2명
        rooms.add(new Room(
                "room_1",
                "이지은",
                "지우 엄마",
                "이",
                "네! 지금 유치원 앞에 도착했어요",
                "오후 4:27",
                2,
                true
        ));

        rooms.add(new Room(
                "room_2",
                "박소연",
                "수아 엄마",
                "박",
                "감사합니다! 다음에 제가 도와드릴게요",
                "어제",
                0,
                false
        ));

        // 첫 번째 채팅방
        List<Message> firstRoom = new ArrayList<>();

        firstRoom.add(new Message(
                DATE,
                "2024년 10월 8일 화요일",
                ""
        ));

        firstRoom.add(new Message(
                SYSTEM_ACCEPT,
                "이지은님이 하원 요청을 수락했어요",
                ""
        ));

        firstRoom.add(new Message(
                RECEIVED,
                "안녕하세요! 서연이 하원 제가 도와드릴게요 :)",
                "오후 3:40"
        ));

        firstRoom.add(new Message(
                SENT,
                "정말 감사해요ㅠㅠ 오늘 회의가 길어져서요",
                "오후 3:43"
        ));

        firstRoom.add(new Message(
                SENT,
                "서연이 미술가운 꼭 챙겨주세요!",
                "오후 3:44"
        ));

        firstRoom.add(new Message(
                RECEIVED,
                "네 챙길게요! 출발하면 말씀드릴게요",
                "오후 3:45"
        ));

        firstRoom.add(new Message(
                SYSTEM_DEPARTURE,
                "이지은님이 출발했어요 · 도착 예정 오후 4:28",
                ""
        ));

        firstRoom.add(new Message(
                RECEIVED,
                "네! 지금 유치원 앞에 도착했어요",
                "오후 4:27"
        ));

        firstRoom.add(new Message(
                RECEIVED,
                "선생님 확인 받고 바로 출발할게요",
                "오후 4:27"
        ));

        messages.put("room_1", firstRoom);

        // 두 번째 채팅방
        List<Message> secondRoom = new ArrayList<>();

        secondRoom.add(new Message(
                DATE,
                "2024년 10월 7일 월요일",
                ""
        ));

        secondRoom.add(new Message(
                RECEIVED,
                "안녕하세요! 하원 관련해서 연락드렸어요.",
                "오후 3:10"
        ));

        secondRoom.add(new Message(
                SENT,
                "네, 확인했습니다!",
                "오후 3:12"
        ));

        secondRoom.add(new Message(
                RECEIVED,
                "감사합니다! 다음에 제가 도와드릴게요",
                "오후 3:15"
        ));

        messages.put("room_2", secondRoom);
    }

    // 채팅 목록 가져오기
    public static List<Room> getRooms() {
        return rooms;
    }

    // 특정 채팅방 정보 가져오기
    public static Room getRoom(String roomId) {

        for (Room room : rooms) {

            if (room.id.equals(roomId)) {
                return room;
            }
        }

        return null;
    }

    // 채팅방 메시지 가져오기
    public static List<Message> getMessages(String roomId) {

        List<Message> roomMessages = messages.get(roomId);

        if (roomMessages == null) {
            return new ArrayList<>();
        }

        return roomMessages;
    }

    // 채팅방을 열면 읽지 않은 메시지 개수 초기화
    public static void markRead(String roomId) {

        Room room = getRoom(roomId);

        if (room != null) {
            room.unreadCount = 0;
        }
    }

    // 화면 테스트용 메시지 전송
    public static void sendMessage(
            String roomId,
            String text
    ) {

        Room room = getRoom(roomId);

        if (room == null || text.trim().isEmpty()) {
            return;
        }

        String time = new SimpleDateFormat(
                "a h:mm",
                Locale.KOREAN
        ).format(new Date());

        List<Message> roomMessages = messages.get(roomId);

        if (roomMessages == null) {
            return;
        }

        // 보낸 메시지 추가
        roomMessages.add(new Message(
                SENT,
                text,
                time
        ));

        // 마지막 메시지 갱신
        room.lastMessage = text;
        room.lastTime = time;

        // 최근 채팅방을 목록 맨 위로 이동
        rooms.remove(room);
        rooms.add(0, room);


    }

    // 하원 요청 수락 후 로컬 검증용 채팅방 생성
    public static synchronized String createRoomForAcceptedRequest(
            ReceivedRequest request
    ) {
        if (request == null
                || request.requesterUid == null
                || request.guardianUid == null
                || request.requesterUid.equals(request.guardianUid)) {
            return null;
        }

        // 동일한 사용자 조합은 항상 같은 로컬 채팅방 ID 사용
        String uidA = request.requesterUid;
        String uidB = request.guardianUid;

        String roomId = "demo_room_" +
                (uidA.compareTo(uidB) < 0
                        ? uidA + "_" + uidB
                        : uidB + "_" + uidA);

        // 기존 채팅방이 있으면 중복 생성하지 않음
        if (getRoom(roomId) != null) {
            return roomId;
        }

        String time = new SimpleDateFormat(
                "a h:mm",
                Locale.KOREAN
        ).format(new Date());

        Room newRoom = new Room(
                roomId,
                request.guardianName,
                request.childName + " 보호자",
                request.guardianInitial,
                "하원 요청이 수락됐어요",
                time,
                0,
                false
        );

        List<Message> roomMessages = new ArrayList<>();

        String today = new SimpleDateFormat(
                "yyyy년 M월 d일 EEEE",
                Locale.KOREAN
        ).format(new Date());

        roomMessages.add(new Message(
                DATE,
                today,
                ""
        ));

        roomMessages.add(new Message(
                SYSTEM_ACCEPT,
                "하원 요청이 수락됐어요",
                ""
        ));

        messages.put(roomId, roomMessages);
        rooms.add(0, newRoom);

        return roomId;
    }

}

