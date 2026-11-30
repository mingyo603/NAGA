package com.example.naga.ui.center;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.MainActivity;
import com.example.naga.R;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.ui.teacher.MainTeacherActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class CenterJoinSuccessActivity extends AppCompatActivity {

    private static final int ORANGE = Color.parseColor("#FFB21E");
    private static final int DARK = Color.parseColor("#333333");
    private static final int GRAY = Color.parseColor("#D0D0D0");
    private static final int BORDER = Color.parseColor("#F0E3C0");
    private static final int RED = Color.parseColor("#E53935");

    private TextView tvCenterName;
    private View btnConfirm;

    private FirebaseAuth firebaseAuth;
    private FirebaseFirestore db;

    private KindergartenRepository kindergartenRepository;

    private String centerId;
    private String centerName;

    private boolean isProcessing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.request_accepted);

        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        kindergartenRepository = new KindergartenRepository();

        tvCenterName = findViewById(R.id.tv_center_name);
        btnConfirm = findViewById(R.id.btn_confirm);

        centerId = getIntent().getStringExtra("centerId");
        centerName = getIntent().getStringExtra("centerName");

        if (centerName != null && !centerName.trim().isEmpty()) {
            tvCenterName.setText(centerName);
        }

        btnConfirm.setOnClickListener(v -> handleConfirm());
    }

    // 확인 버튼
    private void handleConfirm() {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (isProcessing) {
            return;
        }

        isProcessing = true;
        btnConfirm.setEnabled(false);

        String uid = currentUser.getUid();

        db.collection(FirestorePaths.USERS)
                .document(uid)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!snapshot.exists()) {
                        showError("사용자 정보를 찾을 수 없습니다.");
                        return;
                    }

                    String role = snapshot.getString("role");

                    if (UserRole.PARENT.name().equals(role)) {

                        moveToParentMain();

                    } else if (UserRole.TEACHER.name().equals(role)) {

                        String kgId = snapshot.getString("kg_id");

                        if (kgId == null || kgId.trim().isEmpty()) {
                            showError("소속 유치원 정보를 찾을 수 없습니다.");
                            return;
                        }

                        showClassNameDialog(kgId);

                    } else {
                        showError("사용자 역할을 확인할 수 없습니다.");
                    }
                })
                .addOnFailureListener(e -> {
                    showError("사용자 정보를 불러오지 못했습니다.");
                });
    }

    // 학부모 메인 화면 이동
    private void moveToParentMain() {

        Intent intent = new Intent(
                CenterJoinSuccessActivity.this,
                MainActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }

    // 교사 메인 화면 이동
    private void moveToTeacherMain(String classId) {

        Intent intent = new Intent(
                CenterJoinSuccessActivity.this,
                MainTeacherActivity.class
        );

        intent.putExtra("centerId", centerId);
        intent.putExtra("centerName", centerName);
        intent.putExtra("classId", classId);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }

    // 반 이름 입력창
    private void showClassNameDialog(String kgId) {

        LinearLayout content = createDialogContent();

        TextView message = createDialogMessage(
                "담당할 반 이름을 입력해 주세요."
        );

        EditText classNameInput = new EditText(this);

        classNameInput.setSingleLine(true);
        classNameInput.setHint("예: 햇살반");
        classNameInput.setTextSize(14);
        classNameInput.setTextColor(DARK);
        classNameInput.setHintTextColor(
                Color.parseColor("#AAAAAA")
        );

        classNameInput.setPadding(
                dp(14),
                dp(12),
                dp(14),
                dp(12)
        );

        GradientDrawable inputBackground =
                new GradientDrawable();

        inputBackground.setColor(Color.WHITE);
        inputBackground.setCornerRadius(dp(12));
        inputBackground.setStroke(dp(1), BORDER);

        classNameInput.setBackground(inputBackground);

        content.addView(message);

        LinearLayout.LayoutParams inputParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(48)
                );

        content.addView(classNameInput, inputParams);

        LinearLayout buttons = createButtonRow();

        TextView cancelButton = createDialogButton(
                "취소",
                false
        );

        TextView confirmButton = createDialogButton(
                "확인",
                false
        );

        buttons.addView(
                cancelButton,
                buttonLayoutParams()
        );

        buttons.addView(
                confirmButton,
                buttonLayoutParams()
        );

        content.addView(buttons);

        AlertDialog dialog = createCustomDialog(
                "담당 반 등록",
                content
        );

        cancelButton.setOnClickListener(v -> {
            dialog.dismiss();
            resetProcessing();
        });

        confirmButton.setOnClickListener(v -> {

            String className = classNameInput
                    .getText()
                    .toString()
                    .trim();

            if (className.isEmpty()) {
                classNameInput.setError(
                        "반 이름을 입력해주세요."
                );
                return;
            }

            if (isProcessing) {
                return;
            }

            isProcessing = true;
            confirmButton.setEnabled(false);
            cancelButton.setEnabled(false);

            kindergartenRepository.createClass(
                    kgId,
                    className
            ).addOnSuccessListener(classId -> {

                if (isFinishing() || isDestroyed()) {
                    return;
                }

                dialog.dismiss();

                Toast.makeText(
                        this,
                        "반 등록이 완료되었습니다.",
                        Toast.LENGTH_SHORT
                ).show();

                moveToTeacherMain(classId);

            }).addOnFailureListener(e -> {

                if (isFinishing() || isDestroyed()) {
                    return;
                }

                confirmButton.setEnabled(true);
                cancelButton.setEnabled(true);
                isProcessing = false;

                String errorMessage = e.getMessage();

                if (errorMessage == null
                        || errorMessage.trim().isEmpty()) {
                    errorMessage = "반 등록에 실패했습니다.";
                }

                Toast.makeText(
                        this,
                        errorMessage,
                        Toast.LENGTH_LONG
                ).show();
            });
        });

        showDialog(dialog);
    }

    // 다이얼로그 내용
    private LinearLayout createDialogContent() {

        LinearLayout content = new LinearLayout(this);

        content.setOrientation(LinearLayout.VERTICAL);

        content.setPadding(
                dp(24),
                dp(8),
                dp(24),
                dp(20)
        );

        return content;
    }

    // 안내 문구
    private TextView createDialogMessage(String message) {

        TextView textView = new TextView(this);

        textView.setText(message);
        textView.setTextColor(Color.parseColor("#666666"));
        textView.setTextSize(14);
        textView.setLineSpacing(dp(3), 1f);

        textView.setPadding(
                0,
                dp(4),
                0,
                dp(16)
        );

        return textView;
    }

    // 버튼 영역
    private LinearLayout createButtonRow() {

        LinearLayout row = new LinearLayout(this);

        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        row.setPadding(
                0,
                dp(18),
                0,
                0
        );

        return row;
    }

    // 다이얼로그 버튼
    private TextView createDialogButton(
            String text,
            boolean danger
    ) {

        TextView button = new TextView(this);

        button.setText(text);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(null, Typeface.BOLD);

        GradientDrawable background =
                new GradientDrawable();

        background.setCornerRadius(dp(24));

        if (danger) {

            background.setColor(RED);
            button.setTextColor(Color.WHITE);

        } else if ("취소".equals(text)) {

            background.setColor(
                    Color.parseColor("#F5F1E8")
            );

            button.setTextColor(
                    Color.parseColor("#777777")
            );

        } else {

            background.setColor(ORANGE);
            button.setTextColor(Color.WHITE);
        }

        button.setBackground(background);

        return button;
    }

    // 버튼 크기
    private LinearLayout.LayoutParams buttonLayoutParams() {

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        0,
                        dp(44),
                        1f
                );

        params.setMargins(
                dp(4),
                0,
                dp(4),
                0
        );

        return params;
    }

    // 커스텀 다이얼로그 생성
    private AlertDialog createCustomDialog(
            String title,
            LinearLayout content
    ) {

        LinearLayout card = new LinearLayout(this);

        card.setOrientation(LinearLayout.VERTICAL);

        card.setPadding(
                0,
                dp(20),
                0,
                dp(8)
        );

        card.setBackground(createDialogBackground());

        TextView titleView = new TextView(this);

        titleView.setText(title);
        titleView.setTextColor(DARK);
        titleView.setTextSize(18);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        titleParams.setMargins(
                dp(20),
                dp(4),
                dp(20),
                dp(12)
        );

        card.addView(titleView, titleParams);
        card.addView(content);

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setView(card)
                        .create();

        dialog.setCanceledOnTouchOutside(false);

        return dialog;
    }

    // 다이얼로그 표시
    private void showDialog(AlertDialog dialog) {

        dialog.show();

        Window window = dialog.getWindow();

        if (window != null) {

            window.setBackgroundDrawableResource(
                    android.R.color.transparent
            );

            WindowManager.LayoutParams params =
                    window.getAttributes();

            params.width = getResources()
                    .getDisplayMetrics()
                    .widthPixels - dp(48);

            params.height =
                    WindowManager.LayoutParams.WRAP_CONTENT;

            window.setAttributes(params);
        }
    }

    // 다이얼로그 배경
    private GradientDrawable createDialogBackground() {

        GradientDrawable background =
                new GradientDrawable();

        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(22));
        background.setStroke(dp(1), BORDER);

        return background;
    }

    // 오류 표시
    private void showError(String message) {

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
        ).show();

        resetProcessing();
    }

    // 처리 상태 초기화
    private void resetProcessing() {

        isProcessing = false;

        if (btnConfirm != null) {
            btnConfirm.setEnabled(true);
        }
    }

    // dp 변환
    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics()
                        .density
        );
    }
}
