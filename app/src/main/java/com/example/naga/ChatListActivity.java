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

import java.util.List;

public class ChatListActivity extends AppCompatActivity {

    // true: 테스트 채팅 목록 표시
    // false: 채팅 기록 없음 화면 표시
    private static final boolean SHOW_TEST_CHATS = true;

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

        chatAdapter = new ChatPreviewAdapter(
                ChatDemoStore.getRooms()
        );

        chatRecycler.setAdapter(chatAdapter);

        updateChatList();
    }

    // 채팅방에서 돌아왔을 때 목록 갱신
    @Override
    protected void onResume() {
        super.onResume();

        if (chatAdapter != null) {
            updateChatList();
        }
    }

    private void updateChatList() {

        boolean hasChats =
                SHOW_TEST_CHATS
                        && !ChatDemoStore.getRooms().isEmpty();

        chatRecycler.setVisibility(
                hasChats ? View.VISIBLE : View.GONE
        );

        emptyText.setVisibility(
                hasChats ? View.GONE : View.VISIBLE
        );

        chatAdapter.notifyDataSetChanged();
    }

    // 채팅 목록 표시용 Adapter
    private class ChatPreviewAdapter
            extends RecyclerView.Adapter<
            ChatPreviewAdapter.PreviewViewHolder> {

        private final List<ChatDemoStore.Room> rooms;

        ChatPreviewAdapter(List<ChatDemoStore.Room> rooms) {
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

            ChatDemoStore.Room room = rooms.get(position);

            holder.avatar.setText(room.initial);
            holder.name.setText(room.name);
            holder.preview.setText(room.lastMessage);
            holder.time.setText(room.lastTime);

            // 하원 도우미 배지
            holder.helperBadge.setVisibility(
                    room.showHelperBadge
                            ? View.VISIBLE
                            : View.GONE
            );

            // 읽지 않은 메시지 개수
            if (room.unreadCount > 0) {

                holder.unread.setText(
                        String.valueOf(room.unreadCount)
                );

                holder.unread.setVisibility(View.VISIBLE);

            } else {

                holder.unread.setVisibility(View.GONE);
            }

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
                        room.id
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


