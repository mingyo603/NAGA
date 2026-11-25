package com.example.naga.ui.auth;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.R;

import java.util.Locale;

public class FindPWDActivity extends AppCompatActivity {

    ImageView ivBack;

    EditText etPhone, etCode;
    Button btnSendCode, btnVerify;

    TextView tvPhoneError;
    TextView tvTimer, tvMessage;
    TextView tvPhoneNotFound;

    LinearLayout layoutMessage, layoutPassword, layoutPasswordFields;

    EditText etPassword, etPasswordConfirm;
    ImageView ivPasswordEye, ivPasswordConfirmEye;
    TextView tvPasswordError, tvPasswordConfirmError;
    Button btnChangePassword;

    ScrollView scrollView;
    CountDownTimer countDownTimer;

    boolean isCodeSent = false;
    boolean isVerified = false;

    boolean isPasswordVisible = false;
    boolean isPasswordConfirmVisible = false;

    // ===== 테스트용 데이터 시작 =====
    final String testPhone = "01012345678";
    final String testCode = "123456";
    // ===== 테스트용 데이터 끝 =====

    final int orange = 0xFFFFB21E;
    final int gray = 0xFFCCCCCC;
    final int green = 0xFF3BA55C;
    final int red = 0xFFE53935;
    final int darkGray = 0xFF888888;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.find_pwd);

        ivBack = findViewById(R.id.iv_back);

        etPhone = findViewById(R.id.et_phone);
        etCode = findViewById(R.id.et_code);

        btnSendCode = findViewById(R.id.btn_send_code);
        btnVerify = findViewById(R.id.btn_verify);

        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvTimer = findViewById(R.id.tv_timer);
        tvMessage = findViewById(R.id.tv_message);
        tvPhoneNotFound = findViewById(R.id.tv_phone_not_found);

        layoutMessage = findViewById(R.id.layout_message);
        layoutPassword = findViewById(R.id.layout_password);
        layoutPasswordFields = findViewById(R.id.layout_password_fields);

        etPassword = findViewById(R.id.et_password);
        etPasswordConfirm = findViewById(R.id.et_password_confirm);

        ivPasswordEye = findViewById(R.id.iv_password_eye);
        ivPasswordConfirmEye = findViewById(R.id.iv_password_confirm_eye);

        tvPasswordError = findViewById(R.id.tv_password_error);
        tvPasswordConfirmError = findViewById(R.id.tv_password_confirm_error);

        btnChangePassword = findViewById(R.id.btn_change_password);

        scrollView = findViewById(R.id.scrollView);

        ivBack.setOnClickListener(v -> finish());

        setSendButtonEnabled(false);
        setVerifyButtonEnabled(false);
        setChangeButtonEnabled(false);

        layoutMessage.setVisibility(View.GONE);
        layoutPassword.setVisibility(View.GONE);
        layoutPasswordFields.setVisibility(View.GONE);

        tvPhoneNotFound.setVisibility(View.GONE);
        tvTimer.setVisibility(View.GONE);

        tvPasswordError.setVisibility(View.GONE);
        tvPasswordConfirmError.setVisibility(View.GONE);

        setupKeyboardScroll();

        setupAutoScroll(etPhone);
        setupAutoScroll(etCode);
        setupAutoScroll(etPassword);
        setupAutoScroll(etPasswordConfirm);

        setupPhoneWatcher();
        setupCodeWatcher();
        setupPasswordWatcher();

        btnSendCode.setOnClickListener(v -> sendCode());
        btnVerify.setOnClickListener(v -> verifyCode());

        ivPasswordEye.setOnClickListener(v -> togglePasswordVisibility());
        ivPasswordConfirmEye.setOnClickListener(v -> togglePasswordConfirmVisibility());

        btnChangePassword.setOnClickListener(v -> changePassword());
    }

    // 전화번호 입력 검사
    void setupPhoneWatcher() {
        etPhone.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

                resetVerification();

                String phone = s.toString().trim();

                if (phone.isEmpty()) {
                    tvPhoneError.setVisibility(View.GONE);
                    setSendButtonEnabled(false);

                } else if (!phone.startsWith("010")) {
                    showPhoneError("010으로 시작하는 전화번호를 입력해주세요.", red);
                    setSendButtonEnabled(false);

                } else if (phone.length() < 11) {
                    showPhoneError("전화번호 11자리를 입력해주세요.", red);
                    setSendButtonEnabled(false);

                } else if (isValidPhone(phone)) {
                    showPhoneError("전화번호 형식이 올바릅니다.", green);
                    setSendButtonEnabled(true);

                } else {
                    showPhoneError("올바른 전화번호를 입력해주세요.", red);
                    setSendButtonEnabled(false);
                }

                btnSendCode.setText("전송");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    void showPhoneError(String message, int color) {
        tvPhoneError.setText(message);
        tvPhoneError.setTextColor(color);
        tvPhoneError.setVisibility(View.VISIBLE);
    }

    boolean isValidPhone(String phone) {
        return phone.matches("^010[0-9]{8}$");
    }

    // 인증번호 입력 검사
    void setupCodeWatcher() {
        etCode.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

                String code = s.toString().trim();

                if (!isCodeSent || isVerified) {
                    setVerifyButtonEnabled(false);
                    return;
                }

                if (code.length() < 6) {
                    tvMessage.setText("인증번호 6자리를 입력해주세요.");
                    tvMessage.setTextColor(red);
                    layoutMessage.setVisibility(View.VISIBLE);
                    setVerifyButtonEnabled(false);

                } else {
                    tvMessage.setText("인증번호 6자리를 입력했습니다.");
                    tvMessage.setTextColor(green);
                    layoutMessage.setVisibility(View.VISIBLE);
                    setVerifyButtonEnabled(true);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    // 인증번호 전송
    void sendCode() {
        String phone = etPhone.getText().toString().trim();

        if (!isValidPhone(phone)) {
            showPhoneError("010으로 시작하는 전화번호 11자리를 입력해주세요.", red);
            setSendButtonEnabled(false);
            return;
        }

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = true;
        isVerified = false;

        btnSendCode.setText("재전송");

        etCode.setText("");

        btnVerify.setText("확인");
        setVerifyButtonEnabled(false);

        layoutMessage.setVisibility(View.VISIBLE);
        tvMessage.setText("인증번호를 전송하였습니다.");
        tvMessage.setTextColor(darkGray);

        tvTimer.setVisibility(View.VISIBLE);

        // 이전 결과 초기화
        layoutPassword.setVisibility(View.GONE);
        tvPhoneNotFound.setVisibility(View.GONE);
        layoutPasswordFields.setVisibility(View.GONE);

        etPassword.setText("");
        etPasswordConfirm.setText("");

        etPassword.setEnabled(true);
        etPasswordConfirm.setEnabled(true);

        tvPasswordError.setVisibility(View.GONE);
        tvPasswordConfirmError.setVisibility(View.GONE);

        setChangeButtonEnabled(false);

        // ===== 테스트용 인증번호 안내 시작 =====
        Toast.makeText(
                this,
                "테스트 인증번호: 123456",
                Toast.LENGTH_SHORT
        ).show();
        // ===== 테스트용 인증번호 안내 끝 =====

        startTimer();
    }

    // 5분 타이머
    void startTimer() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }

        countDownTimer = new CountDownTimer(5 * 60 * 1000, 1000) {

            @Override
            public void onTick(long millisUntilFinished) {
                int minutes = (int) (millisUntilFinished / 1000) / 60;
                int seconds = (int) (millisUntilFinished / 1000) % 60;

                tvTimer.setText(String.format(
                        Locale.KOREA,
                        "%02d:%02d",
                        minutes,
                        seconds
                ));
            }

            @Override
            public void onFinish() {
                isCodeSent = false;

                setVerifyButtonEnabled(false);

                tvTimer.setVisibility(View.GONE);

                tvMessage.setText("인증번호가 만료되었습니다. 다시 전송해주세요.");
                tvMessage.setTextColor(red);
            }

        }.start();
    }

    // 인증번호 확인
    void verifyCode() {
        String code = etCode.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();

        if (!isCodeSent) {
            tvMessage.setText("인증번호가 만료되었습니다. 다시 전송해주세요.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
            return;
        }

        if (code.length() != 6) {
            tvMessage.setText("인증번호 6자리를 입력해주세요.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
            setVerifyButtonEnabled(false);
            return;
        }

        if (code.equals(testCode)) {

            isVerified = true;
            isCodeSent = false;

            if (countDownTimer != null) {
                countDownTimer.cancel();
                countDownTimer = null;
            }

            tvTimer.setVisibility(View.GONE);

            // 인증 완료 후에도 버튼 글씨는 '확인' 그대로 유지
            btnVerify.setText("확인");
            setVerifyButtonEnabled(false);

            // 인증 완료 메시지
            layoutMessage.setVisibility(View.VISIBLE);
            tvMessage.setText("인증 완료");
            tvMessage.setTextColor(green);

            // ===== 테스트용 가입 여부 확인 시작 =====
            layoutPassword.setVisibility(View.VISIBLE);

            if (phone.equals(testPhone)) {

                // 가입된 전화번호
                tvPhoneNotFound.setVisibility(View.GONE);
                layoutPasswordFields.setVisibility(View.VISIBLE);

                etPassword.setEnabled(true);
                etPasswordConfirm.setEnabled(true);

                tvPasswordError.setVisibility(View.GONE);
                tvPasswordConfirmError.setVisibility(View.GONE);

                checkPassword();

            } else {

                // 가입되지 않은 전화번호
                tvPhoneNotFound.setText("해당 번호로 가입된 아이디가 없습니다.");
                tvPhoneNotFound.setTextColor(red);
                tvPhoneNotFound.setVisibility(View.VISIBLE);

                layoutPasswordFields.setVisibility(View.GONE);

                setChangeButtonEnabled(false);
            }
            // ===== 테스트용 가입 여부 확인 끝 =====

            scrollView.post(() ->
                    scrollView.fullScroll(View.FOCUS_DOWN)
            );

        } else {
            tvMessage.setText("인증번호가 일치하지 않습니다.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
        }
    }

    // 비밀번호 입력 감지
    void setupPasswordWatcher() {
        TextWatcher passwordWatcher = new TextWatcher() {

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                checkPassword();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };

        etPassword.addTextChangedListener(passwordWatcher);
        etPasswordConfirm.addTextChangedListener(passwordWatcher);
    }

    // 허용 문자 검사
    boolean containsOnlyAllowedCharacters(String password) {
        String allowedSpecial = "!@#$%^&*()-_=+[]{}|\\:;\"',.<>/?~`";

        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);

            boolean isEnglish = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z');

            boolean isNumber = c >= '0' && c <= '9';

            boolean isSpecial = allowedSpecial.indexOf(c) >= 0;

            if (!isEnglish && !isNumber && !isSpecial) {
                return false;
            }
        }

        return true;
    }

    // 비밀번호 유효성 검사
    boolean isValidPassword(String password) {
        return password.length() >= 8
                && containsOnlyAllowedCharacters(password);
    }

    // 새 비밀번호와 비밀번호 확인 검사
    void checkPassword() {
        String password = etPassword.getText().toString();
        String confirm = etPasswordConfirm.getText().toString();

        boolean passwordValid = isValidPassword(password);
        boolean confirmMatches = passwordValid && password.equals(confirm);

        if (password.isEmpty()) {
            tvPasswordError.setVisibility(View.GONE);
        } else {
            tvPasswordError.setVisibility(View.VISIBLE);

            if (passwordValid) {
                tvPasswordError.setText("사용 가능한 비밀번호입니다.");
                tvPasswordError.setTextColor(green);
            } else {
                tvPasswordError.setText(
                        "영문 대소문자, 숫자, 특수문자 사용 가능 (8자 이상)"
                );
                tvPasswordError.setTextColor(red);
            }
        }

        if (confirm.isEmpty()) {
            tvPasswordConfirmError.setVisibility(View.GONE);
        } else {
            tvPasswordConfirmError.setVisibility(View.VISIBLE);

            if (confirmMatches) {
                tvPasswordConfirmError.setText("비밀번호가 일치합니다.");
                tvPasswordConfirmError.setTextColor(green);
            } else {
                tvPasswordConfirmError.setText("일치하지 않습니다.");
                tvPasswordConfirmError.setTextColor(red);
            }
        }

        boolean canChange = isVerified
                && layoutPasswordFields.getVisibility() == View.VISIBLE
                && passwordValid
                && confirmMatches;

        setChangeButtonEnabled(canChange);
    }

    // 새 비밀번호 보기/숨기기
    void togglePasswordVisibility() {
        int position = etPassword.getSelectionStart();

        if (isPasswordVisible) {
            etPassword.setTransformationMethod(
                    PasswordTransformationMethod.getInstance()
            );

            ivPasswordEye.setImageResource(R.drawable.ic_eye_off);
            isPasswordVisible = false;

        } else {
            etPassword.setTransformationMethod(
                    HideReturnsTransformationMethod.getInstance()
            );

            ivPasswordEye.setImageResource(R.drawable.ic_eye);
            isPasswordVisible = true;
        }

        etPassword.setSelection(Math.max(position, 0));
    }

    // 비밀번호 확인 보기/숨기기
    void togglePasswordConfirmVisibility() {
        int position = etPasswordConfirm.getSelectionStart();

        if (isPasswordConfirmVisible) {
            etPasswordConfirm.setTransformationMethod(
                    PasswordTransformationMethod.getInstance()
            );

            ivPasswordConfirmEye.setImageResource(R.drawable.ic_eye_off);
            isPasswordConfirmVisible = false;

        } else {
            etPasswordConfirm.setTransformationMethod(
                    HideReturnsTransformationMethod.getInstance()
            );

            ivPasswordConfirmEye.setImageResource(R.drawable.ic_eye);
            isPasswordConfirmVisible = true;
        }

        etPasswordConfirm.setSelection(Math.max(position, 0));
    }

    // 비밀번호 변경
    void changePassword() {
        String password = etPassword.getText().toString();
        String confirm = etPasswordConfirm.getText().toString();

        if (!isVerified) {
            Toast.makeText(
                    this,
                    "먼저 전화번호 인증을 완료해주세요.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (!isValidPassword(password)) {
            Toast.makeText(
                    this,
                    "비밀번호 형식을 확인해주세요.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (!password.equals(confirm)) {
            Toast.makeText(
                    this,
                    "비밀번호가 일치하지 않습니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        // ===== 테스트용 비밀번호 변경 결과 시작 =====
        Toast.makeText(
                this,
                "비밀번호 변경이 완료되었습니다.",
                Toast.LENGTH_SHORT
        ).show();
        // ===== 테스트용 비밀번호 변경 결과 끝 =====
    }

    // 인증 상태 초기화
    void resetVerification() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = false;
        isVerified = false;

        if (etCode != null) {
            etCode.setText("");
        }

        if (layoutMessage != null) {
            layoutMessage.setVisibility(View.GONE);
        }

        if (layoutPassword != null) {
            layoutPassword.setVisibility(View.GONE);
        }

        if (layoutPasswordFields != null) {
            layoutPasswordFields.setVisibility(View.GONE);
        }

        if (tvPhoneNotFound != null) {
            tvPhoneNotFound.setVisibility(View.GONE);
            tvPhoneNotFound.setText("");
        }

        if (tvTimer != null) {
            tvTimer.setVisibility(View.GONE);
        }

        if (tvMessage != null) {
            tvMessage.setText("");
        }

        if (btnVerify != null) {
            btnVerify.setText("확인");
            setVerifyButtonEnabled(false);
        }

        if (etPassword != null) {
            etPassword.setText("");
            etPassword.setEnabled(true);
        }

        if (etPasswordConfirm != null) {
            etPasswordConfirm.setText("");
            etPasswordConfirm.setEnabled(true);
        }

        if (tvPasswordError != null) {
            tvPasswordError.setVisibility(View.GONE);
        }

        if (tvPasswordConfirmError != null) {
            tvPasswordConfirmError.setVisibility(View.GONE);
        }

        if (btnChangePassword != null) {
            setChangeButtonEnabled(false);
        }
    }

    // 전송 버튼 상태 변경
    void setSendButtonEnabled(boolean enabled) {
        btnSendCode.setEnabled(enabled);
        btnSendCode.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // 인증 확인 버튼 상태 변경
    void setVerifyButtonEnabled(boolean enabled) {
        btnVerify.setEnabled(enabled);
        btnVerify.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // 비밀번호 변경 버튼 상태 변경
    void setChangeButtonEnabled(boolean enabled) {
        btnChangePassword.setEnabled(enabled);
        btnChangePassword.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // 키보드가 올라올 때 ScrollView 여백 조정
    void setupKeyboardScroll() {
        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (v, insets) -> {
            Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());

            int bottom = Math.max(imeInsets.bottom, systemInsets.bottom);

            v.setPadding(
                    v.getPaddingLeft(),
                    v.getPaddingTop(),
                    v.getPaddingRight(),
                    bottom
            );

            return insets;
        });
    }

    // 입력창에 포커스가 오면 자동 스크롤
    void setupAutoScroll(EditText editText) {
        editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                scrollToFocusedView(v);
            }
        });
    }

    void scrollToFocusedView(View view) {
        scrollView.post(() -> {
            int[] location = new int[2];
            view.getLocationInWindow(location);

            int scrollLocation = location[1] - scrollView.getTop();

            scrollView.smoothScrollTo(
                    0,
                    scrollView.getScrollY() + scrollLocation - 180
            );
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }
    }
}
