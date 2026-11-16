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
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 알림 목록·읽음·설정·팝업 판단 (파트 C).
 * 경로: users/{uid}/notifications, users/{uid}/private/info 의 notification_settings
 */
public class NotificationRepository {

    private static final int LIST_LIMIT = 50;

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
     * 서버에서 처음 받은 목록을 "원래 있던 알림"으로 기억해 두고, 그 뒤에 추가된 것만 팝업한다.
     * (캐시 결과는 서버보다 늦게 반영될 수 있어서 기준으로 쓰지 않음)
     */
    public ListenerRegistration listenNewForPopup(String uid, DataListener<Notification> listener) {
        final AtomicReference<Map<String, Boolean>> settings = new AtomicReference<>(null);

        ListenerRegistration settingsReg = FirestorePaths.privateInfo(db, uid)
                .addSnapshotListener((snap, e) -> {
                    if (e != null || snap == null || !snap.exists()) return;
                    UserPrivate info = snap.toObject(UserPrivate.class);
                    if (info != null) {
                        settings.set(info.notification_settings);
                    }
                });

        final Set<String> seen = new HashSet<>();
        final boolean[] ready = {false};

        ListenerRegistration notiReg = FirestorePaths.notifications(db, uid)
                .orderBy("created_at", Query.Direction.DESCENDING)
                .limit(10)
                .addSnapshotListener(MetadataChanges.INCLUDE, (snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    if (snap == null) return;

                    if (!ready[0]) {
                        if (snap.getMetadata().isFromCache()) return;   // 서버 기준 첫 목록을 기다림
                        for (QueryDocumentSnapshot doc : snap) {
                            seen.add(doc.getId());                      // 원래 있던 알림
                        }
                        ready[0] = true;
                        return;
                    }

                    for (DocumentChange change : snap.getDocumentChanges()) {
                        if (change.getType() != DocumentChange.Type.ADDED) continue;
                        if (!seen.add(change.getDocument().getId())) continue;   // 이미 본 알림
                        Notification n = change.getDocument().toObject(Notification.class,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (!n.is_read && shouldPopup(settings.get(), n.noti_type)) {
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