package com.example.naga.data.location;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.example.naga.BuildConfig;
import com.google.firebase.firestore.FirebaseFirestore;
import com.example.naga.data.hof.FirestoreHelperStatsRecorder;

/**
 * 대리 하원 중 앱을 내려도 위치를 계속 보내는 포그라운드 서비스.
 * 화면에서는 start(context, myUid) / stop(context)만 부르면 됨.
 * 위치 권한이 없으면 바로 꺼짐 → 화면에서 권한을 먼저 받아야 함.
 * 귀가 완료로 위치 문서가 지워지면 LocationTracker가 멈추고 서비스도 같이 꺼짐.
 */
public class LocationTrackingService extends Service {

    private static final String CHANNEL_ID = "location_tracking";
    private static final int NOTIFICATION_ID = 2001;
    private static final String EXTRA_UID = "uid";

    private LocationTracker tracker;

    /** 대리 하원 출발할 때 부르기 */
    public static void start(Context context, String myUid) {
        Intent intent = new Intent(context, LocationTrackingService.class);
        intent.putExtra(EXTRA_UID, myUid);
        ContextCompat.startForegroundService(context, intent);
    }

    /** 직접 끄고 싶을 때 부르기 (귀가 완료되면 알아서 꺼지긴 함) */
    public static void stop(Context context) {
        context.stopService(new Intent(context, LocationTrackingService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String uid = intent != null ? intent.getStringExtra(EXTRA_UID) : null;

        // 위치 권한 없이 startForeground(location)를 부르면 안드로이드 14에서 앱이 죽음 → 먼저 확인
        if (uid == null || !LocationTracker.hasPermission(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        createChannel();
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("대리 하원 중")
                .setContentText("보호자에게 위치를 공유하고 있어요")
                .setOngoing(true)
                .build();

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type);

        if (tracker == null) {
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            LocationRepository repo = new LocationRepository(
                    db,
                    new FirestoreHelperStatsRecorder(db),
                    new TmapClient(BuildConfig.TMAP_APP_KEY));
            tracker = new LocationTracker(this, repo);
            tracker.setOnStoppedListener(this::stopSelf);
        }
        if (!tracker.isRunning()) {
            tracker.start(this, uid);
        }
        return START_REDELIVER_INTENT;   // 시스템이 서비스를 죽였다 살리면 uid를 다시 받아서 이어감
    }

    @Override
    public void onDestroy() {
        if (tracker != null) tracker.stop();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "위치 공유", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
}