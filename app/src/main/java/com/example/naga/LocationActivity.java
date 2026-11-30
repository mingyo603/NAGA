
package com.example.naga;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.widget.FrameLayout;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.KakaoMapSdk;
import com.kakao.vectormap.KakaoMapReadyCallback;
import com.kakao.vectormap.MapLifeCycleCallback;
import com.kakao.vectormap.MapView;
import com.kakao.vectormap.LatLng;
import com.kakao.vectormap.camera.CameraUpdateFactory;
import com.kakao.vectormap.label.Label;
import com.kakao.vectormap.label.LabelLayer;
import com.kakao.vectormap.label.LabelOptions;

import com.google.firebase.firestore.Source;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.LiveLocation;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.hof.FirestoreHelperStatsRecorder;
import com.example.naga.data.location.LocationRepository;
import com.example.naga.data.location.LocationTracker;
import com.example.naga.data.location.LocationTrackingService;
import com.example.naga.data.pickup.PickupRepository;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

public class LocationActivity extends AppCompatActivity {

    private static final String TAG = "ParentLocation";
    private static final int LOCATION_PERMISSION = 701;

    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final ChildRepository childRepo =
            new ChildRepository();

    private final LocationRepository locationRepo =
            new LocationRepository(
                    db,
                    new FirestoreHelperStatsRecorder(db),
                    null
            );

    private final List<ListenerRegistration> registrations =
            new ArrayList<>();

    private final Map<String, Map<String, DailyPickup>> schedules =
            new HashMap<>();

    private final Map<String, String> childNames =
            new HashMap<>();

    private final Set<String> pendingQueries =
            new HashSet<>();

    private final Set<String> failedQueries =
            new HashSet<>();

    private final Set<String> serverQueries =
            new HashSet<>();

    private final List<DailyPickup> choices =
            new ArrayList<>();

    private ListenerRegistration liveRegistration;

    private String uid;
    private String today;
    private String selectedId;
    private String liveKey;

    private int generation;
    private int liveGeneration;

    private boolean started;
    private boolean resumed;
    private boolean childrenLoading;
    private boolean childrenFailed;
    private boolean busy;
    private boolean liveLoading;
    private boolean liveFailed;
    private boolean liveVerified;

    private LiveLocation live;
    private String livePickupId;

    private CancellationTokenSource gpsToken;

