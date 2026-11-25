package com.example.naga.ui.auth;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.R;
import com.example.naga.data.auth.AuthRepository;

public class FindPWDActivity extends AppCompatActivity {

    ImageView ivBack;
    EditText etEmail;
    Button btnSendReset;
    TextView tvEmailError;
    ScrollView scrollView;

    AuthRepository authRepository;

    boolean isSending = false;

    final int orange = 0xFFFFB21E;
    final int gray = 0xFFCCCCCC;
    final int green = 0xFF3BA55C;
    final int red = 0xFFE53935;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.find_pwd);

        authRepository = new AuthRepository();

        ivBack = findViewById(R.id.iv_back);
        etEmail = findViewById(R.id.et_email);
        btnSendReset = findViewById(R.id.btn_send_reset);
        tvEmailError = findViewById(R.id.tv_email_error);
        scrollView = findViewById(R.id.scrollView);

        ivBack.setOnClickListener(v -> finish());

        setSendButtonEnabled(false);
        tvEmailError.setVisibility(View.GONE);

        setupKeyboardScroll();
        setupEmailWatcher();

        btnSendReset.setOnClickListener(v -> sendPasswordReset());
    }

    // 이메일 입력 검사
    void setupEmailWatcher() {

        etEmail.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {

                String email = s.toString().trim();

                if (email.isEmpty()) {
                    tvEmailError.setVisibility(View.GONE);
                    setSendButtonEnabled(false);

                } else if (Patterns.EMAIL_ADDRESS.matcher(email).matches()) {

                    tvEmailError.setText("올바른 이메일 형식입니다.");
                    tvEmailError.setTextColor(green);
                    tvEmailError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(true);

                } else {

                    tvEmailError.setText("올바른 이메일 주소를 입력해주세요.");
                    tvEmailError.setTextColor(red);
                    tvEmailError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(false);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    // 비밀번호 재설정 이메일 전송
    void sendPasswordReset() {

        String email = etEmail.getText().toString().trim();

        if (email.isEmpty()) {
            tvEmailError.setText("이메일을 입력해주세요.");
            tvEmailError.setTextColor(red);
            tvEmailError.setVisibility(View.VISIBLE);
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tvEmailError.setText("올바른 이메일 주소를 입력해주세요.");
            tvEmailError.setTextColor(red);
            tvEmailError.setVisibility(View.VISIBLE);
            return;
        }

        if (isSending) {
            return;
        }

        isSending = true;
        setSendButtonEnabled(false);
        btnSendReset.setText("전송 중...");

        authRepository.sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> {

                    isSending = false;

                    btnSendReset.setText("전송 완료");

                    Toast.makeText(
                            FindPWDActivity.this,
                            "비밀번호 재설정 이메일을 전송했습니다.",
                            Toast.LENGTH_LONG
                    ).show();

                })
                .addOnFailureListener(e -> {

                    isSending = false;

                    btnSendReset.setText("재설정 이메일 보내기");
                    setSendButtonEnabled(true);

                    Toast.makeText(
                            FindPWDActivity.this,
                            "이메일 전송 실패: " + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // 버튼 상태 변경
    void setSendButtonEnabled(boolean enabled) {

        btnSendReset.setEnabled(enabled);

        btnSendReset.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // 키보드가 올라올 때 ScrollView 여백 조정
    void setupKeyboardScroll() {

        ViewCompat.setOnApplyWindowInsetsListener(
                scrollView,
                (v, insets) -> {

                    Insets imeInsets = insets.getInsets(
                            WindowInsetsCompat.Type.ime()
                    );

                    Insets systemInsets = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );

                    int bottom = Math.max(
                            imeInsets.bottom,
                            systemInsets.bottom
                    );

                    v.setPadding(
                            v.getPaddingLeft(),
                            v.getPaddingTop(),
                            v.getPaddingRight(),
                            bottom
                    );

                    return insets;
                }
        );
    }
}
