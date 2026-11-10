package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * chat_rooms/{uidA}_{uidB}
 * 문서 ID는 FirestorePaths.chatRoomId(uidA, uidB)로 만든다. (보호자끼리 1:1)
 */
public class ChatRoom {

    @DocumentId
    public String room_id;

    public List<String> participants = new ArrayList<>();  // 참여자 UID 2명. 내 방 목록 조회용
    public Map<String, String> last_read = new HashMap<>(); // { uid: 마지막으로 읽은 msgId }
    public String last_msg;                                 // 목록 미리보기, null 가능
    public Timestamp last_msg_at;                           // 목록 정렬용, null 가능

    public ChatRoom() {}

    /** 새 방 만들기. 메시지가 없으니 last_msg, last_msg_at은 null. */
    public static ChatRoom create(String uidA, String uidB) {
        ChatRoom room = new ChatRoom();
        room.participants.add(uidA);
        room.participants.add(uidB);
        return room;
    }

    /** 상대방 UID. (get으로 시작하지 않아서 Firestore에 저장되지 않음) */
    public String otherUid(String myUid) {
        for (String uid : participants) {
            if (!uid.equals(myUid)) return uid;
        }
        return null;
    }
}