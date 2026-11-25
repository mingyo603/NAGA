package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.example.naga.R;
import com.example.naga.ui.auth.LoginActivity;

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mypage_teacher);

        BottomNavigationActivity.setup(this, BottomNavigationActivity.MYPAGE);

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

        // 로그아웃 확인창 없이 바로 로그인 화면으로 이동
        btnLogout.setOnClickListener(v -> moveToLogin());

        // 회원탈퇴
        btnWithdraw.setOnClickListener(v -> showWithdrawPasswordDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadProfile();
    }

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

    // 회원탈퇴 비밀번호 확인
    void showWithdrawPasswordDialog() {
        android.widget.LinearLayout content = createDialogContent();

        TextView message = createDialogMessage(
                "회원탈퇴를 진행하려면 비밀번호를 입력해 주세요."
        );

        android.widget.EditText passwordInput =
                new android.widget.EditText(this);

        passwordInput.setSingleLine(true);
        passwordInput.setHint("비밀번호 입력");
        passwordInput.setTextSize(14);
        passwordInput.setTextColor(DARK);
        passwordInput.setHintTextColor(Color.parseColor("#AAAAAA"));
        passwordInput.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT |
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        );
        passwordInput.setPadding(dp(14), dp(12), dp(14), dp(12));

        GradientDrawable inputBackground = new GradientDrawable();
        inputBackground.setColor(Color.WHITE);
        inputBackground.setCornerRadius(dp(12));
        inputBackground.setStroke(dp(1), BORDER);
        passwordInput.setBackground(inputBackground);

        content.addView(message);
        content.addView(passwordInput);

        AlertDialog dialog = createCustomDialog("회원탈퇴", content);

        android.widget.LinearLayout buttons = createButtonRow();

        TextView cancelButton = createDialogButton("취소", false);
        TextView confirmButton = createDialogButton("확인", false);

        buttons.addView(cancelButton, buttonLayoutParams());
        buttons.addView(confirmButton, buttonLayoutParams());

        content.addView(buttons);

        cancelButton.setOnClickListener(v -> dialog.dismiss());

        confirmButton.setOnClickListener(v -> {
            String password = passwordInput.getText().toString();

            if (password.equals("12345678")) {
                dialog.dismiss();
                showWithdrawConfirmDialog();
            } else {
                passwordInput.setError("비밀번호가 일치하지 않습니다.");
            }
        });

        showDialog(dialog);
    }

    void showWithdrawConfirmDialog() {
        showMessageDialog(
                "정말 탈퇴하시겠어요?",
                "회원탈퇴를 진행하면 로그인 화면으로 이동합니다.",
                "탈퇴하기",
                "취소",
                true,
                this::moveToLogin
        );
    }

    void showMessageDialog(
            String title,
            String message,
            String positiveText,
            String negativeText,
            boolean danger,
            Runnable action
    ) {
        android.widget.LinearLayout content = createDialogContent();

        TextView messageView = createDialogMessage(message);
        content.addView(messageView);

        AlertDialog dialog = createCustomDialog(title, content);

        android.widget.LinearLayout buttons = createButtonRow();

        if (negativeText != null) {
            TextView cancelButton =
                    createDialogButton(negativeText, false);

            buttons.addView(cancelButton, buttonLayoutParams());

            cancelButton.setOnClickListener(v -> dialog.dismiss());
        }

        TextView positiveButton =
                createDialogButton(positiveText, danger);

        buttons.addView(positiveButton, buttonLayoutParams());
        content.addView(buttons);

        positiveButton.setOnClickListener(v -> {
            dialog.dismiss();

            if (action != null) {
                action.run();
            }
        });

        showDialog(dialog);
    }

    android.widget.LinearLayout createDialogContent() {
        android.widget.LinearLayout content =
                new android.widget.LinearLayout(this);

        content.setOrientation(
                android.widget.LinearLayout.VERTICAL
        );

        content.setPadding(dp(24), dp(8), dp(24), dp(20));

        return content;
    }

    TextView createDialogMessage(String message) {
        TextView textView = new TextView(this);

        textView.setText(message);
        textView.setTextColor(Color.parseColor("#666666"));
        textView.setTextSize(14);
        textView.setLineSpacing(dp(3), 1f);
        textView.setPadding(0, dp(4), 0, dp(18));

        return textView;
    }

    android.widget.LinearLayout createButtonRow() {
        android.widget.LinearLayout row =
                new android.widget.LinearLayout(this);

        row.setOrientation(
                android.widget.LinearLayout.HORIZONTAL
        );

        row.setGravity(android.view.Gravity.CENTER);
        row.setPadding(0, dp(18), 0, 0);

        return row;
    }

    TextView createDialogButton(String text, boolean danger) {
        TextView button = new TextView(this);

        button.setText(text);
        button.setTextSize(14);
        button.setTypeface(null, Typeface.BOLD);
        button.setGravity(android.view.Gravity.CENTER);
        button.setPadding(dp(10), dp(12), dp(10), dp(12));

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(24));

        if (danger) {
            background.setColor(RED);
            button.setTextColor(Color.WHITE);
        } else if (text.equals("취소")) {
            background.setColor(Color.parseColor("#F5F1E8"));
            button.setTextColor(Color.parseColor("#777777"));
        } else {
            background.setColor(ORANGE);
            button.setTextColor(Color.WHITE);
        }

        button.setBackground(background);

        return button;
    }

    android.widget.LinearLayout.LayoutParams buttonLayoutParams() {
        android.widget.LinearLayout.LayoutParams params =
                new android.widget.LinearLayout.LayoutParams(
                        0,
                        dp(44),
                        1
                );

        params.setMargins(dp(4), 0, dp(4), 0);

        return params;
    }

    AlertDialog createCustomDialog(
            String title,
            android.widget.LinearLayout content
    ) {
        android.widget.LinearLayout card =
                new android.widget.LinearLayout(this);

        card.setOrientation(
                android.widget.LinearLayout.VERTICAL
        );

        card.setBackground(createDialogBackground());
        card.setPadding(0, dp(22), 0, 0);

        TextView titleView = new TextView(this);

        titleView.setText(title);
        titleView.setTextColor(DARK);
        titleView.setTextSize(18);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setPadding(dp(24), 0, dp(24), dp(12));

        card.addView(titleView);
        card.addView(content);

        return new AlertDialog.Builder(this)
                .setView(card)
                .create();
    }

    void showDialog(AlertDialog dialog) {
        dialog.show();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );

            dialog.getWindow().setLayout(
                    getResources().getDisplayMetrics().widthPixels - dp(48),
                    -2
            );
        }
    }

    GradientDrawable createDialogBackground() {
        GradientDrawable background = new GradientDrawable();

        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(22));
        background.setStroke(dp(1), BORDER);

        return background;
    }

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

    int dp(int value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }
}
