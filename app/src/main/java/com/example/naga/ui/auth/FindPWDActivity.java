package com.example.naga.ui.auth;

import android.content.res.ColorStateList;
import android.os.Bundle;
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

    boolean isCodeSent = false;
    boolean isVerified = false;

    boolean isPasswordVisible = false;
    boolean isPasswordConfirmVisible = false;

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

                } else if (code.length() == 6) {
                    tvMessage.setText("인증번호를 입력했습니다. 확인을 눌러주세요.");
                    tvMessage.setTextColor(darkGray);
                    layoutMessage.setVisibility(View.VISIBLE);
                    setVerifyButtonEnabled(true);

                } else {
                    tvMessage.setText("인증번호 6자리를 입력해주세요.");
                    tvMessage.setTextColor(red);
                    layoutMessage.setVisibility(View.VISIBLE);
                    setVerifyButtonEnabled(false);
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

        resetVerification();

        /*
         * 실제 인증번호 전송은 서버 인증 기능 연결이 필요합니다.
         *
         * 전화번호로 가입 여부를 직접 Firestore에서 조회하지 않습니다.
         * Firestore 보안 규칙을 열어서 해결하지 않습니다.
         *
         * Cloud Function 등 서버 측 인증 기능을 연결한 뒤
         * 인증번호 전송 성공 콜백에서 isCodeSent = true로 변경해야 합니다.
         */

        layoutMessage.setVisibility(View.VISIBLE);
        tvMessage.setText("인증 서비스 연결이 필요합니다. 잠시 후 다시 시도해주세요.");
        tvMessage.setTextColor(red);

        setVerifyButtonEnabled(false);

        Toast.makeText(
                this,
                "전화번호 인증 기능이 아직 연결되지 않았습니다.",
                Toast.LENGTH_SHORT
        ).show();
    }

    // 인증번호 확인
    void verifyCode() {

        String code = etCode.getText().toString().trim();

        if (!isCodeSent) {
            tvMessage.setText("먼저 인증번호를 전송해주세요.");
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

        /*
         * 인증번호 검증은 서버에서 처리해야 합니다.
         * 클라이언트에 저장된 인증번호와 직접 비교하지 않습니다.
         *
         * 서버 검증 성공 응답을 받은 경우에만
         * isVerified = true로 변경해야 합니다.
         */

        tvMessage.setText("인증번호 확인 기능이 아직 연결되지 않았습니다.");
        tvMessage.setTextColor(red);
        layoutMessage.setVisibility(View.VISIBLE);

        setVerifyButtonEnabled(false);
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

        /*
         * 실제 비밀번호 변경은 서버 측 검증 및
         * Firebase Authentication 연동이 필요합니다.
         *
         * 서버에서 변경 성공 응답을 받기 전에는
         * 완료 메시지를 표시하면 안 됩니다.
         */

        Toast.makeText(
                this,
                "비밀번호 변경 기능이 아직 서버에 연결되지 않았습니다.",
                Toast.LENGTH_LONG
        ).show();
    }

    // 인증 상태 초기화
    void resetVerification() {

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

            Insets imeInsets = insets.getInsets(
                    WindowInsetsCompat.Type.ime()
            );

            Insets systemInsets = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
            );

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
    }
}
