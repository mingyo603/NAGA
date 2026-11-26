package com.example.naga.ui.auth;

import android.graphics.Color;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.auth.AccountRecoveryRepository;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;

import java.util.Locale;

public class FindIdActivity extends AppCompatActivity {

    ImageView ivBack;

    EditText etPhone;
    EditText etCode;

    Button btnSendCode;
    Button btnVerify;

    TextView tvPhoneError;
    TextView tvMessage;
    TextView tvTimer;
    TextView tvFoundId;

    LinearLayout layoutMessage;
    LinearLayout layoutResult;

    CountDownTimer countDownTimer;

    AccountRecoveryRepository recoveryRepository;

    String verificationId = "";

    boolean isCodeSent = false;
    boolean isVerified = false;
    boolean isVerifying = false;

    int orange = Color.parseColor("#FFB21E");
    int gray = Color.parseColor("#CCCCCC");
    int green = Color.parseColor("#3BA55C");
    int red = Color.parseColor("#E53935");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.find_id);

        recoveryRepository = new AccountRecoveryRepository(this);

        ivBack = findViewById(R.id.iv_back);

        etPhone = findViewById(R.id.et_phone);
        etCode = findViewById(R.id.et_code);

        btnSendCode = findViewById(R.id.btn_send_code);
        btnVerify = findViewById(R.id.btn_verify);

        tvPhoneError = findViewById(R.id.tv_phone_error);
        tvMessage = findViewById(R.id.tv_message);
        tvTimer = findViewById(R.id.tv_timer);
        tvFoundId = findViewById(R.id.tv_found_id);

        layoutMessage = findViewById(R.id.layout_message);
        layoutResult = findViewById(R.id.layout_result);

        setSendButtonEnabled(false);
        setVerifyButtonEnabled(false);

        btnSendCode.setText("전송");

        layoutMessage.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        tvTimer.setVisibility(View.GONE);

        ivBack.setOnClickListener(v -> finish());

        btnSendCode.setOnClickListener(v -> sendCode());
        btnVerify.setOnClickListener(v -> verifyCode());

        etPhone.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {

                String phone = s.toString().trim();

                resetVerification();

                btnSendCode.setText("전송");

                if (phone.isEmpty()) {
                    tvPhoneError.setVisibility(View.GONE);
                    setSendButtonEnabled(false);
                    return;
                }

                if (!phone.startsWith("010")) {
                    showPhoneError(
                            "010으로 시작하는 전화번호를 입력해주세요.",
                            red
                    );
                    setSendButtonEnabled(false);

                } else if (phone.length() < 11) {
                    showPhoneError(
                            "전화번호 11자리를 입력해주세요.",
                            red
                    );
                    setSendButtonEnabled(false);

                } else if (isValidPhone(phone)) {
                    showPhoneError(
                            "전화번호 형식이 올바릅니다.",
                            green
                    );
                    setSendButtonEnabled(true);

                } else {
                    showPhoneError(
                            "올바른 전화번호를 입력해주세요.",
                            red
                    );
                    setSendButtonEnabled(false);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        etCode.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {

                String code = s.toString().trim();

                if (!isCodeSent || isVerified || isVerifying) {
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

    boolean isValidPhone(String phone) {
        return phone.matches("^010[0-9]{8}$");
    }

    void showPhoneError(String message, int color) {
        tvPhoneError.setText(message);
        tvPhoneError.setTextColor(color);
        tvPhoneError.setVisibility(View.VISIBLE);
    }

    void setSendButtonEnabled(boolean enabled) {
        btnSendCode.setEnabled(enabled);
        btnSendCode.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        enabled ? orange : gray
                )
        );
    }

    void setVerifyButtonEnabled(boolean enabled) {
        btnVerify.setEnabled(enabled);
        btnVerify.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        enabled ? orange : gray
                )
        );
    }

    // SMS 인증번호 전송
    void sendCode() {

        String phone = etPhone.getText().toString().trim();

        if (!isValidPhone(phone)) {
            showPhoneError(
                    "010으로 시작하는 전화번호 11자리를 입력해주세요.",
                    red
            );
            return;
        }

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = false;
        isVerified = false;
        isVerifying = false;
        verificationId = "";

        etCode.setText("");

        setVerifyButtonEnabled(false);
        setSendButtonEnabled(false);

        layoutResult.setVisibility(View.GONE);
        layoutMessage.setVisibility(View.VISIBLE);

        tvMessage.setText("인증번호를 전송하고 있습니다.");
        tvMessage.setTextColor(Color.parseColor("#888888"));

        tvTimer.setVisibility(View.GONE);

        try {
            recoveryRepository.sendPhoneVerificationCode(
                    this,
                    phone,
                    new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {

                        @Override
                        public void onVerificationCompleted(
                                PhoneAuthCredential credential) {

                            if (isFinishing() || isDestroyed()) return;

                            isCodeSent = false;
                            tvTimer.setVisibility(View.GONE);

                            if (countDownTimer != null) {
                                countDownTimer.cancel();
                                countDownTimer = null;
                            }

                            tvMessage.setText("휴대폰 인증이 완료되었습니다.");
                            tvMessage.setTextColor(green);
                            layoutMessage.setVisibility(View.VISIBLE);

                            completeVerification(credential);
                        }

                        @Override
                        public void onVerificationFailed(
                                FirebaseException e) {

                            if (isFinishing() || isDestroyed()) return;

                            isCodeSent = false;
                            isVerified = false;

                            if (countDownTimer != null) {
                                countDownTimer.cancel();
                                countDownTimer = null;
                            }

                            tvTimer.setVisibility(View.GONE);

                            tvMessage.setText(
                                    "인증번호 전송에 실패했습니다. 전화번호를 확인해주세요."
                            );
                            tvMessage.setTextColor(red);

                            layoutMessage.setVisibility(View.VISIBLE);

                            setVerifyButtonEnabled(false);
                            setSendButtonEnabled(true);

                            Toast.makeText(
                                    FindIdActivity.this,
                                    "SMS 인증 요청 실패: " + e.getMessage(),
                                    Toast.LENGTH_LONG
                            ).show();
                        }

                        @Override
                        public void onCodeSent(
                                String id,
                                PhoneAuthProvider.ForceResendingToken token) {

                            super.onCodeSent(id, token);

                            if (isFinishing() || isDestroyed()) return;

                            verificationId = id;
                            isCodeSent = true;

                            btnSendCode.setText("재전송");
                            setSendButtonEnabled(true);

                            tvMessage.setText(
                                    "휴대폰으로 인증번호를 전송했습니다."
                            );
                            tvMessage.setTextColor(
                                    Color.parseColor("#888888")
                            );

                            layoutMessage.setVisibility(View.VISIBLE);
                            tvTimer.setVisibility(View.VISIBLE);

                            startTimer();
                        }

                        @Override
                        public void onCodeAutoRetrievalTimeOut(String id) {
                            super.onCodeAutoRetrievalTimeOut(id);
                        }
                    }
            );

        } catch (Exception e) {
            setSendButtonEnabled(true);

            tvMessage.setText("인증번호 전송을 시작하지 못했습니다.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
        }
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
                setVerifyButtonEnabled(false);

                tvTimer.setVisibility(View.GONE);

                tvMessage.setText(
                        "인증번호가 만료되었습니다. 다시 전송해주세요."
                );
                tvMessage.setTextColor(red);
            }
        }.start();
    }

    // 사용자가 입력한 인증번호 확인
    void verifyCode() {

        String code = etCode.getText().toString().trim();

        if (!isCodeSent || verificationId.isEmpty()) {
            tvMessage.setText("인증번호를 다시 전송해주세요.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
            return;
        }

        if (code.length() != 6) {
            tvMessage.setText("인증번호 6자리를 입력해주세요.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
            return;
        }

        if (isVerifying) return;

        try {
            isVerifying = true;
            setVerifyButtonEnabled(false);

            tvMessage.setText("휴대폰 인증을 확인하고 있습니다.");
            tvMessage.setTextColor(Color.parseColor("#888888"));
            layoutMessage.setVisibility(View.VISIBLE);

            recoveryRepository.findLoginId(
                            verificationId,
                            code
                    ).addOnSuccessListener(this, this::showFoundId)
                    .addOnFailureListener(this, e -> {

                        isVerifying = false;

                        if (isFinishing() || isDestroyed()) return;

                        tvMessage.setText(
                                e instanceof AccountRecoveryRepository.NoAccountException
                                        ? "해당 휴대폰 번호로 가입된 아이디가 없습니다."
                                        : "인증에 실패했습니다. 인증번호를 확인해주세요."
                        );

                        tvMessage.setTextColor(red);
                        layoutMessage.setVisibility(View.VISIBLE);

                        if (isCodeSent) {
                            setVerifyButtonEnabled(
                                    etCode.getText().toString().trim().length() == 6
                            );
                        }
                    });

        } catch (Exception e) {
            isVerifying = false;
            tvMessage.setText("인증 처리 중 오류가 발생했습니다.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
        }
    }

    // Firebase 자동 인증 완료 시에도 같은 아이디 조회 실행
    void completeVerification(PhoneAuthCredential credential) {

        if (isVerifying || isVerified) return;

        isVerifying = true;
        setVerifyButtonEnabled(false);

        recoveryRepository.findLoginId(credential)
                .addOnSuccessListener(this, this::showFoundId)
                .addOnFailureListener(this, e -> {

                    isVerifying = false;

                    if (isFinishing() || isDestroyed()) return;

                    tvMessage.setText(
                            "인증 또는 아이디 조회에 실패했습니다."
                    );
                    tvMessage.setTextColor(red);
                    layoutMessage.setVisibility(View.VISIBLE);
                });
    }

    // 조회된 아이디 표시
    void showFoundId(String email) {

        isVerifying = false;
        isVerified = true;
        isCodeSent = false;

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        tvTimer.setVisibility(View.GONE);

        tvMessage.setText("휴대폰 인증 및 아이디 조회가 완료되었습니다.");
        tvMessage.setTextColor(green);
        layoutMessage.setVisibility(View.VISIBLE);

        tvFoundId.setText(email);
        layoutResult.setVisibility(View.VISIBLE);

        setVerifyButtonEnabled(false);
        setSendButtonEnabled(false);
    }

    // 인증 상태 초기화
    void resetVerification() {

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        isCodeSent = false;
        isVerified = false;
        isVerifying = false;

        verificationId = "";

        if (etCode != null) {
            etCode.setText("");
        }

        if (layoutMessage != null) {
            layoutMessage.setVisibility(View.GONE);
        }

        if (layoutResult != null) {
            layoutResult.setVisibility(View.GONE);
        }

        if (tvTimer != null) {
            tvTimer.setVisibility(View.GONE);
        }

        if (tvMessage != null) {
            tvMessage.setText("");
        }

        if (btnVerify != null) {
            setVerifyButtonEnabled(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }

        if (recoveryRepository != null) {
            recoveryRepository.close();
        }
    }
}
