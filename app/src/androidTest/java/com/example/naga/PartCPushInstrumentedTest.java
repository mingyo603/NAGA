package com.example.naga;

import static com.example.naga.PartCTestUtils.await;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.Manifest;
import android.content.Context;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.noti.PushTokenRepository;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * 푸시 수동 테스트 준비용 (프런트 없이).
 * 1) 이 테스트 실행 → 이 기기 토큰이 users/test_c_push/private/info 에 저장되고 알림 권한이 허용됨
 * 2) 앱을 띄우지 않은 상태에서 Firebase 콘솔로 users/test_c_push/notifications 에 문서 추가
 * 3) 기기에 상단 알림이 뜨면 성공
 */
@RunWith(AndroidJUnit4.class)
public class PartCPushInstrumentedTest {

    static final String PUSH_TEST_UID = "test_c_push";

    @Test
    public void registerToken_forManualPushTest() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(ctx.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        await(new PushTokenRepository(db).registerCurrentToken(PUSH_TEST_UID));

        DocumentSnapshot info = await(FirestorePaths.privateInfo(db, PUSH_TEST_UID).get(Source.SERVER));
        List<?> tokens = (List<?>) info.get("device_tokens");
        assertNotNull("device_tokens가 저장되지 않았어요", tokens);
        assertFalse("device_tokens가 비어 있어요", tokens.isEmpty());
    }
}