package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

/** chat_rooms/{roomId}/messages/{msgId} */
public class ChatMessage {

    @DocumentId
    public String msg_id;

    public String sender_id;  // 보낸 사람 UID (SYSTEM이면 보낸 계기가 된 사람)
    public String msg_type;   // MsgType 이름 (TEXT / IMAGE / SYSTEM)
    public String content;    // 텍스트, 또는 IMAGE면 base64

    @ServerTimestamp
    public Timestamp created_at;

    public ChatMessage() {}

    public static ChatMessage create(String senderId, MsgType type, String content) {
        ChatMessage m = new ChatMessage();
        m.sender_id = senderId;
        m.msg_type = type.name();
        m.content = content;
        return m;
    }
}