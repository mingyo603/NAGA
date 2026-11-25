package com.example.naga.data.noti;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.RefType;
import com.example.naga.data.common.repository.NotificationSender;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * NotificationSender 구현 (파트 C).
 * 다른 파트는 이렇게 만들어서 쓴다:
 *   NotificationSender sender = new FirestoreNotificationSender(FirebaseFirestore.getInstance());
 */
public class FirestoreNotificationSender implements NotificationSender {

    private static final int TITLE_MAX = 128;

    private final FirebaseFirestore db;

    public FirestoreNotificationSender(FirebaseFirestore db) {
        this.db = db;
    }

    @Override
    public Task<Void> send(String toUid, NotiType type, String title, String body,
                           RefType refType, String refId) {
        if (toUid == null || toUid.isEmpty() || type == null || title == null || title.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("toUid, type, title은 비울 수 없어요"));
        }
        if (refType != null && (refId == null || refId.trim().isEmpty())) {
            return Tasks.forException(new IllegalArgumentException("refType이 있으면 refId도 필요해요 (알림을 눌렀을 때 이동할 대상)"));
        }
        if (title.length() > TITLE_MAX) {
            title = title.substring(0, TITLE_MAX);
        }
        Notification n = Notification.create(type, title, body, refType,
                refType == null ? null : refId);
        return FirestorePaths.notifications(db, toUid).document().set(n);
    }
}
