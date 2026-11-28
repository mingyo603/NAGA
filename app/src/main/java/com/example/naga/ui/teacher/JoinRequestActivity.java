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
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.KindergartenManagementRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Locale;

public class JoinRequestActivity extends AppCompatActivity {

    LinearLayout requestContainer;

    TextView tvEmpty;
    TextView tabPending;
    TextView tabCompleted;

    // 초대 코드 화면
    TextView tvCenterName;
    TextView tvInviteCode;
    TextView tvInviteExpiry;
    TextView btnCopy;
    TextView btnRegenerate;

    ArrayList<RequestItem> pendingRequests = new ArrayList<>();
    ArrayList<RequestItem> completedRequests = new ArrayList<>();

    boolean showPending = true;
    boolean isLoading = false;

    boolean isInviteLoading = false;
    boolean isRegeneratingInviteCode = false;

    String centerCode = "";
    String currentKgId = "";
    String classId = "";

    ChildRepository childRepository;

    KindergartenRepository kindergartenRepository;
    KindergartenManagementRepository kindergartenManagementRepository;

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

        kindergartenRepository = new KindergartenRepository();

        kindergartenManagementRepository =
                new KindergartenManagementRepository();

        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.CHILDREN
        );

        requestContainer = findViewById(R.id.request_container);
        tvEmpty = findViewById(R.id.tv_empty);

        tabPending = findViewById(R.id.tab_pending);
        tabCompleted = findViewById(R.id.tab_completed);

        // 초대 코드 화면 연결
        tvCenterName = findViewById(R.id.tv_center_name);
        tvInviteCode = findViewById(R.id.tv_invite_code);
        tvInviteExpiry = findViewById(R.id.tv_invite_expiry);
        btnCopy = findViewById(R.id.btn_copy);
        btnRegenerate = findViewById(R.id.btn_regenerate);

        // 원 코드 카드 배경
        View codeCard = findViewById(R.id.code_card);

        GradientDrawable codeBackground = rounded(0xFFFFF0C5, 17);
        codeBackground.setStroke(dp(1), 0xFFFFD36A);
        codeCard.setBackground(codeBackground);

        // 복사 버튼 배경
        btnCopy.setBackground(rounded(Color.WHITE, 50));

        // 탭 전체 배경
        View tabContainer = findViewById(R.id.tab_container);

        GradientDrawable tabBackground = rounded(Color.WHITE, 30);
        tabBackground.setStroke(dp(1), 0xFFF0E3C0);
        tabContainer.setBackground(tabBackground);

        // 원 초대 코드 및 담당 반 자동 조회
        loadInviteCode();

        // 원 코드 복사
        btnCopy.setOnClickListener(v -> {

            if (centerCode == null || centerCode.trim().isEmpty()) {

                Toast.makeText(
                        this,
                        "초대 코드를 불러오는 중입니다.",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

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

        // 초대 코드 재발급
        btnRegenerate.setOnClickListener(v -> {

            new AlertDialog.Builder(this)
                    .setTitle("초대 코드 재발급")
                    .setMessage(
                            "새로운 초대 코드를 발급하시겠어요?\n" +
                                    "기존 초대 코드는 더 이상 사용할 수 없습니다."
                    )
                    .setNegativeButton("취소", null)
                    .setPositiveButton("재발급", (dialog, which) -> {
                        regenerateInviteCode();
                    })
                    .show();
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

        // 초기 화면
        renderRequests();
    }

    // 현재 로그인한 교사의 소속 원 정보 조회
    void loadInviteCode() {

        if (isInviteLoading) {
            return;
        }

        isInviteLoading = true;

        tvInviteCode.setText("불러오는 중...");

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {

            isInviteLoading = false;

            tvInviteCode.setText("로그인 필요");
            tvEmpty.setText("로그인이 필요합니다.");
            tvEmpty.setVisibility(View.VISIBLE);

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String uid = FirebaseAuth.getInstance()
                .getCurrentUser()
                .getUid();

        FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .get()
                .addOnSuccessListener(document -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!document.exists()) {

                        isInviteLoading = false;

                        tvInviteCode.setText("원 정보 없음");
                        tvEmpty.setText("사용자 정보를 찾을 수 없습니다.");
                        tvEmpty.setVisibility(View.VISIBLE);

                        Toast.makeText(
                                this,
                                "사용자 정보를 찾을 수 없습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    String kgId = document.getString("kg_id");

                    if (kgId == null || kgId.trim().isEmpty()) {

                        isInviteLoading = false;

                        tvInviteCode.setText("소속 원 없음");
                        tvEmpty.setText("소속된 원이 없습니다.");
                        tvEmpty.setVisibility(View.VISIBLE);

                        Toast.makeText(
                                this,
                                "소속된 원이 없습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    currentKgId = kgId.trim();

                    // 담당 반 자동 조회
                    loadTeacherClass(uid);

                    // 원 초대 코드 조회
                    kindergartenRepository.getKindergarten(currentKgId)
                            .addOnSuccessListener(this::displayInviteCode)
                            .addOnFailureListener(e -> {

                                isInviteLoading = false;

                                showError(
                                        "원 초대 코드를 불러오지 못했습니다.",
                                        e
                                );
                            });
                })
                .addOnFailureListener(e -> {

                    isInviteLoading = false;

                    showError(
                            "사용자 정보를 불러오지 못했습니다.",
                            e
                    );
                });
    }

    // 로그인한 교사의 담당 반 자동 조회
    void loadTeacherClass(String teacherUid) {

        if (currentKgId == null || currentKgId.trim().isEmpty()) {
            tvEmpty.setText("소속 원 정보를 확인할 수 없습니다.");
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }

        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("담당 반 정보를 불러오는 중입니다.");

        FirebaseFirestore.getInstance()
                .collection(com.example.naga.data.common.FirestorePaths.KINDERGARTENS)
                .document(currentKgId)
                .collection(com.example.naga.data.common.FirestorePaths.CLASSES)
                .whereEqualTo("teacher_id", teacherUid)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (snapshot.isEmpty()) {

                        classId = "";

                        tvEmpty.setText("담당 반 정보를 찾을 수 없습니다.");
                        tvEmpty.setVisibility(View.VISIBLE);

                        return;
                    }

                    // Firestore 반 문서 ID
                    classId = snapshot.getDocuments()
                            .get(0)
                            .getId();

                    // 담당 반 확인 후 가입 요청 조회
                    loadRequests();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    classId = "";

                    tvEmpty.setText("담당 반 정보를 불러오지 못했습니다.");
                    tvEmpty.setVisibility(View.VISIBLE);

                    showError(
                            "담당 반 정보를 불러오지 못했습니다.",
                            e
                    );
                });
    }

    // 원 정보 화면 표시
    void displayInviteCode(Kindergarten kindergarten) {

        isInviteLoading = false;

        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (kindergarten == null) {

            tvInviteCode.setText("초대 코드 없음");

            return;
        }

        // 원 이름
        if (kindergarten.name != null
                && !kindergarten.name.trim().isEmpty()) {

            tvCenterName.setText(kindergarten.name);

        } else {

            tvCenterName.setText("원 초대 코드");
        }

        // 초대 코드
        centerCode = kindergarten.invite_code == null
                ? ""
                : kindergarten.invite_code.trim();

        if (centerCode.isEmpty()) {

            tvInviteCode.setText("초대 코드 없음");

        } else {

            tvInviteCode.setText(centerCode);
        }

        // 초대 코드 만료일
        if (kindergarten.invite_code_expires_at != null) {

            String expiry = new SimpleDateFormat(
                    "yyyy.MM.dd HH:mm까지 유효",
                    Locale.KOREA
            ).format(
                    kindergarten.invite_code_expires_at.toDate()
            );

            tvInviteExpiry.setText(expiry);

        } else {

            tvInviteExpiry.setText("유효기간 정보가 없습니다.");
        }

        btnRegenerate.setEnabled(true);
        btnRegenerate.setAlpha(1f);
        btnRegenerate.setText("초대 코드 재발급");
    }

    // 초대 코드 재발급
    void regenerateInviteCode() {

        if (isRegeneratingInviteCode) {
            return;
        }

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "원 정보를 먼저 불러와 주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        isRegeneratingInviteCode = true;

        btnRegenerate.setEnabled(false);
        btnRegenerate.setText("재발급 중...");

        kindergartenManagementRepository.regenerateInviteCode()
                .addOnSuccessListener(newCode -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (newCode == null || newCode.trim().isEmpty()) {

                        isRegeneratingInviteCode = false;

                        btnRegenerate.setEnabled(true);
                        btnRegenerate.setText("초대 코드 재발급");

                        Toast.makeText(
                                this,
                                "새 초대 코드를 확인하지 못했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    // 새 코드 우선 화면에 표시
                    centerCode = newCode.trim();
                    tvInviteCode.setText(centerCode);

                    // 만료일과 원 이름 갱신
                    kindergartenRepository.getKindergarten(currentKgId)
                            .addOnSuccessListener(kindergarten -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                isRegeneratingInviteCode = false;

                                displayInviteCode(kindergarten);

                                Toast.makeText(
                                        this,
                                        "새 초대 코드가 발급되었습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            })
                            .addOnFailureListener(e -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                // 코드 발급 자체는 성공했으므로 유지
                                isRegeneratingInviteCode = false;

                                btnRegenerate.setEnabled(true);
                                btnRegenerate.setAlpha(1f);
                                btnRegenerate.setText("초대 코드 재발급");

                                Toast.makeText(
                                        this,
                                        "새 초대 코드는 발급되었지만 유효기간을 갱신하지 못했습니다.",
                                        Toast.LENGTH_LONG
                                ).show();
                            });
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    isRegeneratingInviteCode = false;

                    btnRegenerate.setEnabled(true);
                    btnRegenerate.setAlpha(1f);
                    btnRegenerate.setText("초대 코드 재발급");

                    showError(
                            "초대 코드 재발급에 실패했습니다.",
                            e
                    );
                });
    }

    // 실제 서버에서 대기 중인 원생 및 승인 완료 원생 조회
    void loadRequests() {

        if (classId == null || classId.trim().isEmpty()) {

            tvEmpty.setText("담당 반 정보를 확인할 수 없습니다.");
            tvEmpty.setVisibility(View.VISIBLE);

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

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    pendingRequests.clear();

                    addChildrenFromSnapshot(
                            snapshot,
                            pendingRequests
                    );

                    loadCompletedRequests();

                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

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

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    completedRequests.clear();

                    addChildrenFromSnapshot(
                            snapshot,
                            completedRequests
                    );

                    isLoading = false;

                    renderRequests();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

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

            if (isFinishing() || isDestroyed()) {
                return;
            }

            Toast.makeText(
                    this,
                    accepted
                            ? "가입 요청을 수락했습니다."
                            : "가입 요청을 거절했습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            loadRequests();

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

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
