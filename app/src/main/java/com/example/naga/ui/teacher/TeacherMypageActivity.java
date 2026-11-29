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
import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.user.UserRepository;
import com.example.naga.ui.auth.LoginActivity;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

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

    // 유치원명 및 반 정보
    TextView profileKindergartenClass;

    final int ORANGE = Color.parseColor("#FFB21E");
    final int DARK = Color.parseColor("#333333");
    final int GRAY = Color.parseColor("#D0D0D0");
    final int RED = Color.parseColor("#E53935");
    final int BORDER = Color.parseColor("#F0E3C0");

    boolean isLoggingOut = false;
    boolean isLoadingAlarmSettings = false;
    boolean isWithdrawing = false;
    boolean isSavingAlarmSettings = false;

    AuthRepository authRepository;
    UserRepository userRepository;
    FirebaseFirestore db;

    String userId;

    Map<String, Boolean> notificationSettings = new HashMap<>();

    final String PICKUP_ALARM_TYPE =
            NotiType.PICKUP_GUARDIAN_CHANGED.name();

    final String JOIN_ALARM_TYPE =
            NotiType.JOIN_REQUEST.name();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mypage_teacher);

        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.MYPAGE
        );

        authRepository = new AuthRepository();
        userRepository = new UserRepository();
        db = FirebaseFirestore.getInstance();

        FirebaseUser currentUser = authRepository.getCurrentUser();

        if (currentUser != null) {
            userId = currentUser.getUid();
        }

        switchPickupAlarm = findViewById(R.id.switch_pickup_alarm);
        switchJoinAlarm = findViewById(R.id.switch_join_alarm);

        btnEditProfile = findViewById(R.id.btn_edit_profile);
        btnLogout = findViewById(R.id.btn_logout);
        btnWithdraw = findViewById(R.id.btn_withdraw);

        profileName = findViewById(R.id.tv_profile_name);
        profileInitial = findViewById(R.id.tv_profile_initial);

        profileKindergartenClass =
                findViewById(R.id.tv_profile_kindergarten_class);

        setupProfileStyle();

        setupSwitch(switchPickupAlarm);
        setupSwitch(switchJoinAlarm);

        loadAlarmSettings();

        switchPickupAlarm.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (isLoadingAlarmSettings || isSavingAlarmSettings) {
                        return;
                    }

                    saveAlarmSetting(
                            PICKUP_ALARM_TYPE,
                            isChecked,
                            switchPickupAlarm
                    );
                }
        );

        switchJoinAlarm.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (isLoadingAlarmSettings || isSavingAlarmSettings) {
                        return;
                    }

                    saveAlarmSetting(
                            JOIN_ALARM_TYPE,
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

    // Firestore에서 실제 교사 프로필 정보 불러오기
    void loadProfile() {

        if (userId == null) {
            profileName.setText("이름 없음");
            profileInitial.setText("?");

            profileKindergartenClass.setText(
                    "유치원 · 반 정보 없음"
            );
            return;
        }

        userRepository.getUser(userId)
                .addOnSuccessListener(user -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    String name = "";

                    if (user != null && user.name != null) {
                        name = user.name.trim();
                    }

                    if (name.isEmpty()) {
                        name = "이름 없음";
                    }

                    profileName.setText(name);

                    profileInitial.setText(
                            name.equals("이름 없음")
                                    ? "?"
                                    : name.substring(0, 1)
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    profileName.setText("정보를 불러올 수 없습니다.");
                    profileInitial.setText("?");
                });

        // 유치원 및 반 정보 불러오기
        loadKindergartenClassInfo();
    }

    // 유치원명과 교사가 담당하는 반 정보 불러오기
    void loadKindergartenClassInfo() {

        if (userId == null) {
            profileKindergartenClass.setText(
                    "유치원 · 반 정보 없음"
            );
            return;
        }

        profileKindergartenClass.setText(
                "유치원 · 반 정보 불러오는 중"
        );

        // 1. users 문서에서 kg_id 조회
        db.collection("users")
                .document(userId)
                .get()
                .addOnSuccessListener(userDocument -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!userDocument.exists()) {
                        showKindergartenInfoUnavailable();
                        return;
                    }

                    String kindergartenId =
                            userDocument.getString("kg_id");

                    if (kindergartenId == null ||
                            kindergartenId.trim().isEmpty()) {

                        showKindergartenInfoUnavailable();
                        return;
                    }

                    // 2. 유치원 문서 조회
                    loadKindergartenName(kindergartenId);
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    showKindergartenInfoUnavailable();
                });
    }

    // 유치원 이름 조회
    void loadKindergartenName(String kindergartenId) {

        // 수정: 실제 Firestore 컬렉션 경로는 소문자 kindergartens
        db.collection("kindergartens")
                .document(kindergartenId)
                .get()
                .addOnSuccessListener(kindergartenDocument -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    String kindergartenName = "";

                    if (kindergartenDocument.exists()) {

                        kindergartenName = getFirstAvailableString(
                                kindergartenDocument,
                                "name",
                                "kindergarten_name",
                                "kg_name"
                        );
                    }

                    if (kindergartenName.isEmpty()) {
                        kindergartenName = "유치원";
                    }

                    // 3. 해당 교사의 담당 반 조회
                    loadTeacherClass(
                            kindergartenId,
                            kindergartenName
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    // 유치원 이름 조회에 실패해도 반 조회는 진행
                    loadTeacherClass(
                            kindergartenId,
                            "유치원"
                    );
                });
    }

    // 현재 교사가 담당하는 반 조회
    void loadTeacherClass(
            String kindergartenId,
            String kindergartenName
    ) {

        // 수정: 실제 Firestore 하위 컬렉션 경로는 소문자 classes
        db.collection("kindergartens")
                .document(kindergartenId)
                .collection("classes")
                .whereEqualTo("teacher_id", userId)
                .limit(1)
                .get()
                .addOnSuccessListener(querySnapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (querySnapshot.isEmpty()) {

                        profileKindergartenClass.setText(
                                kindergartenName + " · 담당 반 없음"
                        );

                        return;
                    }

                    DocumentSnapshot classDocument =
                            querySnapshot.getDocuments().get(0);

                    String className = getFirstAvailableString(
                            classDocument,
                            "name",
                            "class_name",
                            "className"
                    );

                    if (className.isEmpty()) {
                        className = "반 정보 없음";
                    }

                    profileKindergartenClass.setText(
                            kindergartenName + " · " + className
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    profileKindergartenClass.setText(
                            kindergartenName + " · 반 정보를 불러올 수 없습니다."
                    );
                });
    }

    // 문서에서 사용 가능한 문자열 필드 찾기
    String getFirstAvailableString(
            DocumentSnapshot document,
            String... fieldNames
    ) {

        if (document == null) {
            return "";
        }

        for (String fieldName : fieldNames) {

            String value = document.getString(fieldName);

            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }

        return "";
    }

    // 유치원 정보가 없는 경우
    void showKindergartenInfoUnavailable() {

        if (profileKindergartenClass != null) {
            profileKindergartenClass.setText(
                    "유치원 · 반 정보 없음"
            );
        }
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

        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };

        int[] thumbColors = new int[]{
                Color.WHITE,
                Color.WHITE
        };

        int[] trackColors = new int[]{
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

    // 알림 설정 불러오기
    void loadAlarmSettings() {

        if (userId == null) {

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            switchPickupAlarm.setEnabled(false);
            switchJoinAlarm.setEnabled(false);
            return;
        }

        isLoadingAlarmSettings = true;

        switchPickupAlarm.setEnabled(false);
        switchJoinAlarm.setEnabled(false);

        userRepository.getUserPrivate(userId)
                .addOnSuccessListener(userPrivate -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (userPrivate == null) {
                        handleAlarmLoadFailure();
                        return;
                    }

                    notificationSettings = new HashMap<>();

                    for (NotiType type : NotiType.values()) {
                        notificationSettings.put(type.name(), true);
                    }

                    if (userPrivate.notification_settings != null) {

                        for (NotiType type : NotiType.values()) {

                            Boolean savedValue =
                                    userPrivate.notification_settings.get(type.name());

                            if (savedValue != null) {
                                notificationSettings.put(
                                        type.name(),
                                        savedValue
                                );
                            }
                        }
                    }

                    boolean pickupEnabled = getAlarmSetting(
                            PICKUP_ALARM_TYPE
                    );

                    boolean joinEnabled = getAlarmSetting(
                            JOIN_ALARM_TYPE
                    );

                    switchPickupAlarm.setChecked(pickupEnabled);
                    switchJoinAlarm.setChecked(joinEnabled);

                    isLoadingAlarmSettings = false;

                    switchPickupAlarm.setEnabled(true);
                    switchJoinAlarm.setEnabled(true);
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    handleAlarmLoadFailure();
                });
    }

    // 알림 설정값 확인
    boolean getAlarmSetting(String notiType) {

        Boolean enabled = notificationSettings.get(notiType);

        return enabled == null || enabled;
    }

    // 알림 설정 저장
    void saveAlarmSetting(
            String notiType,
            boolean isEnabled,
            SwitchCompat switchView
    ) {

        if (userId == null) {

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            restoreAlarmSwitch(
                    switchView,
                    !isEnabled
            );

            return;
        }

        if (isSavingAlarmSettings) {
            return;
        }

        Map<String, Boolean> previousSettings =
                new HashMap<>(notificationSettings);

        notificationSettings.put(notiType, isEnabled);

        isSavingAlarmSettings = true;

        switchPickupAlarm.setEnabled(false);
        switchJoinAlarm.setEnabled(false);

        userRepository.updateNotificationSettings(
                userId,
                new HashMap<>(notificationSettings)
        ).addOnSuccessListener(unused -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isSavingAlarmSettings = false;

            switchPickupAlarm.setEnabled(true);
            switchJoinAlarm.setEnabled(true);

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            notificationSettings = previousSettings;

            restoreAlarmSwitch(
                    switchView,
                    !isEnabled
            );

            isSavingAlarmSettings = false;

            switchPickupAlarm.setEnabled(true);
            switchJoinAlarm.setEnabled(true);

            Toast.makeText(
                    this,
                    "알림 설정 저장에 실패했습니다.",
                    Toast.LENGTH_SHORT
            ).show();
        });
    }

    // 알림 설정 조회 실패 처리
    void handleAlarmLoadFailure() {

        isLoadingAlarmSettings = false;

        switchPickupAlarm.setEnabled(false);
        switchJoinAlarm.setEnabled(false);

        Toast.makeText(
                this,
                "알림 설정을 불러오지 못했습니다.",
                Toast.LENGTH_SHORT
        ).show();
    }

    // 스위치 상태 복구
    void restoreAlarmSwitch(
            SwitchCompat switchView,
            boolean checked
    ) {

        isLoadingAlarmSettings = true;
        switchView.setChecked(checked);
        isLoadingAlarmSettings = false;
    }

    // 로그아웃 확인창
    void showLogoutConfirmDialog() {

        showMessageDialog(
                "로그아웃",
                "로그아웃 하시겠어요?",
                "로그아웃",
                "취소",
                false,
                () -> logout()
        );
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

            if (authRepository.getCurrentUser() == null) {
                Toast.makeText(
                        this,
                        "로그인 정보를 확인할 수 없습니다.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            dialog.dismiss();

            showWithdrawConfirmDialog(password);
        });

        showDialog(dialog);
    }

    // 회원탈퇴 최종 확인
    void showWithdrawConfirmDialog(String password) {

        showMessageDialog(
                "회원탈퇴",
                "정말 탈퇴하시겠어요?\n\n회원탈퇴를 진행하면 사용자 정보와 알림 정보, 로그인 계정이 삭제됩니다. 이 작업은 되돌릴 수 없습니다.",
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

        if (authRepository.getCurrentUser() == null) {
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
