package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.example.naga.data.pickup.PickupRequestRepository;
import com.example.naga.data.user.UserRepository;
import com.example.naga.data.location.TmapClient;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

public class PickupActivity extends AppCompatActivity {

    private static final String TAG = "ParentPickup";

    private static final TimeZone KST =
            TimeZone.getTimeZone("Asia/Seoul");

    public static final String EXTRA_OPEN_RECEIVED =
            "extra_open_received";

    private View tabRequest;
    private View tabReceived;

    private TextView textRequest;
    private TextView textReceived;

    private LinearLayout pickupScrollContent;
    private ScrollView scrollPickup;

    private final List<ReceivedRequest> requestList =
            new ArrayList<>();

    private ReceivedRequestAdapter receivedAdapter;

    private boolean receivedTabSelected = false;

    private ActivityResultLauncher<Intent> editInfoLauncher;


    // Firebase Repository
    private UserRepository userRepository;
    private PickupRequestRepository requestRepository;

    private ListenerRegistration receivedRegistration;

    private String myUid;

    private boolean started;
    private boolean responding;
    private boolean receivedLoading;
    private boolean receivedFailed;

    private int generation;

    // Firebase에서 조회한 실제 받은 요청
    private final List<PickupRequestRepository.ReceivedRequest>
            receivedData = new ArrayList<>();

    // 요청자 이름 캐시
    private final Map<String, String> requesterNames =
            new HashMap<>();

    private final Set<String> requestedNames =
            new HashSet<>();

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    // 요청 만료 확인
    private final Runnable expiryChecker = new Runnable() {

        @Override
        public void run() {

            if (!started) return;

            renderReceivedRequests();

            if (pickupSendController != null) {
                pickupSendController.refreshExpiry();
            }

            handler.postDelayed(this, 15000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_pickup);

        initializeRepositories();

        setupEditLauncher();

        pickupSendController = new PickupSendController(
                this,
                userRepository,
                requestRepository,
                editInfoLauncher
        );

        tabRequest = findViewById(R.id.tab_pickup_request);
        tabReceived = findViewById(R.id.tab_pickup_received);

        textRequest = findViewById(R.id.text_pickup_request);
        textReceived = findViewById(R.id.text_pickup_received);

        pickupScrollContent =
                findViewById(R.id.pickup_scroll_content);

        scrollPickup = findViewById(R.id.scroll_pickup);

        // 실제 수락·거절 처리 연결
        receivedAdapter = new ReceivedRequestAdapter(
                requestList,
                request -> showResponseDialog(request, true),
                request -> showResponseDialog(request, false)
        );

        tabRequest.setOnClickListener(
                v -> showRequestScreen()
        );

        tabReceived.setOnClickListener(
                v -> showReceivedScreen()
        );

        findViewById(R.id.btn_tab_plus)
                .setOnClickListener(
                        v -> showRequestScreen()
                );

        findViewById(R.id.tab_request)
                .setOnClickListener(
                        v -> showRequestScreen()
                );

        findViewById(R.id.btn_pickup_back)
                .setOnClickListener(v -> finish());

        TextView bottomRequestText =
                findViewById(R.id.text_tab_request);

        bottomRequestText.setTextColor(
                Color.parseColor("#FFAD00")
        );

        boolean openReceived =
                getIntent().getBooleanExtra(
                        EXTRA_OPEN_RECEIVED,
                        false
                );

        if (openReceived) {

            showReceivedScreen();

        } else {

            showRequestScreen();
        }

        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.PICKUP,
                this::showRequestScreen
        );
    }

    private void initializeRepositories() {

        FirebaseFirestore db =
                FirebaseFirestore.getInstance();

        FirestoreNotificationSender notificationSender =
                new FirestoreNotificationSender(db);

        ChatRepository chatRepository =
                new ChatRepository(
                        db,
                        notificationSender
                );

        userRepository = new UserRepository();

        requestRepository =
                new PickupRequestRepository(
                        db,
                        notificationSender,
                        chatRepository,
                        new TmapClient(BuildConfig.TMAP_APP_KEY)
                );
    }

    // ─────────────────────────────────
    // 화면 생명주기
    // ─────────────────────────────────

