package com.example.naga;


import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ReceivedRequestAdapter
        extends RecyclerView.Adapter<ReceivedRequestAdapter.RequestViewHolder> {

    // 받은 요청 목록
    private final List<ReceivedRequest> requestList;

    // 펼쳐진 요청의 ID를 각각 저장
    private final Set<String> expandedRequestIds = new HashSet<>();

    // 수락 버튼 클릭 이벤트
    public interface OnAcceptClickListener {
        void onAccept(ReceivedRequest request);
    }

    private final OnAcceptClickListener acceptClickListener;

    public ReceivedRequestAdapter(
            List<ReceivedRequest> requestList,
            OnAcceptClickListener acceptClickListener
    ) {
        this.requestList = requestList;
        this.acceptClickListener = acceptClickListener;
    }

    // 카드 XML을 불러오기
    @NonNull
    @Override
    public RequestViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_received_request, parent, false);

        return new RequestViewHolder(view);
    }

    // 각 카드에 해당 요청 데이터 넣기
    @Override
    public void onBindViewHolder(
            @NonNull RequestViewHolder holder,
            int position
    ) {
        ReceivedRequest request = requestList.get(position);

        // 접힌 카드 정보
        holder.avatarCompact.setText(request.guardianInitial);
        holder.nameCompact.setText(request.guardianName);
        holder.dateCompact.setText(request.pickupDateTime);

        // 펼친 카드 정보
        holder.avatarExpanded.setText(request.guardianInitial);
        holder.nameExpanded.setText(request.guardianName);
        holder.distance.setText(request.distanceText);

        holder.childAvatar.setText(request.childInitial);
        holder.childName.setText(request.childName);

        holder.pickupDateTime.setText(request.pickupDateTime);
        holder.pickupLocation.setText(request.pickupLocation);
        holder.requestMessage.setText(request.requestMessage);
        holder.expiry.setText(request.expiryText);

        // 새 요청 표시
        holder.newBadge.setVisibility(
                request.isNew ? View.VISIBLE : View.GONE
        );

        // 이 카드의 펼침 상태 확인
        boolean isExpanded = expandedRequestIds.contains(request.id);

        holder.compactLayout.setVisibility(
                isExpanded ? View.GONE : View.VISIBLE
        );

        holder.expandedLayout.setVisibility(
                isExpanded ? View.VISIBLE : View.GONE
        );

        // 카드를 누르면 이 카드만 펼치거나 접기
        holder.card.setOnClickListener(v -> {

            int currentPosition = holder.getBindingAdapterPosition();

            if (currentPosition == RecyclerView.NO_POSITION) {
                return;
            }

            String requestId = requestList.get(currentPosition).id;

            if (expandedRequestIds.contains(requestId)) {
                expandedRequestIds.remove(requestId);
            } else {
                expandedRequestIds.add(requestId);
            }

            notifyItemChanged(currentPosition);
        });

        // 수락 버튼 클릭 (접힌 상태 / 펼친 상태 공통)
        View.OnClickListener acceptListener = v -> {

            int currentPosition = holder.getBindingAdapterPosition();

            if (currentPosition == RecyclerView.NO_POSITION) {
                return;
            }

            if (acceptClickListener != null) {
                acceptClickListener.onAccept(
                        requestList.get(currentPosition)
                );
            }
        };

        holder.acceptCompact.setOnClickListener(acceptListener);
        holder.acceptExpanded.setOnClickListener(acceptListener);
    }

    // 요청 개수만큼 카드 표시
    @Override
    public int getItemCount() {
        return requestList.size();
    }

    // XML 요소들을 Java 변수와 연결
    public static class RequestViewHolder
            extends RecyclerView.ViewHolder {

        View card;
        View compactLayout;
        View expandedLayout;

        TextView avatarCompact;
        TextView nameCompact;
        TextView dateCompact;

        TextView avatarExpanded;
        TextView nameExpanded;
        TextView distance;

        TextView childAvatar;
        TextView childName;

        TextView pickupDateTime;
        TextView pickupLocation;
        TextView requestMessage;
        TextView expiry;
        TextView newBadge;

        TextView acceptCompact;
        TextView acceptExpanded;

        public RequestViewHolder(@NonNull View itemView) {
            super(itemView);

            card = itemView.findViewById(R.id.card_received);

            compactLayout = itemView.findViewById(
                    R.id.received_compact
            );

            expandedLayout = itemView.findViewById(
                    R.id.received_expanded
            );

            avatarCompact = itemView.findViewById(
                    R.id.received_avatar_compact
            );

            nameCompact = itemView.findViewById(
                    R.id.received_name_compact
            );

            dateCompact = itemView.findViewById(
                    R.id.received_date_compact
            );

            avatarExpanded = itemView.findViewById(
                    R.id.received_avatar_expanded
            );

            nameExpanded = itemView.findViewById(
                    R.id.received_name_expanded
            );

            distance = itemView.findViewById(
                    R.id.received_distance
            );

            childAvatar = itemView.findViewById(
                    R.id.received_child_avatar
            );

            childName = itemView.findViewById(
                    R.id.received_child_name
            );

            pickupDateTime = itemView.findViewById(
                    R.id.received_pickup_datetime
            );

            pickupLocation = itemView.findViewById(
                    R.id.received_pickup_location
            );

            requestMessage = itemView.findViewById(
                    R.id.received_request_message
            );

            expiry = itemView.findViewById(
                    R.id.received_expiry
            );

            newBadge = itemView.findViewById(
                    R.id.received_new_badge
            );

            acceptCompact = itemView.findViewById(
                    R.id.btn_received_accept_compact
            );

            acceptExpanded = itemView.findViewById(
                    R.id.btn_received_accept_expanded
            );
        }
    }
}