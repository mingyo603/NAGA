package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.child.ChildPhotoRepository;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.User;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.KindergartenManagementRepository;
import com.example.naga.data.kindergarten.TeacherEnrollmentRepository;

import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class JoinRequestActivity extends AppCompatActivity {

    private static final int TEACHER_PENDING = 0;
    private static final int TEACHER_APPROVED = 1;

    private static final String TYPE_PARENT = "PARENT";
    private static final String TYPE_TEACHER = "TEACHER";

    LinearLayout requestContainer;

    TextView tvEmpty;
    TextView tabPending;
    TextView tabCompleted;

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
    private ChildPhotoRepository childPhotoRepository;

    KindergartenRepository kindergartenRepository;
    KindergartenManagementRepository kindergartenManagementRepository;
    TeacherEnrollmentRepository teacherEnrollmentRepository;

    FirebaseFirestore db;

    int loadingPartsRemaining = 0;

    static class RequestItem {

        String childId;
        String initial;
        String name;
        String role;
        String detail;
        String status;
        String type;

        // 가입 신청 당시 입력한 반 이름
        String className = "";

        boolean processing;

        RequestItem(
                String id,
                String name,
                String detail,
                String type
        ) {

            this.childId = id;
            this.name = name;
            this.detail = detail;
            this.type = type;

            this.role = TYPE_TEACHER.equals(type)
                    ? "선생님"
                    : "학부모";

            updateInitial();
        }

        void updateInitial() {

            initial = name == null || name.trim().isEmpty()
                    ? "?"
                    : name.trim().substring(0, 1);
        }

        boolean isTeacherRequest() {
            return TYPE_TEACHER.equals(type);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.join_request);

        childRepository = new ChildRepository();
        childPhotoRepository = new ChildPhotoRepository();

        kindergartenRepository = new KindergartenRepository();

        kindergartenManagementRepository =
                new KindergartenManagementRepository();

        teacherEnrollmentRepository =
                new TeacherEnrollmentRepository();

        db = FirebaseFirestore.getInstance();

        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.CHILDREN
        );

        requestContainer = findViewById(R.id.request_container);
        tvEmpty = findViewById(R.id.tv_empty);

        tabPending = findViewById(R.id.tab_pending);
        tabCompleted = findViewById(R.id.tab_completed);

        tvCenterName = findViewById(R.id.tv_center_name);
        tvInviteCode = findViewById(R.id.tv_invite_code);
        tvInviteExpiry = findViewById(R.id.tv_invite_expiry);
        btnCopy = findViewById(R.id.btn_copy);
        btnRegenerate = findViewById(R.id.btn_regenerate);

        GradientDrawable codeBackground = rounded(0xFFFFF0C5, 17);
        codeBackground.setStroke(dp(1), 0xFFFFD36A);

        View codeCard = findViewById(R.id.code_card);
        codeCard.setBackground(codeBackground);

        btnCopy.setBackground(rounded(Color.WHITE, 50));

        View tabContainer = findViewById(R.id.tab_container);

        GradientDrawable tabBackground = rounded(Color.WHITE, 30);
        tabBackground.setStroke(dp(1), 0xFFF0E3C0);
        tabContainer.setBackground(tabBackground);

        loadInviteCode();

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
        });

        btnRegenerate.setOnClickListener(v -> {
            showRegenerateInviteCodeDialog();
        });

        tabPending.setOnClickListener(v -> {

            showPending = true;
            renderRequests();
        });

        tabCompleted.setOnClickListener(v -> {

            showPending = false;
            renderRequests();
        });

        renderRequests();
    }

    // 공통 알림창
    void showMessageDialog(
            String title,
            String message,
            String positiveText,
            String negativeText,
            boolean isDanger,
            Runnable onConfirm
    ) {

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage(message)
                .setNegativeButton(negativeText, null)
                .setPositiveButton(positiveText, (dialogInterface, which) -> {

                    if (onConfirm != null) {
                        onConfirm.run();
                    }
                })
                .create();

        showStyledDialog(
                dialog,
                title,
                isDanger ? 0xFFE53935 : 0xFFFFB21E
        );
    }

    // 초대 코드 재발급 확인창
    void showRegenerateInviteCodeDialog() {

        showMessageDialog(
                "초대 코드 재발급",
                "새로운 초대 코드를 발급하시겠어요?\n\n"
                        + "기존 초대 코드는 더 이상 사용할 수 없습니다.",
                "재발급",
                "취소",
                false,
                () -> regenerateInviteCode()
        );
    }

    // 가입 요청 수락 확인창
    void showAcceptRequestDialog(RequestItem item) {

        if (item == null) {
            return;
        }

        showMessageDialog(
                "가입 요청 수락",
                item.name + "님의 가입 요청을 수락하시겠어요?",
                "수락하기",
                "취소",
                false,
                () -> processRequest(item, true)
        );
    }

    // 가입 요청 거절 확인창
    void showRejectRequestDialog(RequestItem item) {

        if (item == null) {
            return;
        }

        showMessageDialog(
                "가입 요청 거절",
                item.name + "님의 가입 요청을 거절하시겠어요?",
                "거절하기",
                "취소",
                true,
                () -> processRequest(item, false)
        );
    }

    // 원생 내보내기 확인창
    void showRemoveChildDialog(RequestItem item) {

        if (item == null) {
            return;
        }

        showMessageDialog(
                "원생 내보내기",
                item.detail + " 원생을 내보내시겠어요?",
                "내보내기",
                "취소",
                true,
                () -> {

                }
        );
    }

    // 알림창 디자인
    void showStyledDialog(
            AlertDialog dialog,
            String title,
            int positiveColor
    ) {

        TextView customTitle = new TextView(this);

        customTitle.setText(title);
        customTitle.setTextSize(18);
        customTitle.setTextColor(0xFF333333);
        customTitle.setTypeface(null, Typeface.BOLD);

        customTitle.setPadding(
                dp(24),
                dp(22),
                dp(24),
                dp(12)
        );

        dialog.setCustomTitle(customTitle);

        dialog.show();

        if (dialog.getWindow() != null) {

            GradientDrawable background = rounded(Color.WHITE, 22);
            background.setStroke(dp(1), 0xFFF0E3C0);

            dialog.getWindow().setBackgroundDrawable(background);

            dialog.getWindow().setLayout(
                    getResources().getDisplayMetrics().widthPixels - dp(48),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }

        TextView messageView =
                dialog.findViewById(android.R.id.message);

        if (messageView != null) {

            messageView.setTextColor(0xFF666666);
            messageView.setTextSize(14);
            messageView.setLineSpacing(dp(3), 1f);

            messageView.setPadding(
                    dp(24),
                    dp(4),
                    dp(24),
                    dp(12)
            );
        }

        if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) {

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                    .setTextColor(0xFF999999);

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                    .setTypeface(null, Typeface.NORMAL);
        }

        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTextColor(positiveColor);

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTypeface(null, Typeface.BOLD);
        }
    }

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

        db.collection("users")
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

                        return;
                    }

                    String kgId = document.getString("kg_id");

                    if (kgId == null || kgId.trim().isEmpty()) {

                        isInviteLoading = false;

                        tvInviteCode.setText("소속 원 없음");
                        tvEmpty.setText("소속된 원이 없습니다.");
                        tvEmpty.setVisibility(View.VISIBLE);

                        return;
                    }

                    currentKgId = kgId.trim();

                    loadTeacherClass(uid);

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

    void loadTeacherClass(String teacherUid) {

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            loadRequests();
            return;
        }

        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("담당 반 정보를 불러오는 중입니다.");

        db.collection("kindergartens")
                .document(currentKgId)
                .collection("classes")
                .whereEqualTo("teacher_id", teacherUid)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (snapshot.isEmpty()) {

                        classId = "";

                        loadRequests();
                        return;
                    }

                    classId = snapshot.getDocuments()
                            .get(0)
                            .getId();

                    loadRequests();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    classId = "";

                    loadRequests();

                    showError(
                            "담당 반 정보를 불러오지 못했습니다.",
                            e
                    );
                });
    }

    void displayInviteCode(Kindergarten kindergarten) {

        isInviteLoading = false;

        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (kindergarten == null) {

            tvInviteCode.setText("초대 코드 없음");
            return;
        }

        if (kindergarten.name != null
                && !kindergarten.name.trim().isEmpty()) {

            tvCenterName.setText(kindergarten.name);

        } else {

            tvCenterName.setText("원 초대 코드");
        }

        centerCode = kindergarten.invite_code == null
                ? ""
                : kindergarten.invite_code.trim();

        if (centerCode.isEmpty()) {

            tvInviteCode.setText("초대 코드 없음");

        } else {

            tvInviteCode.setText(centerCode);
        }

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

                    centerCode = newCode.trim();
                    tvInviteCode.setText(centerCode);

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

    void loadRequests() {

        if (isLoading) {
            return;
        }

        isLoading = true;

        loadingPartsRemaining = 2;

        pendingRequests.clear();
        completedRequests.clear();

        renderRequests();

        loadParentRequests();
        loadTeacherRequests();
    }

    void loadParentRequests() {

        if (classId == null || classId.trim().isEmpty()) {

            finishLoadingPart();
            return;
        }

        childRepository.getPendingChildrenByClass(classId)
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    addChildrenFromSnapshot(
                            snapshot,
                            pendingRequests,
                            () -> {

                                childRepository.getApprovedChildrenByClass(classId)
                                        .addOnSuccessListener(completedSnapshot -> {

                                            if (isFinishing() || isDestroyed()) {
                                                return;
                                            }

                                            addChildrenFromSnapshot(
                                                    completedSnapshot,
                                                    completedRequests,
                                                    this::finishLoadingPart
                                            );
                                        })
                                        .addOnFailureListener(e -> {

                                            finishLoadingPart();

                                            showError(
                                                    "학부모 처리 완료 목록을 불러오지 못했습니다.",
                                                    e
                                            );
                                        });
                            }
                    );
                })
                .addOnFailureListener(e -> {

                    finishLoadingPart();

                    showError(
                            "학부모 가입 요청을 불러오지 못했습니다.",
                            e
                    );
                });
    }

    void loadTeacherRequests() {

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            finishLoadingPart();
            return;
        }

        teacherEnrollmentRepository.getTeacherRequests(currentKgId)
                .addOnSuccessListener(requests -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (requests == null || requests.isEmpty()) {

                        loadCompletedTeacherRequests();
                        return;
                    }

                    AtomicInteger remaining =
                            new AtomicInteger(requests.size());

                    for (com.example.naga.data.common.model.TeacherRequest request : requests) {

                        if (request == null) {
                            finishOneItem(
                                    remaining,
                                    this::loadCompletedTeacherRequests
                            );
                            continue;
                        }

                        String uid = request.user_id;

                        if (uid == null || uid.trim().isEmpty()) {
                            finishOneItem(
                                    remaining,
                                    this::loadCompletedTeacherRequests
                            );
                            continue;
                        }

                        uid = uid.trim();

                        RequestItem item = new RequestItem(
                                uid,
                                "이름 확인 중...",
                                "",
                                TYPE_TEACHER
                        );

                        pendingRequests.add(item);

                        // 사용자 정보와 가입 신청 문서를 동시에 조회
                        AtomicInteger itemReadsRemaining =
                                new AtomicInteger(2);

                        // 사용자 이름 조회
                        db.collection("users")
                                .document(uid)
                                .get()
                                .addOnSuccessListener(userDocument -> {

                                    if (userDocument.exists()) {

                                        String applicantName =
                                                userDocument.getString("name");

                                        item.name = applicantName == null
                                                || applicantName.trim().isEmpty()
                                                ? "이름 확인 불가"
                                                : applicantName.trim();

                                    } else {

                                        item.name = "이름 확인 불가";
                                    }

                                    item.updateInitial();

                                    finishTeacherRequestRead(
                                            itemReadsRemaining,
                                            remaining
                                    );
                                })
                                .addOnFailureListener(e -> {

                                    item.name = "이름 확인 불가";
                                    item.updateInitial();

                                    finishTeacherRequestRead(
                                            itemReadsRemaining,
                                            remaining
                                    );
                                });

                        // 신청 당시 입력한 반 이름 조회
                        db.collection("kindergartens")
                                .document(currentKgId)
                                .collection("teacher_requests")
                                .document(uid)
                                .get()
                                .addOnSuccessListener(requestDocument -> {

                                    if (requestDocument.exists()) {

                                        String requestedClassName =
                                                requestDocument.getString("class_name");

                                        item.className =
                                                requestedClassName == null
                                                        ? ""
                                                        : requestedClassName.trim();
                                    }

                                    finishTeacherRequestRead(
                                            itemReadsRemaining,
                                            remaining
                                    );
                                })
                                .addOnFailureListener(e -> {

                                    item.className = "";

                                    finishTeacherRequestRead(
                                            itemReadsRemaining,
                                            remaining
                                    );
                                });
                    }
                })
                .addOnFailureListener(e -> {

                    finishLoadingPart();

                    showError(
                            "선생님 가입 요청을 불러오지 못했습니다.",
                            e
                    );
                });
    }

    // 선생님 가입 요청의 비동기 조회 2개가 모두 끝났는지 확인
    void finishTeacherRequestRead(
            AtomicInteger itemReadsRemaining,
            AtomicInteger requestRemaining
    ) {

        if (itemReadsRemaining.decrementAndGet() == 0) {

            finishOneItem(
                    requestRemaining,
                    this::loadCompletedTeacherRequests
            );
        }
    }

    void loadCompletedTeacherRequests() {

        db.collection("kindergartens")
                .document(currentKgId)
                .collection("teacher_requests")
                .whereEqualTo("status", TEACHER_APPROVED)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    addTeacherRequestsFromSnapshot(
                            snapshot,
                            completedRequests,
                            this::finishLoadingPart
                    );
                })
                .addOnFailureListener(e -> {

                    finishLoadingPart();

                    showError(
                            "선생님 처리 완료 목록을 불러오지 못했습니다.",
                            e
                    );
                });
    }

    void addTeacherRequestsFromSnapshot(
            QuerySnapshot snapshot,
            ArrayList<RequestItem> target,
            Runnable completion
    ) {

        if (snapshot == null || snapshot.isEmpty()) {

            completion.run();
            return;
        }

        AtomicInteger remaining =
                new AtomicInteger(snapshot.size());

        for (DocumentSnapshot document : snapshot.getDocuments()) {

            String uid = document.getString("user_id");

            if (uid == null || uid.trim().isEmpty()) {
                uid = document.getId();
            }

            final String applicantUid = uid;

            RequestItem item = new RequestItem(
                    applicantUid,
                    "이름 확인 중...",
                    "",
                    TYPE_TEACHER
            );

            // 처리 완료된 신청 문서에서도 반 이름 가져오기
            String requestedClassName =
                    document.getString("class_name");

            item.className = requestedClassName == null
                    ? ""
                    : requestedClassName.trim();

            target.add(item);

            db.collection("users")
                    .document(applicantUid)
                    .get()
                    .addOnSuccessListener(userDocument -> {

                        if (userDocument.exists()) {

                            String applicantName =
                                    userDocument.getString("name");

                            item.name = applicantName == null
                                    || applicantName.trim().isEmpty()
                                    ? "이름 확인 불가"
                                    : applicantName.trim();

                        } else {

                            item.name = "이름 확인 불가";
                        }

                        item.updateInitial();

                        finishOneItem(remaining, completion);
                    })
                    .addOnFailureListener(e -> {

                        item.name = "이름 확인 불가";
                        item.updateInitial();

                        finishOneItem(remaining, completion);
                    });
        }
    }

    void addChildrenFromSnapshot(
            QuerySnapshot snapshot,
            ArrayList<RequestItem> target,
            Runnable completion
    ) {

        if (snapshot == null || snapshot.isEmpty()) {

            completion.run();
            return;
        }

        AtomicInteger remaining =
                new AtomicInteger(snapshot.size());

        for (DocumentSnapshot document : snapshot.getDocuments()) {

            Child child = document.toObject(Child.class);

            if (child == null) {

                finishOneItem(remaining, completion);
                continue;
            }

            String childId = child.child_id;

            if (childId == null || childId.trim().isEmpty()) {
                childId = document.getId();
            }

            String childName = child.name;

            if (childName == null || childName.trim().isEmpty()) {
                childName = "이름 없음";
            }

            String birthDate = child.birth_date == null
                    ? ""
                    : child.birth_date.trim();

            String detail = birthDate.isEmpty()
                    ? childName
                    : birthDate + " · " + childName;

            String guardianUid = null;

            if (child.guardian_ids != null
                    && !child.guardian_ids.isEmpty()) {

                guardianUid = child.guardian_ids.get(0);
            }

            RequestItem item = new RequestItem(
                    childId,
                    "이름 확인 중...",
                    detail,
                    TYPE_PARENT
            );

            item.status = target == pendingRequests
                    ? "PENDING"
                    : "APPROVED";

            target.add(item);

            if (guardianUid == null || guardianUid.trim().isEmpty()) {

                item.name = "이름 확인 불가";
                item.updateInitial();

                finishOneItem(remaining, completion);
                continue;
            }

            db.collection("users")
                    .document(guardianUid)
                    .get()
                    .addOnSuccessListener(userDocument -> {

                        if (userDocument.exists()) {

                            String parentName =
                                    userDocument.getString("name");

                            item.name = parentName == null
                                    || parentName.trim().isEmpty()
                                    ? "이름 확인 불가"
                                    : parentName.trim();

                        } else {

                            item.name = "이름 확인 불가";
                        }

                        item.updateInitial();

                        finishOneItem(remaining, completion);
                    })
                    .addOnFailureListener(e -> {

                        item.name = "이름 확인 불가";
                        item.updateInitial();

                        finishOneItem(remaining, completion);
                    });
        }
    }

    void finishOneItem(
            AtomicInteger remaining,
            Runnable completion
    ) {

        if (remaining.decrementAndGet() == 0) {
            completion.run();
        }
    }

    void finishLoadingPart() {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        loadingPartsRemaining--;

        if (loadingPartsRemaining <= 0) {

            loadingPartsRemaining = 0;
            isLoading = false;

            renderRequests();
        }
    }

    void renderRequests() {

        if (requestContainer == null) {
            return;
        }

        requestContainer.removeAllViews();

        ArrayList<RequestItem> currentList =
                showPending ? pendingRequests : completedRequests;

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

        tabPending.setTextColor(
                showPending ? Color.BLACK : 0xFF777777
        );

        tabCompleted.setTextColor(
                !showPending ? Color.BLACK : 0xFF777777
        );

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

        for (RequestItem item : currentList) {
            requestContainer.addView(createRequestCard(item));
        }
    }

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

        LinearLayout infoRow = new LinearLayout(this);

        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView avatar = new TextView(this);

        avatar.setText(item.initial);
        avatar.setTextSize(14);
        avatar.setTypeface(null, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);

        avatar.setTextColor(
                item.isTeacherRequest()
                        ? 0xFF638D45
                        : 0xFF986F59
        );

        avatar.setBackground(
                rounded(
                        item.isTeacherRequest()
                                ? 0xFFE5F3D8
                                : 0xFFF4D8CA,
                        50
                )
        );

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(
                        dp(34),
                        dp(34)
                );

        avatarParams.rightMargin = dp(10);

        FrameLayout avatarContainer = new FrameLayout(this);
        avatarContainer.setBackground(rounded(0xFFF4D8CA, 50));
        avatarContainer.setClipToOutline(true);
        avatarContainer.addView(avatar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        infoRow.addView(avatarContainer, avatarParams);

        // 승인된 원생의 사진만 조회한다. 가입 대기 및 교사 요청은 기존 이니셜을 유지한다.
        if (!item.isTeacherRequest() && "APPROVED".equals(item.status)
                && item.childId != null && !item.childId.trim().isEmpty()) {
            ImageView photo = new ImageView(this);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setVisibility(View.GONE);
            avatarContainer.addView(photo, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            String viewerUid = FirebaseAuth.getInstance().getUid();
            childPhotoRepository.readStoredChildPhoto(item.childId)
                    .addOnSuccessListener(this, bytes -> {
                        if (viewerUid == null || !viewerUid.equals(FirebaseAuth.getInstance().getUid())
                                || !avatarContainer.isAttachedToWindow()
                                || bytes == null || bytes.length == 0) return;
                        BitmapFactory.Options options = new BitmapFactory.Options();
                        options.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                        if (options.outWidth <= 0 || options.outHeight <= 0) return;
                        options.inSampleSize = 1;
                        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 256) {
                            options.inSampleSize *= 2;
                        }
                        options.inJustDecodeBounds = false;
                        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                        if (bitmap == null) return;
                        photo.setImageBitmap(bitmap);
                        photo.setVisibility(View.VISIBLE);
                        avatar.setVisibility(View.INVISIBLE);
                    });
        }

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

        TextView role = makeText(
                item.role,
                12,
                item.isTeacherRequest()
                        ? 0xFF638D45
                        : 0xFFE99A24,
                true
        );

        role.setSingleLine(true);
        role.setPadding(dp(7), dp(3), dp(7), dp(3));

        role.setBackground(
                rounded(
                        item.isTeacherRequest()
                                ? 0xFFE5F3D8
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

        if (!item.isTeacherRequest()) {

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
        }

        LinearLayout.LayoutParams nameAreaParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                );

        infoRow.addView(nameArea, nameAreaParams);

        card.addView(infoRow);

        if (showPending) {

            LinearLayout buttonRow = new LinearLayout(this);
            buttonRow.setOrientation(LinearLayout.HORIZONTAL);

            LinearLayout.LayoutParams buttonRowParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(38)
                    );

            buttonRowParams.topMargin = dp(10);

            TextView reject = makeText(
                    "거절",
                    12,
                    0xFF888888,
                    false
            );

            reject.setGravity(Gravity.CENTER);

            GradientDrawable rejectBg = rounded(Color.WHITE, 11);
            rejectBg.setStroke(dp(1), 0xFFE5E5E5);

            reject.setBackground(rejectBg);

            LinearLayout.LayoutParams rejectParams =
                    new LinearLayout.LayoutParams(
                            dp(84),
                            ViewGroup.LayoutParams.MATCH_PARENT
                    );

            buttonRow.addView(reject, rejectParams);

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
                showRejectRequestDialog(item);
            });

            accept.setOnClickListener(v -> {
                showAcceptRequestDialog(item);
            });

            card.addView(buttonRow, buttonRowParams);

        } else if ("APPROVED".equals(item.status)
                || item.isTeacherRequest()) {

            TextView removeButton = makeText(
                    "원에서 내보내기",
                    12,
                    0xFFE53935,
                    true
            );

            removeButton.setGravity(Gravity.CENTER);

            GradientDrawable removeBackground =
                    rounded(Color.WHITE, 11);

            removeBackground.setStroke(dp(1), 0xFFFFC7C7);

            removeButton.setBackground(removeBackground);

            LinearLayout.LayoutParams removeParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(38)
                    );

            removeParams.topMargin = dp(10);

            removeButton.setOnClickListener(v -> {

                if (item.isTeacherRequest()) {

                    showMessageDialog(
                            "선생님 내보내기",
                            item.name + " 선생님을 원에서 내보내시겠어요?",
                            "내보내기",
                            "취소",
                            true,
                            null
                    );

                } else {

                    showRemoveChildDialog(item);
                }
            });

            card.addView(removeButton, removeParams);
        }

        return card;
    }

    void processRequest(RequestItem item, boolean accepted) {

        if (item == null || item.processing) {
            return;
        }

        if (item.childId == null || item.childId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "신청 ID를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        item.processing = true;

        if (item.isTeacherRequest()) {

            processTeacherRequest(item, accepted);

        } else {

            processParentRequest(item, accepted);
        }
    }

    void processParentRequest(
            RequestItem item,
            boolean accepted
    ) {

        Task<Void> task = accepted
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

            reloadRequests();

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

    // 선생님 가입 승인 및 거절
    void processTeacherRequest(
            RequestItem item,
            boolean accepted
    ) {

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            item.processing = false;

            Toast.makeText(
                    this,
                    "소속 원 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {

            item.processing = false;

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String applicantUid = item.childId;
        String requestedKgId = currentKgId;

        Task<Void> task = accepted
                ? teacherEnrollmentRepository.approveTeacher(
                requestedKgId,
                applicantUid
        )
                : teacherEnrollmentRepository.rejectTeacher(
                requestedKgId,
                applicantUid
        );

        task.addOnSuccessListener(unused -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (accepted) {

                Toast.makeText(
                        this,
                        "선생님 가입 요청을 수락했습니다.",
                        Toast.LENGTH_SHORT
                ).show();

                // 신청 당시 입력한 반 이름으로 담임 교사 선택창 표시
                showCreateTeacherClassDialog(item);

            } else {

                Toast.makeText(
                        this,
                        "선생님 가입 요청을 거절했습니다.",
                        Toast.LENGTH_SHORT
                ).show();

                reloadRequests();
            }

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            item.processing = false;

            showError(
                    accepted
                            ? "선생님 가입 요청 수락에 실패했습니다."
                            : "선생님 가입 요청 거절에 실패했습니다.",
                    e
            );
        });
    }

    // 신청자가 입력한 반 이름을 사용해 담임 교사 선택창 표시
    void showCreateTeacherClassDialog(RequestItem item) {

        if (item == null
                || item.childId == null
                || item.childId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "선생님 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            reloadRequests();
            return;
        }

        if (item.className == null || item.className.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "신청자가 입력한 반 이름을 확인할 수 없습니다.",
                    Toast.LENGTH_LONG
            ).show();

            reloadRequests();
            return;
        }

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "소속 원 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            reloadRequests();
            return;
        }

        String className = item.className.trim();

        Toast.makeText(
                this,
                className + " 담임 교사 목록을 불러옵니다.",
                Toast.LENGTH_SHORT
        ).show();

        kindergartenRepository.getTeachers(currentKgId)
                .addOnSuccessListener(teachers -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (teachers == null || teachers.isEmpty()) {

                        Toast.makeText(
                                this,
                                "선택할 수 있는 교사가 없습니다.",
                                Toast.LENGTH_LONG
                        ).show();

                        reloadRequests();
                        return;
                    }

                    // 이름과 UID가 유효한 교사만 선택 목록에 추가
                    ArrayList<User> availableTeachers = new ArrayList<>();

                    for (User teacher : teachers) {

                        if (teacher == null
                                || teacher.user_id == null
                                || teacher.user_id.trim().isEmpty()) {
                            continue;
                        }

                        if (teacher.name == null
                                || teacher.name.trim().isEmpty()) {
                            continue;
                        }

                        availableTeachers.add(teacher);
                    }

                    if (availableTeachers.isEmpty()) {

                        Toast.makeText(
                                this,
                                "선택할 수 있는 교사 정보가 없습니다.",
                                Toast.LENGTH_LONG
                        ).show();

                        reloadRequests();
                        return;
                    }

                    String[] teacherNames =
                            new String[availableTeachers.size()];

                    for (int i = 0; i < availableTeachers.size(); i++) {

                        teacherNames[i] =
                                availableTeachers.get(i).name.trim();
                    }

                    AlertDialog dialog = new AlertDialog.Builder(this)
                            .setTitle(className + " 담임 교사 선택")
                            .setMessage(
                                    "반을 담당할 교사를 선택해 주세요."
                            )
                            .setItems(teacherNames, (dialogInterface, which) -> {

                                User selectedTeacher =
                                        availableTeachers.get(which);

                                createTeacherClass(
                                        item,
                                        selectedTeacher
                                );
                            })
                            .setNegativeButton("취소", (dialogInterface, which) -> {
                                reloadRequests();
                            })
                            .create();

                    showStyledDialog(
                            dialog,
                            className + " 담임 교사 선택",
                            0xFFFFB21E
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    showError(
                            "담임 교사 목록을 불러오지 못했습니다.",
                            e
                    );

                    reloadRequests();
                });
    }

    // 선택한 교사를 담임으로 반 생성
    void createTeacherClass(
            RequestItem item,
            User selectedTeacher
    ) {

        if (item == null
                || item.className == null
                || item.className.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "반 이름을 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            reloadRequests();
            return;
        }

        if (selectedTeacher == null
                || selectedTeacher.user_id == null
                || selectedTeacher.user_id.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "선택한 교사 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (currentKgId == null || currentKgId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "소속 원 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String className = item.className.trim();
        String selectedTeacherUid = selectedTeacher.user_id.trim();

        // 선택한 교사의 UID를 담임으로 지정
        kindergartenRepository.createClass(
                        currentKgId,
                        className,
                        selectedTeacherUid
                )
                .addOnSuccessListener(createdClassId -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Toast.makeText(
                            this,
                            className + " 생성 완료\n"
                                    + selectedTeacher.name + " 선생님이 담임으로 지정되었습니다.",
                            Toast.LENGTH_LONG
                    ).show();

                    reloadRequests();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    showError(
                            "반 생성에 실패했습니다.",
                            e
                    );

                    // 승인 상태는 유지하고 담임 교사 선택을 다시 할 수 있도록 함
                    showCreateTeacherClassDialog(item);
                });
    }

    void reloadRequests() {

        isLoading = false;
        loadRequests();
    }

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

    GradientDrawable rounded(int color, int radius) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));

        return drawable;
    }

    int dp(float value) {

        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }
}