    @Override
    protected void onStart() {

        super.onStart();

        started = true;

        if (pickupSendController != null) {

            pickupSendController.start();
        }

        startReceivedListener();

        handler.removeCallbacks(expiryChecker);

        handler.postDelayed(
                expiryChecker,
                15000
        );
    }

    @Override
    protected void onStop() {

        started = false;

        generation++;

        if (pickupSendController != null) {

            pickupSendController.stop();
        }

        stopReceivedListener();

        handler.removeCallbacks(expiryChecker);

        super.onStop();
    }

    @Override
    protected void onDestroy() {

        stopReceivedListener();

        handler.removeCallbacksAndMessages(null);

        super.onDestroy();
    }

    private boolean isActive(int token) {

        return started
                && token == generation
                && myUid != null
                && myUid.equals(
                userRepository.getCurrentUserId()
        )
                && !isFinishing()
                && !isDestroyed();
    }

    // ─────────────────────────────────
    // 받은 하원 요청 실시간 조회
    // ─────────────────────────────────

    private void startReceivedListener() {

        stopReceivedListener();

        final int token = ++generation;

        myUid = userRepository.getCurrentUserId();

        receivedData.clear();

        requesterNames.clear();
        requestedNames.clear();

        receivedLoading = myUid != null;
        receivedFailed = false;

        renderReceivedRequests();

        if (myUid == null) {

            return;
        }

        receivedRegistration =
                requestRepository.listenReceivedRequests(
                        myUid,
                        new PickupRepository.Listener<
                                List<PickupRequestRepository.ReceivedRequest>>() {

                            @Override
                            public void onChanged(
                                    List<PickupRequestRepository.ReceivedRequest>
                                            requests
                            ) {

                                if (!isActive(token)) return;

                                receivedLoading = false;
                                receivedFailed = false;

                                receivedData.clear();

                                if (requests != null) {

                                    receivedData.addAll(requests);
                                }

                                loadRequesterNames(token);

                                renderReceivedRequests();
                            }

                            @Override
                            public void onError(Exception e) {

                                if (!isActive(token)) return;

                                receivedLoading = false;
                                receivedFailed = true;

                                receivedData.clear();

                                Log.e(
                                        TAG,
                                        "받은 하원 요청 조회 실패",
                                        e
                                );

                                renderReceivedRequests();
                            }
                        }
                );
    }

    private void stopReceivedListener() {

        if (receivedRegistration != null) {

            receivedRegistration.remove();

            receivedRegistration = null;
        }
    }

    // 수락하거나 거절할 수 있는 유효한 요청인지 확인
    private boolean isPending(
            PickupRequestRepository.ReceivedRequest request
    ) {

        if (request == null
                || request.pickup == null
                || request.target == null
                || myUid == null) {

            return false;
        }

        DailyPickup pickup = request.pickup;

        return pickup.pickup_id != null

                && myUid.equals(
                request.target.user_id
        )

                && pickup.status ==
                PickupStatus.WAITING

                && pickup.request_status != null

                && pickup.request_status ==
                PickupStatus.REQUEST_PENDING

                && request.target.response ==
                PickupStatus.RESPONSE_WAITING

                && pickup.pickup_date != null

                && pickup.pickup_date.compareTo(
                PickupRepository.today()
        ) >= 0

                && pickup.pickup_date.compareTo(
                PickupRequestRepository.lastRequestableDate()
        ) <= 0

                && pickup.requested_at != null

                && !PickupRequestRepository
                .isRequestTimedOut(pickup);
    }

    // 요청자 UID
    private String getRequesterUid(DailyPickup pickup) {

        if (pickup.requested_by != null
                && !pickup.requested_by.isEmpty()) {

            return pickup.requested_by;
        }

        return pickup.guardian_id;
    }

    // 요청자 실제 이름 조회
    private void loadRequesterNames(int token) {

        for (PickupRequestRepository.ReceivedRequest request
                : receivedData) {

            if (!isPending(request)) continue;

            String uid =
                    getRequesterUid(request.pickup);

            if (uid == null
                    || uid.isEmpty()
                    || !requestedNames.add(uid)) {

                continue;
            }

            userRepository.getUser(uid)
                    .addOnSuccessListener(user -> {

                        if (!isActive(token)) return;

                        if (user != null
                                && user.name != null
                                && !user.name.trim().isEmpty()) {

                            requesterNames.put(
                                    uid,
                                    user.name
                            );
                        }

                        renderReceivedRequests();
                    })
                    .addOnFailureListener(e -> {

                        if (!isActive(token)) return;

                        Log.w(
                                TAG,
                                "요청자 이름 조회 실패",
                                e
                        );
                    });
        }
    }

