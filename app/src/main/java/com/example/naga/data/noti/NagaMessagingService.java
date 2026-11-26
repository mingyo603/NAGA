package com.example.naga.data.noti;

import android.Manifest;
import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.naga.R;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * 서버(Cloud Functions)가 보낸 푸시를 받는 서비스 (파트 C).
 * - 앱이 화면에 떠 있으면 아무것도 안 함 → 앱 안 팝업(NotificationRepository.listenNewForPopup)이 처리
 * - 앱이 꺼져 있거나 뒤에 있으면 시스템 알림(상단 알림·잠금화면)을 띄움
 * - 알림을 누르면 앱을 열고 Intent에 ref_type, ref_id, noti_id를 넣어 줌 → 화면 이동은 프런트가 처리
 *
 * AndroidManifest.xml 에 서비스 등록 필요 (PR 설명 참고)
 */
public class NagaMessagingService extends FirebaseMessagingService {

    public static final String CHANNEL_ID = "naga_default";
    public static final String EXTRA_NOTI_ID = "noti_id";
    public static final String EXTRA_REF_TYPE = "ref_type";
    public static final String EXTRA_REF_ID = "ref_id";

    @Override
    public void onNewToken(@NonNull String token) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            new PushTokenRepository(FirebaseFirestore.getInstance()).saveToken(user.getUid(), token);
        }
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        if (isAppInForeground()) return;
        showNotification(message.getData());
    }

    private void showNotification(Map<String, String> data) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;   // 알림 권한을 허용하지 않은 경우 (권한 요청은 화면에서)
        }
        createChannel();

        String notiId = data.get(EXTRA_NOTI_ID);
        Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (intent == null) return;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(EXTRA_NOTI_ID, notiId);
        intent.putExtra(EXTRA_REF_TYPE, data.get(EXTRA_REF_TYPE));
        intent.putExtra(EXTRA_REF_ID, data.get(EXTRA_REF_ID));

        int requestCode = notiId != null ? notiId.hashCode() : (int) System.currentTimeMillis();
        PendingIntent pending = PendingIntent.getActivity(this, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(data.get("title"))
                .setContentText(data.get("body"))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(data.get("body")))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pending);

        NotificationManagerCompat.from(this).notify(requestCode, builder.build());
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "하원 알림", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("하원 요청·수락·인계·채팅 알림");
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    /** 앱이 화면에 보이는 중인지 (추가 라이브러리 없이 확인) */
    private static boolean isAppInForeground() {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(info);
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                || info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
    }
}
