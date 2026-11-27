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
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.R;
import com.example.naga.data.user.UserRepository;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.android.material.button.MaterialButton;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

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

    FirebaseAuth firebaseAuth;
    FirebaseFirestore firestore;
    FirebaseUser firebaseUser;

    UserRepository userRepository;

    String originalPhone = "";
    String originalEmail = "";
    String originalName = "";
    String originalProfileImage = "";

    String verificationId = "";
    String verifiedPhone = "";

    PhoneAuthProvider.ForceResendingToken resendToken;
    PhoneAuthCredential phoneCredential;

    boolean isCodeSent = false;
    boolean isVerified = false;

    boolean passwordVisible = false;
    boolean passwordConfirmVisible = false;

    boolean isLoadingProfile = false;
    boolean isSaving = false;
    boolean isSyncingEmail = false;

    int originalBottomPadding;

    final int ORANGE = 0xFFFFB300;
    final int GRAY = 0xFFD6D6D6;
    final int GREEN = 0xFF3BA55C;
    final int RED = 0xFFE53935;

    static final String PREF_NAME = "teacher_profile";
    static final String PREF_PENDING_EMAIL = "pending_profile_email";

    SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.edit_profile_teacher);

        getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        );

        preferences = getSharedPreferences(
                PREF_NAME,
                MODE_PRIVATE
        );

        firebaseAuth = FirebaseAuth.getInstance();
        firestore = FirebaseFirestore.getInstance();
        firebaseUser = firebaseAuth.getCurrentUser();

        userRepository = new UserRepository();

        bindViews();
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

        icBack.setOnClickListener(v -> finish());

        btnResend.setOnClickListener(v -> sendCode());
        btnVerify.setOnClickListener(v -> verifyCode());
        btnSave.setOnClickListener(v -> saveProfile());

        loadExistingInformation();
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
        btnShowPasswordConfirm =
                findViewById(R.id.iv_password_confirm_eye);

        tvNameError = findViewById(R.id.tv_name_error);
        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvCodeError = findViewById(R.id.tv_code_error);
        tvEmailError = findViewById(R.id.tv_email_error);
        tvPasswordError = findViewById(R.id.tv_password_error);
        tvPasswordConfirmError =
                findViewById(R.id.tv_password_confirm_error);
        tvTimer = findViewById(R.id.tv_timer);

        // 이름 최대 5글자 제한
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

    // 기존 회원정보 불러오기
    void loadExistingInformation() {

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            Toast.makeText(
                    this,
                    "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        isLoadingProfile = true;

        originalEmail = firebaseUser.getEmail() == null
                ? ""
                : firebaseUser.getEmail();

        etEmail.setText(originalEmail);

        String uid = firebaseUser.getUid();

        firestore.collection("users")
                .document(uid)
                .get()
                .addOnSuccessListener(userSnapshot -> {

                    if (userSnapshot.exists()) {

                        originalName =
                                userSnapshot.getString("name") == null
                                        ? ""
                                        : userSnapshot.getString("name");

                        originalProfileImage =
                                userSnapshot.getString("profile_img") == null
                                        ? ""
                                        : userSnapshot.getString("profile_img");

                        etName.setText(originalName);
                    }

                    firestore.collection("users")
                            .document(uid)
                            .collection("private")
                            .document("info")
                            .get()
                            .addOnSuccessListener(privateSnapshot -> {

                                String savedPhone =
                                        privateSnapshot.getString("phone");

                                firebaseUser = firebaseAuth.getCurrentUser();

                                String authPhone =
                                        firebaseUser == null
                                                ? null
                                                : firebaseUser.getPhoneNumber();

                                originalPhone = authPhone != null
                                        && !authPhone.trim().isEmpty()
                                        ? normalizePhone(authPhone)
                                        : normalizePhone(savedPhone);

                                etPhone.setText(originalPhone);

                                isLoadingProfile = false;

                                updatePhoneMessage();
                                updateSaveButton();
                            })
                            .addOnFailureListener(e -> {
                                isLoadingProfile = false;
                                showLoadError(e);
                            });
                })
                .addOnFailureListener(e -> {
                    isLoadingProfile = false;
                    showLoadError(e);
                });
    }

    void showLoadError(Exception e) {

        Toast.makeText(
                this,
                "회원정보를 불러오지 못했습니다: " + e.getMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    String normalizePhone(String phone) {

        if (phone == null) {
            return "";
        }

        String number = phone.replaceAll("[^0-9]", "");

        if (number.startsWith("82")) {
            number = "0" + number.substring(2);
        }

        return number;
    }

    String toFirebasePhone(String phone) {

        String number = normalizePhone(phone);

        if (number.startsWith("010")) {
            return "+82" + number.substring(1);
        }

        return "+" + number;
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

    void showMessage(
            TextView textView,
            String message,
            int color) {

        textView.setText(message);
        textView.setTextColor(color);
        textView.setVisibility(View.VISIBLE);
    }

    void hideMessage(TextView textView) {
        textView.setVisibility(View.GONE);
    }

    void setButtonEnabled(
            MaterialButton button,
            boolean enabled) {

        button.setEnabled(enabled);

        button.setBackgroundTintList(
                ColorStateList.valueOf(
                        enabled ? ORANGE : GRAY
                )
        );
    }

    // 이름 검사
    void setupNameInput() {

        etName.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

                String name = s.toString().trim();

                if (name.isEmpty()) {

                    showMessage(
                            tvNameError,
                            "이름을 입력해주세요.",
                            RED
                    );

                } else {

                    showMessage(
                            tvNameError,
                            "이름이 입력되었습니다.",
                            GREEN
                    );
                }

                updateSaveButton();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    // 기존 전화번호와 같은지 확인
    boolean isPhoneUnchanged() {

        String phone = normalizePhone(
                etPhone.getText().toString().trim()
        );

        return !originalPhone.isEmpty()
                && phone.equals(originalPhone);
    }

    // 현재 입력된 번호의 인증 정보가 있는지 확인
    boolean isPhoneVerifiedForCurrentInput() {

        String phone = normalizePhone(
                etPhone.getText().toString().trim()
        );

        return isVerified
                && phoneCredential != null
                && !verifiedPhone.isEmpty()
                && phone.equals(verifiedPhone);
    }

    boolean isPhoneReady() {

        return isPhoneUnchanged()
                || isPhoneVerifiedForCurrentInput();
    }

    // 전화번호 검사
    void setupPhoneInput() {

        etPhone.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

                if (isLoadingProfile) {
                    return;
                }

                String phone = s.toString().trim();

                if (isPhoneUnchanged()) {

                    resetVerification();
                    updatePhoneMessage();
                    updateSaveButton();
                    return;
                }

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

    void updatePhoneMessage() {

        if (isPhoneUnchanged()) {

            showMessage(
                    tvPhoneError,
                    "기존에 등록된 전화번호입니다.",
                    GREEN
            );

            setButtonEnabled(btnResend, false);
        }
    }

    boolean isValidPhone(String phone) {

        return phone.matches("^010[0-9]{8}$");
    }

    // 인증번호 입력 검사
    void setupCodeInput() {

        etCode.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

                String code = s.toString().trim();

                if (!isCodeSent || isVerified) {

                    setButtonEnabled(btnVerify, false);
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

    // Firebase SMS 인증번호 전송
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

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            Toast.makeText(
                    this,
                    "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        resetVerification();

        String firebasePhone = toFirebasePhone(phone);

        PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
                new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {

                    @Override
                    public void onVerificationCompleted(
                            PhoneAuthCredential credential) {

                        phoneCredential = credential;
                        verifiedPhone = normalizePhone(phone);

                        isVerified = true;
                        isCodeSent = false;

                        if (countDownTimer != null) {
                            countDownTimer.cancel();
                            countDownTimer = null;
                        }

                        tvTimer.setVisibility(View.GONE);

                        showMessage(
                                tvCodeError,
                                "휴대폰 인증 정보를 확인했습니다. 저장을 진행해주세요.",
                                GREEN
                        );

                        btnVerify.setText("인증 성공");

                        setButtonEnabled(btnVerify, false);
                        setButtonEnabled(btnResend, false);

                        updateSaveButton();
                    }

                    @Override
                    public void onVerificationFailed(
                            com.google.firebase.FirebaseException e) {

                        isCodeSent = false;
                        isVerified = false;
                        phoneCredential = null;

                        showMessage(
                                tvCodeError,
                                "인증번호 전송 실패: " + e.getMessage(),
                                RED
                        );

                        setButtonEnabled(btnVerify, false);
                        updateSaveButton();
                    }

                    @Override
                    public void onCodeSent(
                            String id,
                            PhoneAuthProvider.ForceResendingToken token) {

                        verificationId = id;
                        resendToken = token;

                        isCodeSent = true;
                        isVerified = false;

                        btnResend.setText("재전송");

                        showMessage(
                                tvCodeError,
                                "문자로 받은 인증번호를 입력해주세요.",
                                GREEN
                        );

                        setButtonEnabled(btnVerify, false);

                        tvTimer.setVisibility(View.VISIBLE);
                        tvTimer.setText("05:00");

                        startTimer();

                        Toast.makeText(
                                EditProfileTActivity.this,
                                "인증번호를 전송했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                };

        PhoneAuthProvider.getInstance().verifyPhoneNumber(
                firebasePhone,
                60,
                TimeUnit.SECONDS,
                this,
                callbacks
        );
    }

    // 인증 타이머
    void startTimer() {

        if (countDownTimer != null) {
            countDownTimer.cancel();
        }

        countDownTimer = new CountDownTimer(
                5 * 60 * 1000,
                1000
        ) {

            @Override
            public void onTick(long millisUntilFinished) {

                int minutes =
                        (int) (millisUntilFinished / 1000) / 60;

                int seconds =
                        (int) (millisUntilFinished / 1000) % 60;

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
                verificationId = "";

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

        phoneCredential = PhoneAuthProvider.getCredential(
                verificationId,
                code
        );

        verifiedPhone = normalizePhone(
                etPhone.getText().toString().trim()
        );

        // Credential 준비 완료. 실제 변경은 updatePhoneNumber 성공 시 확정
        isVerified = true;
        isCodeSent = false;

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        tvTimer.setVisibility(View.GONE);

        showMessage(
                tvCodeError,
                "인증번호 확인을 마쳤습니다. 저장을 진행해주세요.",
                GREEN
        );

        btnVerify.setText("확인 완료");

        setButtonEnabled(btnVerify, false);
        setButtonEnabled(btnResend, false);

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

        verificationId = "";
        verifiedPhone = "";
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

    // 이메일 검사
    boolean isValidEmail(String email) {

        return android.util.Patterns.EMAIL_ADDRESS
                .matcher(email)
                .matches();
    }

    void setupEmailInput() {

        etEmail.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

                String email = s.toString().trim();

                if (email.isEmpty()) {

                    hideMessage(tvEmailError);

                } else if (isValidEmail(email)) {

                    showMessage(
                            tvEmailError,
                            "이메일 형식이 올바릅니다.",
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
    }

    // 비밀번호 검사
    boolean containsOnlyAllowedCharacters(String password) {

        return password.matches(
                "[A-Za-z0-9!@#$%^&*()_+=\\-\\[\\]{}|\\\\:;\"'<>,.?/~`]+"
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
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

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

    void checkPasswordMessages() {

        String password = etPassword.getText().toString();

        String confirmPassword =
                etPasswordConfirm.getText().toString();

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

        btnShowPasswordConfirm.setImageResource(
                R.drawable.ic_eye_off
        );

        btnShowPassword.setOnClickListener(v -> {

            int cursor = etPassword.getSelectionStart();

            if (passwordVisible) {

                etPassword.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(
                        R.drawable.ic_eye_off
                );

                passwordVisible = false;

            } else {

                etPassword.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(
                        R.drawable.ic_eye
                );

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

                btnShowPasswordConfirm.setImageResource(
                        R.drawable.ic_eye_off
                );

                passwordConfirmVisible = false;

            } else {

                etPasswordConfirm.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );

                btnShowPasswordConfirm.setImageResource(
                        R.drawable.ic_eye
                );

                passwordConfirmVisible = true;
            }

            if (cursor >= 0) {
                etPasswordConfirm.setSelection(
                        Math.min(cursor, etPasswordConfirm.length())
                );
            }
        });
    }

    // 저장 버튼 활성화
    void updateSaveButton() {

        if (btnSave == null || isLoadingProfile || isSaving) {
            return;
        }

        String name = etName.getText().toString().trim();

        String phone = etPhone.getText().toString().trim();

        String email = etEmail.getText().toString().trim();

        String password = etPassword.getText().toString();

        String confirmPassword =
                etPasswordConfirm.getText().toString();

        boolean passwordEmpty =
                password.isEmpty() && confirmPassword.isEmpty();

        boolean passwordValid = passwordEmpty
                || (isValidPassword(password)
                && password.equals(confirmPassword));

        boolean canSave =
                !name.isEmpty()
                        && name.length() <= 5
                        && isValidPhone(phone)
                        && isPhoneReady()
                        && isValidEmail(email)
                        && passwordValid;

        setButtonEnabled(btnSave, canSave);
    }

    // 저장 시작
    void saveProfile() {

        updateSaveButton();

        if (isSaving) {
            return;
        }

        String name = etName.getText().toString().trim();

        String phone = etPhone.getText().toString().trim();

        String email = etEmail.getText().toString().trim();

        String password = etPassword.getText().toString();

        String confirmPassword =
                etPasswordConfirm.getText().toString();

        if (name.isEmpty()) {

            showMessage(
                    tvNameError,
                    "이름을 입력해주세요.",
                    RED
            );

            etName.requestFocus();
            return;
        }

        // 이름 최대 5글자 검사
        if (name.length() > 5) {

            showMessage(
                    tvNameError,
                    "이름은 최대 5글자까지 입력할 수 있습니다.",
                    RED
            );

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

        if (!isPhoneReady()) {

            showMessage(
                    tvCodeError,
                    "변경한 전화번호의 인증을 완료해주세요.",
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

        boolean passwordEmpty =
                password.isEmpty() && confirmPassword.isEmpty();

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

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            Toast.makeText(
                    this,
                    "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        boolean phoneChanged = !isPhoneUnchanged();

        boolean emailChanged =
                !email.equalsIgnoreCase(originalEmail);

        boolean passwordChanged = !passwordEmpty;

        boolean needsReauthentication =
                phoneChanged || emailChanged || passwordChanged;

        if (needsReauthentication) {

            showCurrentPasswordDialog(
                    name,
                    phone,
                    email,
                    password,
                    phoneChanged,
                    emailChanged,
                    passwordChanged
            );

        } else {

            isSaving = true;
            setButtonEnabled(btnSave, false);

            saveNameAndPhone(name, phone, false);
        }
    }

    // 현재 비밀번호 입력 다이얼로그
    void showCurrentPasswordDialog(
            String name,
            String phone,
            String email,
            String newPassword,
            boolean phoneChanged,
            boolean emailChanged,
            boolean passwordChanged) {

        EditText passwordInput = new EditText(this);

        passwordInput.setSingleLine(true);
        passwordInput.setHint("현재 비밀번호");

        passwordInput.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        int padding = (int) (20 * getResources()
                .getDisplayMetrics().density);

        passwordInput.setPadding(
                padding,
                padding,
                padding,
                padding
        );

        new AlertDialog.Builder(this)
                .setTitle("본인 확인")
                .setMessage(
                        "회원정보를 변경하려면 현재 비밀번호를 입력해주세요."
                )
                .setView(passwordInput)
                .setNegativeButton("취소", (dialog, which) -> {
                })
                .setPositiveButton("확인", (dialog, which) -> {

                    String currentPassword =
                            passwordInput.getText().toString();

                    if (currentPassword.isEmpty()) {

                        Toast.makeText(
                                this,
                                "현재 비밀번호를 입력해주세요.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    reauthenticateAndSave(
                            currentPassword,
                            name,
                            phone,
                            email,
                            newPassword,
                            phoneChanged,
                            emailChanged,
                            passwordChanged
                    );
                })
                .show();
    }

    // Firebase 이메일/비밀번호 재인증
    void reauthenticateAndSave(
            String currentPassword,
            String name,
            String phone,
            String email,
            String newPassword,
            boolean phoneChanged,
            boolean emailChanged,
            boolean passwordChanged) {

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null || firebaseUser.getEmail() == null) {

            Toast.makeText(
                    this,
                    "이메일 로그인 계정을 확인할 수 없습니다.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        AuthCredential credential =
                EmailAuthProvider.getCredential(
                        firebaseUser.getEmail(),
                        currentPassword
                );

        isSaving = true;
        setButtonEnabled(btnSave, false);

        firebaseUser.reauthenticate(credential)
                .addOnSuccessListener(unused -> {

                    if (phoneChanged) {

                        updateFirebasePhone(
                                name,
                                phone,
                                email,
                                newPassword,
                                emailChanged,
                                passwordChanged
                        );

                    } else {

                        updateEmailAndPassword(
                                name,
                                phone,
                                email,
                                newPassword,
                                emailChanged,
                                passwordChanged
                        );
                    }
                })
                .addOnFailureListener(e -> {

                    isSaving = false;
                    updateSaveButton();

                    Toast.makeText(
                            this,
                            "현재 비밀번호가 올바르지 않습니다.",
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // Firebase Authentication 전화번호 변경
    void updateFirebasePhone(
            String name,
            String phone,
            String email,
            String newPassword,
            boolean emailChanged,
            boolean passwordChanged) {

        if (phoneCredential == null
                || !isPhoneVerifiedForCurrentInput()) {

            isSaving = false;
            updateSaveButton();

            Toast.makeText(
                    this,
                    "전화번호 인증을 다시 진행해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            isSaving = false;
            updateSaveButton();
            return;
        }

        firebaseUser.updatePhoneNumber(phoneCredential)
                .addOnSuccessListener(unused -> {

                    phoneCredential = null;
                    isVerified = false;

                    originalPhone = normalizePhone(phone);

                    verifiedPhone = "";
                    verificationId = "";

                    if (countDownTimer != null) {
                        countDownTimer.cancel();
                        countDownTimer = null;
                    }

                    updateEmailAndPassword(
                            name,
                            phone,
                            email,
                            newPassword,
                            emailChanged,
                            passwordChanged
                    );
                })
                .addOnFailureListener(e -> {

                    isSaving = false;
                    updateSaveButton();

                    Toast.makeText(
                            this,
                            "Firebase 전화번호 변경 실패: "
                                    + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // 이메일 인증 링크 전송 및 비밀번호 변경
    void updateEmailAndPassword(
            String name,
            String phone,
            String email,
            String newPassword,
            boolean emailChanged,
            boolean passwordChanged) {

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            isSaving = false;
            updateSaveButton();
            return;
        }

        if (emailChanged) {

            String pendingEmail =
                    preferences.getString(PREF_PENDING_EMAIL, "");

            // 같은 이메일로 이미 인증 링크를 보낸 상태
            if (email.equalsIgnoreCase(pendingEmail)) {

                updatePasswordAndSave(
                        name,
                        phone,
                        email,
                        newPassword,
                        true,
                        passwordChanged
                );

                return;
            }

            firebaseUser.verifyBeforeUpdateEmail(email)
                    .addOnSuccessListener(unused -> {

                        preferences.edit()
                                .putString(PREF_PENDING_EMAIL, email)
                                .apply();

                        Toast.makeText(
                                this,
                                "새 이메일로 인증 링크를 보냈습니다. "
                                        + "인증 후 이 화면으로 돌아와주세요.",
                                Toast.LENGTH_LONG
                        ).show();

                        updatePasswordAndSave(
                                name,
                                phone,
                                email,
                                newPassword,
                                true,
                                passwordChanged
                        );
                    })
                    .addOnFailureListener(e -> {

                        isSaving = false;
                        updateSaveButton();

                        Toast.makeText(
                                this,
                                "이메일 변경 요청 실패: "
                                        + e.getMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                    });

        } else {

            updatePasswordAndSave(
                    name,
                    phone,
                    email,
                    newPassword,
                    false,
                    passwordChanged
            );
        }
    }

    // 비밀번호 변경 후 회원정보 저장
    void updatePasswordAndSave(
            String name,
            String phone,
            String email,
            String newPassword,
            boolean emailChangeRequested,
            boolean passwordChanged) {

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            isSaving = false;
            updateSaveButton();
            return;
        }

        if (passwordChanged) {

            firebaseUser.updatePassword(newPassword)
                    .addOnSuccessListener(unused -> {

                        saveNameAndPhone(
                                name,
                                phone,
                                emailChangeRequested
                        );
                    })
                    .addOnFailureListener(e -> {

                        isSaving = false;
                        updateSaveButton();

                        Toast.makeText(
                                this,
                                "비밀번호 변경 실패: " + e.getMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                    });

        } else {

            saveNameAndPhone(
                    name,
                    phone,
                    emailChangeRequested
            );
        }
    }

    // 회원정보 저장
    void saveNameAndPhone(
            String name,
            String phone,
            boolean emailChangeRequested) {

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {

            isSaving = false;
            updateSaveButton();

            Toast.makeText(
                    this,
                    "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String profileImage = originalProfileImage == null
                ? ""
                : originalProfileImage;

        firebaseUser.reload()
                .addOnSuccessListener(unused -> {

                    firebaseUser = firebaseAuth.getCurrentUser();

                    if (firebaseUser == null) {

                        isSaving = false;
                        updateSaveButton();
                        return;
                    }

                    String authPhone = firebaseUser.getPhoneNumber();

                    String normalizedInputPhone = normalizePhone(phone);

                    Task<Void> saveTask;

                    // Firebase Auth에 전화번호가 없는 기존 계정
                    if (authPhone == null || authPhone.trim().isEmpty()) {

                        // 기존 Firestore 전화번호가 그대로일 때만 기본 정보 수정
                        if (!normalizedInputPhone.equals(originalPhone)) {

                            isSaving = false;
                            updateSaveButton();

                            Toast.makeText(
                                    this,
                                    "전화번호 인증을 다시 진행해주세요.",
                                    Toast.LENGTH_LONG
                            ).show();

                            return;
                        }

                        Map<String, Object> fields = new HashMap<>();

                        fields.put("name", name);
                        fields.put("profile_img", profileImage);

                        saveTask = userRepository.updateUserFields(
                                firebaseUser.getUid(),
                                fields
                        );

                    } else {

                        // Firebase Auth 전화번호와 입력 번호 비교
                        if (!normalizePhone(authPhone).equals(
                                normalizedInputPhone)) {

                            isSaving = false;
                            updateSaveButton();

                            Toast.makeText(
                                    this,
                                    "인증된 전화번호와 입력한 전화번호가 일치하지 않습니다.",
                                    Toast.LENGTH_LONG
                            ).show();

                            return;
                        }

                        // 인증된 전화번호를 UserRepository에서 일괄 저장
                        saveTask = userRepository.updateMyInfo(
                                name,
                                profileImage,
                                phone
                        );
                    }

                    saveTask
                            .addOnSuccessListener(unused2 -> {

                                isSaving = false;

                                originalName = name;
                                originalPhone = normalizedInputPhone;

                                preferences.edit()
                                        .putString("name", name)
                                        .putString(
                                                "phone",
                                                normalizedInputPhone
                                        )
                                        .apply();

                                if (emailChangeRequested) {

                                    // 이메일 인증이 아직 끝나지 않았으므로 화면 유지
                                    updateSaveButton();

                                    Toast.makeText(
                                            this,
                                            "회원정보가 저장되었습니다. "
                                                    + "이메일 인증을 완료한 후 이 화면으로 돌아와주세요.",
                                            Toast.LENGTH_LONG
                                    ).show();

                                } else {

                                    Toast.makeText(
                                            this,
                                            "회원정보가 저장되었습니다.",
                                            Toast.LENGTH_SHORT
                                    ).show();

                                    setResult(RESULT_OK);
                                    finish();
                                }
                            })
                            .addOnFailureListener(e -> {

                                isSaving = false;

                                // Firebase 전화번호 변경이 먼저 성공했을 수 있으므로
                                // 현재 Auth 전화번호를 기준으로 재시도할 수 있게 처리
                                FirebaseUser current =
                                        firebaseAuth.getCurrentUser();

                                if (current != null
                                        && current.getPhoneNumber() != null) {

                                    originalPhone = normalizePhone(
                                            current.getPhoneNumber()
                                    );
                                }

                                updateSaveButton();

                                Toast.makeText(
                                        this,
                                        "회원정보 저장 실패: " + e.getMessage(),
                                        Toast.LENGTH_LONG
                                ).show();
                            });
                })
                .addOnFailureListener(e -> {

                    isSaving = false;
                    updateSaveButton();

                    Toast.makeText(
                            this,
                            "Firebase 사용자 정보를 새로고침하지 못했습니다: "
                                    + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // 이메일 인증 완료 여부 확인
    @Override
    protected void onResume() {
        super.onResume();

        syncVerifiedEmail();
    }

    // Firebase Auth 이메일이 변경된 경우 Firestore에 동기화
    void syncVerifiedEmail() {

        if (isSyncingEmail) {
            return;
        }

        String pendingEmail =
                preferences.getString(PREF_PENDING_EMAIL, "");

        if (pendingEmail == null || pendingEmail.trim().isEmpty()) {
            return;
        }

        firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {
            return;
        }

        isSyncingEmail = true;

        firebaseUser.reload()
                .addOnSuccessListener(unused -> {

                    firebaseUser = firebaseAuth.getCurrentUser();

                    if (firebaseUser == null) {
                        isSyncingEmail = false;
                        return;
                    }

                    String currentEmail = firebaseUser.getEmail();

                    if (currentEmail == null
                            || !currentEmail.equalsIgnoreCase(pendingEmail)) {

                        isSyncingEmail = false;
                        return;
                    }

                    // 이메일 인증 완료 후 private/info에 저장
                    firestore.collection("users")
                            .document(firebaseUser.getUid())
                            .collection("private")
                            .document("info")
                            .set(
                                    Collections.singletonMap(
                                            "email",
                                            currentEmail
                                    ),
                                    SetOptions.merge()
                            )
                            .addOnSuccessListener(unused2 -> {

                                originalEmail = currentEmail;

                                preferences.edit()
                                        .remove(PREF_PENDING_EMAIL)
                                        .apply();

                                if (etEmail != null) {
                                    etEmail.setText(currentEmail);
                                }

                                isSyncingEmail = false;

                                Toast.makeText(
                                        this,
                                        "이메일 변경 및 회원정보 동기화가 완료되었습니다.",
                                        Toast.LENGTH_LONG
                                ).show();

                                setResult(RESULT_OK);
                            })
                            .addOnFailureListener(e -> {

                                isSyncingEmail = false;

                                // pendingEmail을 삭제하지 않아 다음에 재시도 가능
                                Toast.makeText(
                                        this,
                                        "이메일 변경은 완료됐지만 회원정보 동기화에 실패했습니다. "
                                                + "앱에 다시 접속하면 재시도합니다.",
                                        Toast.LENGTH_LONG
                                ).show();
                            });
                })
                .addOnFailureListener(e -> {
                    isSyncingEmail = false;
                });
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
                    scrollView.getScrollY()
                            + scrollView.getPaddingTop();

            int visibleBottom =
                    scrollView.getScrollY()
                            + scrollView.getHeight()
                            - scrollView.getPaddingBottom();

            int margin = (int) (16 * getResources()
                    .getDisplayMetrics().density);

            if (rect.bottom > visibleBottom - margin) {

                int distance =
                        rect.bottom - visibleBottom + margin;

                scrollView.smoothScrollBy(0, distance);

            } else if (rect.top < visibleTop + margin) {

                int distance =
                        rect.top - visibleTop - margin;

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
