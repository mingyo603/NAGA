package com.example.naga;

import android.app.Application;
import android.util.Log;

import com.google.firebase.functions.FirebaseFunctions;
import com.example.naga.data.noti.PushTokenRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * 앱 시작 시 한 번 실행된다.
 * debug 빌드에서 local.properties에 FUNCTIONS_EMULATOR_HOST가 있으면
 * Cloud Functions 호출을 그 주소의 에뮬레이터(포트 5001)로 보낸다. Auth·Firestore는 계속 실제 Firebase를 쓴다.
 *
 * - release 빌드에서는 절대 연결하지 않는다 (build.gradle에서 빈 값 + BuildConfig.DEBUG 확인).
 * - 값이 없으면 실제 Cloud Functions를 호출한다.
 * - 제한: http 허용이 debug 전용 emulator_test_network_security_config의 10.0.2.2(안드로이드 에뮬레이터 → 내 PC)뿐이다.
 *   실제 휴대폰이나 다른 IP로 연결하려면 그 IP를 network security config에 추가하고,
 *   firebase.json의 functions 에뮬레이터 host를 0.0.0.0으로 열어야 한다. (지금은 지원하지 않음)
 */
public class NagaApp extends Application {
    private static final String TAG = "NagaApp";

    private static final String FUNCTIONS_REGION = "asia-northeast3";
    private static final int FUNCTIONS_EMULATOR_PORT = 5001;

    @Override
    public void onCreate() {
        super.onCreate();
        // 앱 시작 시 로그인된 사용자의 FCM 토큰 재등록
        registerPushTokenIfLoggedIn();

        if (!BuildConfig.DEBUG) return;

        String host = BuildConfig.FUNCTIONS_EMULATOR_HOST;
        if (host == null || host.trim().isEmpty()) return;

        // 같은 지역의 FirebaseFunctions 인스턴스는 앱 전체에서 하나라서, 여기서 한 번만 설정하면 모든 Repository에 적용된다.
        FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                .useEmulator(host.trim(), FUNCTIONS_EMULATOR_PORT);
        Log.w("NagaApp", "Cloud Functions 에뮬레이터 사용: " + host + ":" + FUNCTIONS_EMULATOR_PORT);
    }
    // 앱 시작 시 이미 로그인한 사용자라면 FCM 토큰 등록
    private void registerPushTokenIfLoggedIn() {
        FirebaseUser currentUser =
                FirebaseAuth.getInstance().getCurrentUser();

        if (currentUser == null) {
            return;
        }

        String uid = currentUser.getUid();

        PushTokenRepository pushTokenRepository =
                new PushTokenRepository(
                        FirebaseFirestore.getInstance()
                );

        pushTokenRepository.registerCurrentToken(uid)
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "FCM 토큰 재등록 성공")
                )
                .addOnFailureListener(e ->
                        Log.w(TAG, "FCM 토큰 등록 실패", e)
                );
    }
}