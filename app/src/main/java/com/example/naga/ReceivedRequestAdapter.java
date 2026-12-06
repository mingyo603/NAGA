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
        extends RecyclerView.Adapter<
        ReceivedRequestAdapter.RequestViewHolder> {

    private final List<ReceivedRequest> requestList;

    // 펼쳐진 카드 ID
    private final Set<String> expandedRequestIds =
            new HashSet<>();

    private boolean responding;

    public interface OnAcceptClickListener {

        void onAccept(ReceivedRequest request);
    }

    public interface OnRejectClickListener {

        void onReject(ReceivedRequest request);
    }

    private final OnAcceptClickListener
            acceptClickListener;

    private final OnRejectClickListener
            rejectClickListener;

    public ReceivedRequestAdapter(

            List<ReceivedRequest> requestList,

            OnAcceptClickListener acceptClickListener,

            OnRejectClickListener rejectClickListener

    ) {

        this.requestList = requestList;

        this.acceptClickListener =
                acceptClickListener;

        this.rejectClickListener =
                rejectClickListener;
    }

    // 기존 생성자 호환성 유지
    public ReceivedRequestAdapter(

            List<ReceivedRequest> requestList,

            OnAcceptClickListener acceptClickListener

    ) {

        this(
                requestList,
                acceptClickListener,
                null
        );
    }

    public void setResponding(boolean responding) {

        this.responding = responding;
    }

    @NonNull
    @Override
    public RequestViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {

        View view =
                LayoutInflater.from(
                        parent.getContext()
                ).inflate(
                        R.layout.item_received_request,
                        parent,
                        false
                );

        return new RequestViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull RequestViewHolder holder,
            int position
    ) {

        ReceivedRequest request =
                requestList.get(position);

        // 접힌 카드
        holder.avatarCompact.setText(
                request.guardianInitial
        );

        holder.nameCompact.setText(
                request.guardianName
        );

        holder.dateCompact.setText(
                request.pickupDateTime
        );

        // 펼친 카드
        holder.avatarExpanded.setText(
                request.guardianInitial
        );

        holder.nameExpanded.setText(
                request.guardianName
        );

        holder.distance.setText(
                request.distanceText
        );

        holder.childAvatar.setText(
                request.childInitial
        );

        holder.childName.setText(
                request.childName
        );

        holder.pickupDateTime.setText(
                request.pickupDateTime
        );

        holder.pickupLocation.setText(
                request.pickupLocation
        );

        holder.requestMessage.setText(
                request.requestMessage
        );

        holder.expiry.setText(
                request.expiryText
        );

        holder.newBadge.setVisibility(
                request.isNew

                        ? View.VISIBLE

                        : View.GONE
        );

        // 카드 펼침 상태
        boolean isExpanded =
                expandedRequestIds.contains(
                        request.id
                );

        holder.compactLayout.setVisibility(
                isExpanded

                        ? View.GONE

                        : View.VISIBLE
        );

        holder.expandedLayout.setVisibility(
                isExpanded

                        ? View.VISIBLE

                        : View.GONE
        );

        // 카드 클릭 시 펼치기 또는 접기
        holder.card.setOnClickListener(v -> {

            int currentPosition =
                    holder.getBindingAdapterPosition();

            if (currentPosition
                    == RecyclerView.NO_POSITION) {

                return;
            }

            String requestId =
                    requestList.get(
                            currentPosition
                    ).id;

            if (expandedRequestIds.contains(
                    requestId
            )) {

                expandedRequestIds.remove(
                        requestId
                );

            } else {

                expandedRequestIds.add(
                        requestId
                );
            }

            notifyItemChanged(
                    currentPosition
            );
        });

        // 수락 버튼
        View.OnClickListener acceptListener = v -> {

            if (responding) return;

            int currentPosition =
                    holder.getBindingAdapterPosition();

            if (currentPosition
                    == RecyclerView.NO_POSITION) {

                return;
            }

            if (acceptClickListener != null) {

                acceptClickListener.onAccept(
                        requestList.get(
                                currentPosition
                        )
                );
            }
        };

        holder.acceptCompact.setOnClickListener(
                acceptListener
        );

        holder.acceptExpanded.setOnClickListener(
                acceptListener
        );

        // 거절 버튼
        holder.rejectExpanded.setVisibility(
                rejectClickListener == null

                        ? View.GONE

                        : View.VISIBLE
        );

        holder.rejectExpanded.setOnClickListener(v -> {

            if (responding) return;

            int currentPosition =
                    holder.getBindingAdapterPosition();

            if (currentPosition
                    == RecyclerView.NO_POSITION) {

                return;
            }

            if (rejectClickListener != null) {

                rejectClickListener.onReject(
                        requestList.get(
                                currentPosition
                        )
                );
            }
        });

        // 서버 처리 중 중복 클릭 방지
        for (TextView button : new TextView[]{

                holder.acceptCompact,

                holder.acceptExpanded,

                holder.rejectExpanded
        }) {

            button.setEnabled(!responding);

            button.setAlpha(
                    responding ? 0.5f : 1f
            );
        }

        holder.acceptCompact.setText(
                responding

                        ? "처리 중"

                        : "수락"
        );

        holder.acceptExpanded.setText(
                responding

                        ? "처리 중"

                        : "수락하기"
        );

        holder.rejectExpanded.setText(
                responding

                        ? "처리 중"

                        : "거절하기"
        );
    }

    @Override
    public int getItemCount() {

        return requestList.size();
    }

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
        TextView rejectExpanded;

        public RequestViewHolder(
                @NonNull View itemView
        ) {

            super(itemView);

            card = itemView.findViewById(
                    R.id.card_received
            );

            compactLayout =
                    itemView.findViewById(
                            R.id.received_compact
                    );

            expandedLayout =
                    itemView.findViewById(
                            R.id.received_expanded
                    );

            avatarCompact =
                    itemView.findViewById(
                            R.id.received_avatar_compact
                    );

            nameCompact =
                    itemView.findViewById(
                            R.id.received_name_compact
                    );

            dateCompact =
                    itemView.findViewById(
                            R.id.received_date_compact
                    );

            avatarExpanded =
                    itemView.findViewById(
                            R.id.received_avatar_expanded
                    );

            nameExpanded =
                    itemView.findViewById(
                            R.id.received_name_expanded
                    );

            distance =
                    itemView.findViewById(
                            R.id.received_distance
                    );

            childAvatar =
                    itemView.findViewById(
                            R.id.received_child_avatar
                    );

            childName =
                    itemView.findViewById(
                            R.id.received_child_name
                    );

            pickupDateTime =
                    itemView.findViewById(
                            R.id.received_pickup_datetime
                    );

            pickupLocation =
                    itemView.findViewById(
                            R.id.received_pickup_location
                    );

            requestMessage =
                    itemView.findViewById(
                            R.id.received_request_message
                    );

            expiry =
                    itemView.findViewById(
                            R.id.received_expiry
                    );

            newBadge =
                    itemView.findViewById(
                            R.id.received_new_badge
                    );

            acceptCompact =
                    itemView.findViewById(
                            R.id.btn_received_accept_compact
                    );

            acceptExpanded =
                    itemView.findViewById(
                            R.id.btn_received_accept_expanded
                    );

            rejectExpanded =
                    itemView.findViewById(
                            R.id.btn_received_reject_expanded
                    );
        }
    }
}