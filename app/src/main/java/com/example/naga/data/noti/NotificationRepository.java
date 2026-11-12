package com.example.naga.data.noti;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.repository.DataListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 알림 목록·읽음·설정·팝업 판단 (파트 C).
 * 경로: users/{uid}/notifications, users/{uid}/private/info 의 notification_settings
 */
public class NotificationRepository {

    private static final int LIST_LIMIT = 50;
    private static final long POPUP_CLOCK_MARGIN_MS = 5_000;   // 기기 시계와 서버 시각 차이 여유

    private final FirebaseFirestore db;

    public NotificationRepository(FirebaseFirestore db) {
        this.db = db;
    }

    // ── 1. 알림 목록 ────────────────────────────────

    /** 최근 알림 50개를 최신순으로 실시간 구독한다. */
    public ListenerRegistration listenNotifications(String uid, DataListener<List<Notification>> listener) {
        return FirestorePaths.notifications(db, uid)
                .orderBy("created_at", Query.Direction.DESCENDING)
                .limit(LIST_LIMIT)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    listener.onChanged(toNotifications(snap));
                });
    }

    // ── 2. 안 읽은 개수 (종 아이콘 배지) ─────────────────

    public ListenerRegistration listenUnreadCount(String uid, DataListener<Integer> listener) {
        return FirestorePaths.notifications(db, uid)
                .whereEqualTo("is_read", false)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    listener.onChanged(snap == null ? 0 : snap.size());
                });
    }

    // ── 3. 읽음 처리 ────────────────────────────────

    /** 알림 하나를 읽음으로. 알림을 눌렀을 때 호출 */
    public Task<Void> markRead(String uid, String notiId) {
        return FirestorePaths.notifications(db, uid).document(notiId).update("is_read", true);
    }

    /** 안 읽은 알림 전부 읽음으로. 알림 목록 화면의 "모두 읽음" 버튼 */
    public Task<Void> markAllRead(String uid) {
        return FirestorePaths.notifications(db, uid)
                .whereEqualTo("is_read", false)
                .get()
                .onSuccessTask(snap -> {
                    WriteBatch batch = db.batch();
                    for (QueryDocumentSnapshot doc : snap) {
                        batch.update(doc.getReference(), "is_read", true);
                    }
                    return batch.commit();
                });
    }

    // ── 4. 알림 설정 도우미 (설정 저장은 파트 A UserRepository.updateNotificationSettings) ──

    /** 회원가입 때 넣을 기본값: 전부 켜짐 (파트 A가 private/info 만들 때 사용) */
    public static Map<String, Boolean> defaultSettings() {
        Map<String, Boolean> m = new HashMap<>();
        for (NotiType t : NotiType.values()) {
            m.put(t.name(), true);
        }
        return m;
    }

    /** 팝업을 띄울지. 설정이 없거나 키가 없으면 켜진 것으로 본다 */
    public static boolean shouldPopup(Map<String, Boolean> settings, String notiType) {
        if (settings == null || notiType == null) return true;
        Boolean enabled = settings.get(notiType);
        return enabled == null || enabled;
    }

    // ── 5. 새 알림 팝업 ──────────────────────────────

    /**
     * 구독을 시작한 뒤에 새로 들어온 알림 중, 내 설정에서 켜진 종류만 넘겨준다.
     * 앱이 켜져 있는 동안 공통 팝업(배너)을 띄울 때 쓴다. (로그인 후 한 번 등록, 로그아웃 때 remove)
     * 구독 전에 있던 알림은 created_at으로 걸러서 팝업하지 않는다.
     */
    public ListenerRegistration listenNewForPopup(String uid, DataListener<Notification> listener) {
        final long startMillis = System.currentTimeMillis() - POPUP_CLOCK_MARGIN_MS;
        final AtomicReference<Map<String, Boolean>> settings = new AtomicReference<>(null);

        ListenerRegistration settingsReg = FirestorePaths.privateInfo(db, uid)
                .addSnapshotListener((snap, e) -> {
                    if (e != null || snap == null || !snap.exists()) return;
                    UserPrivate info = snap.toObject(UserPrivate.class);
                    if (info != null) {
                        settings.set(info.notification_settings);
                    }
                });

        ListenerRegistration notiReg = FirestorePaths.notifications(db, uid)
                .orderBy("created_at", Query.Direction.DESCENDING)
                .limit(10)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    if (snap == null) return;
                    for (DocumentChange change : snap.getDocumentChanges()) {
                        if (change.getType() != DocumentChange.Type.ADDED) continue;
                        Notification n = change.getDocument().toObject(Notification.class,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (n == null || n.is_read || n.created_at == null) continue;
                        if (n.created_at.toDate().getTime() < startMillis) continue;   // 원래 있던 알림
                        if (shouldPopup(settings.get(), n.noti_type)) {
                            listener.onChanged(n);
                        }
                    }
                });

        return () -> {
            settingsReg.remove();
            notiReg.remove();
        };
    }

    // ── 내부 ────────────────────────────────────────

    private static List<Notification> toNotifications(QuerySnapshot snap) {
        List<Notification> list = new ArrayList<>();
        if (snap == null) return list;
        for (QueryDocumentSnapshot doc : snap) {
            list.add(doc.toObject(Notification.class, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE));
        }
        return list;
    }
}