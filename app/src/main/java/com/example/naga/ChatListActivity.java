package com.example.naga;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.util.Log;
import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.common.model.ChatRoom;
import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.user.UserRepository;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import android.widget.ImageView;

public class ChatListActivity extends AppCompatActivity {

    private final List<ChatRoom> rooms = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private final Set<String> loadingNames = new HashSet<>();
    private final UserRepository users = new UserRepository();
    private ChatRepository repository;
    private ListenerRegistration registration;
    private String uid;
    private int generation;
    private boolean started;

    private RecyclerView chatRecycler;
    private TextView emptyText;
    private ChatPreviewAdapter chatAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat_list);

        // 기존 시스템 바 여백 처리
        BottomTabNavigator.applySystemBars(
                findViewById(R.id.chat_root)
        );

        // 기존 공통 TabBar
        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.CHAT
        );

        chatRecycler = findViewById(
                R.id.recycler_chat_list
        );

        emptyText = findViewById(
                R.id.text_chat_empty
        );

        chatRecycler.setLayoutManager(
                new LinearLayoutManager(this)
        );

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        repository = new ChatRepository(db, new FirestoreNotificationSender(db));
        chatAdapter = new ChatPreviewAdapter(rooms);
        chatRecycler.setAdapter(chatAdapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        int current = ++generation;
        uid = users.getCurrentUserId();
        rooms.clear();
        names.clear();
        loadingNames.clear();
        showStatus("채팅 목록을 불러오는 중입니다.");
        if (uid == null) {
            showStatus("로그인이 필요합니다.");
            return;
        }
        final String owner = uid;
        registration = repository.listenMyRooms(owner, new DataListener<List<ChatRoom>>() {
            @Override public void onChanged(List<ChatRoom> value) {
                if (!isCurrent(current, owner)) return;
                rooms.clear();
                for (ChatRoom room : value) {
                    if (room != null && room.room_id != null && room.otherUid(owner) != null
                            && room.last_msg_id != null) rooms.add(room);
                }
                render();
                for (ChatRoom room : rooms) loadName(room.otherUid(owner), current, owner);
            }
            @Override public void onError(Exception e) {
                if (!isCurrent(current, owner)) return;
                Log.e("ParentChatList", "채팅 목록 조회 실패", e);
                rooms.clear();
                showStatus("채팅 목록을 불러오지 못했습니다.");
            }
        });
    }

    private boolean isCurrent(int current, String owner) {
        return started && current == generation && owner.equals(users.getCurrentUserId());
    }

    private void loadName(String other, int current, String owner) {
        if (names.containsKey(other) || !loadingNames.add(other)) return;
        users.getUser(other).addOnSuccessListener(user -> {
            if (!isCurrent(current, owner)) return;
            loadingNames.remove(other);
            names.put(other, user == null || user.name == null || user.name.trim().isEmpty() ? "보호자" : user.name);
            chatAdapter.notifyDataSetChanged();
        }).addOnFailureListener(e -> {
            if (!isCurrent(current, owner)) return;
            loadingNames.remove(other);
            Log.w("ParentChatList", "상대 보호자 정보 조회 실패", e);
        });
    }

    private void showStatus(String message) {
        chatRecycler.setVisibility(View.GONE);
        emptyText.setVisibility(View.VISIBLE);
        emptyText.setText(message);
        chatAdapter.notifyDataSetChanged();
    }

    private void render() {
        if (rooms.isEmpty()) {
            showStatus("채팅 기록이 없습니다.");
            return;
        }
        emptyText.setVisibility(View.GONE);
        chatRecycler.setVisibility(View.VISIBLE);
        chatAdapter.notifyDataSetChanged();
    }

    @Override protected void onStop() {
        started = false;
        generation++;
        if (registration != null) registration.remove();
        registration = null;
        super.onStop();
    }

    private String formatTime(ChatRoom room) {
        if (room.last_msg_at == null) return "";
        SimpleDateFormat date = new SimpleDateFormat("yyyy.MM.dd", Locale.KOREA);
        date.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        if (!date.format(room.last_msg_at.toDate()).equals(date.format(new java.util.Date()))) {
            return date.format(room.last_msg_at.toDate());
        }
        SimpleDateFormat time = new SimpleDateFormat("a h:mm", Locale.KOREA);
        time.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return time.format(room.last_msg_at.toDate());
    }

    // 채팅 목록 표시용 Adapter
    private class ChatPreviewAdapter
            extends RecyclerView.Adapter<
            ChatPreviewAdapter.PreviewViewHolder> {

        private final List<ChatRoom> rooms;

        ChatPreviewAdapter(List<ChatRoom> rooms) {
            this.rooms = rooms;
        }

        @NonNull
        @Override
        public PreviewViewHolder onCreateViewHolder(
                @NonNull ViewGroup parent,
                int viewType
        ) {

            View view = LayoutInflater
                    .from(parent.getContext())
                    .inflate(
                            R.layout.item_chat_list,
                            parent,
                            false
                    );

            return new PreviewViewHolder(view);
        }

        @Override
        public void onBindViewHolder(
                @NonNull PreviewViewHolder holder,
                int position
        ) {

            ChatRoom room = rooms.get(position);
            String name = names.get(room.otherUid(uid));
            if (name == null) name = "보호자";
            ProfileAvatar.bind(holder.avatarPhoto, holder.avatar,
                    room.otherUid(uid), ProfileAvatar.initialOf(name));
            holder.name.setText(name);
            holder.preview.setText(room.last_msg == null ? "" : room.last_msg);
            holder.time.setText(formatTime(room));
            // 방 데이터에는 도우미 여부나 정확한 미읽음 개수가 없다.
            holder.helperBadge.setVisibility(View.GONE);
            holder.unread.setText("N");
            holder.unread.setContentDescription("읽지 않은 메시지 있음");
            holder.unread.setVisibility(room.hasUnreadFor(uid) ? View.VISIBLE : View.GONE);

            // 마지막 항목의 아래 구분선 숨김
            holder.divider.setVisibility(
                    position == rooms.size() - 1
                            ? View.GONE
                            : View.VISIBLE
            );

            // 채팅 선택 → 해당 채팅방 열기
            holder.card.setOnClickListener(v -> {

                Intent intent = new Intent(
                        ChatListActivity.this,
                        ChatRoomActivity.class
                );

                intent.putExtra(
                        ChatRoomActivity.EXTRA_ROOM_ID,
                        room.room_id
                );

                startActivity(intent);
            });
        }

        @Override
        public int getItemCount() {
            return rooms.size();
        }

        class PreviewViewHolder
                extends RecyclerView.ViewHolder {

            View card;
            View divider;

            ImageView avatarPhoto;

            TextView avatar;
            TextView name;
            TextView preview;
            TextView time;
            TextView unread;
            TextView helperBadge;

            PreviewViewHolder(@NonNull View itemView) {
                super(itemView);

                card = itemView.findViewById(
                        R.id.chat_item_root
                );

                divider = itemView.findViewById(
                        R.id.chat_item_divider
                );

                avatar = itemView.findViewById(
                        R.id.chat_item_avatar
                );

                avatarPhoto = itemView.findViewById(
                        R.id.chat_item_avatar_photo
                );

                name = itemView.findViewById(
                        R.id.chat_item_name
                );

                preview = itemView.findViewById(
                        R.id.chat_item_preview
                );

                time = itemView.findViewById(
                        R.id.chat_item_time
                );

                unread = itemView.findViewById(
                        R.id.chat_item_unread
                );

                helperBadge = itemView.findViewById(
                        R.id.chat_item_helper_badge
                );
            }
        }
    }
}


