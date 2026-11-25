package com.example.naga.data.noti;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.repository.DataListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.Timestamp;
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
import java.util.concurrent.atomic.AtomicBoolean;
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
     * - 서버에서 알림 설정을 받은 뒤에야 알림 구독을 시작한다. (설정 전에 온 알림이 기본값으로 팝업되지 않게)
     * - 서버에서 처음 받은 알림 목록을 "원래 있던 알림"으로 기억하고, 그보다 나중에 생긴 알림만 팝업한다.
     */
    public ListenerRegistration listenNewForPopup(String uid, DataListener<Notification> listener) {
        final AtomicReference<Map<String, Boolean>> settings = new AtomicReference<>(null);
        final AtomicReference<ListenerRegistration> notiReg = new AtomicReference<>(null);
        final AtomicBoolean removed = new AtomicBoolean(false);

        ListenerRegistration settingsReg = FirestorePaths.privateInfo(db, uid)
                .addSnapshotListener(MetadataChanges.INCLUDE, (snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    if (snap == null || snap.getMetadata().isFromCache()) return;   // 서버 값을 기다림

                    UserPrivate info = snap.exists() ? snap.toObject(UserPrivate.class) : null;
                    settings.set(info == null ? null : info.notification_settings);

                    if (notiReg.get() == null && !removed.get()) {
                        notiReg.set(listenAddedForPopup(uid, settings, listener));
                    }
                });

        return () -> {
            removed.set(true);
            settingsReg.remove();
            ListenerRegistration r = notiReg.get();
            if (r != null) r.remove();
        };
    }

    /** 알림 목록을 구독하면서, 기준 시점 이후 새로 생긴 알림만 골라 팝업 대상으로 넘긴다 */
    private ListenerRegistration listenAddedForPopup(String uid,
                                                     AtomicReference<Map<String, Boolean>> settings,
                                                     DataListener<Notification> listener) {
        final Set<String> seen = new HashSet<>();
        final boolean[] ready = {false};
        final Timestamp[] newestAtStart = {null};

        return FirestorePaths.notifications(db, uid)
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
                            Timestamp t = doc.getTimestamp("created_at");
                            if (t != null && (newestAtStart[0] == null || t.compareTo(newestAtStart[0]) > 0)) {
                                newestAtStart[0] = t;
                            }
                        }
                        ready[0] = true;
                        return;
                    }

                    // 메타데이터만 바뀐 변경도 받는다: 이 기기에서 쓴 알림은 처음에 "서버 저장 전"(시각이 이 기기 시계 추정값)으로 오고,
                    // 서버에 저장되면 같은 문서가 MODIFIED로 한 번 더 온다. 그때 서버 시각으로 판단한다.
                    for (DocumentChange change : snap.getDocumentChanges(MetadataChanges.INCLUDE)) {
                        if (change.getType() == DocumentChange.Type.REMOVED) continue;
                        DocumentSnapshot doc = change.getDocument();
                        // 서버 저장 전 문서는 기기 시계 기준이라 비교하면 틀릴 수 있음 → 서버 값이 올 때까지 판단 보류
                        if (doc.getMetadata().hasPendingWrites()) continue;
                        if (!seen.add(doc.getId())) continue;   // 이미 본 알림
                        Notification n = doc.toObject(Notification.class);
                        if (n == null) continue;
                        // 최근 10개 범위에서 다른 알림이 빠지면 더 예전 알림이 들어올 수 있음 → 기준 시점 이전이면 무시
                        if (newestAtStart[0] != null
                                && (n.created_at == null || n.created_at.compareTo(newestAtStart[0]) <= 0)) continue;
                        if (!n.is_read && shouldPopup(settings.get(), n.noti_type)) {
                            listener.onChanged(n);
                        }
                    }
                });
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