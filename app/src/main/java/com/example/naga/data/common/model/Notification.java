package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

/**
 * users/{uid}/notifications/{notiId}
 * 받는 사람의 notification_settings와 상관없이 항상 저장한다. (설정은 팝업 여부에만 사용)
 */
public class Notification {

    @DocumentId
    public String noti_id;

    public String noti_type;   // NotiType 이름 (PICKUP_REQUEST / PICKUP_ACCEPTED / HANDOVER / CHAT)
    public String title;       // 1~128자
    public String body;        // null 가능
    public String ref_type;    // RefType 이름 (PICKUP / CHAT_ROOM / CHILD), null 가능
    public String ref_id;      // 누르면 이동할 문서 ID, null 가능
    public boolean is_read;    // 기본 false

    @ServerTimestamp
    public Timestamp created_at; // 저장할 때 서버 시각이 자동으로 들어감

    public Notification() {}

    /** enum을 문자열로 바꿔서 새 알림을 만든다. noti_id, created_at은 저장 시 자동으로 채워진다. */
    public static Notification create(NotiType type, String title, String body,
                                      RefType refType, String refId) {
        Notification n = new Notification();
        n.noti_type = type.name();
        n.title = title;
        n.body = body;
        n.ref_type = (refType == null) ? null : refType.name();
        n.ref_id = refId;
        n.is_read = false;
        return n;
    }
}