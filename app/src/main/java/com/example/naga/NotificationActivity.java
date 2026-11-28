package com.example.naga;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class NotificationActivity extends AppCompatActivity {

    // true: 임시 알림으로 화면 테스트
    // false: 알림 없는 상태 확인
    private static final boolean USE_TEST_DATA = true;

    private static final int CARD_HEIGHT_DP = 68;
    private static final int CARD_GAP_DP = 8;

    private LinearLayout cardContainer;
    private TextView emptyText;

    // 최신 알림이 항상 0번 위치에 저장됨
    private final List<NoticeItem> notices =
            new ArrayList<>();

    // 화면 높이에 따라 자동 계산
    private int maxVisibleCount = -1;

    private static class NoticeItem {

        String message;
        boolean accepted;
        long timestamp;

        NoticeItem(
                String message,
                boolean accepted,
                long timestamp
        ) {
            this.message = message;
            this.accepted = accepted;
            this.timestamp = timestamp;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_notification);

        // System UI 여백 처리
        BottomTabNavigator.applySystemBars(
                findViewById(R.id.notification_root)
        );

        cardContainer = findViewById(
                R.id.notification_cards_container
        );

        emptyText = findViewById(
                R.id.text_notification_empty
        );

        // 뒤로가기
        findViewById(R.id.btn_notification_back)
                .setOnClickListener(v -> finish());


        // 실제 화면 크기가 결정된 뒤 최대 알림 개수 계산
        cardContainer.post(() -> {

            int availableHeight =
                    cardContainer.getHeight()
                            - cardContainer.getPaddingTop()
                            - cardContainer.getPaddingBottom();

            int oneCardHeight =
                    dp(CARD_HEIGHT_DP + CARD_GAP_DP);

            // 카드 하나도 들어가지 않는 비정상적인 측정값이면
            // 기존 알림 데이터를 삭제하지 않음
            if (availableHeight < oneCardHeight) {
                return;
            }

            maxVisibleCount =
                    (availableHeight + dp(CARD_GAP_DP)) / oneCardHeight;


            // 화면에 들어가는 개수만 남김
            removeOldNotifications();

            // 알림 목록 다시 표시
            renderNotifications();
        });


        // DB 연결 전 화면 테스트용 알림
        if (USE_TEST_DATA) {
            prepareTestData();
        }
        // 화면 높이 계산 전에도 우선 알림을 표시
        renderNotifications();
    }

    // 새로운 알림 추가
    private void addNotification(
            String message,
            boolean accepted,
            long timestamp
    ) {

        NoticeItem newItem = new NoticeItem(
                message,
                accepted,
                timestamp
        );

        // 새 알림을 맨 위에 추가
        notices.add(0, newItem);

        if (maxVisibleCount >= 0) {
            removeOldNotifications();
            renderNotifications();
        }
    }

    // 화면을 초과한 오래된 알림 삭제
    private void removeOldNotifications() {

        if (maxVisibleCount < 0) {
            return;
        }

        while (notices.size() > maxVisibleCount) {

            // 맨 마지막 = 가장 오래된 알림
            notices.remove(notices.size() - 1);
        }
    }

    // 알림 목록 화면 갱신
    private void renderNotifications() {

        cardContainer.removeAllViews();

        if (notices.isEmpty()) {

            emptyText.setVisibility(View.VISIBLE);
            return;
        }

        emptyText.setVisibility(View.GONE);

        LayoutInflater inflater = getLayoutInflater();

        SimpleDateFormat dateFormat =
                new SimpleDateFormat(
                        "yyyy. M. d. E",
                        Locale.KOREAN
                );

        for (NoticeItem notice : notices) {

            View card = inflater.inflate(
                    R.layout.item_notification_card,
                    cardContainer,
                    false
            );

            TextView dateText = card.findViewById(
                    R.id.text_notification_date
            );

            TextView messageText = card.findViewById(
                    R.id.text_notification_message
            );

            View statusLine = card.findViewById(
                    R.id.notification_status_line
            );

            dateText.setText(
                    dateFormat.format(
                            new Date(notice.timestamp)
                    )
            );

            messageText.setText(notice.message);

            statusLine.setBackgroundColor(
                    notice.accepted
                            ? Color.parseColor("#FFAD00")
                            : Color.parseColor("#FF5964")
            );

            // 알림 카드는 클릭 동작 없음
            cardContainer.addView(card);
        }
    }

    // 화면 확인용 임시 알림
    private void prepareTestData() {

        long now = System.currentTimeMillis();

        // 오래된 순서부터 넣어 새 알림이 맨 위로 오게 함
        // 화면에 들어가지 않는 오래된 알림은 자동 삭제
        for (int i = 8; i >= 0; i--) {

            boolean accepted = i % 2 == 0;

            String message = accepted
                    ? "테스트: 하원 요청을 수락했어요."
                    : "테스트: 하원 요청을 취소했어요.";

            long timestamp =
                    now - i * 24L * 60L * 60L * 1000L;

            addNotification(
                    message,
                    accepted,
                    timestamp
            );
        }
    }

    // dp → 실제 픽셀 변환
    private int dp(float value) {

        return Math.round(
                value * getResources()
                        .getDisplayMetrics().density
        );
    }
}

