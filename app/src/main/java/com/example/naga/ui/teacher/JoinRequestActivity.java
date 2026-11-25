package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

import java.util.ArrayList;

public class JoinRequestActivity extends AppCompatActivity {

    LinearLayout requestContainer;

    TextView tvEmpty;
    TextView tabPending;
    TextView tabCompleted;

    ArrayList<RequestItem> pendingRequests = new ArrayList<>();
    ArrayList<RequestItem> completedRequests = new ArrayList<>();

    boolean showPending = true;

    String centerCode = "SKY247";

    static class RequestItem {

        String initial;
        String name;
        String role;
        String detail;
        String status;

        RequestItem(
                String initial,
                String name,
                String role,
                String detail
        ) {
            this.initial = initial;
            this.name = name;
            this.role = role;
            this.detail = detail;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.join_request);

        // 하단 탭바 설정
        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.CHILDREN
        );

        requestContainer = findViewById(R.id.request_container);
        tvEmpty = findViewById(R.id.tv_empty);

        tabPending = findViewById(R.id.tab_pending);
        tabCompleted = findViewById(R.id.tab_completed);

        // 원 코드 카드 배경
        View codeCard = findViewById(R.id.code_card);

        GradientDrawable codeBackground =
                rounded(0xFFFFF0C5, 17);

        codeBackground.setStroke(dp(1), 0xFFFFD36A);
        codeCard.setBackground(codeBackground);

        // 복사 버튼 배경
        TextView copyButton = findViewById(R.id.btn_copy);
        copyButton.setBackground(rounded(Color.WHITE, 50));

        // 탭 전체 배경
        View tabContainer = findViewById(R.id.tab_container);

        GradientDrawable tabBackground =
                rounded(Color.WHITE, 30);

        tabBackground.setStroke(dp(1), 0xFFF0E3C0);
        tabContainer.setBackground(tabBackground);

        // 원 코드 복사
        copyButton.setOnClickListener(v -> {

            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(
                            Context.CLIPBOARD_SERVICE
                    );

            ClipData clip =
                    ClipData.newPlainText("원 코드", centerCode);

            clipboard.setPrimaryClip(clip);

            Toast.makeText(
                    this,
                    "원 코드가 복사되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();
        });

        loadTestData();

        // 대기 중 탭
        tabPending.setOnClickListener(v -> {
            showPending = true;
            renderRequests();
        });

        // 처리 완료 탭
        tabCompleted.setOnClickListener(v -> {
            showPending = false;
            renderRequests();
        });

        renderRequests();
    }

    // 테스트 데이터
    void loadTestData() {

        pendingRequests.add(new RequestItem(
                "민",
                "김민지",
                "선생님",
                "햇살반 신청"
        ));

        pendingRequests.add(new RequestItem(
                "준",
                "박준영",
                "학부모",
                "박도윤 (만 5세) · 햇살반 신청"
        ));

        pendingRequests.add(new RequestItem(
                "수",
                "이수진",
                "학부모",
                "이하은 (만 5세) · 햇살반 신청"
        ));
    }

    // 목록 갱신
    void renderRequests() {

        requestContainer.removeAllViews();

        ArrayList<RequestItem> currentList =
                showPending ? pendingRequests : completedRequests;

        // 선택된 탭 배경
        tabPending.setBackground(
                rounded(
                        showPending
                                ? 0xFFFFB21E
                                : Color.TRANSPARENT,
                        30
                )
        );

        tabCompleted.setBackground(
                rounded(
                        !showPending
                                ? 0xFFFFB21E
                                : Color.TRANSPARENT,
                        30
                )
        );

        // 탭 글자 색상
        tabPending.setTextColor(
                showPending ? Color.BLACK : 0xFF777777
        );

        tabCompleted.setTextColor(
                !showPending ? Color.BLACK : 0xFF777777
        );

        // 탭 글자 굵기
        tabPending.setTypeface(
                null,
                showPending ? Typeface.BOLD : Typeface.NORMAL
        );

        tabCompleted.setTypeface(
                null,
                !showPending ? Typeface.BOLD : Typeface.NORMAL
        );

        // 비어 있는 경우
        tvEmpty.setVisibility(
                currentList.isEmpty()
                        ? View.VISIBLE
                        : View.GONE
        );

        if (currentList.isEmpty()) {
            tvEmpty.setText(
                    showPending
                            ? "가입 요청이 없습니다."
                            : "처리 완료된 요청이 없습니다."
            );
        }

        // 신청자 카드 표시
        for (RequestItem item : currentList) {
            requestContainer.addView(createRequestCard(item));
        }
    }

    // 신청자 카드
    View createRequestCard(RequestItem item) {

        LinearLayout card = new LinearLayout(this);

        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setBackground(rounded(Color.WHITE, 17));
        card.setElevation(dp(2));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        cardParams.bottomMargin = dp(9);
        card.setLayoutParams(cardParams);

        // 신청자 정보
        LinearLayout infoRow = new LinearLayout(this);

        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);

        // 프로필
        TextView avatar = new TextView(this);

        avatar.setText(item.initial);
        avatar.setTextSize(14);
        avatar.setTypeface(null, Typeface.BOLD);
        avatar.setTextColor(0xFF986F59);
        avatar.setGravity(Gravity.CENTER);

