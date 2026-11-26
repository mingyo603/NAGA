package com.example.naga.data.chat;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChatMessage;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.model.MsgType;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.common.repository.NotificationSender;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.List;

/**
 * 보호자끼리 1:1 채팅 (파트 C).
 * 경로: chat_rooms/{uidA}_{uidB}, chat_rooms/{roomId}/messages/{msgId}
 */
public class ChatRepository {

    private static final int MESSAGE_LIMIT = 100;
    private static final int PREVIEW_MAX = 50;

    private final FirebaseFirestore db;
    private final NotificationSender notificationSender;

    public ChatRepository(FirebaseFirestore db, NotificationSender notificationSender) {
        this.db = db;
        this.notificationSender = notificationSender;
    }

    // ── 1. 채팅방 열기 ───────────────────────────────

    /**
     * 상대와의 방이 없으면 만들고, 방 ID를 돌려준다. "채팅하기" 버튼에서 호출.
     * 메시지가 없는 방은 last_msg_at이 null이라 채팅 목록에는 첫 메시지를 보낸 뒤에 보인다.
     */
    public Task<String> openRoom(String myUid, String otherUid) {
        if (myUid == null || otherUid == null || myUid.equals(otherUid)) {
            return Tasks.forException(new IllegalArgumentException("다른 사람과만 채팅할 수 있어요"));
        }
        String roomId = FirestorePaths.chatRoomId(myUid, otherUid);
        DocumentReference ref = FirestorePaths.chatRoom(db, roomId);
        return db.runTransaction(tx -> {
            if (!tx.get(ref).exists()) {
                tx.set(ref, ChatRoom.create(myUid, otherUid));
            }
            return roomId;
        });
    }

    // ── 2. 내 채팅방 목록 ─────────────────────────────

    /** 마지막 메시지 최신순. (복합 인덱스: participants array-contains + last_msg_at desc) */
    public ListenerRegistration listenMyRooms(String uid, DataListener<List<ChatRoom>> listener) {
        return db.collection(FirestorePaths.CHAT_ROOMS)
                .whereArrayContains("participants", uid)
                .orderBy("last_msg_at", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    List<ChatRoom> rooms = new ArrayList<>();
                    if (snap != null) {
                        for (QueryDocumentSnapshot doc : snap) {
                            rooms.add(doc.toObject(ChatRoom.class, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE));
                        }
                    }
                    listener.onChanged(rooms);
                });
    }

    // ── 3. 메시지 목록 ───────────────────────────────

    /** 최근 메시지 100개를 오래된 순으로. 방금 보낸 메시지도 시각이 비지 않게 예상 시각으로 채운다 */
    public ListenerRegistration listenMessages(String roomId, DataListener<List<ChatMessage>> listener) {
        return FirestorePaths.messages(db, roomId)
                .orderBy("created_at")
                .limitToLast(MESSAGE_LIMIT)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    listener.onChanged(toMessages(snap));
                });
    }

    // ── 4. 메시지 보내기 ──────────────────────────────

    /**
     * 텍스트 메시지를 보내고 상대에게 CHAT 알림을 만든다.
     * 알림 저장이 실패해도 메시지 전송은 성공으로 처리한다.
     *
     * @param myName 알림 제목에 쓸 내 이름
     */
    public Task<Void> sendText(ChatRoom room, String myUid, String myName, String text) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("빈 메시지는 보낼 수 없어요"));
        }
        String preview = preview(content);
        return writeMessage(room.room_id, myUid, ChatMessage.create(myUid, MsgType.TEXT, content), preview)
                .onSuccessTask(v -> {
                    String otherUid = room.otherUid(myUid);
                    if (otherUid == null) return Tasks.forResult(null);
                    return notificationSender.send(otherUid, NotiType.CHAT, myName, preview,
                                    RefType.CHAT_ROOM, room.room_id)
                            .continueWith(t -> null);   // 알림 실패는 무시
                });
    }

    /**
     * 안내 문구(SYSTEM) 메시지. 예: 하원 요청이 수락됐을 때 파트 B가 호출.
     * 알림은 만들지 않는다 (보통 B가 따로 알림을 보냄).
     */
    public Task<Void> sendSystem(String roomId, String triggeredByUid, String text) {
        return writeMessage(roomId, triggeredByUid,
                ChatMessage.create(triggeredByUid, MsgType.SYSTEM, text), preview(text));
    }

    // ── 5. 읽음 처리 ────────────────────────────────

    /** 채팅방 화면에서 마지막 메시지를 봤을 때 호출 */
    public Task<Void> markRead(String roomId, String myUid, String lastMsgId) {
        return FirestorePaths.chatRoom(db, roomId).update("last_read." + myUid, lastMsgId);
    }

    // ── 내부 ────────────────────────────────────────

    /** 메시지 저장 + 방의 미리보기·정렬 시각·마지막 메시지 ID·보낸 사람 읽음 위치를 한 번에 */
    private Task<Void> writeMessage(String roomId, String senderUid, ChatMessage msg, String preview) {
        DocumentReference roomRef = FirestorePaths.chatRoom(db, roomId);
        DocumentReference msgRef = FirestorePaths.messages(db, roomId).document();

        WriteBatch batch = db.batch();
        batch.set(msgRef, msg);
        batch.update(roomRef,
                "last_msg", preview,
                "last_msg_at", FieldValue.serverTimestamp(),
                "last_msg_id", msgRef.getId(),
                "last_read." + senderUid, msgRef.getId());
        return batch.commit();
    }

    // 미리보기: 앞 PREVIEW_MAX칸(UTF-16) + …  (Firestore 규칙 validPreview와 같은 기준)
    // 마지막 칸이 이모지의 앞 절반이면 그 이모지는 빼고 자른다 (깨진 글자 방지)
    static String preview(String text) {
        if (text == null) return "";
        if (text.length() <= PREVIEW_MAX) return text;
        int end = PREVIEW_MAX;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + "…";
    }

    private static List<ChatMessage> toMessages(QuerySnapshot snap) {
        List<ChatMessage> list = new ArrayList<>();
        if (snap == null) return list;
        for (QueryDocumentSnapshot doc : snap) {
            list.add(doc.toObject(ChatMessage.class, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE));
        }
        return list;
    }
}