    private String getRequesterName(DailyPickup pickup) {

        String uid = getRequesterUid(pickup);

        String name = requesterNames.get(uid);

        return name == null
                ? "보호자"
                : name;
    }

    // ─────────────────────────────────
    // 실제 요청 데이터 화면 표시
    // ─────────────────────────────────

    private void renderReceivedRequests() {

        if (receivedAdapter == null) return;

        requestList.clear();

        for (PickupRequestRepository.ReceivedRequest request
                : receivedData) {

            if (!isPending(request)) continue;

            requestList.add(
                    convertReceivedRequest(request)
            );
        }

        requestList.sort((a, b) -> {

            int dateCompare =
                    a.pickupDateKey.compareTo(
                            b.pickupDateKey
                    );

            if (dateCompare != 0) {

                return dateCompare;
            }

            return Long.compare(
                    a.pickupTimeMillis,
                    b.pickupTimeMillis
            );
        });

        receivedAdapter.setResponding(responding);

        receivedAdapter.notifyDataSetChanged();

        updateReceivedEmptyState();

        updateTabDesign(receivedTabSelected);
    }

    // Firebase 모델을 기존 화면용 모델로 변환
    private ReceivedRequest convertReceivedRequest(
            PickupRequestRepository.ReceivedRequest source
    ) {

        DailyPickup pickup = source.pickup;

        String guardianName =
                getRequesterName(pickup);

        String guardianInitial =
                guardianName.substring(0, 1);

        // 다른 아이 이름은 현재 보안 규칙상 조회 불가
        String childName = "하원 대상 아동";

        String dateTime;

        if (pickup.scheduled_time != null) {

            dateTime = formatDate(
                    "M월 d일 (E) a h:mm",
                    pickup.scheduled_time.toDate()
            );

        } else {

            dateTime =
                    pickup.pickup_date + " 시간 미정";
        }

        String location =
                pickup.dest_label == null
                        || pickup.dest_label.trim().isEmpty()

                        ? "요청 보호자 집"
                        : pickup.dest_label;

        String message =
                pickup.request_message == null
                        || pickup.request_message.trim().isEmpty()

                        ? "별도의 요청 메시지가 없습니다."
                        : pickup.request_message;

        String distance = source.target.distance_m >= 0

                ? "직선거리 약 "
                  + source.target.distance_m
                  + "m"

                : "거리 정보 없음";

        String expiry = getExpiryText(pickup);

        ReceivedRequest result = new ReceivedRequest(

                pickup.pickup_id,

                guardianName,
                guardianInitial,

                childName,
                "아",

                dateTime,
                location,
                message,

                distance,
                expiry,

                true
        );

        result.requesterUid =
                getRequesterUid(pickup);

        result.childId = pickup.child_id;

        result.targetUid =
                source.target.user_id;

        result.guardianUid =
                pickup.guardian_id;

        result.originalGuardianUid =
                pickup.original_guardian_id;

        result.pickupDateKey =
                pickup.pickup_date;

        result.pickupTimeMillis =
                pickup.scheduled_time == null

                        ? Long.MAX_VALUE

                        : pickup.scheduled_time
                        .toDate().getTime();

        result.pickupStatus = pickup.status;

        result.requestStatus =
                pickup.request_status;

        result.targetResponse =
                source.target.response;

        return result;
    }

    private String getExpiryText(DailyPickup pickup) {

        if (pickup.requested_at == null) {

            return "만료 시간 미정";
        }

        long expiryMillis =
                pickup.requested_at.toDate().getTime()

                        + PickupRequestRepository
                        .REQUEST_EXPIRE_MINUTES
                        * 60L * 1000L;

        return formatDate(
                "M/d a h:mm",
                new Date(expiryMillis)
        ) + " 만료";
    }

    private String formatDate(
            String pattern,
            Date date
    ) {

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        pattern,
                        Locale.KOREAN
                );

