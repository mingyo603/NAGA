package com.example.naga.data.noti;

import com.example.naga.data.common.FirestorePaths;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.HashMap;
import java.util.Map;

/**
 * 푸시를 받을 기기 토큰 등록·해제 (파트 C).
 * 경로: users/{uid}/private/info 의 device_tokens [{ fcm_token, platform }]
 *
 * 호출 위치 (파트 A·프런트):
 *   - 로그인·회원가입 직후, 앱 시작 시 로그인돼 있으면: registerCurrentToken(uid)
 *   - 로그아웃 직전: unregisterCurrentToken(uid)  (signOut 전에 호출해야 권한이 있음)
 */
public class PushTokenRepository {

    private static final String PLATFORM = "ANDROID";

    private final FirebaseFirestore db;

    public PushTokenRepository(FirebaseFirestore db) {
        this.db = db;
    }

    /** 이 기기의 현재 FCM 토큰을 내 계정에 등록한다. 이미 있으면 그대로 */
    public Task<Void> registerCurrentToken(String uid) {
        return FirebaseMessaging.getInstance().getToken()
                .onSuccessTask(token -> saveToken(uid, token));
    }

    /** 토큰 저장 (토큰이 새로 발급됐을 때 NagaMessagingService가 호출) */
    public Task<Void> saveToken(String uid, String token) {
        if (uid == null || token == null || token.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException("uid와 token이 필요해요"));
        }
        Map<String, Object> data = new HashMap<>();
        data.put("device_tokens", FieldValue.arrayUnion(tokenEntry(token)));
        return FirestorePaths.privateInfo(db, uid).set(data, SetOptions.merge());
    }

    /** 로그아웃할 때 이 기기 토큰을 내 계정에서 지운다 (다른 사람이 이 폰으로 로그인해도 내 알림이 안 오게) */
    public Task<Void> unregisterCurrentToken(String uid) {
        return FirebaseMessaging.getInstance().getToken()
                .onSuccessTask(token -> FirestorePaths.privateInfo(db, uid)
                        .update("device_tokens", FieldValue.arrayRemove(tokenEntry(token))));
    }

    private static Map<String, Object> tokenEntry(String token) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("fcm_token", token);
        entry.put("platform", PLATFORM);
        return entry;
    }
}
