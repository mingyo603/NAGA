package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.data.common.model.Notification;
import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.noti.NotificationRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class NotificationActivity extends AppCompatActivity {
    private static final String TAG = "ParentNotification";
    private LinearLayout cardContainer;
    private TextView emptyText;
    private NotificationRepository repository;
    private ListenerRegistration registration;
    private String uid;
    private boolean started;
    private int generation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_notification);
        BottomTabNavigator.applySystemBars(findViewById(R.id.notification_root));
        cardContainer = findViewById(R.id.notification_cards_container);
        emptyText = findViewById(R.id.text_notification_empty);
        findViewById(R.id.btn_notification_back).setOnClickListener(v -> finish());
        repository = new NotificationRepository(FirebaseFirestore.getInstance());
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        final int current = ++generation;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            showState("로그인이 필요합니다.");
            return;
        }
        uid = user.getUid();
        final String owner = uid;
        showState("알림을 불러오는 중입니다.");
        registration = repository.listenNotifications(owner, new DataListener<List<Notification>>() {
            @Override
            public void onChanged(List<Notification> value) {
                if (isCurrent(current, owner)) renderNotifications(value);
            }

            @Override
            public void onError(Exception e) {
                if (!isCurrent(current, owner)) return;
                Log.e(TAG, "알림 조회 실패", e);
                showState("알림을 불러오지 못했습니다.");
            }
        });
    }

    @Override
    protected void onStop() {
        started = false;
        generation++;
        if (registration != null) {
            registration.remove();
            registration = null;
        }
        super.onStop();
    }

    private boolean isCurrent(int current, String owner) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return started && generation == current && user != null && owner.equals(user.getUid());
    }

    private void showState(String message) {
        cardContainer.removeAllViews();
        emptyText.setText(message);
        emptyText.setVisibility(View.VISIBLE);
    }

    private void renderNotifications(List<Notification> notices) {
        cardContainer.removeAllViews();
        if (notices == null || notices.isEmpty()) {
            showState("알림 내역이 없습니다.");
            return;
        }
        emptyText.setVisibility(View.GONE);
        SimpleDateFormat format = new SimpleDateFormat("yyyy. M. d. E HH:mm", Locale.KOREAN);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        for (Notification notice : notices) {
            if (notice == null) continue;
            View card = getLayoutInflater().inflate(R.layout.item_notification_card, cardContainer, false);
            TextView date = card.findViewById(R.id.text_notification_date);
            TextView title = card.findViewById(R.id.text_notification_title);
            TextView message = card.findViewById(R.id.text_notification_message);
            View line = card.findViewById(R.id.notification_status_line);
            String dateLabel = notice.created_at == null ? "시간 확인 중" : format.format(notice.created_at.toDate());
            date.setText(dateLabel + (notice.is_read ? " · 읽음" : " · 새 알림"));
            title.setText(titleOf(notice));
            title.setTypeface(Typeface.DEFAULT, notice.is_read ? Typeface.NORMAL : Typeface.BOLD);
            message.setText(notice.body);
            message.setVisibility(blank(notice.body) ? View.GONE : View.VISIBLE);
            line.setBackgroundColor(Color.parseColor(notice.is_read ? "#C9BEA7" :
                    "PICKUP_CANCELED".equals(notice.noti_type) ? "#FF5964" : "#FFAD00"));
            card.setOnClickListener(v -> openNotice(notice));
            cardContainer.addView(card);
        }
        if (cardContainer.getChildCount() == 0) showState("알림 내역이 없습니다.");
    }

    private void openNotice(Notification notice) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (!started || user == null || !user.getUid().equals(uid)) return;
        final String owner = uid;
        final int current = generation;
        if (!notice.is_read && !blank(notice.noti_id)) {
            repository.markRead(owner, notice.noti_id).addOnFailureListener(e -> {
                Log.e(TAG, "알림 읽음 처리 실패", e);
                if (isCurrent(current, owner)) {
                    Toast.makeText(this, "읽음 처리에 실패했습니다.", Toast.LENGTH_SHORT).show();
                }
            });
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(titleOf(notice))
                .setMessage(blank(notice.body) ? "상세 내용이 없습니다." : notice.body);
        // 받은 요청 탭은 기존 Activity가 제공하는 이동 계약을 사용한다.
        // 특정 하원/채팅방으로의 이동은 각 화면 연동 후 별도로 연결한다.
        if ("PICKUP_REQUEST".equals(notice.noti_type) && "PICKUP".equals(notice.ref_type)) {
            dialog.setNegativeButton("닫기", null);
            dialog.setPositiveButton("받은 요청 보기", (d, which) -> {
                if (!isCurrent(current, owner)) return;
                Intent intent = new Intent(this, PickupActivity.class);
                intent.putExtra(PickupActivity.EXTRA_OPEN_RECEIVED, true);
                startActivity(intent);
            });
        } else {
            dialog.setPositiveButton("확인", null);
        }
        dialog.show();
    }

    private static String titleOf(Notification notice) {
        return blank(notice.title) ? "알림" : notice.title;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