        formatter.setTimeZone(KST);

        return formatter.format(date);
    }

    // ─────────────────────────────────
    // 하원 요청 수락 및 거절
    // ─────────────────────────────────

    private PickupRequestRepository.ReceivedRequest
    findPendingRequest(String pickupId) {

        for (PickupRequestRepository.ReceivedRequest request
                : receivedData) {

            if (isPending(request)

                    && pickupId.equals(
                    request.pickup.pickup_id
            )) {

                return request;
            }
        }

        return null;
    }

    private void showResponseDialog(
            ReceivedRequest request,
            boolean accept
    ) {

        if (!started || responding) return;

        PickupRequestRepository.ReceivedRequest source =
                findPendingRequest(request.id);

        if (source == null) {

            toast("이미 마감되거나 만료된 요청입니다.");

            renderReceivedRequests();

            return;
        }

        final String dialogUid = myUid;

        new AlertDialog.Builder(this)

                .setTitle(
                        accept
                                ? "하원 요청 수락"
                                : "하원 요청 거절"
                )

                .setMessage(
                        request.guardianName
                                + "님의 하원 요청을 "

                                + (accept
                                ? "수락하시겠습니까?"
                                : "거절하시겠습니까?")

                                + "\n\n하원 예정: "
                                + request.pickupDateTime
                )

                .setNegativeButton("닫기", null)

                .setPositiveButton(
                        accept ? "수락" : "거절",

                        (dialog, which) -> {

                            if (!Objects.equals(
                                    dialogUid,
                                    myUid
                            )) {

                                return;
                            }

                            respondToRequest(
                                    source,
                                    accept
                            );
                        }
                )

                .show();
    }

    private void respondToRequest(
            PickupRequestRepository.ReceivedRequest original,
            boolean accept
    ) {

        if (!started
                || responding
                || myUid == null
                || !myUid.equals(
                userRepository.getCurrentUserId()
        )) {

            return;
        }

        String pickupId =
                original.pickup.pickup_id;

        PickupRequestRepository.ReceivedRequest latest =
                findPendingRequest(pickupId);

        // 다이얼로그를 띄운 동안 요청 상태가
        // 바뀌었는지 다시 확인
        if (latest == null
                || !Objects.equals(
                original.pickup.requested_at,
                latest.pickup.requested_at
        )) {

            toast("요청이 변경되거나 마감되었습니다.");

            renderReceivedRequests();

            return;
        }

        final String responseUid = myUid;

        responding = true;

        renderReceivedRequests();

        Task<Void> task = accept

                ? requestRepository.acceptRequest(
                pickupId,
                responseUid
        )

                : requestRepository.rejectRequest(
                pickupId,
                responseUid
        );

        task.addOnSuccessListener(unused -> {

            responding = false;

            if (!started
                    || isFinishing()
                    || isDestroyed()
                    || !responseUid.equals(
                    userRepository.getCurrentUserId()
            )) {

                return;
            }

            toast(
                    accept

                            ? "하원 요청을 수락했습니다."

                            : "하원 요청을 거절했습니다."
            );

            // 실제 Firestore 상태 다시 조회
            startReceivedListener();

            // 수락 시 백엔드에서 채팅방 생성
            // 채팅 화면 연동 이후 자동 이동 기능 연결

        }).addOnFailureListener(e -> {

            responding = false;

            if (!started
                    || isFinishing()
                    || isDestroyed()
                    || !responseUid.equals(
                    userRepository.getCurrentUserId()
            )) {

                return;
            }

            Log.e(
                    TAG,
                    "하원 요청 응답 실패",
                    e
            );

            toast(
                    "요청 처리 실패: "
                            + e.getMessage()
            );

            startReceivedListener();
        });
    }

    private void toast(String message) {

        if (!isFinishing() && !isDestroyed()) {

            Toast.makeText(
                    this,
                    message,
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // ─────────────────────────────────
    // 기존 하원 정보 수정 기능
    // ─────────────────────────────────

    private void setupEditLauncher() {

        editInfoLauncher = registerForActivityResult(

                new ActivityResultContracts
                        .StartActivityForResult(),

                result -> {

                    if (result.getResultCode() != RESULT_OK
                            || result.getData() == null) {

                        return;
                    }

                    if (pickupSendController != null) {

                        pickupSendController.applyEdit(
                                result.getData()
                        );
                    }
                }
        );
    }

    // ─────────────────────────────────
    // 요청하기 화면
    // 다음 단계에서 백엔드 연동 예정
    // ─────────────────────────────────

    private void showRequestScreen() {

        if (pickupSendController != null) {

            pickupSendController.detach();
        }

        pickupScrollContent.removeAllViews();

        getLayoutInflater().inflate(

                R.layout.activity_pickup_request,

                pickupScrollContent,

                true
        );

        if (pickupSendController != null) {

            pickupSendController.attach(
                    pickupScrollContent
            );
        }

        updateTabDesign(false);

        resetScrollPosition();
    }

    // ─────────────────────────────────
    // 받은 요청 화면 표시
    // ─────────────────────────────────

    private void showReceivedScreen() {

        if (pickupSendController != null) {

            pickupSendController.detach();
        }

        pickupScrollContent.removeAllViews();

        getLayoutInflater().inflate(
                R.layout.activity_pickup_received,
                pickupScrollContent,
                true
        );

        RecyclerView recyclerView =
                findViewById(
                        R.id.recycler_received_requests
                );

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        recyclerView.setNestedScrollingEnabled(false);

        recyclerView.setAdapter(receivedAdapter);

        updateReceivedEmptyState();

        updateTabDesign(true);

        resetScrollPosition();
    }

    private void updateReceivedEmptyState() {

        TextView emptyView =
                findViewById(R.id.text_received_empty);

        if (emptyView == null) return;

        if (!requestList.isEmpty()) {

            emptyView.setVisibility(View.GONE);

            return;
        }

        emptyView.setVisibility(View.VISIBLE);

        if (userRepository.getCurrentUserId() == null) {

            emptyView.setText(
                    "로그인 정보를 확인해주세요."
            );

        } else if (receivedLoading) {

            emptyView.setText(
                    "받은 하원 요청을 불러오는 중입니다."
            );

        } else if (receivedFailed) {

            emptyView.setText(
                    "하원 요청 조회에 실패했습니다."
            );

        } else {

            emptyView.setText(
                    "현재 받은 하원 요청이 없습니다."
            );
        }
    }

    // ─────────────────────────────────
    // 탭 및 공통 UI
    // ─────────────────────────────────

    private void updateTabDesign(
            boolean receivedSelected
    ) {

        receivedTabSelected =
                receivedSelected;

        if (receivedSelected) {

            tabReceived.setBackgroundResource(
                    R.drawable.bg_pickup_tab_selected
            );

            tabRequest.setBackground(null);

            textReceived.setTextColor(
                    Color.parseColor("#252525")
            );

            textReceived.setTypeface(
                    null,
                    Typeface.BOLD
            );

            textRequest.setTextColor(
                    Color.parseColor("#858585")
            );

            textRequest.setTypeface(
                    null,
                    Typeface.NORMAL
            );

        } else {

            tabRequest.setBackgroundResource(
                    R.drawable.bg_pickup_tab_selected
            );

            tabReceived.setBackground(null);

            textRequest.setTextColor(
                    Color.parseColor("#252525")
            );

            textRequest.setTypeface(
                    null,
                    Typeface.BOLD
            );

            textReceived.setTextColor(
                    Color.parseColor("#858585")
            );

            textReceived.setTypeface(
                    null,
                    Typeface.NORMAL
            );
        }

        View notificationDot =
                findViewById(
                        R.id.dot_pickup_received
                );

        notificationDot.setVisibility(
                requestList.isEmpty()

                        ? View.GONE

                        : View.VISIBLE
        );
    }

    private void resetScrollPosition() {

        scrollPickup.post(
                () -> scrollPickup.scrollTo(0, 0)
        );
    }

    private void makeFirstLineBold(
            TextView textView
    ) {

        String text =
                textView.getText().toString();

        int lineEnd =
                text.indexOf('\n');

        if (lineEnd == -1) {

            lineEnd = text.length();
        }

        SpannableString spannable =
                new SpannableString(text);

        spannable.setSpan(
                new StyleSpan(Typeface.BOLD),
                0,
                lineEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );

        textView.setText(spannable);
    }

    private PickupSendController pickupSendController;
}