package com.example.naga.ui.auth;

import android.content.Intent;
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
import com.example.naga.data.auth.AuthRepository;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;

import java.util.Locale;

public class SignupInputTActivity extends AppCompatActivity {

    ScrollView scrollView;
    int originalBottomPadding;

    EditText etName;
    EditText etPhone;
    EditText etCode;
    EditText etEmail;
    EditText etPassword;
    EditText etPasswordConfirm;

    MaterialButton btnResend;
    MaterialButton btnVerify;
    MaterialButton btnNext;

    ImageView btnShowPassword;
    ImageView btnShowPasswordConfirm;
    ImageView icBack;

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
    boolean isSendingCode = false;

    String verificationId = "";
    PhoneAuthCredential phoneCredential;

    AuthRepository authRepository;

    final int ORANGE = 0xFFFFB300;
    final int GRAY = 0xFFD6D6D6;
    final int GREEN = 0xFF3BA55C;
    final int RED = 0xFFE53935;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.signup_input_teacher);

        authRepository = new AuthRepository();

        bindViews();

        icBack.setOnClickListener(v -> finish());

        setButtonEnabled(btnResend, false);
        setButtonEnabled(btnVerify, false);
        setButtonEnabled(btnNext, false);

        tvTimer.setVisibility(View.GONE);

        setInitialMessages();
        setupPasswordEyes();
        setupPhoneInput();
        setupCodeInput();
        setupEmailInput();
        setupPasswordInput();
        setupNameInput();
        setupAutoScrollInputs();
        setupKeyboardScroll();

        btnResend.setOnClickListener(v -> sendCode());
        btnVerify.setOnClickListener(v -> verifyCode());
        btnNext.setOnClickListener(v -> goNext());

        updateNextButton();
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
        btnNext = findViewById(R.id.btn_next);

        btnShowPassword = findViewById(R.id.iv_password_eye);
        btnShowPasswordConfirm = findViewById(R.id.iv_password_confirm_eye);

        tvNameError = findViewById(R.id.tv_name_error);
        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvCodeError = findViewById(R.id.tv_code_error);
        tvEmailError = findViewById(R.id.tv_email_error);
        tvPasswordError = findViewById(R.id.tv_password_error);
        tvPasswordConfirmError = findViewById(R.id.tv_password_confirm_error);
        tvTimer = findViewById(R.id.tv_timer);

        etName.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(5)
        });

        etPhone.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(11)
        });

        etCode.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(6)
        });
    }

    void setInitialMessages() {

        tvNameError.setVisibility(View.GONE);
        tvPhoneError.setVisibility(View.GONE);
        tvCodeError.setVisibility(View.GONE);
        tvEmailError.setVisibility(View.GONE);
        tvPasswordError.setVisibility(View.GONE);
        tvPasswordConfirmError.setVisibility(View.GONE);

        btnResend.setText("전송");
        btnVerify.setText("인증 완료");
        tvTimer.setText("05:00");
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

    void setupNameInput() {

        etName.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count
            ) {

                String name = s.toString().trim();

                if (name.isEmpty()) {
                    hideMessage(tvNameError);
                } else {
                    showMessage(
                            tvNameError,
                            "이름이 입력되었습니다.",
                            GREEN
                    );
                }

                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    void setupPhoneInput() {

        etPhone.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count
            ) {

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

                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    boolean isValidPhone(String phone) {
        return phone != null && phone.matches("^010[0-9]{8}$");
    }

    void setupCodeInput() {

        etCode.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count
            ) {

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
            public void afterTextChanged(Editable s) {}
        });
    }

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

        if (isSendingCode) {
            return;
        }

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isSendingCode = true;
        isCodeSent = false;
        isVerified = false;
        verificationId = "";
        phoneCredential = null;

        btnResend.setText("전송 중");
        setButtonEnabled(btnResend, false);
        setButtonEnabled(btnVerify, false);

        etCode.setText("");
        hideMessage(tvCodeError);

        PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
                new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {

                    @Override
                    public void onVerificationCompleted(
                            PhoneAuthCredential credential
                    ) {

                        phoneCredential = credential;
                        isVerified = true;
                        isCodeSent = false;
                        isSendingCode = false;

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
                        btnResend.setText("재전송");

                        setButtonEnabled(btnVerify, false);
                        setButtonEnabled(btnResend, true);

                        updateNextButton();
                    }

                    @Override
                    public void onVerificationFailed(FirebaseException e) {

                        isSendingCode = false;
                        isCodeSent = false;
                        isVerified = false;
                        phoneCredential = null;

                        btnResend.setText("전송");

                        setButtonEnabled(btnResend, true);
                        setButtonEnabled(btnVerify, false);

                        String message =
                                e != null && e.getMessage() != null
                                        ? e.getMessage()
                                        : "인증번호 발송에 실패했습니다.";

                        showMessage(tvPhoneError, message, RED);

                        Toast.makeText(
                                SignupInputTActivity.this,
                                "휴대폰 인증 요청에 실패했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        updateNextButton();
                    }

                    @Override
                    public void onCodeSent(
                            String id,
                            PhoneAuthProvider.ForceResendingToken token
                    ) {

                        super.onCodeSent(id, token);

                        verificationId = id;
                        isCodeSent = true;
                        isSendingCode = false;

                        btnResend.setText("재전송");
                        setButtonEnabled(btnResend, true);

                        showMessage(
                                tvPhoneError,
                                "인증번호를 전송했습니다.",
                                GREEN
                        );

                        tvTimer.setVisibility(View.VISIBLE);
                        startTimer();

                        Toast.makeText(
                                SignupInputTActivity.this,
                                "인증번호가 문자로 전송되었습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        updateNextButton();
                    }

                    @Override
                    public void onCodeAutoRetrievalTimeOut(String id) {
                        verificationId = id;
                    }
                };

        try {

            authRepository.sendPhoneVerificationCode(
                    this,
                    phone,
                    callbacks
            );

        } catch (Exception e) {

            isSendingCode = false;

            btnResend.setText("전송");
            setButtonEnabled(btnResend, true);

            showMessage(
                    tvPhoneError,
                    e.getMessage() == null
                            ? "인증번호 발송에 실패했습니다."
                            : e.getMessage(),
                    RED
            );
        }
    }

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
                phoneCredential = null;

                tvTimer.setVisibility(View.GONE);

                showMessage(
                        tvCodeError,
                        "인증 입력 시간이 만료되었습니다. 다시 전송해주세요.",
                        RED
                );

                setButtonEnabled(btnVerify, false);
                updateNextButton();
            }
        }.start();
    }

    void verifyCode() {

        String code = etCode.getText().toString().trim();

        if (!isCodeSent || verificationId.isEmpty()) {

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

        try {

            phoneCredential = authRepository.createPhoneCredential(
                    verificationId,
                    code
            );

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

        } catch (Exception e) {

            phoneCredential = null;
            isVerified = false;

            showMessage(
                    tvCodeError,
                    e.getMessage() == null
                            ? "인증번호를 확인해주세요."
                            : e.getMessage(),
                    RED
            );
        }

        updateNextButton();
    }

    void resetVerification() {

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = false;
        isVerified = false;
        isSendingCode = false;
        verificationId = "";
        phoneCredential = null;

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

    boolean isValidEmail(String email) {

        return android.util.Patterns.EMAIL_ADDRESS
                .matcher(email)
                .matches();
    }

    void setupEmailInput() {

        etEmail.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count
            ) {

                String email = s.toString().trim();

                if (email.isEmpty()) {

                    hideMessage(tvEmailError);

                } else if (isValidEmail(email)) {

                    showMessage(
                            tvEmailError,
                            "올바른 이메일 형식입니다.",
                            GREEN
                    );

                } else {

                    showMessage(
                            tvEmailError,
                            "올바른 이메일 형식으로 입력해주세요.",
                            RED
                    );
                }

                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    boolean containsOnlyAllowedCharacters(String password) {

        return password.matches(
                "^[A-Za-z0-9!@#$%^&*()_+=\\-\\[\\]{}|\\\\:;\"'<>,.?/~`]+$"
        );
    }

    boolean isValidPassword(String password) {

        return password.length() >= 8
                && containsOnlyAllowedCharacters(password);
    }

    void setupPasswordInput() {

        TextWatcher passwordWatcher = new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count
            ) {

                checkPasswordMessages();
                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        };

        etPassword.addTextChangedListener(passwordWatcher);
        etPasswordConfirm.addTextChangedListener(passwordWatcher);
    }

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

        if (confirmPassword.isEmpty()) {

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

    void updateNextButton() {

        if (btnNext == null) {
            return;
        }

        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();
        String confirmPassword = etPasswordConfirm.getText().toString();

        boolean canNext =
                !name.isEmpty()
                        && name.length() <= 5
                        && isValidPhone(phone)
                        && isVerified
                        && phoneCredential != null
                        && isValidEmail(email)
                        && isValidPassword(password)
                        && password.equals(confirmPassword);

        setButtonEnabled(btnNext, canNext);
    }

    void goNext() {

        updateNextButton();

        if (!isVerified || phoneCredential == null) {

            showMessage(
                    tvCodeError,
                    "휴대폰 인증을 완료해주세요.",
                    RED
            );

            return;
        }

        if (!isValidEmail(etEmail.getText().toString().trim())) {

            showMessage(
                    tvEmailError,
                    "올바른 이메일 형식으로 입력해주세요.",
                    RED
            );

            etEmail.requestFocus();
            return;
        }

        if (!isValidPassword(etPassword.getText().toString())) {

            showMessage(
                    tvPasswordError,
                    "영문 대소문자, 숫자, 특수문자 사용 가능 (8자 이상)",
                    RED
            );

            etPassword.requestFocus();
            return;
        }

        if (!etPassword.getText().toString().equals(
                etPasswordConfirm.getText().toString()
        )) {

            showMessage(
                    tvPasswordConfirmError,
                    "비밀번호가 일치하지 않습니다.",
                    RED
            );

            etPasswordConfirm.requestFocus();
            return;
        }

        if (!btnNext.isEnabled()) {
            return;
        }

        Intent intent = new Intent(
                SignupInputTActivity.this,
                SignupTermsTActivity.class
        );

        intent.putExtra("name", etName.getText().toString().trim());
        intent.putExtra("phone", etPhone.getText().toString().trim());
        intent.putExtra("email", etEmail.getText().toString().trim());
        intent.putExtra("password", etPassword.getText().toString());

        intent.putExtra("phoneCredential", phoneCredential);

        startActivity(intent);
    }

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

        ViewCompat.setOnApplyWindowInsetsListener(
                scrollView,
                (view, insets) -> {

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
                }
        );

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

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        super.onDestroy();
    }
}