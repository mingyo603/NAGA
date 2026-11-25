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

    boolean isCodeSent = false;
    boolean isVerified = false;

    int orange = Color.parseColor("#FFB21E");
    int gray = Color.parseColor("#CCCCCC");
    int green = Color.parseColor("#3BA55C");
    int red = Color.parseColor("#E53935");

    // ===== 테스트용 데이터 시작 =====
    String testPhone = "01012345678";
    String testCode = "123456";
    String testId = "test@example.com";
    // ===== 테스트용 데이터 끝 =====

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.find_id);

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

        // 전화번호 입력 감지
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
                    tvPhoneError.setText(
                            "010으로 시작하는 전화번호를 입력해주세요."
                    );
                    tvPhoneError.setTextColor(red);
                    tvPhoneError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(false);

                } else if (phone.length() < 11) {
                    tvPhoneError.setText(
                            "전화번호 11자리를 입력해주세요."
                    );
                    tvPhoneError.setTextColor(red);
                    tvPhoneError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(false);

                } else if (isValidPhone(phone)) {
                    tvPhoneError.setText(
                            "전화번호 형식이 올바릅니다."
                    );
                    tvPhoneError.setTextColor(green);
                    tvPhoneError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(true);

                } else {
                    tvPhoneError.setText(
                            "올바른 전화번호를 입력해주세요."
                    );
                    tvPhoneError.setTextColor(red);
                    tvPhoneError.setVisibility(View.VISIBLE);

                    setSendButtonEnabled(false);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // 인증번호 입력 감지
        etCode.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {

                String code = s.toString().trim();

                if (!isCodeSent || isVerified) {
                    setVerifyButtonEnabled(false);
                    return;
                }

                if (code.length() < 6) {
                    tvMessage.setText(
                            "인증번호 6자리를 입력해주세요."
                    );
                    tvMessage.setTextColor(red);
                    layoutMessage.setVisibility(View.VISIBLE);

                    setVerifyButtonEnabled(false);

                } else {
                    tvMessage.setText(
                            "인증번호 6자리를 입력했습니다."
                    );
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

    // 전화번호 형식 확인
    boolean isValidPhone(String phone) {
        return phone.matches("^010[0-9]{8}$");
    }

    // 인증번호 전송 버튼 상태 변경
    void setSendButtonEnabled(boolean enabled) {

        btnSendCode.setEnabled(enabled);

        btnSendCode.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        enabled ? orange : gray
                )
        );
    }

    // 인증번호 확인 버튼 상태 변경
    void setVerifyButtonEnabled(boolean enabled) {

        btnVerify.setEnabled(enabled);

        btnVerify.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        enabled ? orange : gray
                )
        );
    }

    // 인증번호 전송 및 재전송
    void sendCode() {

        String phone = etPhone.getText().toString().trim();

        if (!isValidPhone(phone)) {
            tvPhoneError.setText(
                    "010으로 시작하는 전화번호 11자리를 입력해주세요."
            );
            tvPhoneError.setTextColor(red);
            tvPhoneError.setVisibility(View.VISIBLE);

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
        setVerifyButtonEnabled(false);

        layoutMessage.setVisibility(View.VISIBLE);

        tvMessage.setText("인증번호를 전송하였습니다.");
        tvMessage.setTextColor(Color.parseColor("#888888"));

        tvTimer.setVisibility(View.VISIBLE);

        layoutResult.setVisibility(View.GONE);

        Toast.makeText(
                this,
                "테스트 인증번호: 123456",
                Toast.LENGTH_SHORT
        ).show();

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

                String time = String.format(
                        Locale.KOREA,
                        "%02d:%02d",
                        minutes,
                        seconds
                );

                tvTimer.setText(time);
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

    // 인증번호 확인
    void verifyCode() {

        String code = etCode.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();

        if (!isCodeSent) {
            tvMessage.setText(
                    "인증번호가 만료되었습니다. 다시 전송해주세요."
            );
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

            setVerifyButtonEnabled(false);

            layoutMessage.setVisibility(View.VISIBLE);

            tvMessage.setText("인증 완료");
            tvMessage.setTextColor(green);

            tvTimer.setVisibility(View.GONE);

            // ===== 테스트용 아이디 조회 시작 =====
            layoutResult.setVisibility(View.VISIBLE);

            if (phone.equals(testPhone)) {
                tvFoundId.setText(testId);
            } else {
                tvFoundId.setText("가입된 아이디가 없습니다.");
            }
            // ===== 테스트용 아이디 조회 끝 =====

        } else {

            tvMessage.setText("인증번호가 일치하지 않습니다.");
            tvMessage.setTextColor(red);
            layoutMessage.setVisibility(View.VISIBLE);
        }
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
    }
}
