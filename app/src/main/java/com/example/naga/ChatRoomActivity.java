package com.example.naga;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChatMessage;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.user.UserRepository;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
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
import android.widget.FrameLayout;
import android.widget.ImageView;

public class ChatRoomActivity extends AppCompatActivity {

    // 채팅 목록에서 전달받는 채팅방 ID
    public static final String EXTRA_ROOM_ID = "extra_room_id";

    private LinearLayout messageContainer;
    private ScrollView messageScroll;
    private EditText messageInput;

    private String roomId;
    private ChatRoom room;
    private final UserRepository users = new UserRepository();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private ChatRepository repository;
    private ListenerRegistration roomRegistration, messageRegistration;
    private final List<ChatMessage> messages = new ArrayList<>();
    private String uid, myName, otherUid, otherName = "보호자", marking;
    private boolean started, sending, messagesLoaded;
    private int generation;
    private View sendButton;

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

        if (roomId == null || roomId.trim().isEmpty() || roomId.contains("/")) {
            Toast.makeText(this, "채팅방 정보가 없습니다.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        repository = new ChatRepository(db, new FirestoreNotificationSender(db));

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

        avatar.setText("?");
        name.setText("채팅");
        subtitle.setText("채팅방 정보를 불러오는 중입니다.");
        sendButton = findViewById(R.id.btn_chat_send);
        updateComposer();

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

    }

    @Override protected void onStart() {
        super.onStart();
        if (repository == null) return;
        started = true;
        int current = ++generation;
        uid = users.getCurrentUserId();
        room = null;
        myName = null;
        otherUid = null;
        otherName = "보호자";
        marking = null;
        messagesLoaded = false;
        messages.clear();
        messageContainer.removeAllViews();
        updateComposer();
        if (uid == null) { fail("로그인이 필요합니다.", null); return; }
        final String owner = uid;
        users.getUser(owner).addOnSuccessListener(user -> {
            if (!isCurrent(current, owner)) return;
            myName = user == null || user.name == null || user.name.trim().isEmpty() ? "보호자" : user.name;
            updateComposer();
        }).addOnFailureListener(e -> { if (isCurrent(current, owner)) fail("내 정보를 불러오지 못했습니다.", e); });
        roomRegistration = FirestorePaths.chatRoom(db, roomId).addSnapshotListener((snap, e) -> {
            if (!isCurrent(current, owner)) return;
            if (e != null || snap == null || !snap.exists()) {
                room = null;
                if (messageRegistration != null) messageRegistration.remove();
                messageRegistration = null;
                messages.clear();
                messagesLoaded = false;
                messageContainer.removeAllViews();
                fail("채팅방을 불러올 수 없습니다.", e);
                return;
            }
            ChatRoom value = snap.toObject(ChatRoom.class);
            if (value == null || value.otherUid(owner) == null) {
                room = null;
                fail("참여 중인 채팅방이 아닙니다.", null);
                finish();
                return;
            }
            room = value;
            room.room_id = snap.getId();
            if (otherUid == null) {
                otherUid = room.otherUid(owner);
                updateHeader();
                users.getUser(otherUid).addOnSuccessListener(user -> {
                    if (!isCurrent(current, owner)) return;
                    otherName = user == null || user.name == null || user.name.trim().isEmpty() ? "보호자" : user.name;
                    updateHeader();
                    renderMessages(false);
                }).addOnFailureListener(err -> {
                    if (isCurrent(current, owner)) Log.w("ParentChatRoom", "상대 이름 조회 실패", err);
                });
            }
            if (messageRegistration == null) {
                messageRegistration = repository.listenMessages(roomId, new DataListener<List<ChatMessage>>() {
                    @Override public void onChanged(List<ChatMessage> value) {
                        if (!isCurrent(current, owner)) return;
                        boolean initial = !messagesLoaded;
                        messagesLoaded = true;
                        messages.clear();
                        messages.addAll(value);
                        renderMessages(initial || nearBottom());
                        updateComposer();
                    }
                    @Override public void onError(Exception err) {
                        if (!isCurrent(current, owner)) return;
                        messagesLoaded = false;
                        fail("메시지를 불러오지 못했습니다.", err);
                    }
                });
            }
            updateComposer();
            maybeMarkRead();
        });
        messageScroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> maybeMarkRead());
    }

    private boolean isCurrent(int current, String owner) {
        return started && generation == current && owner.equals(users.getCurrentUserId());
    }

