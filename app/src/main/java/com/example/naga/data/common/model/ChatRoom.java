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
    public String last_msg_id;                              // 마지막 메시지 ID, null 가능. last_read[uid]와 다르면 안 읽음

    public ChatRoom() {}

    /** 새 방 만들기. 메시지가 없으니 last_msg, last_msg_at, last_msg_id는 null. */
    public static ChatRoom create(String uidA, String uidB) {
        ChatRoom room = new ChatRoom();
        room.participants.add(uidA);
        room.participants.add(uidB);
        return room;
    }

    /** 내가 안 읽은 메시지가 있는지. (get/is로 시작하지 않아서 Firestore에 저장되지 않음) */
    public boolean hasUnreadFor(String myUid) {
        if (last_msg_id == null) return false;
        String myLastRead = (last_read == null) ? null : last_read.get(myUid);
        return !last_msg_id.equals(myLastRead);
    }

    /** 상대방 UID. 내가 이 방 참여자가 아니면 null. (get으로 시작하지 않아서 Firestore에 저장되지 않음) */
    public String otherUid(String myUid) {
        if (participants == null || myUid == null || !participants.contains(myUid)) return null;
        for (String uid : participants) {
            if (!uid.equals(myUid)) return uid;
        }
        return null;
    }
}