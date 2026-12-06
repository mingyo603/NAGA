package com.example.naga.ui.teacher;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.common.model.Notification;
import com.example.naga.data.noti.NotificationRepository;
import com.example.naga.data.common.repository.DataListener;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class TeacherNotificationActivity extends AppCompatActivity {

    private LinearLayout notificationCardsContainer;
    private TextView textNotificationEmpty;

    private NotificationRepository notificationRepository;
    private ListenerRegistration notificationListener;

    private String currentUid;

    private final int COLOR_CARD = Color.WHITE;
    private final int COLOR_TEXT = Color.rgb(55, 55, 55);
    private final int COLOR_SUB_TEXT = Color.rgb(145, 145, 145);
    private final int COLOR_UNREAD = Color.rgb(255, 175, 65);
    private final int COLOR_BORDER = Color.rgb(240, 230, 210);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.notification_teacher);

        notificationCardsContainer =
                findViewById(R.id.notification_cards_container);

        textNotificationEmpty =
                findViewById(R.id.text_notification_empty);

        findViewById(R.id.btn_notification_back)
                .setOnClickListener(v -> finish());

        notificationRepository = new NotificationRepository(
                FirebaseFirestore.getInstance()
        );

        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            currentUid = FirebaseAuth.getInstance()
                    .getCurrentUser()
                    .getUid();
        } else {
            showEmptyNotification();

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();

        if (currentUid != null) {
            listenNotifications();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();

        if (notificationListener != null) {
            notificationListener.remove();
            notificationListener = null;
        }
    }

    /**
     * Firebase 알림 실시간 조회
     */
    private void listenNotifications() {

        if (notificationListener != null) {
            notificationListener.remove();
            notificationListener = null;
        }

        notificationListener =
                notificationRepository.listenNotifications(
                        currentUid,
                        new DataListener<List<Notification>>() {

                            @Override
                            public void onChanged(
                                    List<Notification> notifications
                            ) {
                                runOnUiThread(() ->
                                        displayTeacherNotifications(notifications)
                                );
                            }

                            @Override
                            public void onError(Exception e) {
                                runOnUiThread(() -> {
                                    showEmptyNotification();

                                    Toast.makeText(
                                            TeacherNotificationActivity.this,
                                            "알림을 불러오지 못했습니다.",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                });
                            }
                        }
                );
    }

    /**
     * 교사용 알림만 필터링
     */
    private void displayTeacherNotifications(
            List<Notification> notifications
    ) {

        notificationCardsContainer.removeAllViews();

        List<Notification> teacherNotifications = new ArrayList<>();

        if (notifications != null) {
            for (Notification notification : notifications) {

                if (notification == null ||
                        notification.noti_type == null) {
                    continue;
                }

                boolean isTeacherNotification =
                        notification.noti_type.equals("JOIN_REQUEST") ||
                                notification.noti_type.equals(
                                        "PICKUP_GUARDIAN_CHANGED"
                                );

                if (isTeacherNotification) {
                    teacherNotifications.add(notification);
                }
            }
        }

        if (teacherNotifications.isEmpty()) {
            showEmptyNotification();
            return;
        }

        textNotificationEmpty.setVisibility(View.GONE);
        notificationCardsContainer.setVisibility(View.VISIBLE);

        for (Notification notification : teacherNotifications) {
            addNotificationCard(notification);
        }
    }

    /**
     * 납작한 알림 카드 생성
     */
    private void addNotificationCard(Notification notification) {

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);

        // 카드 내부 여백 축소
        card.setPadding(
                dp(15),
                dp(10),
                dp(15),
                dp(10)
        );

        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CARD);
        background.setCornerRadius(dp(11));
        background.setStroke(
                dp(1),
                notification.is_read ? COLOR_BORDER : COLOR_UNREAD
        );

        card.setBackground(background);
        card.setElevation(dp(1));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        // 카드 사이 간격 축소
        cardParams.setMargins(
                dp(18),
                dp(4),
                dp(18),
                dp(4)
        );

        card.setLayoutParams(cardParams);

        // 상단: 알림 종류와 NEW
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView typeText = new TextView(this);
        typeText.setText(getNotificationTypeTitle(notification.noti_type));
        typeText.setTextSize(11);
        typeText.setTextColor(COLOR_SUB_TEXT);
        typeText.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);

        topRow.addView(
                typeText,
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1
                )
        );

        if (!notification.is_read) {

            TextView unreadText = new TextView(this);
            unreadText.setText("NEW");
            unreadText.setTextSize(9);
            unreadText.setTextColor(Color.WHITE);
            unreadText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            unreadText.setGravity(Gravity.CENTER);

            unreadText.setPadding(
                    dp(6),
                    dp(2),
                    dp(6),
                    dp(2)
            );

            GradientDrawable unreadBackground = new GradientDrawable();
            unreadBackground.setColor(COLOR_UNREAD);
            unreadBackground.setCornerRadius(dp(10));
            unreadText.setBackground(unreadBackground);

            topRow.addView(unreadText);
        }

        card.addView(topRow);

        // 제목
        TextView titleText = new TextView(this);

        String title = notification.title;

        if (title == null || title.trim().isEmpty()) {
            title = getDefaultNotificationTitle(notification.noti_type);
        }

        titleText.setText(title);
        titleText.setTextSize(14);
        titleText.setTextColor(COLOR_TEXT);
        titleText.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        titleText.setMaxLines(2);

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        titleParams.topMargin = dp(4);
        card.addView(titleText, titleParams);

        // 내용
        if (notification.body != null &&
                !notification.body.trim().isEmpty()) {

            TextView bodyText = new TextView(this);
            bodyText.setText(notification.body);
            bodyText.setTextSize(12);
            bodyText.setTextColor(COLOR_SUB_TEXT);
            bodyText.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
            bodyText.setMaxLines(2);
            bodyText.setLineSpacing(0, 1f);

            LinearLayout.LayoutParams bodyParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            bodyParams.topMargin = dp(2);
            card.addView(bodyText, bodyParams);
        }

        // 생성 시간
        TextView timeText = new TextView(this);
        timeText.setText(formatDate(notification.created_at));
        timeText.setTextSize(10);
        timeText.setTextColor(COLOR_SUB_TEXT);
        timeText.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);

        LinearLayout.LayoutParams timeParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        timeParams.topMargin = dp(4);
        card.addView(timeText, timeParams);

        // 알림 클릭
        card.setOnClickListener(v ->
                onNotificationClick(notification)
        );

        notificationCardsContainer.addView(card);
    }

    /**
     * 알림 클릭 처리
     */
    private void onNotificationClick(Notification notification) {

        if (notification == null) {
            return;
        }

        // 읽지 않은 알림이면 읽음 처리
        if (!notification.is_read &&
                notification.noti_id != null &&
                !notification.noti_id.isEmpty()) {

            notificationRepository.markRead(
                    currentUid,
                    notification.noti_id
            ).addOnFailureListener(e ->
                    Toast.makeText(
                            this,
                            "읽음 처리에 실패했습니다.",
                            Toast.LENGTH_SHORT
                    ).show()
            );
        }

        // 가입 요청은 가입 요청 관리 화면으로 이동
        if ("JOIN_REQUEST".equals(notification.noti_type)) {

            Intent intent = new Intent(
                    TeacherNotificationActivity.this,
                    JoinRequestActivity.class
            );

            startActivity(intent);
        }

        // 하원 담당자 변경은 읽음 처리만 수행
        else if ("PICKUP_GUARDIAN_CHANGED".equals(
                notification.noti_type
        )) {
            // 별도 상세 화면 이동 없음
        }
    }

    /**
     * 알림 종류별 표시 문구
     */
    private String getNotificationTypeTitle(String type) {

        if ("JOIN_REQUEST".equals(type)) {
            return "가입 요청";
        }

        if ("PICKUP_GUARDIAN_CHANGED".equals(type)) {
            return "하원 담당자 변경";
        }

        return "알림";
    }

    /**
     * 기본 알림 제목
     */
    private String getDefaultNotificationTitle(String type) {

        if ("JOIN_REQUEST".equals(type)) {
            return "새로운 가입 요청이 있습니다.";
        }

        if ("PICKUP_GUARDIAN_CHANGED".equals(type)) {
            return "하원 담당자가 변경되었습니다.";
        }

        return "새로운 알림이 있습니다.";
    }

    /**
     * 알림 생성 시간 표시
     */
    private String formatDate(Timestamp timestamp) {

        if (timestamp == null) {
            return "";
        }

        Date date = timestamp.toDate();

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        "yyyy.MM.dd HH:mm",
                        Locale.KOREA
                );

        return formatter.format(date);
    }

    /**
     * 알림이 없을 때 표시
     */
    private void showEmptyNotification() {

        notificationCardsContainer.removeAllViews();
        notificationCardsContainer.setVisibility(View.GONE);

        textNotificationEmpty.setVisibility(View.VISIBLE);
        textNotificationEmpty.setText("아직 도착한 알림이 없어요.");
    }

    private int dp(float value) {
        return (int) (
                value * getResources()
                        .getDisplayMetrics()
                        .density + 0.5f
        );
    }
}
