package com.example.naga.ui.auth;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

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

    int orange = Color.parseColor("#FFB21E");
    int gray = Color.parseColor("#CCCCCC");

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

        ivBack.setOnClickListener(v -> finish());

        // 아이디 찾기 기능 준비 전까지 SMS 발송 차단
        btnSendCode.setText("준비 중");
        btnSendCode.setEnabled(true);
        btnSendCode.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(orange)
        );

        btnVerify.setEnabled(false);
        btnVerify.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(gray)
        );

        layoutMessage.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        tvTimer.setVisibility(View.GONE);

        btnSendCode.setOnClickListener(v -> {
            Toast.makeText(
                    FindIdActivity.this,
                    "아이디 찾기는 현재 준비 중입니다.",
                    Toast.LENGTH_LONG
            ).show();
        });

        // 인증번호 검증도 실행하지 않음
        btnVerify.setOnClickListener(v -> {
            Toast.makeText(
                    FindIdActivity.this,
                    "아이디 찾기는 현재 준비 중입니다.",
                    Toast.LENGTH_LONG
            ).show();
        });
    }
}
