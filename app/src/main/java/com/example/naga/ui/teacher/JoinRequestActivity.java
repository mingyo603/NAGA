package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;

public class JoinRequestActivity extends AppCompatActivity {

    LinearLayout requestContainer;

    TextView tvEmpty;
    TextView tabPending;
    TextView tabCompleted;

    ArrayList<RequestItem> pendingRequests = new ArrayList<>();
    ArrayList<RequestItem> completedRequests = new ArrayList<>();

    boolean showPending = true;
    boolean isLoading = false;

    String centerCode = "SKY247";
    String classId = "";

    ChildRepository childRepository;

    static class RequestItem {

        String childId;
        String initial;
        String name;
        String role;
        String detail;
        String status;
        boolean processing;

        RequestItem(String childId, String name, String detail) {
            this.childId = childId;
            this.name = name;
            this.detail = detail;
            this.role = "학부모";
            this.initial = name == null || name.isEmpty()
                    ? "?"
                    : name.substring(0, 1);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.join_request);

        childRepository = new ChildRepository();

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

        GradientDrawable codeBackground = rounded(0xFFFFF0C5, 17);
        codeBackground.setStroke(dp(1), 0xFFFFD36A);
        codeCard.setBackground(codeBackground);

        // 복사 버튼 배경
        TextView copyButton = findViewById(R.id.btn_copy);
        copyButton.setBackground(rounded(Color.WHITE, 50));

        // 탭 전체 배경
        View tabContainer = findViewById(R.id.tab_container);

        GradientDrawable tabBackground = rounded(Color.WHITE, 30);
        tabBackground.setStroke(dp(1), 0xFFF0E3C0);
        tabContainer.setBackground(tabBackground);

        // 원 코드 복사
        copyButton.setOnClickListener(v -> {

            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(
                            Context.CLIPBOARD_SERVICE
                    );

            ClipData clip = ClipData.newPlainText(
                    "원 코드",
                    centerCode
            );

            clipboard.setPrimaryClip(clip);

            Toast.makeText(
                    this,
                    "원 코드가 복사되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();
        });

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

        // 빈 목록 문구를 누르면 반 ID 변경
        tvEmpty.setOnClickListener(v -> showClassIdDialog());

        // 전달된 반 ID가 있으면 사용
        String receivedClassId = getIntent().getStringExtra("classId");

        if (receivedClassId != null
                && !receivedClassId.trim().isEmpty()) {

            classId = receivedClassId.trim();
            loadRequests();

        } else {
            requestContainer.post(this::showClassIdDialog);
        }

        renderRequests();
    }

    // 반 ID 입력
    void showClassIdDialog() {

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(classId);
        input.setHint("담당 반 ID를 입력해주세요.");
        input.setInputType(InputType.TYPE_CLASS_TEXT);

        int padding = dp(14);
        input.setPadding(padding, padding, padding, padding);

        LinearLayout layout = new LinearLayout(this);
        layout.setPadding(dp(22), dp(8), dp(22), 0);
        layout.addView(
                input,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("반 ID 입력")
                .setMessage("가입 요청을 조회할 담당 반 ID를 입력해주세요.")
                .setView(layout)
                .setCancelable(false)
                .setNegativeButton("취소", (d, which) -> {
                    if (classId.isEmpty()) {
                        tvEmpty.setText("반 ID를 입력하면 가입 요청을 조회할 수 있습니다.");
                        tvEmpty.setVisibility(View.VISIBLE);
                    }
                })
                .setPositiveButton("조회", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {

                        String enteredId =
                                input.getText().toString().trim();

                        if (enteredId.isEmpty()) {
                            input.setError("반 ID를 입력해주세요.");
                            return;
                        }

                        classId = enteredId;
                        dialog.dismiss();

                        pendingRequests.clear();
                        completedRequests.clear();

                        loadRequests();
                    });
        });

        dialog.show();
    }

