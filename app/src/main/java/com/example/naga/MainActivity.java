package com.example.naga;

import android.content.Intent;
import android.os.Bundle;

import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class MainActivity extends AppCompatActivity {
    private HomeCalendarController homeCalendarController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        BottomTabNavigator.setup(this, BottomTabNavigator.HOME);
        findViewById(R.id.hall_of_teaser).setOnClickListener(v ->
                startActivity(new Intent(this, HallOfFameActivity.class))
        );

        // 홈 알림 아이콘 클릭 → 알림창 이동
        findViewById(R.id.btn_home_bell).setOnClickListener(v ->
                startActivity(new Intent(this, NotificationActivity.class))
        );

        // 새 요청 카드 클릭 → 받은 요청 탭으로 이동
        findViewById(R.id.home_new_request)
                .setOnClickListener(v -> openReceivedRequests());

        // 확인 버튼 클릭 → 해당 테스트 요청 수락
        findViewById(R.id.btn_home_new_request_accept)
                .setOnClickListener(v -> {

                    ReceivedRequest request =
                            ReceivedRequestStore
                                    .getFirstPendingRequest();

                    if (request == null) {
                        return;
                    }

                    boolean accepted =
                            ReceivedRequestStore.acceptRequest(
                                    request.id
                            );

                    if (accepted) {

                        Toast.makeText(
                                this,
                                "테스트: 하원 요청을 수락했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        updateHomeNewRequestCard();

                        // 요청 수락 결과를 홈 캘린더에도 반영
                        if (homeCalendarController != null) {
                            homeCalendarController.refreshSchedules();
                        }

                        // 수락 후 생성된 채팅방으로 바로 이동
                        if (request.chatRoomId != null
                                && !request.chatRoomId.isEmpty()) {

                            Intent intent = new Intent(
                                    MainActivity.this,
                                    ChatRoomActivity.class
                            );

                            intent.putExtra(
                                    ChatRoomActivity.EXTRA_ROOM_ID,
                                    request.chatRoomId
                            );

                            startActivity(intent);

                        } else {

                            Toast.makeText(
                                    this,
                                    "채팅방을 열지 못했습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                    }
                });

        // 처음 홈에 표시할 요청 정보
        updateHomeNewRequestCard();

        // 홈 캘린더 초기화
        homeCalendarController = new HomeCalendarController(this);



    }

    // 홈 새 요청 카드 → 받은 요청 탭 이동
    private void openReceivedRequests() {

        Intent intent = new Intent(
                this,
                PickupActivity.class
        );

        intent.putExtra(
                PickupActivity.EXTRA_OPEN_RECEIVED,
                true
        );

        startActivity(intent);
    }

    // 현재 대기 중인 요청을 홈 카드에 표시
    private void updateHomeNewRequestCard() {

        View card = findViewById(
                R.id.home_new_request
        );

        ReceivedRequest request =
                ReceivedRequestStore.getFirstPendingRequest();

        // 대기 중인 요청이 없으면 카드 숨김
        if (request == null) {

            card.setVisibility(View.GONE);
            return;
        }

        card.setVisibility(View.VISIBLE);

        TextView messageText = findViewById(
                R.id.text_home_new_request_message
        );

        TextView dateText = findViewById(
                R.id.text_home_new_request_datetime
        );


        // "김지현 · 지우 엄마"에서 "지우 엄마" 추출
        String guardianText = request.guardianName;

        int separator = guardianText.indexOf(" · ");

        if (separator >= 0) {
            guardianText = guardianText.substring(
                    separator + " · ".length()
            );
        }

        messageText.setText(guardianText + " · ");

        // 하원 날짜 문자열에서 시간 부분 추출
        String pickupTime = request.pickupDateTime;

        int timeStart = pickupTime.indexOf("오후");

        if (timeStart < 0) {
            timeStart = pickupTime.indexOf("오전");
        }

        if (timeStart >= 0) {
            pickupTime = pickupTime.substring(timeStart);
        }

        // 하원 시간 + 요청 만료 시간
        dateText.setText(
                pickupTime + " · " + request.expiryText
        );

    }

    // 다른 화면에서 홈으로 돌아왔을 때 목록 갱신
    @Override
    protected void onResume() {
        super.onResume();

        // 홈의 새 요청 카드 갱신
        updateHomeNewRequestCard();

        // 다른 화면에서 수락한 하원 일정을 캘린더에 반영
        if (homeCalendarController != null) {
            homeCalendarController.refreshSchedules();
        }
    }

}