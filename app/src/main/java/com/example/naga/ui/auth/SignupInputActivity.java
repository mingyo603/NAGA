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

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.R;
import com.google.android.material.button.MaterialButton;

import java.util.Locale;

public class SignupInputActivity extends AppCompatActivity {

    ScrollView scrollView;
    int originalBottomPadding;

    EditText etName;
    EditText etPhone;
    EditText etCode;
    EditText etEmail;
    EditText etPassword;
    EditText etPasswordConfirm;
    EditText etAddress;
    EditText etAddressDetail;

    MaterialButton btnResend;
    MaterialButton btnVerify;
    MaterialButton btnSearchAddress;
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
    TextView tvAddressError;
    TextView tvTimer;

    CountDownTimer countDownTimer;

    boolean isCodeSent = false;
    boolean isVerified = false;
    boolean passwordVisible = false;
    boolean passwordConfirmVisible = false;

    ActivityResultLauncher<Intent> addressSearchLauncher;

    final String TEST_CODE = "123456";

    final int ORANGE = 0xFFFFB300;
    final int GRAY = 0xFFD6D6D6;
    final int GREEN = 0xFF3BA55C;
    final int RED = 0xFFE53935;
    final int DARK_GRAY = 0xFF757575;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.signup_input_parent);

        bindViews();

        icBack.setOnClickListener(v -> finish());

        setButtonEnabled(btnResend, false);
        setButtonEnabled(btnVerify, false);
        setButtonEnabled(btnNext, false);

        tvTimer.setVisibility(View.GONE);

        setInitialMessages();
        setupAddressSearch();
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
        etAddress = findViewById(R.id.et_address);
        etAddressDetail = findViewById(R.id.et_address_detail);

        btnResend = findViewById(R.id.btn_resend);
        btnVerify = findViewById(R.id.btn_verify);
        btnSearchAddress = findViewById(R.id.btn_search_address);
        btnNext = findViewById(R.id.btn_next);

        btnShowPassword = findViewById(R.id.iv_password_eye);
        btnShowPasswordConfirm = findViewById(R.id.iv_password_confirm_eye);

        tvNameError = findViewById(R.id.tv_name_error);
        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvCodeError = findViewById(R.id.tv_code_error);
        tvEmailError = findViewById(R.id.tv_email_error);
        tvPasswordError = findViewById(R.id.tv_password_error);
        tvPasswordConfirmError = findViewById(R.id.tv_password_confirm_error);
        tvAddressError = findViewById(R.id.tv_address_error);
        tvTimer = findViewById(R.id.tv_timer);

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
        tvAddressError.setVisibility(View.GONE);

        btnResend.setText("전송");
        btnVerify.setText("인증 완료");
        tvTimer.setText("05:00");
    }

    // 안내 문구 표시
    void showMessage(TextView textView, String message, int color) {
        textView.setText(message);
        textView.setTextColor(color);
        textView.setVisibility(View.VISIBLE);
    }

    // 안내 문구 숨기기
    void hideMessage(TextView textView) {
        textView.setVisibility(View.GONE);
    }

    // 버튼 활성화 및 색상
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
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String name = s.toString().trim();

                if (name.isEmpty()) {
                    hideMessage(tvNameError);
                } else {
                    showMessage(tvNameError, "이름이 입력되었습니다.", GREEN);
                }

                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    // 휴대폰 번호 검사
    void setupPhoneInput() {
        etPhone.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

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

                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    boolean isValidPhone(String phone) {
        return phone.matches("^010[0-9]{8}$");
    }

    // 인증번호 입력 검사
    void setupCodeInput() {
        etCode.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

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
            public void afterTextChanged(Editable s) {}
        });
    }

    // 인증번호 전송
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

        updateNextButton();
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
                updateNextButton();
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


        } else {
            showMessage(
                    tvCodeError,
                    "인증번호가 일치하지 않습니다.",
                    RED
            );
        }

        updateNextButton();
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
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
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
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                checkPasswordMessages();
                updateNextButton();
            }

            @Override
            public void afterTextChanged(Editable s) {}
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

    // 주소 검색
    void setupAddressSearch() {
        addressSearchLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK
                            && result.getData() != null) {

                        String address = result.getData()
                                .getStringExtra("address");

                        if (address != null && !address.trim().isEmpty()) {
                            etAddress.setText(address);

                            showMessage(
                                    tvAddressError,
                                    "주소가 입력되었습니다.",
                                    GREEN
                            );

                            updateNextButton();
                        }
                    }
                }
        );

        btnSearchAddress.setOnClickListener(v -> {
            Intent intent = new Intent(
                    SignupInputActivity.this,
                    AddressSearchActivity.class
            );

            addressSearchLauncher.launch(intent);
        });
    }

    // 모든 입력 조건 확인
    void updateNextButton() {
        if (btnNext == null) {
            return;
        }

        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();
        String confirmPassword = etPasswordConfirm.getText().toString();
        String address = etAddress.getText().toString().trim();

        boolean canNext =
                !name.isEmpty()
                        && isValidPhone(phone)
                        && isVerified
                        && isValidEmail(email)
                        && isValidPassword(password)
                        && password.equals(confirmPassword)
                        && !address.isEmpty();

        setButtonEnabled(btnNext, canNext);
    }

    // 다음 화면 이동
    void goNext() {
        updateNextButton();

        if (!isVerified) {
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
                etPasswordConfirm.getText().toString())) {
            showMessage(
                    tvPasswordConfirmError,
                    "비밀번호가 일치하지 않습니다.",
                    RED
            );
            etPasswordConfirm.requestFocus();
            return;
        }

        if (etAddress.getText().toString().trim().isEmpty()) {
            showMessage(
                    tvAddressError,
                    "주소를 검색해주세요.",
                    RED
            );
            return;
        }

        if (btnNext.isEnabled()) {
            Intent intent = new Intent(
                    SignupInputActivity.this,
                    SignupTermsActivity.class
            );

            intent.putExtra("name", etName.getText().toString().trim());
            intent.putExtra("phone", etPhone.getText().toString().trim());
            intent.putExtra("email", etEmail.getText().toString().trim());
            intent.putExtra("password", etPassword.getText().toString());
            intent.putExtra("address", etAddress.getText().toString().trim());

            startActivity(intent);
        }
    }

    // 키보드 자동 스크롤
    void setupAutoScrollInputs() {
        setupAutoScroll(etName);
        setupAutoScroll(etPhone);
        setupAutoScroll(etCode);
        setupAutoScroll(etEmail);
        setupAutoScroll(etPassword);
        setupAutoScroll(etPasswordConfirm);
        setupAutoScroll(etAddressDetail);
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
