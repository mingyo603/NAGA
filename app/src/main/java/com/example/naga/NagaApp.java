package com.example.naga;

import android.app.Application;
import android.util.Log;

import com.google.firebase.functions.FirebaseFunctions;

/**
 * 앱 시작 시 한 번 실행된다.
 * local.properties에 FUNCTIONS_EMULATOR_HOST가 있으면 Cloud Functions 호출을 그 주소의 에뮬레이터로 보낸다.
 * (Auth·Firestore는 계속 실제 Firebase 사용)
 * 비워 두면 실제 Cloud Functions를 호출한다.
 */
public class NagaApp extends Application {

    private static final String FUNCTIONS_REGION = "asia-northeast3";
    private static final int FUNCTIONS_EMULATOR_PORT = 5001;

    @Override
    public void onCreate() {
        super.onCreate();

        String host = BuildConfig.FUNCTIONS_EMULATOR_HOST;
        if (host != null && !host.trim().isEmpty()) {
            // 같은 지역의 FirebaseFunctions 인스턴스는 앱 전체에서 하나라서, 여기서 한 번만 설정하면 모든 Repository에 적용된다.
            FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                    .useEmulator(host.trim(), FUNCTIONS_EMULATOR_PORT);
            Log.w("NagaApp", "Cloud Functions 에뮬레이터 사용: " + host + ":" + FUNCTIONS_EMULATOR_PORT);
        }
    }
}