package com.example.naga.ui.teacher;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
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
import com.google.android.material.button.MaterialButton;

import java.util.Locale;

public class EditProfileTActivity extends AppCompatActivity {

    ScrollView scrollView;

    EditText etName;
    EditText etPhone;
    EditText etCode;
    EditText etEmail;
    EditText etPassword;
    EditText etPasswordConfirm;

    MaterialButton btnResend;
    MaterialButton btnVerify;
    MaterialButton btnSave;

    ImageView icBack;
    ImageView btnShowPassword;
    ImageView btnShowPasswordConfirm;

    TextView tvNameError;
    TextView tvPhoneError;
    TextView tvCodeError;
    TextView tvEmailError;
    TextView tvPasswordError;
    TextView tvPasswordConfirmError;
    TextView tvTimer;

    CountDownTimer countDownTimer;

    boolean isCodeSent = false;
    boolean isVerified = false;
    boolean passwordVisible = false;
    boolean passwordConfirmVisible = false;

    int originalBottomPadding;

    final String TEST_CODE = "123456";

    final int ORANGE = 0xFFFFB300;
    final int GRAY = 0xFFD6D6D6;
    final int GREEN = 0xFF3BA55C;
    final int RED = 0xFFE53935;

    SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.edit_profile_teacher);

        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        );

        preferences = getSharedPreferences("teacher_profile", MODE_PRIVATE);

        bindViews();
        loadExistingInformation();

        icBack.setOnClickListener(v -> finish());

        setInitialMessages();
        setupPasswordEyes();

        setButtonEnabled(btnResend, false);
        setButtonEnabled(btnVerify, false);
        setButtonEnabled(btnSave, false);

        setupNameInput();
        setupPhoneInput();
        setupCodeInput();
        setupEmailInput();
        setupPasswordInput();

        setupAutoScrollInputs();
        setupKeyboardScroll();

        btnResend.setOnClickListener(v -> sendCode());
        btnVerify.setOnClickListener(v -> verifyCode());
        btnSave.setOnClickListener(v -> saveProfile());

        updateSaveButton();
    }

    void bindViews() {
        scrollView = findViewById(R.id.scrollView);

        icBack = findViewById(R.id.ic_back);

        etName = findViewById(R.id.et_name);
        etPhone = findViewById(R.id.et_phone);
        etCode = findViewById(R.id.et_code);
        etEmail = findViewById(R.id.et_email);
        etPassword = findViewById(R.id.et_password);
        etPasswordConfirm = findViewById(R.id.et_password_confirm);

        btnResend = findViewById(R.id.btn_resend);
        btnVerify = findViewById(R.id.btn_verify);
        btnSave = findViewById(R.id.btn_save);

        btnShowPassword = findViewById(R.id.iv_password_eye);
        btnShowPasswordConfirm = findViewById(R.id.iv_password_confirm_eye);

        tvNameError = findViewById(R.id.tv_name_error);
        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvCodeError = findViewById(R.id.tv_code_error);
        tvEmailError = findViewById(R.id.tv_email_error);
        tvPasswordError = findViewById(R.id.tv_password_error);
        tvPasswordConfirmError = findViewById(R.id.tv_password_confirm_error);
        tvTimer = findViewById(R.id.tv_timer);

        etPhone.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(11)
        });

        etCode.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(6)
        });
    }

    // 기존 이름과 이메일을 불러옵니다.
    // 휴대폰 번호와 비밀번호는 새로 입력하도록 비워 둡니다.
    void loadExistingInformation() {
        String name = preferences.getString("name", "김민지");
        String email = preferences.getString("email", "teacher@gmail.com");

        etName.setText(name);
        etEmail.setText(email);

        etPhone.setText("");
        etCode.setText("");
        etPassword.setText("");
        etPasswordConfirm.setText("");
    }

    void setInitialMessages() {
        hideMessage(tvNameError);
        hideMessage(tvPhoneError);
        hideMessage(tvCodeError);
        hideMessage(tvEmailError);
        hideMessage(tvPasswordError);
        hideMessage(tvPasswordConfirmError);

        btnResend.setText("전송");
        btnVerify.setText("인증 완료");

        tvTimer.setVisibility(View.GONE);
    }

    void showMessage(TextView textView, String message, int color) {
        textView.setText(message);
        textView.setTextColor(color);
        textView.setVisibility(View.VISIBLE);
    }

    void hideMessage(TextView textView) {
        textView.setVisibility(View.GONE);
    }

    void setButtonEnabled(MaterialButton button, boolean enabled) {
        button.setEnabled(enabled);
        button.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? ORANGE : GRAY)
        );
    }

    // 이름 검사
    void setupNameInput() {
        etName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String name = s.toString().trim();

                if (name.isEmpty()) {
                    hideMessage(tvNameError);
                } else {
                    showMessage(tvNameError, "이름이 입력되었습니다.", GREEN);
                }

                updateSaveButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        if (!etName.getText().toString().trim().isEmpty()) {
            showMessage(tvNameError, "이름이 입력되었습니다.", GREEN);
        }
    }

    // 휴대폰 번호 검사
    void setupPhoneInput() {
        etPhone.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String phone = s.toString().trim();

                resetVerification();

                if (phone.isEmpty()) {
                    hideMessage(tvPhoneError);
                    setButtonEnabled(btnResend, false);
                } else if (!phone.startsWith("010")) {
                    showMessage(
                            tvPhoneError,
                            "010으로 시작하는 전화번호를 입력해주세요.",
                            RED
                    );
                    setButtonEnabled(btnResend, false);
                } else if (phone.length() < 11) {
                    showMessage(
                            tvPhoneError,
                            "전화번호 11자리를 입력해주세요.",
                            RED
                    );
                    setButtonEnabled(btnResend, false);
                } else if (isValidPhone(phone)) {
                    showMessage(
                            tvPhoneError,
                            "전화번호 형식이 올바릅니다.",
                            GREEN
                    );
                    setButtonEnabled(btnResend, true);
                } else {
                    showMessage(
                            tvPhoneError,
                            "올바른 전화번호를 입력해주세요.",
                            RED
                    );
                    setButtonEnabled(btnResend, false);
                }

                updateSaveButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    boolean isValidPhone(String phone) {
        return phone.matches("^010[0-9]{8}$");
    }

    // 인증번호 입력 검사
    void setupCodeInput() {
        etCode.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String code = s.toString().trim();

                if (!isCodeSent || isVerified) {
                    setButtonEnabled(btnVerify, false);
                    hideMessage(tvCodeError);
                    return;
                }

                if (code.isEmpty()) {
                    hideMessage(tvCodeError);
                    setButtonEnabled(btnVerify, false);
                } else if (code.length() < 6) {
                    showMessage(
                            tvCodeError,
                            "인증번호 6자리를 입력해주세요.",
                            RED
                    );
                    setButtonEnabled(btnVerify, false);
                } else {
                    showMessage(
                            tvCodeError,
                            "인증번호 6자리를 입력했습니다.",
                            GREEN
                    );
                    setButtonEnabled(btnVerify, true);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    // 테스트 인증번호 전송
    void sendCode() {
        String phone = etPhone.getText().toString().trim();

        if (!isValidPhone(phone)) {
            showMessage(
                    tvPhoneError,
                    "010으로 시작하는 전화번호 11자리를 입력해주세요.",
                    RED
            );
            return;
        }

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = true;
        isVerified = false;

        btnResend.setText("재전송");
        btnVerify.setText("인증 완료");

        etCode.setText("");

        hideMessage(tvCodeError);
        setButtonEnabled(btnVerify, false);

        tvTimer.setVisibility(View.VISIBLE);
        tvTimer.setText("05:00");

        startTimer();

        Toast.makeText(
                this,
                "인증번호가 전송되었습니다. (테스트 번호: 123456)",
                Toast.LENGTH_SHORT
        ).show();

        updateSaveButton();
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

                tvTimer.setText(
                        String.format(
                                Locale.KOREA,
                                "%02d:%02d",
                                minutes,
                                seconds
                        )
                );
            }

            @Override
            public void onFinish() {
                isCodeSent = false;
                isVerified = false;

                tvTimer.setVisibility(View.GONE);

                showMessage(
                        tvCodeError,
                        "인증번호가 만료되었습니다. 다시 전송해주세요.",
                        RED
                );

                setButtonEnabled(btnVerify, false);
                updateSaveButton();
            }
        }.start();
    }

    // 인증번호 확인
    void verifyCode() {
        String code = etCode.getText().toString().trim();

        if (!isCodeSent) {
            showMessage(
                    tvCodeError,
                    "먼저 인증번호를 전송해주세요.",
                    RED
            );
            return;
        }

        if (code.length() != 6) {
            showMessage(
                    tvCodeError,
                    "인증번호 6자리를 입력해주세요.",
                    RED
            );
            return;
        }

        if (code.equals(TEST_CODE)) {
            isVerified = true;
            isCodeSent = false;

            if (countDownTimer != null) {
                countDownTimer.cancel();
                countDownTimer = null;
            }

            tvTimer.setVisibility(View.GONE);

            showMessage(
                    tvCodeError,
                    "휴대폰 인증이 완료되었습니다.",
                    GREEN
            );

            btnVerify.setText("인증 성공");
            setButtonEnabled(btnVerify, false);
            setButtonEnabled(btnResend, false);

        } else {
            showMessage(
                    tvCodeError,
                    "인증번호가 일치하지 않습니다.",
                    RED
            );
        }

        updateSaveButton();
    }

    // 인증 초기화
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

        if (btnVerify != null) {
            btnVerify.setText("인증 완료");
            setButtonEnabled(btnVerify, false);
        }

        if (btnResend != null) {
            btnResend.setText("전송");
        }

        if (tvTimer != null) {
            tvTimer.setVisibility(View.GONE);
        }

        if (tvCodeError != null) {
            hideMessage(tvCodeError);
        }
    }

    // 이메일 형식 검사
    boolean isValidEmail(String email) {
        return android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches();
    }

    void setupEmailInput() {
        etEmail.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String email = s.toString().trim();

                if (email.isEmpty()) {
                    hideMessage(tvEmailError);
                } else if (isValidEmail(email)) {
                    showMessage(
                            tvEmailError,
                            "사용 가능한 이메일 형식입니다.",
                            GREEN
                    );
                } else {
                    showMessage(
                            tvEmailError,
                            "올바른 이메일 형식으로 입력해주세요.",
                            RED
                    );
                }

                updateSaveButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        if (isValidEmail(etEmail.getText().toString().trim())) {
            showMessage(
                    tvEmailError,
                    "사용 가능한 이메일 형식입니다.",
                    GREEN
            );
        }
    }

    // 비밀번호에 사용할 수 있는 문자 검사
    boolean containsOnlyAllowedCharacters(String password) {
        return password.matches("[A-Za-z0-9!@#$%^&*()_+=\\-\\[\\]{}|\\\\:;\"'<>,.?/~`]+");
    }

    // 비밀번호 형식 검사
    boolean isValidPassword(String password) {
        return password.length() >= 8
                && containsOnlyAllowedCharacters(password);
    }

    void setupPasswordInput() {
        TextWatcher passwordWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                checkPasswordMessages();
                updateSaveButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };

        etPassword.addTextChangedListener(passwordWatcher);
        etPasswordConfirm.addTextChangedListener(passwordWatcher);
    }

    // 비밀번호 및 확인 문구 검사
    void checkPasswordMessages() {
        String password = etPassword.getText().toString();
        String confirmPassword = etPasswordConfirm.getText().toString();

        if (password.isEmpty()) {
            hideMessage(tvPasswordError);
        } else if (isValidPassword(password)) {
            showMessage(
                    tvPasswordError,
                    "사용 가능한 비밀번호입니다.",
                    GREEN
            );
        } else if (!containsOnlyAllowedCharacters(password)) {
            showMessage(
                    tvPasswordError,
                    "영문 대소문자, 숫자, 특수문자만 사용할 수 있습니다.",
                    RED
            );
        } else {
            showMessage(
                    tvPasswordError,
                    "영문 대소문자, 숫자, 특수문자 사용 가능 (8자 이상)",
                    RED
            );
        }

        if (password.isEmpty() && confirmPassword.isEmpty()) {
            hideMessage(tvPasswordConfirmError);
        } else if (isValidPassword(password)
                && password.equals(confirmPassword)) {
            showMessage(
                    tvPasswordConfirmError,
                    "비밀번호가 일치합니다.",
                    GREEN
            );
        } else {
            showMessage(
                    tvPasswordConfirmError,
                    "비밀번호가 일치하지 않습니다.",
                    RED
            );
        }
    }

    // 비밀번호 표시 / 숨김
    void setupPasswordEyes() {
        btnShowPassword.setImageResource(R.drawable.ic_eye_off);
        btnShowPasswordConfirm.setImageResource(R.drawable.ic_eye_off);

        btnShowPassword.setOnClickListener(v -> {
            int cursor = etPassword.getSelectionStart();

            if (passwordVisible) {
                etPassword.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );
                btnShowPassword.setImageResource(R.drawable.ic_eye_off);
                passwordVisible = false;
            } else {
                etPassword.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );
                btnShowPassword.setImageResource(R.drawable.ic_eye);
                passwordVisible = true;
            }

            if (cursor >= 0) {
                etPassword.setSelection(
                        Math.min(cursor, etPassword.length())
                );
            }
        });

        btnShowPasswordConfirm.setOnClickListener(v -> {
            int cursor = etPasswordConfirm.getSelectionStart();

            if (passwordConfirmVisible) {
                etPasswordConfirm.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );
                btnShowPasswordConfirm.setImageResource(R.drawable.ic_eye_off);
                passwordConfirmVisible = false;
            } else {
                etPasswordConfirm.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );
                btnShowPasswordConfirm.setImageResource(R.drawable.ic_eye);
                passwordConfirmVisible = true;
            }

            if (cursor >= 0) {
                etPasswordConfirm.setSelection(
                        Math.min(cursor, etPasswordConfirm.length())
                );
            }
        });
    }

    // 모든 입력 조건 확인
    void updateSaveButton() {
        if (btnSave == null) {
            return;
        }

        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();
        String confirmPassword = etPasswordConfirm.getText().toString();

        boolean passwordEmpty = password.isEmpty() && confirmPassword.isEmpty();

        boolean passwordValid = passwordEmpty ||
                (isValidPassword(password) && password.equals(confirmPassword));

        boolean canSave =
                !name.isEmpty()
                        && isValidPhone(phone)
                        && isVerified
                        && isValidEmail(email)
                        && passwordValid;

        setButtonEnabled(btnSave, canSave);
    }

    // 저장
    void saveProfile() {
        updateSaveButton();

        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();
        String confirmPassword = etPasswordConfirm.getText().toString();

        if (name.isEmpty()) {
            showMessage(tvNameError, "이름을 입력해주세요.", RED);
            etName.requestFocus();
            return;
        }

        if (!isValidPhone(phone)) {
            showMessage(
                    tvPhoneError,
                    "010으로 시작하는 전화번호 11자리를 입력해주세요.",
                    RED
            );
            etPhone.requestFocus();
            return;
        }

        if (!isVerified) {
            showMessage(
                    tvCodeError,
                    "휴대폰 인증을 완료해주세요.",
                    RED
            );
            return;
        }

        if (!isValidEmail(email)) {
            showMessage(
                    tvEmailError,
                    "올바른 이메일 형식으로 입력해주세요.",
                    RED
            );
            etEmail.requestFocus();
            return;
        }

        boolean passwordEmpty = password.isEmpty() && confirmPassword.isEmpty();

        if (!passwordEmpty) {
            if (!isValidPassword(password)) {
                showMessage(
                        tvPasswordError,
                        "영문 대소문자, 숫자, 특수문자 사용 가능 (8자 이상)",
                        RED
                );
                etPassword.requestFocus();
                return;
            }

            if (!password.equals(confirmPassword)) {
                showMessage(
                        tvPasswordConfirmError,
                        "비밀번호가 일치하지 않습니다.",
                        RED
                );
                etPasswordConfirm.requestFocus();
                return;
            }
        }

        if (!btnSave.isEnabled()) {
            return;
        }

        // 이름, 휴대폰 번호, 이메일 저장
        preferences.edit()
                .putString("name", name)
                .putString("phone", phone)
                .putString("email", email)
                .apply();

        // 실제 비밀번호 변경은 Firebase 인증 연동 시 처리해야 합니다.
        Toast.makeText(
                this,
                "정보가 저장되었습니다.",
                Toast.LENGTH_SHORT
        ).show();

        setResult(RESULT_OK);
        finish();
    }

    // 키보드 자동 스크롤
    void setupAutoScrollInputs() {
        setupAutoScroll(etName);
        setupAutoScroll(etPhone);
        setupAutoScroll(etCode);
        setupAutoScroll(etEmail);
        setupAutoScroll(etPassword);
        setupAutoScroll(etPasswordConfirm);
    }

    void setupAutoScroll(EditText editText) {
        editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                scrollToFocusedView(editText);
            }
        });
    }

    void setupKeyboardScroll() {
        originalBottomPadding = scrollView.getPaddingBottom();
        scrollView.setClipToPadding(false);

        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (view, insets) -> {
            Insets imeInsets = insets.getInsets(
                    WindowInsetsCompat.Type.ime()
            );

            int keyboardHeight = imeInsets.bottom;

            view.setPadding(
                    view.getPaddingLeft(),
                    view.getPaddingTop(),
                    view.getPaddingRight(),
                    originalBottomPadding + keyboardHeight
            );

            if (keyboardHeight > 0) {
                View focusedView = getCurrentFocus();

                if (focusedView != null) {
                    scrollToFocusedView(focusedView);
                }
            }

            return insets;
        });

        ViewCompat.requestApplyInsets(scrollView);
    }

    void scrollToFocusedView(View focusedView) {
        scrollView.postDelayed(() -> {
            if (focusedView == null || !focusedView.hasFocus()) {
                return;
            }

            Rect rect = new Rect();
            focusedView.getDrawingRect(rect);

            scrollView.offsetDescendantRectToMyCoords(
                    focusedView,
                    rect
            );

            int visibleTop =
                    scrollView.getScrollY() + scrollView.getPaddingTop();

            int visibleBottom =
                    scrollView.getScrollY()
                            + scrollView.getHeight()
                            - scrollView.getPaddingBottom();

            int margin = (int) (16 * getResources()
                    .getDisplayMetrics().density);

            if (rect.bottom > visibleBottom - margin) {
                int distance = rect.bottom - visibleBottom + margin;
                scrollView.smoothScrollBy(0, distance);

            } else if (rect.top < visibleTop + margin) {
                int distance = rect.top - visibleTop - margin;
                scrollView.smoothScrollBy(0, distance);
            }

        }, 400);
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