        int avatarColor =
                item.initial.equals("준")
                        ? 0xFFDCE4F1
                        : 0xFFF4D8CA;

        avatar.setBackground(rounded(avatarColor, 50));

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(
                        dp(34),
                        dp(34)
                );

        avatarParams.rightMargin = dp(10);

        infoRow.addView(avatar, avatarParams);

        // 이름 영역
        LinearLayout nameArea = new LinearLayout(this);

        nameArea.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameRow = new LinearLayout(this);

        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView name = makeText(
                item.name,
                12,
                0xFF222222,
                true
        );

        nameRow.addView(name);

        // 역할 배지
        TextView role = makeText(
                item.role,
                12,
                item.role.equals("선생님")
                        ? 0xFF399B55
                        : 0xFFE99A24,
                true
        );

        role.setSingleLine(true);

        role.setPadding(
                dp(7),
                dp(3),
                dp(7),
                dp(3)
        );

        role.setBackground(
                rounded(
                        item.role.equals("선생님")
                                ? 0xFFE6F5E8
                                : 0xFFFFF0D8,
                        20
                )
        );

        LinearLayout.LayoutParams roleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        roleParams.leftMargin = dp(6);

        nameRow.addView(role, roleParams);

        nameArea.addView(nameRow);

        // 신청자 상세 정보
        TextView detail = makeText(
                item.detail,
                12,
                0xFF777777,
                false
        );

        detail.setSingleLine(true);

        LinearLayout.LayoutParams detailParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        detailParams.topMargin = dp(3);

        nameArea.addView(detail, detailParams);

        LinearLayout.LayoutParams nameAreaParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                );

        infoRow.addView(nameArea, nameAreaParams);

        card.addView(infoRow);

        // 대기 중인 요청에만 수락 / 거절 버튼 표시
        if (showPending) {

            LinearLayout buttonRow = new LinearLayout(this);

            buttonRow.setOrientation(LinearLayout.HORIZONTAL);

            LinearLayout.LayoutParams buttonRowParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(38)
                    );

            buttonRowParams.topMargin = dp(10);

            // 거절 버튼
            TextView reject = makeText(
                    "거절",
                    12,
                    0xFF888888,
                    false
            );

            reject.setGravity(Gravity.CENTER);

            GradientDrawable rejectBg =
                    rounded(Color.WHITE, 11);

            rejectBg.setStroke(dp(1), 0xFFE5E5E5);

            reject.setBackground(rejectBg);

            LinearLayout.LayoutParams rejectParams =
                    new LinearLayout.LayoutParams(
                            dp(84),
                            ViewGroup.LayoutParams.MATCH_PARENT
                    );

            buttonRow.addView(reject, rejectParams);

            // 수락 버튼
            TextView accept = makeText(
                    "수락하기",
                    12,
                    Color.WHITE,
                    true
            );

            accept.setGravity(Gravity.CENTER);
            accept.setBackground(rounded(0xFFFFB21E, 11));

            LinearLayout.LayoutParams acceptParams =
                    new LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            1
                    );

            acceptParams.leftMargin = dp(7);

            buttonRow.addView(accept, acceptParams);

            // 거절 확인창
            reject.setOnClickListener(v -> {

                new AlertDialog.Builder(this)
                        .setTitle("가입 요청 거절")
                        .setMessage(
                                item.name
                                        + "님의 가입 요청을 거절하시겠어요?"
                        )
                        .setNegativeButton("취소", null)
                        .setPositiveButton("거절", (dialog, which) -> {
                            processRequest(item, false);
                        })
                        .show();
            });

            // 수락 확인창
            accept.setOnClickListener(v -> {

                new AlertDialog.Builder(this)
                        .setTitle("가입 요청 수락")
                        .setMessage(
                                item.name
                                        + "님의 가입 요청을 수락하시겠어요?"
                        )
                        .setNegativeButton("취소", null)
                        .setPositiveButton("수락하기", (dialog, which) -> {
                            processRequest(item, true);
                        })
                        .show();
            });

            card.addView(buttonRow, buttonRowParams);
        }

        // 처리 완료 목록에는 내보내기 버튼을 표시하지 않음
        return card;
    }

    // 수락 / 거절 처리
    void processRequest(RequestItem item, boolean accepted) {

        if (!pendingRequests.contains(item)) {
            return;
        }

        pendingRequests.remove(item);

        if (accepted) {

            // 수락한 경우 처리 완료 목록에 추가
            item.status = "수락 완료";
            completedRequests.add(item);

        } else {

            // 거절한 경우 대기 목록에서 제거
            item.status = "거절 완료";
        }

        showPending = true;

        renderRequests();

        Toast.makeText(
                this,
                accepted
                        ? "가입 요청을 수락했습니다."
                        : "가입 요청을 거절했습니다.",
                Toast.LENGTH_SHORT
        ).show();
    }

    // 텍스트 생성
    TextView makeText(
            String value,
            int size,
            int color,
            boolean bold
    ) {

        TextView text = new TextView(this);

        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);

        if (bold) {
            text.setTypeface(null, Typeface.BOLD);
        }

        return text;
    }

    // 둥근 배경 생성
    GradientDrawable rounded(int color, int radius) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));

        return drawable;
    }

    // dp 변환
    int dp(float value) {

        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }
}
