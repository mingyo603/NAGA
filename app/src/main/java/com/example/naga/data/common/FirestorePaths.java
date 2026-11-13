package com.example.naga.data.common;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Firestore 컬렉션 이름과 문서 ID 규칙 (공용).
 * 경로 문자열은 직접 쓰지 말고 이 클래스의 상수를 사용하세요.
 */
public final class FirestorePaths {

    private FirestorePaths() {}

    // ── 컬렉션 이름 ─────────────────────────────
    public static final String USERS = "users";
    public static final String PRIVATE = "private";          // users/{uid}/private/info
    public static final String PRIVATE_INFO = "info";
    public static final String NOTIFICATIONS = "notifications";
    public static final String KINDERGARTENS = "kindergartens";
    public static final String CLASSES = "classes";
    public static final String HELPER_STATS = "helper_stats";
    public static final String CHILDREN = "children";
    public static final String PHOTOS = "photos";
    public static final String DAILY_PICKUPS = "daily_pickups";
    public static final String TARGETS = "targets";
    public static final String LIVE_LOCATIONS = "live_locations";
    public static final String CHAT_ROOMS = "chat_rooms";
    public static final String MESSAGES = "messages";

    // ── 문서 ID 규칙 ────────────────────────────

    /** daily_pickups 문서 ID: {childId}_{yyyyMMdd} (date 예: "20261110") */
    public static String pickupId(String childId, String yyyyMMdd) {
        return childId + "_" + yyyyMMdd;
    }

    /** chat_rooms 문서 ID: 두 UID를 정렬해서 "_"로 연결 */
    public static String chatRoomId(String uidA, String uidB) {
        return uidA.compareTo(uidB) < 0 ? uidA + "_" + uidB : uidB + "_" + uidA;
    }

    /** helper_stats 문서 ID: yearMonth "2026-11" + uid → "202611_{uid}" */
    public static String helperStatId(String yearMonth, String uid) {
        return yearMonth.replace("-", "") + "_" + uid;
    }

    // ── 참조 (파트 C) ───────────────────────────
    // 다른 파트도 필요한 참조가 있으면 여기에 추가해서 쓰세요.

    public static CollectionReference notifications(FirebaseFirestore db, String uid) {
        return db.collection(USERS).document(uid).collection(NOTIFICATIONS);
    }

    public static DocumentReference chatRoom(FirebaseFirestore db, String roomId) {
        return db.collection(CHAT_ROOMS).document(roomId);
    }

    public static CollectionReference messages(FirebaseFirestore db, String roomId) {
        return chatRoom(db, roomId).collection(MESSAGES);
    }

    public static CollectionReference helperStats(FirebaseFirestore db, String kgId) {
        return db.collection(KINDERGARTENS).document(kgId).collection(HELPER_STATS);
    }
}