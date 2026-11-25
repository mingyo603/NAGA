package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.example.naga.R;
import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.user.UserRepository;
import com.example.naga.ui.auth.LoginActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

public class TeacherMypageActivity extends AppCompatActivity {

    SwitchCompat switchPickupAlarm;
    SwitchCompat switchJoinAlarm;

    TextView btnEditProfile;
    TextView btnLogout;
    TextView btnWithdraw;
    TextView profileName;
    TextView profileInitial;

    final int ORANGE = Color.parseColor("#FFB21E");
    final int DARK = Color.parseColor("#333333");
    final int GRAY = Color.parseColor("#D0D0D0");
    final int RED = Color.parseColor("#E53935");
    final int BORDER = Color.parseColor("#F0E3C0");

    boolean isLoggingOut = false;
    boolean isLoadingAlarmSettings = false;
    boolean isWithdrawing = false;

    FirebaseFirestore db;
    AuthRepository authRepository;
    UserRepository userRepository;

    String userId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mypage_teacher);

        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.MYPAGE
        );

        db = FirebaseFirestore.getInstance();
        authRepository = new AuthRepository();
        userRepository = new UserRepository();

        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            userId = FirebaseAuth.getInstance()
                    .getCurrentUser()
                    .getUid();
        }

        switchPickupAlarm = findViewById(R.id.switch_pickup_alarm);
        switchJoinAlarm = findViewById(R.id.switch_join_alarm);

        btnEditProfile = findViewById(R.id.btn_edit_profile);
        btnLogout = findViewById(R.id.btn_logout);
        btnWithdraw = findViewById(R.id.btn_withdraw);

        profileName = findViewById(R.id.tv_profile_name);
        profileInitial = findViewById(R.id.tv_profile_initial);

        setupProfileStyle();

        setupSwitch(switchPickupAlarm);
        setupSwitch(switchJoinAlarm);

        loadAlarmSettings();

        // 하원 알림 변경
        switchPickupAlarm.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (isLoadingAlarmSettings) {
                        return;
                    }

                    saveAlarmSetting(
                            "pickupAlarmEnabled",
                            isChecked,
                            switchPickupAlarm
                    );
                }
        );

        // 가입 요청 알림 변경
        switchJoinAlarm.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (isLoadingAlarmSettings) {
                        return;
                    }

                    saveAlarmSetting(
                            "joinAlarmEnabled",
                            isChecked,
                            switchJoinAlarm
                    );
                }
        );

        // 프로필 수정
        btnEditProfile.setOnClickListener(v -> {

            Intent intent = new Intent(
                    TeacherMypageActivity.this,
                    EditProfileTActivity.class
            );

            startActivity(intent);

            overridePendingTransition(
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
            );
        });

        // 로그아웃
        btnLogout.setOnClickListener(v ->
                showLogoutConfirmDialog()
        );

        // 회원탈퇴
        btnWithdraw.setOnClickListener(v ->
                showWithdrawPasswordDialog()
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadProfile();
    }

    // 프로필 정보 불러오기
    void loadProfile() {

        String name = getSharedPreferences(
                "teacher_profile",
                MODE_PRIVATE
        ).getString("name", "김민지");

        if (name == null || name.trim().isEmpty()) {
            name = "김민지";
        }

        profileName.setText(name);
        profileInitial.setText(name.substring(0, 1));
    }

    // 프로필 스타일
    void setupProfileStyle() {

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor("#FFF0C5"));

        profileInitial.setBackground(circle);

        GradientDrawable editBackground = new GradientDrawable();
        editBackground.setColor(Color.parseColor("#FFF4D9"));
        editBackground.setCornerRadius(dp(30));
        editBackground.setStroke(dp(1), BORDER);

        btnEditProfile.setBackground(editBackground);
    }

    // 스위치 색상 설정
    void setupSwitch(SwitchCompat switchView) {

        int[][] states = new int[][] {
                new int[] { android.R.attr.state_checked },
                new int[] {}
        };

        int[] thumbColors = new int[] {
                Color.WHITE,
                Color.WHITE
        };

        int[] trackColors = new int[] {
                ORANGE,
                GRAY
        };

        switchView.setThumbTintList(
                new ColorStateList(states, thumbColors)
        );

        switchView.setTrackTintList(
                new ColorStateList(states, trackColors)
        );
    }

    // Firestore에서 알림 설정 불러오기
    void loadAlarmSettings() {

        if (userId == null) {
            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        isLoadingAlarmSettings = true;

        switchPickupAlarm.setEnabled(false);
        switchJoinAlarm.setEnabled(false);

        db.collection(FirestorePaths.USERS)
                .document(userId)
                .get()
                .addOnSuccessListener(document -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!document.exists()) {

                        isLoadingAlarmSettings = false;

                        Toast.makeText(
                                this,
                                "사용자 정보를 찾을 수 없습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        switchPickupAlarm.setEnabled(false);
                        switchJoinAlarm.setEnabled(false);
                        return;
                    }

                    Boolean pickupValue =
                            document.getBoolean("pickupAlarmEnabled");

                    Boolean joinValue =
                            document.getBoolean("joinAlarmEnabled");

                    // 기존 설정이 없는 경우 기본값 true
                    boolean pickupEnabled =
                            pickupValue == null || pickupValue;

                    boolean joinEnabled =
                            joinValue == null || joinValue;

                    switchPickupAlarm.setChecked(pickupEnabled);
                    switchJoinAlarm.setChecked(joinEnabled);

                    // 기존 사용자에게 기본 설정 저장
                    Map<String, Object> defaultSettings =
                            new HashMap<>();

                    if (pickupValue == null) {
                        defaultSettings.put(
                                "pickupAlarmEnabled",
                                true
                        );
                    }

                    if (joinValue == null) {
                        defaultSettings.put(
                                "joinAlarmEnabled",
                                true
                        );
                    }

                    if (!defaultSettings.isEmpty()) {

                        db.collection(FirestorePaths.USERS)
                                .document(userId)
                                .set(
                                        defaultSettings,
                                        SetOptions.merge()
                                )
                                .addOnFailureListener(e ->
                                        Toast.makeText(
                                                this,
                                                "기본 알림 설정 저장에 실패했습니다.",
                                                Toast.LENGTH_SHORT
                                        ).show()
                                );
                    }

                    isLoadingAlarmSettings = false;

                    switchPickupAlarm.setEnabled(true);
                    switchJoinAlarm.setEnabled(true);
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    isLoadingAlarmSettings = false;

                    switchPickupAlarm.setEnabled(false);
                    switchJoinAlarm.setEnabled(false);

                    Toast.makeText(
                            this,
                            "알림 설정을 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    // 알림 설정 Firestore에 저장
    void saveAlarmSetting(
            String fieldName,
            boolean isEnabled,
            SwitchCompat switchView
    ) {

        if (userId == null) {
            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // 저장 실패 시 원래 상태로 되돌리기 위한 값
        boolean previousValue = !isEnabled;

        Map<String, Object> settings = new HashMap<>();
        settings.put(fieldName, isEnabled);

        switchView.setEnabled(false);

        db.collection(FirestorePaths.USERS)
                .document(userId)
                .set(settings, SetOptions.merge())
                .addOnSuccessListener(unused -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    switchView.setEnabled(true);

                    Toast.makeText(
                            this,
                            "알림 설정이 저장되었습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    // 저장 실패 시 이전 상태로 복구
                    isLoadingAlarmSettings = true;
                    switchView.setChecked(previousValue);
                    isLoadingAlarmSettings = false;

                    switchView.setEnabled(true);

                    Toast.makeText(
                            this,
                            "알림 설정 저장에 실패했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    // 로그아웃 확인창
    void showLogoutConfirmDialog() {

        new AlertDialog.Builder(this)
                .setTitle("로그아웃")
                .setMessage("로그아웃 하시겠어요?")
                .setNegativeButton("취소", null)
                .setPositiveButton(
                        "로그아웃",
                        (dialog, which) -> logout()
                )
                .show();
    }

    // AuthRepository를 통한 로그아웃
    void logout() {

        if (isLoggingOut) {
            return;
        }

        isLoggingOut = true;
        btnLogout.setEnabled(false);

        authRepository.logout()
                .addOnCompleteListener(this, task -> {

                    if (!task.isSuccessful()) {
                        Toast.makeText(
                                this,
                                "로그아웃 처리 중 일부 작업에 실패했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    moveToLogin();
                });
    }

    // 회원탈퇴 비밀번호 확인
    void showWithdrawPasswordDialog() {

        if (isWithdrawing) {
            return;
        }

        LinearLayout content = createDialogContent();

        TextView message = createDialogMessage(
                "회원탈퇴를 진행하려면 현재 비밀번호를 입력해 주세요."
        );

        EditText passwordInput = new EditText(this);

        passwordInput.setSingleLine(true);
        passwordInput.setHint("비밀번호 입력");
        passwordInput.setTextSize(14);
        passwordInput.setTextColor(DARK);
        passwordInput.setHintTextColor(
                Color.parseColor("#AAAAAA")
        );

        passwordInput.setInputType(
                InputType.TYPE_CLASS_TEXT |
                        InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        passwordInput.setPadding(
                dp(14),
                dp(12),
                dp(14),
                dp(12)
        );

        GradientDrawable inputBackground = new GradientDrawable();
        inputBackground.setColor(Color.WHITE);
        inputBackground.setCornerRadius(dp(12));
        inputBackground.setStroke(dp(1), BORDER);

        passwordInput.setBackground(inputBackground);

        content.addView(message);
        content.addView(passwordInput);

        AlertDialog dialog = createCustomDialog(
                "회원탈퇴",
                content
        );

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

        cancelButton.setOnClickListener(v ->
                dialog.dismiss()
        );

        confirmButton.setOnClickListener(v -> {

            String password =
                    passwordInput.getText().toString();

            if (password.trim().isEmpty()) {
                passwordInput.setError(
                        "비밀번호를 입력해주세요."
                );
                return;
            }

            if (FirebaseAuth.getInstance().getCurrentUser() == null) {
                Toast.makeText(
                        this,
                        "로그인 정보를 확인할 수 없습니다.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            dialog.dismiss();

            // 비밀번호는 최종 확인 후 UserRepository로 전달
            showWithdrawConfirmDialog(password);
        });

        showDialog(dialog);
    }

    // 회원탈퇴 최종 확인
    void showWithdrawConfirmDialog(String password) {

        showMessageDialog(
                "정말 탈퇴하시겠어요?",
                "회원탈퇴를 진행하면 사용자 정보와 알림 정보, 로그인 계정이 삭제됩니다. 이 작업은 되돌릴 수 없습니다.",
                "탈퇴하기",
                "취소",
                true,
                () -> withdrawAccount(password)
        );
    }

    // 실제 회원탈퇴 처리
    void withdrawAccount(String password) {

        if (isWithdrawing) {
            return;
        }

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Toast.makeText(
                    this,
                    "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        isWithdrawing = true;

        btnWithdraw.setEnabled(false);
        btnLogout.setEnabled(false);
        btnEditProfile.setEnabled(false);

        userRepository.deleteCurrentAccount(password)
                .addOnSuccessListener(unused -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    // 로컬 프로필 정보 정리
                    getSharedPreferences(
                            "teacher_profile",
                            MODE_PRIVATE
                    ).edit().clear().apply();

                    Toast.makeText(
                            this,
                            "회원탈퇴가 완료되었습니다.",
                            Toast.LENGTH_SHORT
                    ).show();

                    moveToLogin();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    isWithdrawing = false;

                    btnWithdraw.setEnabled(true);
                    btnLogout.setEnabled(true);
                    btnEditProfile.setEnabled(true);

                    Toast.makeText(
                            this,
                            "회원탈퇴에 실패했습니다. 다시 시도해주세요.",
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // 공통 메시지 다이얼로그
    void showMessageDialog(
            String title,
            String message,
            String positiveText,
            String negativeText,
            boolean danger,
            Runnable action
    ) {

        LinearLayout content = createDialogContent();

        TextView messageView = createDialogMessage(message);
        content.addView(messageView);

        AlertDialog dialog = createCustomDialog(
                title,
                content
        );

        LinearLayout buttons = createButtonRow();

        if (negativeText != null) {

            TextView cancelButton = createDialogButton(
                    negativeText,
                    false
            );

            buttons.addView(
                    cancelButton,
                    buttonLayoutParams()
            );

            cancelButton.setOnClickListener(v ->
                    dialog.dismiss()
            );
        }

        TextView positiveButton = createDialogButton(
                positiveText,
                danger
        );

        buttons.addView(
                positiveButton,
                buttonLayoutParams()
        );

        content.addView(buttons);

        positiveButton.setOnClickListener(v -> {

            dialog.dismiss();

            if (action != null) {
                action.run();
            }
        });

        showDialog(dialog);
    }

    // 다이얼로그 내용 레이아웃
    LinearLayout createDialogContent() {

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

    // 다이얼로그 메시지
    TextView createDialogMessage(String message) {

        TextView textView = new TextView(this);

        textView.setText(message);
        textView.setTextColor(
                Color.parseColor("#666666")
        );

        textView.setTextSize(14);
        textView.setLineSpacing(dp(3), 1f);

        textView.setPadding(
                0,
                dp(4),
                0,
                dp(18)
        );

        return textView;
    }

    // 다이얼로그 버튼 행
    LinearLayout createButtonRow() {

        LinearLayout row = new LinearLayout(this);

        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(18), 0, 0);

        return row;
    }

    // 다이얼로그 버튼
    TextView createDialogButton(
            String text,
            boolean danger
    ) {

        TextView button = new TextView(this);

        button.setText(text);
        button.setTextSize(14);
        button.setTypeface(null, Typeface.BOLD);

        button.setGravity(Gravity.CENTER);

        button.setPadding(
                dp(10),
                dp(12),
                dp(10),
                dp(12)
        );

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(24));

        if (danger) {

            background.setColor(RED);
            button.setTextColor(Color.WHITE);

        } else if (text.equals("취소")) {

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
    LinearLayout.LayoutParams buttonLayoutParams() {

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        0,
                        dp(44),
                        1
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
    AlertDialog createCustomDialog(
            String title,
            LinearLayout content
    ) {

        LinearLayout card = new LinearLayout(this);

        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createDialogBackground());

        card.setPadding(
                0,
                dp(22),
                0,
                0
        );

        TextView titleView = new TextView(this);

        titleView.setText(title);
        titleView.setTextColor(DARK);
        titleView.setTextSize(18);
        titleView.setTypeface(null, Typeface.BOLD);

        titleView.setPadding(
                dp(24),
                0,
                dp(24),
                dp(12)
        );

        card.addView(titleView);
        card.addView(content);

        return new AlertDialog.Builder(this)
                .setView(card)
                .create();
    }

    // 다이얼로그 표시
    void showDialog(AlertDialog dialog) {

        dialog.show();

        if (dialog.getWindow() != null) {

            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );

            dialog.getWindow().setLayout(
                    getResources().getDisplayMetrics().widthPixels
                            - dp(48),
                    -2
            );
        }
    }

    // 다이얼로그 배경
    GradientDrawable createDialogBackground() {

        GradientDrawable background = new GradientDrawable();

        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(22));
        background.setStroke(dp(1), BORDER);

        return background;
    }

    // 로그인 화면으로 이동
    void moveToLogin() {

        Intent intent = new Intent(
                TeacherMypageActivity.this,
                LoginActivity.class
        );

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK |
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }

    // dp 변환
    int dp(int value) {

        return (int) (
                value * getResources().getDisplayMetrics().density
                        + 0.5f
        );
    }
}
