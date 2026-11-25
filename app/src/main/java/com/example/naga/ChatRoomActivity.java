package com.example.naga;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class ChatRoomActivity extends AppCompatActivity {

    // 채팅 목록에서 전달받는 채팅방 ID
    public static final String EXTRA_ROOM_ID = "extra_room_id";

    private LinearLayout messageContainer;
    private ScrollView messageScroll;
    private EditText messageInput;

    private String roomId;
    private ChatDemoStore.Room room;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat_room);

        // 상태바와 키보드 영역 여백 처리
        View root = findViewById(R.id.chat_room_root);

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {

            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
            );

            Insets ime = insets.getInsets(
                    WindowInsetsCompat.Type.ime()
            );

            view.setPadding(
                    bars.left,
                    bars.top,
                    bars.right,
                    Math.max(bars.bottom, ime.bottom)
            );

            return insets;
        });

        // 채팅 목록에서 전달한 채팅방 ID
        roomId = getIntent().getStringExtra(EXTRA_ROOM_ID);

        // 임시 데이터에서 해당 채팅방 찾기
        room = ChatDemoStore.getRoom(roomId);

        if (room == null) {
            finish();
            return;
        }

        messageContainer = findViewById(
                R.id.chat_messages_container
        );

        messageScroll = findViewById(
                R.id.scroll_chat_messages
        );

        messageInput = findViewById(
                R.id.edit_chat_message
        );

        // 상단 상대방 정보
        TextView avatar = findViewById(
                R.id.text_chat_room_avatar
        );

        TextView name = findViewById(
                R.id.text_chat_room_name
        );

        TextView subtitle = findViewById(
                R.id.text_chat_room_subtitle
        );

        avatar.setText(room.initial);
        name.setText(room.name);
        subtitle.setText(room.subtitle);

        // 뒤로가기
        findViewById(R.id.btn_chat_room_back)
                .setOnClickListener(v -> finish());

        // 전송 버튼
        findViewById(R.id.btn_chat_send)
                .setOnClickListener(v -> sendCurrentMessage());

        // 키보드의 전송 버튼
        messageInput.setOnEditorActionListener(
                (v, actionId, event) -> {

                    if (actionId == EditorInfo.IME_ACTION_SEND) {
                        sendCurrentMessage();
                        return true;
                    }

                    return false;
                }
        );

        // 채팅방 진입 시 읽지 않은 메시지 초기화
        ChatDemoStore.markRead(roomId);

        // 채팅 메시지 표시
        renderMessages();
    }

    // 입력한 메시지 전송
    private void sendCurrentMessage() {

        String text = messageInput
                .getText()
                .toString()
                .trim();

        // 빈 메시지는 전송하지 않음
        if (text.isEmpty()) {
            return;
        }

        // 테스트 저장소에 메시지 추가
        ChatDemoStore.sendMessage(roomId, text);

        // 입력창 비우기
        messageInput.setText("");

        // 화면에 새 메시지 표시
        renderMessages();
    }

    // 채팅 메시지 전체 표시
    private void renderMessages() {

        messageContainer.removeAllViews();

        for (ChatDemoStore.Message message
                : ChatDemoStore.getMessages(roomId)) {

            switch (message.type) {

                case ChatDemoStore.DATE:
                    addCenterMessage(
                            message.text,
                            "#F3EAD5",
                            "#988C70"
                    );
                    break;

                case ChatDemoStore.SYSTEM_ACCEPT:
                    addCenterMessage(
                            message.text,
                            "#E8DFFF",
                            "#8069CB"
                    );
                    break;

                case ChatDemoStore.SYSTEM_DEPARTURE:
                    addCenterMessage(
                            message.text,
                            "#DDF1D7",
                            "#438A4D"
                    );
                    break;

                case ChatDemoStore.RECEIVED:
                case ChatDemoStore.SENT:
                    addChatBubble(message);
                    break;
            }
        }

        // 마지막 메시지가 보이도록 아래로 이동
        messageScroll.post(() ->
                messageScroll.fullScroll(View.FOCUS_DOWN)
        );
    }

    // 날짜 및 시스템 메시지 표시
    private void addCenterMessage(
            String text,
            String backgroundColor,
            String textColor
    ) {

        TextView label = new TextView(this);

        label.setText(text);
        label.setTextSize(10);
        label.setTextColor(Color.parseColor(textColor));
        label.setGravity(Gravity.CENTER);

        label.setPadding(
                dp(12),
                dp(6),
                dp(12),
                dp(6)
        );

        label.setBackground(
                roundedBackground(
                        Color.parseColor(backgroundColor),
                        16
                )
        );

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.topMargin = dp(12);
        params.bottomMargin = dp(4);

        messageContainer.addView(label, params);
    }

    // 일반 메시지 말풍선
    private void addChatBubble(ChatDemoStore.Message message) {

        boolean isMine =
                message.type == ChatDemoStore.SENT;

        LinearLayout row = new LinearLayout(this);

        row.setOrientation(LinearLayout.HORIZONTAL);

        row.setGravity(
                isMine
                        ? Gravity.RIGHT | Gravity.BOTTOM
                        : Gravity.LEFT | Gravity.BOTTOM
        );

        LinearLayout.LayoutParams rowParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        rowParams.topMargin = dp(9);

        // 상대방 메시지에만 프로필 표시
        if (!isMine) {

            TextView avatar = new TextView(this);

            avatar.setText(room.initial);
            avatar.setTextSize(12);
            avatar.setTextColor(Color.parseColor("#93674F"));
            avatar.setGravity(Gravity.CENTER);

            avatar.setBackground(
                    circleBackground("#F0D7C7")
            );

            LinearLayout.LayoutParams avatarParams =
                    new LinearLayout.LayoutParams(
                            dp(28),
                            dp(28)
                    );

            avatarParams.rightMargin = dp(6);

            row.addView(avatar, avatarParams);
        }

        // 메시지 말풍선
        TextView bubble = new TextView(this);

        bubble.setText(message.text);
        bubble.setTextSize(13);
        bubble.setTextColor(Color.parseColor("#252525"));

        bubble.setPadding(
                dp(12),
                dp(9),
                dp(12),
                dp(9)
        );

        // 화면 너비를 넘어가지 않도록 제한
        int screenWidth = getResources()
                .getDisplayMetrics()
                .widthPixels;

        bubble.setMaxWidth(
                Math.max(
                        dp(120),
                        Math.min(
                                dp(220),
                                screenWidth - dp(
                                        isMine ? 110 : 150
                                )
                        )
                )
        );

        // 내 메시지는 노란색 / 상대는 흰색
        bubble.setBackground(
                roundedBackground(
                        Color.parseColor(
                                isMine ? "#FFC43B" : "#FFFFFF"
                        ),
                        13
                )
        );

        // 메시지 시간
        TextView time = new TextView(this);

        time.setText(message.time);
        time.setTextSize(9);
        time.setTextColor(Color.parseColor("#AAAAAA"));
        time.setGravity(Gravity.BOTTOM);

        time.setPadding(0, 0, 0, dp(2));

        if (isMine) {

            // 내 메시지: 시간 → 노란 말풍선
            LinearLayout.LayoutParams timeParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            timeParams.rightMargin = dp(6);

            row.addView(time, timeParams);
            row.addView(bubble);

        } else {

            // 상대 메시지: 프로필 → 흰 말풍선 → 시간
            row.addView(bubble);

            LinearLayout.LayoutParams timeParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            timeParams.leftMargin = dp(6);

            row.addView(time, timeParams);
        }

        messageContainer.addView(row, rowParams);
    }

    // 둥근 사각형 배경
    private GradientDrawable roundedBackground(
            int color,
            int radiusDp
    ) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));

        return drawable;
    }

    // 원형 배경
    private GradientDrawable circleBackground(String color) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(Color.parseColor(color));

        return drawable;
    }

    // dp → 픽셀 변환
    private int dp(float value) {

        return Math.round(
                value * getResources()
                        .getDisplayMetrics().density
        );
    }
}