    private final Handler clockHandler =
            new Handler(Looper.getMainLooper());

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {

            if (!started) return;

            if (!busy && !java.util.Objects.equals(
                    today, PickupRepository.today())) {

                loadSchedules();

            } else {
                render();
            }

            clockHandler.postDelayed(this, 15000L);
        }
    };

    private TextView childText;
    private TextView statusText;
    private TextView dateText;
    private TextView guideText;
    private TextView selector;
    private TextView details;
    private TextView departButton;
    private TextView arriveButton;

    private FrameLayout mapHost;
    private TextView mapMessage;

    private MapView mapView;
    private KakaoMap kakaoMap;

    private Label guardianMarker;
    private Label destinationMarker;

    private GeoPoint drawnGuardian;
    private GeoPoint drawnDestination;
    private GeoPoint fallbackDestination;

    private String drawnPickup;
    private String destinationKey;

    private boolean mapFailed;
    private boolean destinationLoading;

    private static boolean kakaoInitialized;

    private int destinationGeneration;

    @Override
    protected void onCreate(Bundle state) {

        super.onCreate(state);

        EdgeToEdge.enable(this);

        setContentView(R.layout.activity_location);

        BottomTabNavigator.applySystemBars(
                findViewById(R.id.location_root)
        );

        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.LOCATION
        );

        childText =
                findViewById(R.id.text_location_child);

        statusText =
                findViewById(R.id.text_location_status);

        dateText =
                findViewById(R.id.text_location_datetime);

        guideText =
                findViewById(R.id.text_location_guide);

        selector =
                findViewById(R.id.btn_location_select);

        details =
                findViewById(R.id.text_location_details);

        departButton =
                findViewById(R.id.btn_location_depart);

        arriveButton =
                findViewById(R.id.btn_location_arrive);

        mapHost =
                findViewById(R.id.location_map_host);

        mapMessage =
                findViewById(R.id.text_location_map_message);

        selector.setOnClickListener(v -> selectPickup());

        departButton.setOnClickListener(v -> onDepart());

        arriveButton.setOnClickListener(v -> onArrive());
    }

    @Override
    protected void onStart() {

        super.onStart();

        started = true;

        loadSchedules();

        clockHandler.postDelayed(clockTick, 15000L);
    }

    @Override
    protected void onResume() {

        super.onResume();

        resumed = true;

        if (mapView != null && !mapFailed) {
            mapView.resume();
        }

        if (started) {
            render();
        }
    }

    @Override
    protected void onPause() {

        resumed = false;

        if (mapView != null && !mapFailed) {
            mapView.pause();
        }

        super.onPause();
    }

    @Override
    protected void onStop() {

        started = false;

        clockHandler.removeCallbacks(clockTick);

        generation++;

        if (gpsToken != null) {
            gpsToken.cancel();
            gpsToken = null;
        }

        clearListeners();

        hideMap();

        super.onStop();
    }

    private void clearListeners() {

        for (ListenerRegistration r : registrations) {
            r.remove();
        }

        registrations.clear();

        clearLive();
    }

    private void clearLive() {

        liveGeneration++;

        if (liveRegistration != null) {
            liveRegistration.remove();
        }

        liveRegistration = null;

        liveKey = null;
        live = null;
        livePickupId = null;

        liveLoading = false;
        liveFailed = false;
        liveVerified = false;

        destinationGeneration++;

        destinationKey = null;
        fallbackDestination = null;
        destinationLoading = false;
    }

    private boolean sameUser() {

        return uid != null
                && FirebaseAuth.getInstance()
                .getCurrentUser() != null

                && uid.equals(
                FirebaseAuth.getInstance()
                        .getCurrentUser()
                        .getUid()
        );
    }

    private boolean active(int g) {

        return started
                && generation == g
                && sameUser();
    }

    // ==================================================
    // 하원 일정 조회
    // ==================================================

    private void loadSchedules() {

        clearListeners();

        int g = ++generation;

        String previousUid = uid;

        uid = FirebaseAuth.getInstance().getUid();

        if (!java.util.Objects.equals(previousUid, uid)) {
            selectedId = null;
        }

        today = PickupRepository.today();

        schedules.clear();
        choices.clear();
        childNames.clear();

        pendingQueries.clear();
        failedQueries.clear();
        serverQueries.clear();

        childrenFailed = false;
        childrenLoading = uid != null;

        if (uid == null) {
            render();
            return;
        }

        Calendar end = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Seoul")
        );

        end.add(Calendar.DAY_OF_MONTH, 6);

        String last = formatDate(
                "yyyy-MM-dd",
                end.getTime()
        );

        // 내가 맡은 대리 하원 일정 조회
        listenSchedules(
                "assigned",
                "guardian_id",
                uid,
                today,
                last,
                g
        );

        // 내 아이의 하원 일정 조회
        childRepo.getChildrenByGuardian(uid)

                .addOnSuccessListener(snap -> {

                    if (!active(g)) return;

                    childrenLoading = false;

                    for (QueryDocumentSnapshot doc : snap) {

                        Child child = doc.toObject(Child.class);

                        if (child.status != ChildStatus.APPROVED) {
                            continue;
                        }

                        childNames.put(
                                doc.getId(),
                                child.name == null
                                        ? "내 아이"
                                        : child.name
                        );

                        // 오늘 내 아이의 하원 문서를 직접 구독한다.
                        // 다른 일정 조회 실패가 위치 조회를 막지 않도록 분리.
                        listenOwnPickupToday(doc.getId(), g);

                        Calendar tomorrow = Calendar.getInstance(
                                TimeZone.getTimeZone("Asia/Seoul")
                        );

                        tomorrow.add(
                                Calendar.DAY_OF_MONTH,
                                1
                        );

                        // 내일부터의 하원 일정 조회
                        listenSchedules(
                                "child:" + doc.getId(),
                                "child_id",
                                doc.getId(),
                                formatDate(
                                        "yyyy-MM-dd",
                                        tomorrow.getTime()
                                ),
                                last,
                                g
                        );
                    }

                    rebuild();

                })

                .addOnFailureListener(e -> {

                    if (!active(g)) return;

                    childrenLoading = false;
                    childrenFailed = true;

                    Log.w(TAG, "자녀 목록 조회 실패", e);

                    rebuild();
                });

        render();
    }

    private String ownTodayKey(String childId) {

        return "today-child:" + childId;
    }

    // ==================================================
    // 요청자의 오늘 하원 문서 직접 구독
    // ==================================================

    private void listenOwnPickupToday(
            String childId,
            int g
    ) {

        String key = ownTodayKey(childId);

        String pickupId = FirestorePaths.pickupId(
                childId,
                today.replace("-", "")
        );

        pendingQueries.add(key);

        registrations.add(

                db.collection(FirestorePaths.DAILY_PICKUPS)

                        .document(pickupId)

                        .addSnapshotListener(
                                MetadataChanges.INCLUDE,

                                (snap, e) -> {

                                    if (!active(g)) return;

                                    pendingQueries.remove(key);

                                    if (e != null || snap == null) {

                                        failedQueries.add(key);
                                        serverQueries.remove(key);
                                        schedules.remove(key);

                                        Log.w(
                                                TAG,
                                                "오늘 내 아이 하원 일정 조회 실패: " + key,
                                                e
                                        );

                                        rebuild();

                                        return;
                                    }

                                    failedQueries.remove(key);

                                    if (!snap.getMetadata().isFromCache()
                                            && !snap.getMetadata().hasPendingWrites()) {

                                        serverQueries.add(key);

                                    } else {

                                        serverQueries.remove(key);
                                    }

                                    Map<String, DailyPickup> result =
                                            new HashMap<>();

                                    if (snap.exists()) {

                                        DailyPickup p =
                                                snap.toObject(DailyPickup.class);

                                        if (p != null
                                                && childId.equals(p.child_id)
                                                && today.equals(p.pickup_date)) {

                                            p.pickup_id = snap.getId();

                                            result.put(p.pickup_id, p);
                                        }
                                    }

                                    schedules.put(key, result);

                                    rebuild();
                                }
                        )
        );
    }

    private void listenSchedules(
            String key,
            String field,
            String value,
            String first,
            String last,
            int g
    ) {

        pendingQueries.add(key);

        Query q = db.collection(FirestorePaths.DAILY_PICKUPS)

                .whereEqualTo(field, value)

                .whereGreaterThanOrEqualTo(
                        "pickup_date",
                        first
                )

                .whereLessThanOrEqualTo(
                        "pickup_date",
                        last
                )

                .orderBy("pickup_date");

        registrations.add(

                q.addSnapshotListener(
                        MetadataChanges.INCLUDE,

                        (snap, e) -> {

                            if (!active(g)) return;

                            pendingQueries.remove(key);

                            if (e != null || snap == null) {

                                failedQueries.add(key);
                                serverQueries.remove(key);
                                schedules.remove(key);

                                Log.w(
                                        TAG,
                                        "하원 일정 조회 실패: " + key,
                                        e
                                );

                                rebuild();

                                return;
                            }

                            failedQueries.remove(key);

                            if (!snap.getMetadata().isFromCache()
                                    && !snap.getMetadata().hasPendingWrites()) {

                                serverQueries.add(key);

                            } else {

                                serverQueries.remove(key);
                            }

                            Map<String, DailyPickup> result =
                                    new HashMap<>();

                            for (QueryDocumentSnapshot doc : snap) {

                                DailyPickup p =
                                        doc.toObject(DailyPickup.class);

                                p.pickup_id = doc.getId();

                                result.put(p.pickup_id, p);
                            }

                            schedules.put(key, result);

                            rebuild();
                        }
                )
        );
    }

    private boolean isProxy(DailyPickup p) {

        return p.request_status != null
                && p.request_status
                == PickupStatus.REQUEST_ACCEPTED;
    }

    private boolean loading() {

        return childrenLoading
                || !pendingQueries.isEmpty();
    }

    private boolean failed() {

        return childrenFailed
                || !failedQueries.isEmpty();
    }

    // 출발 및 귀가 완료 처리에 사용하는 엄격한 확인 조건
    private boolean schedulesVerified() {

        return !loading()
                && !failed()
                && serverQueries.containsAll(
                schedules.keySet()
        )
                && serverQueries.contains("assigned");
    }

    private boolean authorized(DailyPickup p) {

        return sameUser()
                && (
                uid.equals(p.guardian_id)
                        || childNames.containsKey(p.child_id)
        );
    }

    // 위치 조회는 선택한 일정의 서버 확인만 요구한다.
    // 출발 및 귀가 완료 권한 검증은 기존 조건을 유지한다.
    private boolean selectedScheduleVerified(DailyPickup p) {

        if (p == null
                || !authorized(p)
                || !today.equals(p.pickup_date)) {

            return false;
        }

        String key = childNames.containsKey(p.child_id)

                ? ownTodayKey(p.child_id)

                : "assigned";

        Map<String, DailyPickup> source =
                schedules.get(key);

        return serverQueries.contains(key)

                && !failedQueries.contains(key)

                && source != null

                && source.get(p.pickup_id) == p;
    }

    private void rebuild() {

        Map<String, DailyPickup> all =
                new HashMap<>();

        for (
                Map.Entry<String, Map<String, DailyPickup>> entry
                : schedules.entrySet()
        ) {

            for (DailyPickup p : entry.getValue().values()) {

                // 내 아이의 오늘 일정은 직접 구독한 문서를 우선 사용한다.
                if (today.equals(p.pickup_date)
                        && childNames.containsKey(p.child_id)
                        && !ownTodayKey(p.child_id).equals(entry.getKey())) {

                    continue;
                }

                all.put(p.pickup_id, p);
            }
        }

        choices.clear();

        for (DailyPickup p : all.values()) {

            if (authorized(p)
                    && isProxy(p)
                    && p.pickup_date != null) {

                choices.add(p);
            }
        }

        choices.sort(

                Comparator.comparingInt(
                                (DailyPickup p) ->

                                        p.status == PickupStatus.HANDED_OVER
                                                && today.equals(p.pickup_date)

                                                ? 0 : 1
                        )

                        .thenComparing(p -> p.pickup_date)

                        .thenComparingLong(
                                p -> p.scheduled_time == null

                                        ? Long.MAX_VALUE

                                        : p.scheduled_time
                                        .toDate()
                                        .getTime()
                        )

                        .thenComparing(p -> p.pickup_id)
        );

        if (selected() == null && !choices.isEmpty()) {

            selectedId = choices.get(0).pickup_id;
        }

        watchLive();

        render();
    }

    private DailyPickup selected() {

        for (DailyPickup p : choices) {

            if (p.pickup_id.equals(selectedId)) {

                return p;
            }
        }

        return null;
    }

    private void selectPickup() {

        if (choices.size() < 2 || busy) return;

        List<DailyPickup> snapshot =
                new ArrayList<>(choices);

        String[] labels =
                new String[snapshot.size()];

        for (int i = 0; i < labels.length; i++) {

            labels[i] = name(snapshot.get(i))
                    + " · "
                    + dateTime(snapshot.get(i))
                    + " · "
                    + statusName(snapshot.get(i));
        }

        new AlertDialog.Builder(this)

                .setTitle("하원 일정 선택")

                .setItems(labels, (d, i) -> {

                    selectedId = snapshot.get(i).pickup_id;

                    watchLive();

                    render();
                })

                .setNegativeButton("닫기", null)

                .show();
    }

    private String name(DailyPickup p) {

        String n = childNames.get(p.child_id);

        return n != null
                ? n
                : "대리 하원 대상 아동";
    }

    private String dateTime(DailyPickup p) {

        return p.scheduled_time == null

                ? p.pickup_date + " · 시간 미정"

                : formatDate(
                "yyyy-MM-dd a h:mm",
                p.scheduled_time.toDate()
        );
    }

    private static String formatDate(
            String pattern,
            Date d
    ) {

        SimpleDateFormat f =
                new SimpleDateFormat(
                        pattern,
                        Locale.KOREA
                );

        f.setTimeZone(
                TimeZone.getTimeZone("Asia/Seoul")
        );

        return f.format(d);
    }

    private String statusName(DailyPickup p) {

        switch (p.status) {

            case PickupStatus.WAITING:
                return "하원 대기";

            case PickupStatus.MOVING:
                return "이동 중";

            case PickupStatus.HANDED_OVER:
                return "인계 완료";

            case PickupStatus.ARRIVED_HOME:
                return "귀가 완료";

            case PickupStatus.ABSENT:
                return "결석";

            default:
                return "상태 확인 필요";
        }
    }

    // ==================================================
    // 실시간 위치 조회
    // ==================================================

    private boolean canWatch(DailyPickup p) {

        return p != null

                && authorized(p)

                && today.equals(PickupRepository.today())

                && today.equals(p.pickup_date)

                && p.status == PickupStatus.HANDED_OVER

                && p.guardian_id != null

                && isProxy(p);
    }

    private void watchLive() {

        DailyPickup p = selected();

        String key = canWatch(p)
                && selectedScheduleVerified(p)

                ? p.guardian_id + "/" + p.pickup_id

                : null;

        if (java.util.Objects.equals(key, liveKey)) {

            return;
        }

        clearLive();

        if (key == null) return;

        liveKey = key;
        liveLoading = true;

        int g = generation;
        int l = liveGeneration;

        // 로그인한 사람의 UID가 아니라
        // 실제 대리 하원 보호자의 UID를 구독한다.
        liveRegistration = db

                .collection(FirestorePaths.LIVE_LOCATIONS)

                .document(p.guardian_id)

                .addSnapshotListener(

                        MetadataChanges.INCLUDE,

                        (snap, e) -> {

                            if (!active(g)
                                    || l != liveGeneration) {

                                return;
                            }

                            liveLoading = false;
                            live = null;
                            livePickupId = null;
                            liveVerified = false;

                            liveFailed = e != null
                                    || snap == null;

                            if (liveFailed) {

                                Log.w(
                                        TAG,
                                        "실시간 위치 조회 실패",
                                        e
                                );

                            } else if (

                                    !snap.getMetadata().isFromCache()

                                            && !snap.getMetadata().hasPendingWrites()

                            ) {

                                liveVerified = true;

                                if (snap.exists()) {

                                    live = snap.toObject(
                                            LiveLocation.class
                                    );

                                    livePickupId =
                                            snap.getString("pickup_id");
                                }

                            } else {

                                liveLoading = true;
                            }

                            render();
                        }
                );
    }

    private boolean locationMatches(DailyPickup p) {

        return started

                && canWatch(p)

                && selectedScheduleVerified(p)

                && liveVerified

                && live != null

                && live.geo != null

                && p.pickup_id.equals(livePickupId);
    }

    private int handedProxyCount() {

        int n = 0;

        for (DailyPickup p : choices) {

            if (today.equals(p.pickup_date)

                    && uid.equals(p.guardian_id)

                    && p.status == PickupStatus.HANDED_OVER) {

                n++;
            }
        }

        return n;
    }

    // 출발 및 귀가 완료는 실제 대리 보호자만 가능
    private boolean canAct(DailyPickup p) {

        return started

                && sameUser()

                && schedulesVerified()

                && !busy

                && p != null

                && uid.equals(p.guardian_id)

                && today.equals(PickupRepository.today())

                && today.equals(p.pickup_date)

                && p.status == PickupStatus.HANDED_OVER

                && isProxy(p);
    }

    // ==================================================
    // 화면 표시
    // ==================================================

    private void render() {

        DailyPickup p = selected();

        selector.setVisibility(
                choices.size() > 1
                        ? View.VISIBLE
                        : View.GONE
        );

        selector.setEnabled(!busy);

        selector.setText(
                "하원 일정 선택 ("
                        + choices.size()
                        + "건) ▾"
        );

        details.setVisibility(View.GONE);
        departButton.setVisibility(View.GONE);
        arriveButton.setVisibility(View.GONE);

        if (!sameUser() || p == null) {

            childText.setText(

                    !sameUser()
                            ? "로그인이 필요합니다."

                            : loading()
                              ? "하원 일정 확인 중"

                              : failed()
                                ? "하원 일정 조회 실패"

                                : !schedulesVerified()
                                  ? "서버 연결 확인 중"

                                  : "진행 중인 대리 하원이 없습니다."
            );

            statusText.setText("");
            dateText.setText("");

            guideText.setText(

                    failed()

                            ? "화면을 다시 열어 조회해주세요."

                            : "수락된 대리 하원 일정을 확인할 수 있습니다."
            );

            hideMap();

            return;
        }

        childText.setText(

                name(p)

                        + (

                        uid.equals(p.guardian_id)

                                ? " · 내가 도와주는 하원"

                                : " · 내 아이 대리 하원"
                )
        );

        statusText.setText(

                locationMatches(p)

                        ? (

                        isStale()

                        ? "인계 완료 · 위치 갱신 지연"

                        : "인계 완료 · 위치 공유 중"
                )

                        : statusName(p)
        );

        dateText.setText(dateTime(p));

        String guide;

        switch (p.status) {

            case PickupStatus.WAITING:

                guide = uid.equals(p.guardian_id)

                        ? "교사의 인계 확인 후 위치 공유를 시작할 수 있습니다."

                        : "교사의 인계 확인이 완료되면 실시간 위치를 확인할 수 있습니다.";

                break;

            case PickupStatus.MOVING:

                guide = "교사의 인계 확인 후 위치 공유가 가능합니다.";

                break;

            case PickupStatus.HANDED_OVER:

                guide = locationMatches(p)

                        ? (

                        isStale()

                        ? "위치 갱신이 지연되어 마지막으로 수신한 위치를 표시합니다."

                        : "공유된 위치를 확인하고 있습니다."
                )

                        : "아이 인계가 완료되었습니다.";

                break;

            case PickupStatus.ARRIVED_HOME:

                guide = "귀가 완료되었습니다. 위치 공유가 종료되었습니다.";

                break;

            case PickupStatus.ABSENT:

                guide = "결석으로 하원이 진행되지 않습니다.";

                break;

            default:

                guide = "하원 상태를 확인해주세요.";
        }

        if (failed()) {

            guide += "\n일부 일정 조회에 실패했습니다.";

        } else if (

                !schedulesVerified()

                        && (

                        !canWatch(p)

                                || !selectedScheduleVerified(p)
                )
        ) {

            guide += "\n서버 일정 확인 중입니다.";
        }

        if (canWatch(p)) {

            if (!selectedScheduleVerified(p)) {

                guide += "\n선택한 하원 일정의 서버 확인이 필요합니다.";

            } else if (liveFailed) {

                guide += "\n위치 조회에 실패했습니다.";

            } else if (liveLoading || !liveVerified) {

                guide += "\n위치 정보를 확인 중입니다.";

            } else if (!locationMatches(p)) {

                guide += uid.equals(p.guardian_id)

                        ? "\n출발 버튼을 눌러 위치 공유를 시작해주세요."

                        : "\n대리 하원 보호자의 위치 정보를 기다리고 있습니다.";
            }
        }

        if (locationMatches(p)) {

            String updated = live.updated_at == null

                    ? "미확인"

                    : formatDate(
                    "a h:mm:ss",
                    live.updated_at.toDate()
            );

            boolean stale = isStale();

            String eta = stale || live.eta_min == null

                    ? "확인 중"

                    : "약 " + live.eta_min + "분";

            String distance =
                    stale || live.remaining_m == null

                            ? "확인 중"

                            : live.remaining_m + "m";

            String mode = "WALK".equals(live.travel_mode)

                    ? "도보"

                    : "CAR".equals(live.travel_mode)

                      ? "차량"

                      : "확인 중";

            details.setText(

                    "예상 도착 소요 시간: " + eta

                            + "\n남은 거리: " + distance

                            + "\n이동 수단: " + mode

                            + "\n마지막 위치 갱신: " + updated

                            + (stale ? " (오래된 위치)" : "")
            );

            details.setVisibility(View.VISIBLE);

            renderMap(p);

        } else {

            hideMap();
        }

        // 출발 및 귀가 완료 버튼은 대리 하원 보호자만 표시
        if (canWatch(p) && uid.equals(p.guardian_id)) {

            boolean actions = canAct(p);

            departButton.setVisibility(View.VISIBLE);

            departButton.setText(

                    locationMatches(p)

                            ? "위치 공유 다시 시작"

                            : "출발 / 위치 공유 시작"
            );

            departButton.setEnabled(

                    actions

                            && liveVerified

                            && (

                            locationMatches(p)

                                    || (

                                    live == null

                                            && handedProxyCount() == 1
                            )
                    )
            );

            if (handedProxyCount() > 1
                    && !locationMatches(p)) {

                guide += "\n여러 인계 건의 위치 공유는 팀 확인이 필요합니다.";
            }

            arriveButton.setVisibility(View.VISIBLE);

            arriveButton.setEnabled(actions);
        }

        guideText.setText(

                guide

                        + (busy ? "\n처리 중입니다." : "")
        );
    }

    private boolean isStale() {

        return live == null

                || live.updated_at == null

                || System.currentTimeMillis()

                - live.updated_at.toDate().getTime()

                > 120000L;
    }

    // ==================================================
    // 카카오맵
    // ==================================================

    private void hideMap() {

        mapHost.setVisibility(View.GONE);
        mapMessage.setVisibility(View.GONE);

        if (kakaoMap != null

                && (

                guardianMarker != null

                        || destinationMarker != null
        )) {

            try {

                if (guardianMarker != null) {
                    guardianMarker.remove();
                }

                if (destinationMarker != null) {
                    destinationMarker.remove();
                }

            } catch (Exception e) {

                Log.w(TAG, "지도 마커 정리 실패", e);
            }
        }

        guardianMarker = null;
        destinationMarker = null;

        drawnGuardian = null;
        drawnDestination = null;
        drawnPickup = null;
    }

    private void startMap(GeoPoint initial) {

        try {

            String key = BuildConfig.KAKAO_NATIVE_APP_KEY;

            if (key == null || key.trim().isEmpty()) {

                throw new IllegalStateException(
                        "KAKAO_NATIVE_APP_KEY is missing"
                );
            }

            if (!kakaoInitialized) {

                KakaoMapSdk.init(
                        getApplicationContext(),
                        key.trim()
                );

                kakaoInitialized = true;
            }

            MapView view = new MapView(this);

            mapView = view;

            mapHost.addView(

                    view,

                    new FrameLayout.LayoutParams(

                            FrameLayout.LayoutParams.MATCH_PARENT,

                            FrameLayout.LayoutParams.MATCH_PARENT
                    )
            );

            view.start(

                    new MapLifeCycleCallback() {

                        @Override
                        public void onMapDestroy() {

                            runOnUiThread(() -> {

                                if (isDestroyed()
                                        || isFinishing()
                                        || mapView != view) {

                                    return;
                                }

                                kakaoMap = null;

                                guardianMarker = null;
                                destinationMarker = null;

                                drawnGuardian = null;
                                drawnDestination = null;
                                drawnPickup = null;

                                mapFailed = true;

                                if (started) {

                                    render();
                                }
                            });
                        }

                        @Override
                        public void onMapError(Exception error) {

                            runOnUiThread(() -> {

                                if (isDestroyed()
                                        || isFinishing()
                                        || mapView != view) {

                                    return;
                                }

                                failMap(error);

                                if (started) {

                                    render();
                                }
                            });
                        }
                    },

                    new KakaoMapReadyCallback() {

                        @Override
                        public LatLng getPosition() {

                            return latLng(initial);
                        }

                        @Override
                        public int getZoomLevel() {

                            return 16;
                        }

                        @Override
                        public void onMapReady(KakaoMap map) {

                            runOnUiThread(() -> {

                                if (isDestroyed()

                                        || isFinishing()

                                        || mapView != view

                                        || mapFailed) {

                                    return;
                                }

                                kakaoMap = map;

                                if (started && resumed) {

                                    render();
                                }
                            });
                        }
                    }
            );

            if (resumed && !mapFailed) {

                view.resume();
            }

        } catch (Exception e) {

            failMap(e);
        }
    }

    private void failMap(Exception e) {

        Log.w(
                TAG,
                "카카오맵 초기화 또는 표시 실패",
                e
        );

        mapFailed = true;

        kakaoMap = null;

        guardianMarker = null;
        destinationMarker = null;

        drawnGuardian = null;
        drawnDestination = null;
        drawnPickup = null;

        mapHost.setVisibility(View.GONE);
    }

    // ==================================================
    // 목적지 조회
    // ==================================================

    private GeoPoint destinationFor(DailyPickup p) {

        if (p.dest_geo != null) {

            if (destinationKey != null) {

                destinationGeneration++;

                destinationKey = null;
                fallbackDestination = null;
                destinationLoading = false;
            }

            return p.dest_geo;
        }

        String owner = p.requested_by != null

                ? p.requested_by

                : p.original_guardian_id;

        if (owner == null) {

            destinationGeneration++;

            destinationKey = null;
            fallbackDestination = null;
            destinationLoading = false;

            return null;
        }

        String key = p.pickup_id + "/" + owner;

        if (!key.equals(destinationKey)) {

            destinationKey = key;

            fallbackDestination = null;

            destinationLoading = true;

            int g = generation;

            int d = ++destinationGeneration;

            db.collection(FirestorePaths.USERS)

                    .document(owner)

                    .get(Source.SERVER)

                    .addOnCompleteListener(t -> {

                        if (!active(g)

                                || d != destinationGeneration

                                || !key.equals(destinationKey)) {

                            return;
                        }

                        DailyPickup current = selected();

                        if (!locationMatches(current)

                                || !p.pickup_id.equals(
                                current.pickup_id
                        )) {

                            destinationKey = null;

                            destinationLoading = false;

                            return;
                        }

                        destinationLoading = false;

                        if (t.isSuccessful()
                                && t.getResult() != null) {

                            fallbackDestination =

                                    t.getResult()
                                            .getGeoPoint("home_geo");

                        } else {

                            Log.w(
                                    TAG,
                                    "목적지 조회 실패",
                                    t.getException()
                            );
                        }

                        render();
                    });
        }

        return fallbackDestination;
    }

    private static LatLng latLng(GeoPoint point) {

        return LatLng.from(

                point.getLatitude(),

                point.getLongitude()
        );
    }

    private Bitmap markerIcon(
            int color,
            String text
    ) {

        int size = 48;

        Bitmap bitmap = Bitmap.createBitmap(

                size,

                size,

                Bitmap.Config.ARGB_8888
        );

        Canvas canvas = new Canvas(bitmap);

        Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        paint.setColor(Color.WHITE);

        canvas.drawCircle(
                24,
                24,
                23,
                paint
        );

        paint.setColor(color);

        canvas.drawCircle(
                24,
                24,
                20,
                paint
        );

        paint.setColor(Color.WHITE);

        paint.setTextAlign(Paint.Align.CENTER);

        paint.setTextSize(21);

        paint.setFakeBoldText(true);

        canvas.drawText(

                text,

                24,

                24 - (
                        paint.ascent()
                                + paint.descent()
                ) / 2,

                paint
        );

        return bitmap;
    }

    private void renderMap(DailyPickup p) {

        if (!locationMatches(p)) {

            hideMap();

            return;
        }

        mapMessage.setVisibility(View.VISIBLE);

        if (mapFailed) {

            mapHost.setVisibility(View.GONE);

            mapMessage.setText(
                    "지도를 불러오지 못했습니다. 화면을 다시 열어주세요."
            );

            return;
        }

        if (!resumed) return;

        GeoPoint destination = destinationFor(p);

        if (mapView == null) {

            mapHost.setVisibility(View.VISIBLE);

            mapMessage.setText(
                    "지도를 불러오는 중입니다."
            );

            startMap(live.geo);

            if (mapFailed) {

                mapMessage.setText(
                        "지도를 불러오지 못했습니다. 화면을 다시 열어주세요."
                );
            }

            return;
        }

        mapHost.setVisibility(View.VISIBLE);

        if (kakaoMap == null) {

            mapMessage.setText(
                    "지도를 불러오는 중입니다."
            );

            return;
        }

        try {

            if (!p.pickup_id.equals(drawnPickup)) {

                if (guardianMarker != null) {

                    guardianMarker.remove();
                }

                if (destinationMarker != null) {

                    destinationMarker.remove();
                }

                guardianMarker = null;
                destinationMarker = null;

                drawnGuardian = null;
                drawnDestination = null;

                drawnPickup = p.pickup_id;
            }

            LabelLayer layer =

                    kakaoMap.getLabelManager().getLayer();

            boolean first = guardianMarker == null;

            boolean destinationChanged =

                    !java.util.Objects.equals(

                            destination,

                            drawnDestination
                    );

            // 대리 하원 보호자의 현재 위치
            if (first) {

                guardianMarker = layer.addLabel(

                        LabelOptions.from(latLng(live.geo))

                                .setStyles(
                                        markerIcon(
                                                0xFF3978D5,
                                                "현"
                                        )
                                )
                );

            } else if (!live.geo.equals(drawnGuardian)) {

                guardianMarker.moveTo(
                        latLng(live.geo),
                        300
                );
            }

            drawnGuardian = live.geo;

            // 목적지 위치
            if (destination == null) {

                if (destinationMarker != null) {

                    destinationMarker.remove();
                }

                destinationMarker = null;

            } else if (destinationMarker == null) {

                destinationMarker = layer.addLabel(

                        LabelOptions.from(latLng(destination))

                                .setStyles(

                                        markerIcon(
                                                0xFFD94C59,
                                                "목"
                                        )
                                )
                );

            } else if (destinationChanged) {

                destinationMarker.moveTo(

                        latLng(destination),

                        0
                );
            }

            drawnDestination = destination;

            // 최초 표시 또는 목적지 변경 시에만 카메라 이동.
            // GPS 갱신 중 사용자가 설정한 확대/축소는 유지한다.
            if (first || destinationChanged) {

                if (destination == null
                        || destination.equals(live.geo)) {

                    kakaoMap.moveCamera(

                            CameraUpdateFactory.newCenterPosition(

                                    latLng(live.geo),

                                    16
                            )
                    );

                } else {

                    kakaoMap.moveCamera(

                            CameraUpdateFactory.fitMapPoints(

                                    new LatLng[]{

                                            latLng(live.geo),

                                            latLng(destination)
                                    },

                                    70,

                                    17
                            )
                    );
                }
            }

            String legend = isStale()

                    ? "파란색 현: 마지막 공유 위치 (갱신 지연)"

                    : "파란색 현: 공유 위치";

            mapMessage.setText(

                    legend

                            + (

                            destination != null

                                    ? " · 빨간색 목: 목적지"

                                    : destinationLoading

                                      ? "\n목적지 확인 중"

                                      : "\n목적지 정보를 확인할 수 없습니다."
                    )
            );

        } catch (Exception e) {

            failMap(e);

            mapMessage.setText(
                    "지도를 불러오지 못했습니다. 화면을 다시 열어주세요."
            );
        }
    }

    // ==================================================
    // 출발 및 위치 공유
    // ==================================================

    private void onDepart() {

        DailyPickup p = selected();

        if (!canAct(p) || !liveVerified) return;

        if (!LocationTracker.hasPermission(this)) {

            requestPermissions(

                    new String[]{

                            Manifest.permission.ACCESS_FINE_LOCATION,

                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },

                    LOCATION_PERMISSION
            );

            return;
        }

        // 이미 위치 공유 문서가 있는 경우 재시작
        if (locationMatches(p)) {

            new AlertDialog.Builder(this)

                    .setTitle("위치 공유 다시 시작")

                    .setMessage(
                            "귀가 완료 전까지 현재 위치를 보호자와 담당 교사에게 공유합니다."
                    )

                    .setNegativeButton("취소", null)

                    .setPositiveButton(
                            "다시 시작",

                            (d, w) -> {

                                if (canAct(selected())

                                        && selected().pickup_id.equals(p.pickup_id)

                                        && locationMatches(selected())) {

                                    startTracking();
                                }
                            }
                    )

                    .show();

            return;
        }

        if (live != null || handedProxyCount() != 1) {

            return;
        }

        String[] modes = {
                "도보",
                "차량"
        };

        new AlertDialog.Builder(this)

                .setTitle("이동 수단 선택")

                .setItems(

                        modes,

                        (d, i) ->

                                new AlertDialog.Builder(this)

                                        .setTitle("위치 공유 시작")

                                        .setMessage(
                                                "귀가 완료 전까지 실제 위치를 해당 아동의 보호자와 담당 교사에게 공유합니다."
                                        )

                                        .setNegativeButton(
                                                "취소",
                                                null
                                        )

                                        .setPositiveButton(

                                                "출발",

                                                (dialog, w) -> depart(

                                                        p.pickup_id,

                                                        i == 0

                                                                ? TravelMode.WALK

                                                                : TravelMode.CAR
                                                )
                                        )

                                        .show()
                )

                .setNegativeButton("취소", null)

                .show();
    }

    @Override
    public void onRequestPermissionsResult(

            int requestCode,

            String[] permissions,

            int[] results
    ) {

        super.onRequestPermissionsResult(

                requestCode,

                permissions,

                results
        );

        if (requestCode == LOCATION_PERMISSION) {

            toast(

                    LocationTracker.hasPermission(this)

                            ? "위치 권한이 허용되었습니다. 출발 버튼을 다시 눌러주세요."

                            : "위치 공유에는 위치 권한이 필요합니다."
            );
        }
    }

    @SuppressLint("MissingPermission")
    private void depart(

            String pickupId,

            TravelMode mode
    ) {

        DailyPickup p = selected();

        if (!canAct(p)

                || !p.pickup_id.equals(pickupId)

                || !liveVerified

                || live != null

                || handedProxyCount() != 1

                || !LocationTracker.hasPermission(this)) {

            return;
        }

        busy = true;

        render();

        int g = generation;

        String actor = uid;

        gpsToken = new CancellationTokenSource();

        try {

            LocationServices

                    .getFusedLocationProviderClient(this)

                    .getCurrentLocation(

                            Priority.PRIORITY_HIGH_ACCURACY,

                            gpsToken.getToken()
                    )

                    .addOnCompleteListener(t -> {

                        gpsToken = null;

                        if (!active(g) || !resumed) {

                            busy = false;

                            if (started) {

                                render();
                            }

                            return;
                        }

                        if (!t.isSuccessful()

                                || t.getResult() == null) {

                            finishAction(

                                    "현재 위치를 가져오지 못했습니다.",

                                    t.getException()
                            );

                            return;
                        }

                        DailyPickup current = selected();

                        busy = false;

                        if (!canAct(current)

                                || !pickupId.equals(
                                current.pickup_id
                        )

                                || !liveVerified

                                || live != null

                                || handedProxyCount() != 1) {

                            render();

                            return;
                        }

                        busy = true;

                        render();

                        GeoPoint here = new GeoPoint(

                                t.getResult().getLatitude(),

                                t.getResult().getLongitude()
                        );

                        locationRepo.depart(

                                        actor,

                                        here,

                                        mode
                                )

                                .addOnCompleteListener(result -> {

                                    busy = false;

                                    if (result.isSuccessful()) {

                                        if (active(g) && resumed) {

                                            startTracking();

                                        } else if (started) {

                                            toast(
                                                    "출발 정보가 저장되었습니다. 위치 공유 다시 시작을 눌러주세요."
                                            );
                                        }

                                        if (started) {

                                            render();
                                        }

                                    } else {

                                        finishAction(

                                                "출발 처리에 실패했습니다.",

                                                result.getException()
                                        );
                                    }
                                });
                    });

        } catch (Exception e) {

            finishAction(

                    "현재 위치를 가져오지 못했습니다.",

                    e
            );
        }
    }

    private void startTracking() {

        if (!resumed

                || !sameUser()

                || !LocationTracker.hasPermission(this)) {

            return;
        }

        try {

            LocationTrackingService.start(this, uid);

            toast("위치 공유를 시작합니다.");

        } catch (Exception e) {

            finishAction(

                    "위치 서비스 시작 실패. 다시 시도해주세요.",

                    e
            );
        }
    }

    // ==================================================
    // 귀가 완료
    // ==================================================

    private void onArrive() {

        DailyPickup p = selected();

        if (!canAct(p)) return;

        new AlertDialog.Builder(this)

                .setTitle("귀가 완료")

                .setMessage(
                        "실제로 아이를 목적지에 인계한 경우에만 귀가 완료를 선택해주세요."
                )

                .setNegativeButton("취소", null)

                .setPositiveButton(

                        "귀가 완료",

                        (d, w) -> {

                            DailyPickup current = selected();

                            if (!canAct(current)

                                    || !p.pickup_id.equals(
                                    current.pickup_id
                            )) {

                                return;
                            }

                            busy = true;

                            render();

                            locationRepo.arriveHome(

                                            p.pickup_id,

                                            uid
                                    )

                                    .addOnCompleteListener(t -> {

                                        if (t.isSuccessful()) {

                                            finishAction(

                                                    "귀가 완료되었습니다.",

                                                    null
                                            );

                                        } else {

                                            finishAction(

                                                    "귀가 완료 처리에 실패했습니다.",

                                                    t.getException()
                                            );
                                        }

                                        // 위치 문서가 삭제되면 기존 추적 서비스가
                                        // 자동 종료되므로 별도로 강제 종료하지 않는다.
                                    });
                        }
                )

                .show();
    }

    private void finishAction(

            String message,

            Exception e
    ) {

        busy = false;

        if (e != null) {

            Log.w(TAG, message, e);
        }

        if (started && sameUser()) {

            toast(message);

            render();
        }
    }

    private void toast(String text) {

        Toast.makeText(

                this,

                text,

                Toast.LENGTH_SHORT

        ).show();
    }
}
