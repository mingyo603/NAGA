package com.example.naga.ui.auth;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CountDownTimer;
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

    private final int orange = Color.parseColor("#FFB21E");
    private final int gray = Color.parseColor("#CCCCCC");

    private AccountRecoveryRepository recoveryRepository;

    private String verificationId;

    private CountDownTimer countDownTimer;

    private boolean isVerifying = false;
    private boolean isFinished = false;

    private static final long TIMER_DURATION = 5 * 60 * 1000L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.find_id);

        initViews();

        recoveryRepository = new AccountRecoveryRepository(this);

        initListeners();

        tvPhoneError.setVisibility(View.GONE);
        tvMessage.setVisibility(View.GONE);
        tvTimer.setVisibility(View.GONE);

        layoutMessage.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);

        setVerifyButtonEnabled(false);

        btnSendCode.setEnabled(true);
        btnSendCode.setText("전송");
        btnSendCode.setBackgroundTintList(
                ColorStateList.valueOf(orange)
        );
    }

    private void initViews() {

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
    }

    private void initListeners() {

        ivBack.setOnClickListener(v -> finish());

        btnSendCode.setOnClickListener(v -> sendVerificationCode());

        btnVerify.setOnClickListener(v -> verifyCode());
    }

    // SMS 인증번호 발송
    private void sendVerificationCode() {

        if (isFinished || isVerifying) {
            return;
        }

        String phone = etPhone.getText().toString().trim();

        // 기존 인증 상태 초기화
        verificationId = null;

        stopTimer();

        etCode.setText("");

        setVerifyButtonEnabled(false);

        btnSendCode.setEnabled(false);

        showMessage("인증번호를 요청하고 있습니다.");

        try {

            recoveryRepository.sendPhoneVerificationCode(
                    this,
                    phone,
                    new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {

                        @Override
                        public void onVerificationCompleted(
                                PhoneAuthCredential credential
                        ) {

                            if (isFinishing() || isDestroyed() || isFinished) {
                                return;
                            }

                            runOnUiThread(() -> {

                                if (isFinishing() || isDestroyed() || isFinished) {
                                    return;
                                }

                                Toast.makeText(
                                        FindIdActivity.this,
                                        "휴대폰 인증이 완료되었습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();

                                findLoginId(credential);
                            });
                        }

                        @Override
                        public void onVerificationFailed(FirebaseException e) {

                            runOnUiThread(() -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                verificationId = null;

                                btnSendCode.setEnabled(true);

                                setVerifyButtonEnabled(false);

                                stopTimer();

                                showMessage(
                                        e.getMessage() == null
                                                ? "인증번호 발송에 실패했습니다."
                                                : e.getMessage()
                                );
                            });
                        }

                        @Override
                        public void onCodeSent(
                                String id,
                                PhoneAuthProvider.ForceResendingToken token
                        ) {

                            super.onCodeSent(id, token);

                            runOnUiThread(() -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                verificationId = id;

                                btnSendCode.setEnabled(true);
                                btnSendCode.setText("재전송");

                                setVerifyButtonEnabled(true);

                                etCode.setText("");

                                showMessage("인증번호가 발송되었습니다.");

                                startTimer();
                            });
                        }

                        @Override
                        public void onCodeAutoRetrievalTimeOut(String id) {

                            super.onCodeAutoRetrievalTimeOut(id);
                        }
                    }
            );

        } catch (Exception e) {

            verificationId = null;

            btnSendCode.setEnabled(true);

            setVerifyButtonEnabled(false);

            stopTimer();

            showMessage(
                    e.getMessage() == null
                            ? "인증 요청에 실패했습니다."
                            : e.getMessage()
            );
        }
    }

    // 인증번호 확인
    private void verifyCode() {

        if (isVerifying || isFinished) {
            return;
        }

        String code = etCode.getText().toString().trim();

        if (verificationId == null) {
            showMessage("먼저 인증번호를 요청해주세요.");
            return;
        }

        if (!code.matches("[0-9]{6}")) {
            showMessage("인증번호 6자리를 입력해주세요.");
            return;
        }

        findLoginId(verificationId, code);
    }

    // 인증번호로 아이디 찾기
    private void findLoginId(String verificationId, String code) {

        if (isVerifying || isFinished) {
            return;
        }

        isVerifying = true;

        setVerifyButtonEnabled(false);

        showMessage("인증번호를 확인하고 있습니다.");

        recoveryRepository.findLoginId(
                verificationId,
                code
        ).addOnSuccessListener(email -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isVerifying = false;
            isFinished = true;

            stopTimer();

            showResult(email);

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isVerifying = false;

            setVerifyButtonEnabled(true);

            handleFindIdFailure(e);
        });
    }

    // 자동 인증으로 전달받은 Credential
    private void findLoginId(PhoneAuthCredential credential) {

        if (isVerifying || isFinished) {
            return;
        }

        isVerifying = true;

        setVerifyButtonEnabled(false);

        showMessage("휴대폰 인증을 확인하고 있습니다.");

        recoveryRepository.findLoginId(
                credential
        ).addOnSuccessListener(email -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isVerifying = false;
            isFinished = true;

            stopTimer();

            showResult(email);

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isVerifying = false;

            setVerifyButtonEnabled(true);

            handleFindIdFailure(e);
        });
    }

    // 아이디 찾기 실패 처리
    private void handleFindIdFailure(Exception e) {

        if (isNoAccountException(e)) {

            showMessage(
                    "해당 휴대폰 번호로 가입된 아이디가 없습니다. 회원가입을 진행해주세요."
            );

        } else {

            showMessage(
                    e.getMessage() == null
                            ? "인증에 실패했습니다. 다시 시도해주세요."
                            : e.getMessage()
            );
        }
    }

    // 미가입 계정 예외 확인
    private boolean isNoAccountException(Exception e) {

        Throwable cause = e;

        while (cause != null) {

            if (cause instanceof AccountRecoveryRepository.NoAccountException) {
                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }

    // 인증 버튼 활성화 상태 변경
    private void setVerifyButtonEnabled(boolean enabled) {

        btnVerify.setEnabled(enabled);

        btnVerify.setBackgroundTintList(
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // 5분 타이머
    private void startTimer() {

        stopTimer();

        layoutMessage.setVisibility(View.VISIBLE);

        tvMessage.setVisibility(View.GONE);

        tvTimer.setVisibility(View.VISIBLE);

        countDownTimer = new CountDownTimer(
                TIMER_DURATION,
                1000
        ) {

            @Override
            public void onTick(long millisUntilFinished) {

                long minutes = millisUntilFinished / 60000;
                long seconds = (millisUntilFinished % 60000) / 1000;

                tvTimer.setText(
                        String.format(
                                "%02d:%02d",
                                minutes,
                                seconds
                        )
                );
            }

            @Override
            public void onFinish() {

                tvTimer.setText("00:00");

                verificationId = null;

                setVerifyButtonEnabled(false);

                showMessage(
                        "인증 시간이 만료되었습니다. 인증번호를 다시 요청해주세요."
                );
            }

        }.start();
    }

    // 타이머 종료
    private void stopTimer() {

        if (countDownTimer != null) {

            countDownTimer.cancel();

            countDownTimer = null;
        }

        if (tvTimer != null) {
            tvTimer.setVisibility(View.GONE);
        }

        if (layoutMessage != null) {
            layoutMessage.setVisibility(View.GONE);
        }
    }

    // 전화번호 입력란 아래 안내 메시지
    private void showMessage(String message) {

        tvPhoneError.setText(message);

        tvPhoneError.setTextColor(
                Color.parseColor("#888888")
        );

        tvPhoneError.setVisibility(View.VISIBLE);
    }

    // 아이디 조회 결과 표시
    private void showResult(String email) {

        tvPhoneError.setVisibility(View.GONE);

        layoutMessage.setVisibility(View.GONE);

        layoutResult.setVisibility(View.VISIBLE);

        tvFoundId.setText(email);

        tvTimer.setVisibility(View.GONE);

        btnSendCode.setEnabled(false);

        setVerifyButtonEnabled(false);
    }

    @Override
    protected void onDestroy() {

        stopTimer();

        if (recoveryRepository != null) {
            recoveryRepository.close();
        }

        super.onDestroy();
    }
}