    @Override protected void onStop() {
        started = false;
        generation++;
        if (roomRegistration != null) roomRegistration.remove();
        if (messageRegistration != null) messageRegistration.remove();
        roomRegistration = null;
        messageRegistration = null;
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) maybeMarkRead();
    }

    private void updateHeader() {
        ProfileAvatar.bind(
                findViewById(R.id.text_chat_room_avatar_photo),
                findViewById(R.id.text_chat_room_avatar),
                otherUid,
                initial());
        ((TextView)findViewById(R.id.text_chat_room_name)).setText(otherName);
        ((TextView)findViewById(R.id.text_chat_room_subtitle)).setText("보호자 채팅");
    }

    private String initial() { return otherName.substring(0, otherName.offsetByCodePoints(0, 1)); }

    private void updateComposer() {
        if (sendButton == null) return;
        boolean enabled = started && room != null && myName != null && messagesLoaded && !sending;
        sendButton.setEnabled(enabled);
        sendButton.setAlpha(enabled ? 1f : 0.5f);
        messageInput.setEnabled(enabled);
    }

    private void fail(String message, Exception e) {
        if (e != null) Log.e("ParentChatRoom", message, e);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        updateComposer();
    }

    private void sendCurrentMessage() {
        if (!started || room == null || myName == null || !messagesLoaded || sending
                || !uid.equals(users.getCurrentUserId())) return;
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) return;
        sending = true;
        updateComposer();
        String owner = uid;
        repository.sendText(room, owner, myName, text).addOnCompleteListener(task -> {
            sending = false;
            if (isFinishing() || isDestroyed() || !owner.equals(users.getCurrentUserId())) return;
            if (task.isSuccessful()) {
                if (messageInput.getText().toString().trim().equals(text)) messageInput.setText("");
                if (started) messageScroll.post(() -> messageScroll.fullScroll(View.FOCUS_DOWN));
            } else {
                fail("메시지 전송에 실패했습니다. 다시 시도해 주세요.", task.getException());
            }
            updateComposer();
        });
    }

    private boolean nearBottom() {
        return messageScroll != null && !messageScroll.canScrollVertically(1);
    }

    private void maybeMarkRead() {
        if (!started || !hasWindowFocus() || room == null || !messagesLoaded || messages.isEmpty()
                || !nearBottom() || marking != null || !uid.equals(users.getCurrentUserId())) return;
        String last = messages.get(messages.size() - 1).msg_id;
        if (last == null || !last.equals(room.last_msg_id) || !room.hasUnreadFor(uid)) return;
        final int current = generation;
        final String owner = uid;
        marking = last;
        repository.markRead(roomId, owner, last).addOnCompleteListener(task -> {
            if (!isCurrent(current, owner)) return;
            marking = null;
            if (task.isSuccessful()) {
                if (room != null && room.last_read != null) room.last_read.put(owner, last);
                maybeMarkRead();
            } else Log.e("ParentChatRoom", "읽음 처리 실패", task.getException());
        });
    }

    private static String format(Timestamp timestamp, String pattern) {
        if (timestamp == null) return "";
        SimpleDateFormat formatter = new SimpleDateFormat(pattern, Locale.KOREA);
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return formatter.format(timestamp.toDate());
    }

    private void renderMessages(boolean scrollBottom) {
        int oldScroll = messageScroll.getScrollY();
        messageContainer.removeAllViews();
        String previousDate = "";
        if (messagesLoaded && messages.isEmpty()) addCenterMessage("아직 메시지가 없습니다.", "#F3EAD5", "#988C70");
        for (ChatMessage message : messages) {
            String date = format(message.created_at, "yyyy년 M월 d일");
            if (!date.isEmpty() && !date.equals(previousDate)) {
                addCenterMessage(date, "#F3EAD5", "#988C70");
                previousDate = date;
            }
            if ("SYSTEM".equals(message.msg_type)) {
                addCenterMessage(message.content == null ? "" : message.content, "#E8DFFF", "#8069CB");
            } else {
                addChatBubble(message);
            }
        }
        messageScroll.post(() -> {
            if (!started) return;
            if (scrollBottom) messageScroll.fullScroll(View.FOCUS_DOWN);
            else messageScroll.scrollTo(0, oldScroll);
            maybeMarkRead();
        });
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
    private void addChatBubble(ChatMessage message) {

        boolean isMine =
                uid.equals(message.sender_id);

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
        // 상대방 메시지에만 프로필 표시 (이니셜 위에 사진 겹침)
        if (!isMine) {

            FrameLayout avatarBox = new FrameLayout(this);

            TextView avatar = new TextView(this);
            avatar.setTextSize(12);
            avatar.setTextColor(Color.parseColor("#93674F"));
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(circleBackground("#F0D7C7"));

            ImageView avatarPhoto = new ImageView(this);
            avatarPhoto.setContentDescription("상대방 프로필 사진");

            avatarBox.addView(avatar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            avatarBox.addView(avatarPhoto, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));

            ProfileAvatar.bind(avatarPhoto, avatar, otherUid, initial());

            LinearLayout.LayoutParams avatarParams =
                    new LinearLayout.LayoutParams(dp(28), dp(28));
            avatarParams.rightMargin = dp(6);

            row.addView(avatarBox, avatarParams);
        }

        // 메시지 말풍선
        TextView bubble = new TextView(this);

        bubble.setText("IMAGE".equals(message.msg_type) ? "[이미지 메시지]" : message.content);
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

        time.setText(format(message.created_at, "a h:mm"));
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
