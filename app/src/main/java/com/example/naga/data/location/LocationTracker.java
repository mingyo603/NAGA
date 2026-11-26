package com.example.naga.data.location;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.GeoPoint;

/**
 * 폰 GPS를 주기적으로 읽어서 LocationRepository.updateLocation 으로 보낸다 (파트 B).
 * - 출발(depart) 성공 후 start(myUid), 귀가 완료(arriveHome) 후 stop()
 * - 위치 권한 확인은 hasPermission(), 권한 요청 창은 화면(Activity)에서 띄운다
 * - 위치 문서가 없으면(출발 전이거나 귀가 완료로 지워짐) 자동으로 멈춘다
 * - ETA 계산·Tmap 호출 제한(1분/100m)·열람 범위는 updateLocation 이 처리한다
 * - 앱이 화면에 떠 있는 동안 동작한다 (백그라운드 계속 전송은 포그라운드 서비스가 필요)
 */
public class LocationTracker {

    private static final String TAG = "LocationTracker";

    /** 위치 전송 간격 (15초) */
    public static final long DEFAULT_INTERVAL_MS = 15_000L;

    private final FusedLocationProviderClient client;
    private final LocationRepository locationRepository;
    private final long intervalMs;

    private String uid;
    private boolean running;

    /** 위치 문서가 사라져서(귀가 완료 등) 스스로 멈췄을 때 알려 줌. 서비스가 같이 꺼지는 데 씀 */
    public interface OnStoppedListener {
        void onStopped();
    }

    private OnStoppedListener onStoppedListener;

    public void setOnStoppedListener(OnStoppedListener listener) {
        this.onStoppedListener = listener;
    }

    private final LocationCallback callback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            Location last = result.getLastLocation();
            if (last != null) {
                send(new GeoPoint(last.getLatitude(), last.getLongitude()));
            }
        }
    };

    public LocationTracker(Context context, LocationRepository locationRepository) {
        this(context, locationRepository, DEFAULT_INTERVAL_MS);
    }

    public LocationTracker(Context context, LocationRepository locationRepository, long intervalMs) {
        this.client = LocationServices.getFusedLocationProviderClient(context.getApplicationContext());
        this.locationRepository = locationRepository;
        this.intervalMs = intervalMs;
    }

    /** 위치 권한(정확한 위치 또는 대략적 위치)이 있는지. 없으면 화면에서 권한 요청 창을 띄운다 */
    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public boolean isRunning() {
        return running;
    }

    /**
     * 위치 전송을 시작한다. depart() 가 성공한 뒤에 부른다.
     * 시작하자마자 마지막으로 알려진 위치를 한 번 보내고, 그 뒤로 intervalMs 마다 보낸다.
     *
     * @throws IllegalStateException 위치 권한이 없을 때
     */
    @SuppressLint("MissingPermission")
    public void start(Context context, String myUid) {
        if (myUid == null) {
            throw new IllegalArgumentException("로그인이 필요해요");
        }
        if (!hasPermission(context)) {
            throw new IllegalStateException("위치 권한이 필요해요");
        }
        uid = myUid;
        if (running) {
            return;
        }
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
                .setMinUpdateIntervalMillis(intervalMs / 2)
                .build();
        client.requestLocationUpdates(request, callback, Looper.getMainLooper());
        running = true;

        // 기다리지 않고 바로 한 번 보내기
        client.getLastLocation().addOnSuccessListener(location -> {
            if (location != null && running) {
                send(new GeoPoint(location.getLatitude(), location.getLongitude()));
            }
        });
    }

    /** 위치 전송을 멈춘다. arriveHome() 이 성공한 뒤나 화면을 완전히 떠날 때 부른다 */
    public void stop() {
        if (!running) {
            return;
        }
        client.removeLocationUpdates(callback);
        running = false;
        uid = null;
    }

    private void send(GeoPoint geo) {
        String target = uid;
        if (!running || target == null) {
            return;
        }
        locationRepository.updateLocation(target, geo)
                .addOnFailureListener(e -> {
                    Log.w(TAG, "위치 전송 실패", e);
                    // 위치 문서가 없음 = 출발 전이거나 귀가 완료로 지워짐 → 더 보낼 필요 없음

                    // 보안 규칙 때문에 지워진 문서에 쓰면 NOT_FOUND 대신 PERMISSION_DENIED 가 옴 → 둘 다 멈춤
                    if (e instanceof FirebaseFirestoreException
                            && (((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.NOT_FOUND
                            || ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED)) {
                        stop();
                        if (onStoppedListener != null) onStoppedListener.onStopped();
                    }
                });
    }
}