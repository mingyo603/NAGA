package com.example.naga;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;

public class PickupActivity extends AppCompatActivity {

    // 홈의 새 요청 카드에서 받은 요청 탭으로 이동할 때 사용
    public static final String EXTRA_OPEN_RECEIVED =
            "extra_open_received";

    // 상단 전환 버튼
    private View tabRequest;
    private View tabReceived;

    private TextView textRequest;
    private TextView textReceived;

    // 화면 내용이 들어가는 영역
    private LinearLayout pickupScrollContent;
    private ScrollView scrollPickup;

    // 받은 요청 목록
    private final List<ReceivedRequest> requestList = new ArrayList<>();

    private ReceivedRequestAdapter receivedAdapter;
    private boolean receivedTabSelected = false;

    // 하원 정보 수정 화면 실행용
    private ActivityResultLauncher<Intent> editInfoLauncher;

    // 수정한 정보를 탭 전환 후에도 유지
    private String savedDateText = null;
    private String savedPlaceText = null;
    private String savedMessageText = null;

    // 실제 날짜·시간 데이터 (밀리초)
    private long savedDateTimeMillis = -1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 기존에 만든 XML 화면 연결
        setContentView(R.layout.activity_pickup);

// 하원 정보 수정 화면에서 돌아온 결과 받기
        editInfoLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {

                    if (result.getResultCode() != RESULT_OK
                            || result.getData() == null) {
                        return;
                    }

                    Intent data = result.getData();

                    // 날짜 및 시간 변경
                    if (data.getBooleanExtra(
                            PickupEditActivity.EXTRA_DATE_TIME_CHANGED,
                            false
                    )) {

                        long dateTime = data.getLongExtra(
                                PickupEditActivity.EXTRA_DATE_TIME,
                                -1L
                        );

                        if (dateTime != -1L) {

                            // 선택한 실제 날짜·시간 저장
                            savedDateTimeMillis = dateTime;

                            SimpleDateFormat formatter =
                                    new SimpleDateFormat(
                                            "M월 d일 (E)\na h:mm",
                                            Locale.KOREAN
                                    );

                            savedDateText =
                                    "하원 시간\n"
                                            + formatter.format(new Date(dateTime));
                        }
                    }

                    // 장소 변경
                    if (data.getBooleanExtra(
                            PickupEditActivity.EXTRA_ADDRESS_CHANGED,
                            false
                    )) {

                        String address = data.getStringExtra(
                                PickupEditActivity.EXTRA_ADDRESS
                        );

                        if (address != null) {
                            savedPlaceText = "하원 장소\n" + address;
                        }
                    }

                    // 요청 메시지 변경
                    if (data.getBooleanExtra(
                            PickupEditActivity.EXTRA_MESSAGE_CHANGED,
                            false
                    )) {

                        String message = data.getStringExtra(
                                PickupEditActivity.EXTRA_MESSAGE
                        );

                        if (message != null) {
                            savedMessageText =
                                    "요청 메세지 (선택)\n" + message;
                        }
                    }

                    // 수정된 정보를 요청하기 카드에 다시 표시
                    showRequestScreen();
                }
        );


        // 화면 요소 연결
        tabRequest = findViewById(R.id.tab_pickup_request);
        tabReceived = findViewById(R.id.tab_pickup_received);

        textRequest = findViewById(R.id.text_pickup_request);
        textReceived = findViewById(R.id.text_pickup_received);

        pickupScrollContent =
                findViewById(R.id.pickup_scroll_content);

        scrollPickup = findViewById(R.id.scroll_pickup);

        // 테스트 데이터 준비
        prepareTestData();

        // 받은 요청 카드 Adapter 생성

        receivedAdapter = new ReceivedRequestAdapter(
                requestList,
                request -> {

                    boolean accepted =
                            ReceivedRequestStore.acceptRequest(
                                    request.id
                            );


                    if (accepted) {

                        // 수락 후 받은 요청 목록 갱신
                        prepareTestData();

                        receivedAdapter.notifyDataSetChanged();

                        // 받은 요청이 없는 경우 안내 문구 갱신
                        updateReceivedEmptyState();

                        // 새 요청 표시 점도 갱신
                        updateTabDesign(true);


                        Toast.makeText(
                                this,
                                "테스트: 하원 요청을 수락했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        // 이미 생성된 채팅방의 ID 사용
                        String roomId = request.chatRoomId;

                        // 채팅방이 정상적으로 생성되었다면 바로 이동
                        if (roomId != null) {

                            Intent chatIntent = new Intent(
                                    PickupActivity.this,
                                    ChatRoomActivity.class
                            );

                            chatIntent.putExtra(
                                    ChatRoomActivity.EXTRA_ROOM_ID,
                                    roomId
                            );

                            startActivity(chatIntent);

                        } else {

                            Toast.makeText(
                                    this,
                                    "채팅방을 열지 못했습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                    } else {


                        // 이미 다른 요청을 수락했거나 수락할 수 없는 경우
                        Toast.makeText(
                                this,
                                "테스트: 이미 같은 날 다른 대리 하원을 맡았거나 수락할 수 없는 요청입니다.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                }
        );


        // 요청하기 버튼 클릭
        tabRequest.setOnClickListener(v -> showRequestScreen());

        // 받은 요청 버튼 클릭
        tabReceived.setOnClickListener(v -> showReceivedScreen());

        // 가운데 하단 + 버튼 클릭
        findViewById(R.id.btn_tab_plus)
                .setOnClickListener(v -> showRequestScreen());

        // 하단 하원 요청 탭 클릭
        findViewById(R.id.tab_request)
                .setOnClickListener(v -> showRequestScreen());

        // 뒤로가기 버튼
        findViewById(R.id.btn_pickup_back)
                .setOnClickListener(v -> finish());

        // 하단 TabBar의 하원 요청 글자 선택 색상
        TextView bottomRequestText =
                findViewById(R.id.text_tab_request);

        bottomRequestText.setTextColor(
                Color.parseColor("#FFAD00")
        );

        // 홈의 새 요청 카드에서 들어왔다면 받은 요청 탭 표시
        boolean openReceived = getIntent().getBooleanExtra(
                EXTRA_OPEN_RECEIVED,
                false
        );

        if (openReceived) {
            showReceivedScreen();
        } else {
            showRequestScreen();
        }

        // 공통 TabBar 연결
        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.PICKUP,
                this::showRequestScreen
        );
    }


    // 1. 요청하기 화면 표시
    private void showRequestScreen() {

        pickupScrollContent.removeAllViews();

        getLayoutInflater().inflate(
                R.layout.activity_pickup_request,
                pickupScrollContent,
                true
        );

        // 요청할 하원 정보 카드의 기존 TextView 연결
        TextView dateView = findViewById(R.id.tvPickupDate);
        TextView placeView = findViewById(R.id.tvPickupPlace);
        TextView messageView = findViewById(R.id.tvRequestMessage);

        // 이전에 수정한 정보가 있다면 다시 표시
        if (savedDateText != null) {
            dateView.setText(savedDateText);
        }

        if (savedPlaceText != null) {
            placeView.setText(savedPlaceText);
        }

        if (savedMessageText != null) {
            messageView.setText(savedMessageText);
        }

        // 제목(첫 번째 줄)에만 볼드체 적용
        makeFirstLineBold(dateView);
        makeFirstLineBold(placeView);
        makeFirstLineBold(messageView);

        // 수정 버튼 클릭
        findViewById(R.id.btn_edit_pickup_info)
                .setOnClickListener(v -> {

                    Intent intent = new Intent(
                            this,
                            PickupEditActivity.class
                    );

                    // 현재 카드에 표시된 장소 정보
                    String placeText =
                            placeView.getText().toString();

                    int placeLineBreak = placeText.indexOf('\n');

                    String currentAddress =
                            placeLineBreak >= 0
                                    ? placeText.substring(placeLineBreak + 1)
                                    : placeText;

                    // 현재 카드에 표시된 메시지
                    String messageText =
                            messageView.getText().toString();

                    int messageLineBreak =
                            messageText.indexOf('\n');

                    String currentMessage =
                            messageLineBreak >= 0
                                    ? messageText.substring(messageLineBreak + 1)
                                    : "";

                    // 현재 XML에 표시된 주소를 임시 테스트 항목으로 전달
                    // 실제 DB 연결 후 저장된 주소 목록으로 교체 예정
                    ArrayList<String> testAddresses = new ArrayList<>();

                    if (!currentAddress.isEmpty()) {
                        testAddresses.add(currentAddress);
                    }

                    intent.putStringArrayListExtra(
                            PickupEditActivity.EXTRA_SAVED_ADDRESSES,
                            testAddresses
                    );

                    intent.putExtra(
                            PickupEditActivity.EXTRA_CURRENT_ADDRESS,
                            currentAddress
                    );

                    intent.putExtra(
                            PickupEditActivity.EXTRA_REQUEST_MESSAGE,
                            currentMessage
                    );

                    // 이전에 선택한 날짜·시간을 수정 화면으로 전달
                    if (savedDateTimeMillis != -1L) {
                        intent.putExtra(
                                PickupEditActivity.EXTRA_CURRENT_DATE_TIME,
                                savedDateTimeMillis
                        );
                    }

                    // 수정 화면 실행
                    editInfoLauncher.launch(intent);
                });

        // 근처 가능한 보호자 카드 표시
        showNearbyGuardianCards();
        updateTabDesign(false);
        resetScrollPosition();
    }


    // 근처 가능한 보호자 카드 표시 (임시 테스트 데이터)
    private void showNearbyGuardianCards() {

        LinearLayout container =
                findViewById(R.id.container_nearby_guardians);

        container.removeAllViews();

        // 백엔드 연결 전 사용할 임시 데이터
        String[] guardianNames = {"이지은", "박소연"};
        int[] guardianDistances = {350, 520};

        // 가능한 보호자가 없는 경우
        if (guardianNames.length == 0) {

            TextView emptyText = new TextView(this);
            emptyText.setText("현재 요청 가능한 보호자가 없습니다.");
            emptyText.setTextSize(13);
            emptyText.setTextColor(Color.parseColor("#888888"));
            emptyText.setPadding(12, 20, 12, 20);

            container.addView(emptyText);
            return;
        }

        // 보호자 수만큼 카드 생성
        for (int i = 0; i < guardianNames.length; i++) {

            String guardianName = guardianNames[i];
            int distance = guardianDistances[i];

            // item_guardian.xml을 카드 한 개로 생성
            View guardianCard = getLayoutInflater().inflate(
                    R.layout.item_guardian,
                    container,
                    false
            );

            TextView initialView =
                    guardianCard.findViewById(
                            R.id.text_guardian_initial
                    );

            TextView nameView =
                    guardianCard.findViewById(
                            R.id.text_guardian_name
                    );

            TextView distanceView =
                    guardianCard.findViewById(
                            R.id.text_guardian_distance
                    );

            // 보호자 정보 입력
            initialView.setText(
                    guardianName.substring(0, 1)
            );

            nameView.setText(guardianName);

            distanceView.setText(
                    "직선거리 약 " + distance + "m"
            );

            // 요청 보내기 버튼
            guardianCard.findViewById(
                    R.id.btnGuardianRequest
            ).setOnClickListener(v -> {

                Toast.makeText(
                        this,
                        "테스트용 카드입니다. 실제 요청은 전송되지 않습니다.",
                        Toast.LENGTH_SHORT
                ).show();
            });

            // 생성한 카드를 목록에 추가
            container.addView(guardianCard);
        }
    }

    // TextView의 첫 번째 줄만 볼드체 적용
    private void makeFirstLineBold(TextView textView) {

        String text = textView.getText().toString();

        int lineEnd = text.indexOf('\n');

        if (lineEnd == -1) {
            lineEnd = text.length();
        }

        SpannableString spannable = new SpannableString(text);

        spannable.setSpan(
                new StyleSpan(Typeface.BOLD),
                0,
                lineEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );

        textView.setText(spannable);
    }

    // 받은 요청이 없을 때 안내 문구 표시
    private void updateReceivedEmptyState() {

        View emptyView = findViewById(R.id.text_received_empty);

        if (emptyView == null) {
            return;
        }

        if (requestList.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    // 2. 받은 요청 화면 표시
    private void showReceivedScreen() {

        pickupScrollContent.removeAllViews();

        getLayoutInflater().inflate(
                R.layout.activity_pickup_received,
                pickupScrollContent,
                true
        );

        // 받은 요청 RecyclerView 연결
        RecyclerView recyclerView =
                findViewById(R.id.recycler_received_requests);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        recyclerView.setNestedScrollingEnabled(false);
        recyclerView.setAdapter(receivedAdapter);

        // 받은 요청이 없는지 확인
        updateReceivedEmptyState();

        updateTabDesign(true);
        resetScrollPosition();
    }

    // 3. 선택한 탭의 색상 변경
    private void updateTabDesign(boolean receivedSelected) {
        receivedTabSelected = receivedSelected;

        if (receivedSelected) {

            // 받은 요청 선택
            tabReceived.setBackgroundResource(
                    R.drawable.bg_pickup_tab_selected
            );

            tabRequest.setBackground(null);

            textReceived.setTextColor(Color.parseColor("#252525"));
            textReceived.setTypeface(null, Typeface.BOLD);

            textRequest.setTextColor(Color.parseColor("#858585"));
            textRequest.setTypeface(null, Typeface.NORMAL);

        } else {

            // 요청하기 선택
            tabRequest.setBackgroundResource(
                    R.drawable.bg_pickup_tab_selected
            );

            tabReceived.setBackground(null);

            textRequest.setTextColor(Color.parseColor("#252525"));
            textRequest.setTypeface(null, Typeface.BOLD);

            textReceived.setTextColor(Color.parseColor("#858585"));
            textReceived.setTypeface(null, Typeface.NORMAL);
        }

        // 받은 새 요청이 있으면 빨간 점 표시
        boolean hasNewRequest = false;

        for (ReceivedRequest request : requestList) {
            if (request.isNew) {
                hasNewRequest = true;
                break;
            }
        }

        View notificationDot =
                findViewById(R.id.dot_pickup_received);

        notificationDot.setVisibility(
                hasNewRequest ? View.VISIBLE : View.GONE
        );
    }

    // 4. 탭을 전환하면 스크롤 맨 위로 이동
    private void resetScrollPosition() {
        scrollPickup.post(() -> scrollPickup.scrollTo(0, 0));
    }


    // 다른 화면에서 돌아왔을 때 받은 요청 목록 갱신
    @Override
    protected void onResume() {
        super.onResume();

        if (receivedAdapter == null) {
            return;
        }

        // 최신 로컬 요청 상태 반영
        prepareTestData();
        receivedAdapter.notifyDataSetChanged();

        // 빈 목록 안내 및 새 요청 표시 점 갱신
        updateReceivedEmptyState();
        updateTabDesign(receivedTabSelected);
    }


    // 5. 공통 임시 요청 목록 가져오기
    private void prepareTestData() {

        requestList.clear();

        requestList.addAll(
                ReceivedRequestStore.getPendingRequests()
        );
    }

}

