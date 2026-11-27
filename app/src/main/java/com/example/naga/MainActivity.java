package com.example.naga;

import android.content.Intent;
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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.example.naga.data.pickup.PickupRequestRepository;
import com.example.naga.data.user.UserRepository;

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
import java.util.Set;
import java.util.TimeZone;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "ParentHome";

    private HomeCalendarController homeCalendarController;
    private HomeHallOfFameController homeHallOfFameController;

    // Firebase Repository
    private UserRepository userRepository;
    private PickupRequestRepository requestRepository;

    // 홈 요청 카드
    private View requestCard;
    private TextView requestTitle;
    private TextView requestMessage;
    private TextView requestDateTime;
    private TextView acceptButton;

    private String myUid;

    private boolean started;
    private boolean accepting;

    private int generation;

    // 받은 하원 요청 실시간 리스너
    private ListenerRegistration requestRegistration;

    // 실제 받은 하원 요청 목록
    private final List<PickupRequestRepository.ReceivedRequest>
            receivedRequests = new ArrayList<>();

    // 요청자 이름 캐시
    private final Map<String, String> userNames =
            new HashMap<>();

    private final Set<String> requestedNames =
            new HashSet<>();

    // 이미 수락한 요청 중복 표시 방지
    private final Set<String> acceptedIds =
            new HashSet<>();

    private PickupRequestRepository.ReceivedRequest
            displayedRequest;

    // 요청 만료 여부 주기적 확인
    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private final Runnable expiryChecker =
            new Runnable() {

                @Override
                public void run() {

                    if (!started) return;

                    updateHomeNewRequestCard();

                    handler.postDelayed(
                            this,
                            15000
                    );
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);

        setContentView(R.layout.activity_main);

        // 시스템 상태바 및 하단 여백
        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.main),
                (v, insets) -> {

                    Insets systemBars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                            );

                    v.setPadding(
                            systemBars.left,
                            systemBars.top,
                            systemBars.right,
                            systemBars.bottom
                    );

                    return insets;
                }
        );

        // 하단 탭 메뉴
        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.HOME
        );

        // 명예의 전당 이동
        findViewById(R.id.hall_of_teaser)
                .setOnClickListener(v ->
                        startActivity(
                                new Intent(
                                        this,
                                        HallOfFameActivity.class
                                )
                        )
                );

        // 알림 화면 이동
        findViewById(R.id.btn_home_bell)
                .setOnClickListener(v ->
                        startActivity(
                                new Intent(
                                        this,
                                        NotificationActivity.class
                                )
                        )
                );

        // Firebase 초기화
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
                        null
                );

        // 홈 요청 카드 UI 연결
        requestCard =
                findViewById(R.id.home_new_request);

        requestTitle =
                findViewById(
                        R.id.text_home_new_request_title
                );

        requestMessage =
                findViewById(
                        R.id.text_home_new_request_message
                );

        requestDateTime =
                findViewById(
                        R.id.text_home_new_request_datetime
                );

        acceptButton =
                findViewById(
                        R.id.btn_home_new_request_accept
                );

        // 실제 요청을 조회하기 전까지 카드 숨김
        requestCard.setVisibility(View.GONE);

        // 받은 요청 화면 연동 후 이동 기능 복구 예정
        requestCard.setClickable(false);
        requestCard.setFocusable(false);

        // 요청 수락 버튼
        acceptButton.setOnClickListener(
                v -> showAcceptConfirmation()
        );

        // 기존 홈 캘린더 초기화
        homeCalendarController =
                new HomeCalendarController(this);
        homeHallOfFameController =
                new HomeHallOfFameController(this);
    }

    // ──────────────────────────────────
    // 화면 생명주기
    // ──────────────────────────────────

    @Override
    protected void onStart() {

        super.onStart();

        started = true;

        if (homeCalendarController != null) {
            homeCalendarController.start();
        }

        if (homeHallOfFameController != null) {
            homeHallOfFameController.start();
        }

        startReceivedRequestListener();

        handler.removeCallbacks(expiryChecker);

        handler.postDelayed(
                expiryChecker,
                15000
        );
    }

    @Override
    protected void onResume() {

        super.onResume();

        updateHomeNewRequestCard();

        if (homeCalendarController != null) {

            homeCalendarController.refreshSchedules();
        }
    }

    @Override
    protected void onStop() {

        started = false;

        generation++;

        stopReceivedRequestListener();

        handler.removeCallbacks(expiryChecker);

        if (homeCalendarController != null) {

            homeCalendarController.stop();
        }

        if (homeHallOfFameController != null) {

            homeHallOfFameController.stop();
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {

        stopReceivedRequestListener();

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

    // ──────────────────────────────────
    // 받은 하원 요청 조회
    // ──────────────────────────────────

    private void startReceivedRequestListener() {

        stopReceivedRequestListener();

        final int token = ++generation;

        String currentUid =
                userRepository.getCurrentUserId();

        // 사용자가 바뀌었을 경우 이전 정보 제거
        if (myUid == null
                || !myUid.equals(currentUid)) {

            acceptedIds.clear();
        }

        myUid = currentUid;

        receivedRequests.clear();
        userNames.clear();
        requestedNames.clear();

        displayedRequest = null;

        updateHomeNewRequestCard();

        if (myUid == null) {

            return;
        }

        requestRegistration =
                requestRepository.listenReceivedRequests(
                        myUid,
                        new PickupRepository.Listener<
                                List<PickupRequestRepository.ReceivedRequest>>() {

                            @Override
                            public void onChanged(
                                    List<PickupRequestRepository.ReceivedRequest>
                                            requests
                            ) {

                                if (!isActive(token)) {

                                    return;
                                }

                                receivedRequests.clear();

                                if (requests != null) {

                                    receivedRequests.addAll(
                                            requests
                                    );
                                }

                                loadRequesterNames(token);

                                updateHomeNewRequestCard();
                            }

                            @Override
                            public void onError(Exception e) {

                                if (!isActive(token)) {

                                    return;
                                }

                                receivedRequests.clear();

                                displayedRequest = null;

                                updateHomeNewRequestCard();

                                Log.e(
                                        TAG,
                                        "받은 하원 요청 조회 실패",
                                        e
                                );

                                Toast.makeText(
                                        MainActivity.this,
                                        "하원 요청을 불러오지 못했습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            }
                        }
                );
    }

    private void stopReceivedRequestListener() {

        if (requestRegistration != null) {

            requestRegistration.remove();

            requestRegistration = null;
        }
    }

    // ──────────────────────────────────
    // 요청 상태 확인
    // ──────────────────────────────────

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

                && !acceptedIds.contains(
                pickup.pickup_id
        )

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

                && !PickupRequestRepository
                .isRequestTimedOut(pickup);
    }

    // 수락 가능한 요청 중 하원 날짜와 시간이
    // 가장 빠른 요청을 선택
    private PickupRequestRepository.ReceivedRequest
    getFirstPendingRequest() {

        List<PickupRequestRepository.ReceivedRequest>
                pending = new ArrayList<>();

        for (PickupRequestRepository.ReceivedRequest request
                : receivedRequests) {

            if (isPending(request)) {

                pending.add(request);
            }
        }

        pending.sort((a, b) -> {

            int dateCompare =
                    a.pickup.pickup_date.compareTo(
                            b.pickup.pickup_date
                    );

            if (dateCompare != 0) {

                return dateCompare;
            }

            long timeA =
                    a.pickup.scheduled_time == null
                            ? Long.MAX_VALUE
                            : a.pickup.scheduled_time
                            .toDate().getTime();

            long timeB =
                    b.pickup.scheduled_time == null
                            ? Long.MAX_VALUE
                            : b.pickup.scheduled_time
                            .toDate().getTime();

            return Long.compare(timeA, timeB);
        });

        return pending.isEmpty()
                ? null
                : pending.get(0);
    }

    // ──────────────────────────────────
    // 요청자 이름 조회
    // ──────────────────────────────────

    private String getRequesterUid(DailyPickup pickup) {

        if (pickup.requested_by != null
                && !pickup.requested_by.isEmpty()) {

            return pickup.requested_by;
        }

        return pickup.guardian_id;
    }

    private void loadRequesterNames(int token) {

        for (PickupRequestRepository.ReceivedRequest request
                : receivedRequests) {

            if (!isPending(request)) {

                continue;
            }

            String requesterUid =
                    getRequesterUid(
                            request.pickup
                    );

            if (requesterUid == null
                    || requesterUid.isEmpty()
                    || !requestedNames.add(
                    requesterUid
            )) {

                continue;
            }

            userRepository.getUser(requesterUid)
                    .addOnSuccessListener(user -> {

                        if (!isActive(token)) {

                            return;
                        }

                        if (user != null
                                && user.name != null
                                && !user.name.trim().isEmpty()) {

                            userNames.put(
                                    requesterUid,
                                    user.name
                            );
                        }

                        updateHomeNewRequestCard();
                    })
                    .addOnFailureListener(e -> {

                        if (!isActive(token)) {

                            return;
                        }

                        Log.w(
                                TAG,
                                "요청자 이름 조회 실패",
                                e
                        );
                    });
        }
    }

    private String getRequesterName(DailyPickup pickup) {

        String requesterUid =
                getRequesterUid(pickup);

        String name = userNames.get(requesterUid);

        return name == null
                ? "보호자"
                : name;
    }

    // ──────────────────────────────────
    // 홈 새 요청 카드 표시
    // ──────────────────────────────────

    private void updateHomeNewRequestCard() {

        if (requestCard == null) {

            return;
        }

        displayedRequest =
                getFirstPendingRequest();

        // 대기 중인 요청이 없으면 카드 숨김
        if (displayedRequest == null) {

            requestCard.setVisibility(View.GONE);

            acceptButton.setEnabled(false);

            return;
        }

        requestCard.setVisibility(View.VISIBLE);

        DailyPickup pickup =
                displayedRequest.pickup;

        int count = 0;

        for (PickupRequestRepository.ReceivedRequest request
                : receivedRequests) {

            if (isPending(request)) {

                count++;
            }
        }

        // 받은 요청 개수 표시
        requestTitle.setText(
                count > 1
                        ? "새 하원 요청 " + count + "건"
                        : "새 하원 요청이 왔어요"
        );

        // 실제 요청자 이름
        requestMessage.setText(
                getRequesterName(pickup) + " · "
        );

        // 하원 날짜 및 요청 만료 시간
        requestDateTime.setText(
                getPickupDateTime(pickup)
                        + " · "
                        + getExpiryText(pickup)
        );

        // 중복 수락 방지
        acceptButton.setEnabled(!accepting);

        acceptButton.setAlpha(
                accepting ? 0.5f : 1f
        );

        acceptButton.setText(
                accepting ? "처리 중" : "확인"
        );
    }

    private String getPickupDateTime(
            DailyPickup pickup
    ) {

        if (pickup.scheduled_time != null) {

            return formatDate(
                    "M/d a h:mm",
                    pickup.scheduled_time.toDate()
            );
        }

        return pickup.pickup_date == null
                ? "시간 미정"
                : pickup.pickup_date + " 시간 미정";
    }

    private String getExpiryText(
            DailyPickup pickup
    ) {

        if (pickup.requested_at == null) {

            return "만료 시간 미정";
        }

        long expiryMillis =
                pickup.requested_at.toDate().getTime()

                        + PickupRequestRepository
                        .REQUEST_EXPIRE_MINUTES
                        * 60L * 1000L;

        return formatDate(
                "a h:mm",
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

        formatter.setTimeZone(
                TimeZone.getTimeZone("Asia/Seoul")
        );

        return formatter.format(date);
    }

    // ──────────────────────────────────
    // 하원 요청 수락
    // ──────────────────────────────────

    private void showAcceptConfirmation() {

        if (accepting
                || !isPending(displayedRequest)) {

            updateHomeNewRequestCard();

            return;
        }

        final PickupRequestRepository.ReceivedRequest
                request = displayedRequest;

        DailyPickup pickup = request.pickup;

        new AlertDialog.Builder(this)
                .setTitle("하원 요청 수락")
                .setMessage(
                        getRequesterName(pickup)
                                + "님의 하원 요청을 수락하시겠습니까?"

                                + "\n\n하원 예정: "
                                + getPickupDateTime(pickup)

                                + "\n요청 만료: "
                                + getExpiryText(pickup)
                )
                .setNegativeButton("닫기", null)
                .setPositiveButton(
                        "수락",
                        (dialog, which) ->
                                acceptReceivedRequest(
                                        request
                                )
                )
                .show();
    }

    private void acceptReceivedRequest(
            PickupRequestRepository.ReceivedRequest request
    ) {

        if (accepting
                || !started
                || myUid == null
                || !myUid.equals(
                userRepository.getCurrentUserId()
        )) {

            return;
        }

        // 다이얼로그를 띄운 동안 요청이 취소되거나
        // 다른 보호자가 수락했는지 다시 확인
        PickupRequestRepository.ReceivedRequest latest =
                null;

        for (PickupRequestRepository.ReceivedRequest item
                : receivedRequests) {

            if (item.pickup != null

                    && request.pickup.pickup_id.equals(
                    item.pickup.pickup_id
            )

                    && isPending(item)) {

                latest = item;

                break;
            }
        }

        if (latest == null) {

            Toast.makeText(
                    this,
                    "이미 마감되거나 취소된 요청입니다.",
                    Toast.LENGTH_SHORT
            ).show();

            updateHomeNewRequestCard();

            return;
        }

        final String pickupId =
                latest.pickup.pickup_id;

        final String acceptingUid = myUid;

        accepting = true;

        updateHomeNewRequestCard();

        // 실제 Firebase 하원 요청 수락
        requestRepository.acceptRequest(
                        pickupId,
                        acceptingUid
                )
                .addOnSuccessListener(unused -> {

                    accepting = false;

                    if (acceptingUid.equals(
                            userRepository.getCurrentUserId()
                    )) {

                        acceptedIds.add(pickupId);
                    }

                    if (!started
                            || isFinishing()
                            || isDestroyed()
                            || !acceptingUid.equals(
                            userRepository.getCurrentUserId()
                    )) {

                        return;
                    }

                    Toast.makeText(
                            this,
                            "하원 요청을 수락했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();

                    updateHomeNewRequestCard();

                    // Firestore 실시간 리스너가
                    // 수락된 하원 일정을 자동으로 반영
                    if (homeCalendarController != null) {

                        homeCalendarController
                                .refreshSchedules();
                    }

                    // 채팅방은 백엔드에서 자동 생성
                    // 실제 채팅 화면 연동 후
                    // 자동 채팅방 이동 기능 복구 예정

                })
                .addOnFailureListener(e -> {

                    accepting = false;

                    if (!started
                            || isFinishing()
                            || isDestroyed()
                            || !acceptingUid.equals(
                            userRepository.getCurrentUserId()
                    )) {

                        return;
                    }

                    Log.e(
                            TAG,
                            "하원 요청 수락 실패",
                            e
                    );

                    Toast.makeText(
                            this,
                            "하원 요청 처리 오류: "
                                    + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                    // 실제 서버 상태 다시 조회
                    startReceivedRequestListener();
                });
    }
}