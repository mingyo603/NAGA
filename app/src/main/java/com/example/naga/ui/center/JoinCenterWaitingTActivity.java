package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

public class JoinCenterWaitingTActivity extends AppCompatActivity {

    // 이전 화면에서 전달할 데이터 키
    public static final String EXTRA_CENTER_NAME = "centerName";
    public static final String EXTRA_CLASS_NAME = "className";

    TextView tvCenterName;
    TextView tvClassName;
    TextView tvRetryCode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_waiting_teacher);

        // XML 연결
        tvCenterName = findViewById(R.id.tv_center_name);
        tvClassName = findViewById(R.id.tv_class_name);
        tvRetryCode = findViewById(R.id.tv_retry_code);

        // 이전 화면에서 전달받은 원 이름과 반 이름
        Intent intent = getIntent();

        String centerName = intent.getStringExtra(EXTRA_CENTER_NAME);
        String className = intent.getStringExtra(EXTRA_CLASS_NAME);

        // 전달받은 값이 있을 때만 표시
        if (centerName != null && !centerName.trim().isEmpty()) {
            tvCenterName.setText(centerName);
        }

        if (className != null && !className.trim().isEmpty()) {
            tvClassName.setText(className);
        }

        // 다시 입력하기 클릭 → 이전 화면으로 돌아가기
        tvRetryCode.setOnClickListener(v -> finish());
    }
}