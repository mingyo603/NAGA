package com.example.naga.data.common;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Firestore 컬렉션 이름과 문서 ID 규칙을 한곳에 모아 둔 파일 (파트 A·B·C 공용).
 * 컬렉션 이름을 문자열로 직접 쓰지 말고 여기 상수를 쓴다.
 */
public final class FirestorePaths {

    private FirestorePaths() {}

    // ── 컬렉션 / 문서 이름 ─────────────────────────────

    public static final String USERS = "users";
    public static final String PRIVATE = "private";
    public static final String PRIVATE_INFO = "info";
    public static final String NOTIFICATIONS = "notifications";

    public static final String KINDERGARTENS = "kindergartens";
    public static final String CLASSES = "classes";
    public static final String TEACHER_REQUESTS = "teacher_requests";
    public static final String HELPER_STATS = "helper_stats";

    public static final String CHILDREN = "children";
    public static final String PHOTOS = "photos";
    public static final String DAILY_PICKUPS = "daily_pickups";
    public static final String TARGETS = "targets";

    public static final String LIVE_LOCATIONS = "live_locations";
    public static final String CHAT_ROOMS = "chat_rooms";
    public static final String MESSAGES = "messages";

    // ── 문서 ID 만드는 규칙 ────────────────────────────

    /** daily_pickups 문서 ID: {childId}_{yyyyMMdd} */
    public static String pickupId(String childId, String yyyyMMdd) {
        return childId + "_" + yyyyMMdd;
    }

    /** chat_rooms 문서 ID: 두 UID를 사전순으로 정렬 */
    public static String chatRoomId(String uidA, String uidB) {
        return uidA.compareTo(uidB) < 0
                ? uidA + "_" + uidB
                : uidB + "_" + uidA;
    }

    /** helper_stats 문서 ID: {yyyyMM}_{uid} */
    public static String helperStatId(String yyyyMM, String uid) {
        return yyyyMM + "_" + uid;
    }

    // ── 자주 쓰는 경로 ────────────────────────────────

    /** users/{uid}/private/info */
    public static DocumentReference privateInfo(
            FirebaseFirestore db, String uid) {

        return db.collection(USERS)
                .document(uid)
                .collection(PRIVATE)
                .document(PRIVATE_INFO);
    }

    /** users/{uid}/notifications */
    public static CollectionReference notifications(
            FirebaseFirestore db, String uid) {

        return db.collection(USERS)
                .document(uid)
                .collection(NOTIFICATIONS);
    }

    /** chat_rooms/{roomId} */
    public static DocumentReference chatRoom(
            FirebaseFirestore db, String roomId) {

        return db.collection(CHAT_ROOMS).document(roomId);
    }

    /** chat_rooms/{roomId}/messages */
    public static CollectionReference messages(
            FirebaseFirestore db, String roomId) {

        return chatRoom(db, roomId).collection(MESSAGES);
    }

    /** kindergartens/{kgId}/helper_stats */
    public static CollectionReference helperStats(
            FirebaseFirestore db, String kgId) {

        return db.collection(KINDERGARTENS)
                .document(kgId)
                .collection(HELPER_STATS);
    }

    /** kindergartens/{kgId}/teacher_requests */
    public static CollectionReference teacherRequests(
            FirebaseFirestore db, String kgId) {

        return db.collection(KINDERGARTENS)
                .document(kgId)
                .collection(TEACHER_REQUESTS);
    }

    /** kindergartens/{kgId}/teacher_requests/{uid} */
    public static DocumentReference teacherRequest(
            FirebaseFirestore db, String kgId, String uid) {

        return teacherRequests(db, kgId).document(uid);
    }
}