    // 실제 서버에서 대기 중 및 승인 완료 원생 조회
    void loadRequests() {

        if (classId == null || classId.trim().isEmpty()) {
            showClassIdDialog();
            return;
        }

        if (isLoading) {
            return;
        }

        isLoading = true;

        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("가입 요청을 불러오는 중입니다.");

        pendingRequests.clear();
        completedRequests.clear();

        renderRequests();

        childRepository.getPendingChildrenByClass(classId)
                .addOnSuccessListener(snapshot -> {

                    pendingRequests.clear();
                    addChildrenFromSnapshot(
                            snapshot,
                            pendingRequests
                    );

                    loadCompletedRequests();

                })
                .addOnFailureListener(e -> {

                    isLoading = false;

                    renderRequests();

                    showError(
                            "가입 요청을 불러오지 못했습니다.",
                            e
                    );
                });
    }

    // 승인 완료 목록 조회
    void loadCompletedRequests() {

        childRepository.getApprovedChildrenByClass(classId)
                .addOnSuccessListener(snapshot -> {

                    completedRequests.clear();

                    addChildrenFromSnapshot(
                            snapshot,
                            completedRequests
                    );

                    isLoading = false;
                    renderRequests();

                })
                .addOnFailureListener(e -> {

                    isLoading = false;
                    renderRequests();

                    showError(
                            "처리 완료 목록을 불러오지 못했습니다.",
                            e
                    );
                });
    }

    // QuerySnapshot을 화면 데이터로 변환
    void addChildrenFromSnapshot(
            QuerySnapshot snapshot,
            ArrayList<RequestItem> target
    ) {

        for (com.google.firebase.firestore.DocumentSnapshot document
                : snapshot.getDocuments()) {

            Child child = document.toObject(Child.class);

            if (child == null) {
                continue;
            }

            String childId = child.child_id;

            if (childId == null || childId.trim().isEmpty()) {
                childId = document.getId();
            }

            String name = child.name;

            if (name == null || name.trim().isEmpty()) {
                name = "이름 없음";
            }

            String detail = "원생 가입 신청";

            if (child.birth_date != null
                    && !child.birth_date.trim().isEmpty()) {

                detail = child.birth_date + " · 원생 가입 신청";
            }

            RequestItem item = new RequestItem(
                    childId,
                    name,
                    detail
            );

            target.add(item);
        }
    }

    // 목록 갱신
    void renderRequests() {

        if (requestContainer == null) {
            return;
        }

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

        if (isLoading) {
            tvEmpty.setText("가입 요청을 불러오는 중입니다.");
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }

        // 비어 있는 경우
        tvEmpty.setVisibility(
                currentList.isEmpty()
                        ? View.VISIBLE
                        : View.GONE
        );

        if (currentList.isEmpty()) {
            tvEmpty.setText(
                    showPending
                            ? "가입 요청이 없습니다.\n눌러서 반 ID를 변경할 수 있습니다."
                            : "처리 완료된 요청이 없습니다.\n눌러서 반 ID를 변경할 수 있습니다."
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
        avatar.setBackground(rounded(0xFFF4D8CA, 50));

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
                0xFFE99A24,
                true
        );

        role.setSingleLine(true);
        role.setPadding(dp(7), dp(3), dp(7), dp(3));
        role.setBackground(rounded(0xFFFFF0D8, 20));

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

        return card;
    }

    // 실제 서버 수락 / 거절 처리
    void processRequest(RequestItem item, boolean accepted) {

        if (item.processing) {
            return;
        }

        if (item.childId == null || item.childId.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "아이 ID를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        item.processing = true;

        com.google.android.gms.tasks.Task<Void> task =
                accepted
                        ? childRepository.approveChildEnrollment(item.childId)
                        : childRepository.rejectChildEnrollment(item.childId);

        task.addOnSuccessListener(unused -> {

            Toast.makeText(
                    this,
                    accepted
                            ? "가입 요청을 수락했습니다."
                            : "가입 요청을 거절했습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            loadRequests();

        }).addOnFailureListener(e -> {

            item.processing = false;

            showError(
                    accepted
                            ? "가입 요청 수락에 실패했습니다."
                            : "가입 요청 거절에 실패했습니다.",
                    e
            );
        });
    }

    // 오류 표시
    void showError(String defaultMessage, Exception e) {

        String message = e.getMessage();

        if (message == null || message.trim().isEmpty()) {
            message = defaultMessage;
        }

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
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
