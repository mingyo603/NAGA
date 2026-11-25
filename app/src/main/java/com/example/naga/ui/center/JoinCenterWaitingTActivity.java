package com.example.naga.ui.center;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

public class JoinCenterWaitingTActivity extends AppCompatActivity {

    // 이전 화면에서 전달할 데이터 키
    public static final String EXTRA_CENTER_ID = "centerId";
    public static final String EXTRA_CENTER_NAME = "centerName";
    public static final String EXTRA_CLASS_NAME = "className";

    TextView tvCenterName;
    TextView tvClassName;
    TextView tvRetryCode;

    String centerId;
    String centerName;
    String className;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_waiting_teacher);

        // XML 연결
        tvCenterName = findViewById(R.id.tv_center_name);
        tvClassName = findViewById(R.id.tv_class_name);
        tvRetryCode = findViewById(R.id.tv_retry_code);

        // 이전 화면에서 전달받은 정보
        centerId = getIntent().getStringExtra(EXTRA_CENTER_ID);
        centerName = getIntent().getStringExtra(EXTRA_CENTER_NAME);
        className = getIntent().getStringExtra(EXTRA_CLASS_NAME);

        // 전달받은 값 확인
        if (centerId == null || centerId.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    "원 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        // 원 이름 표시
        if (centerName != null && !centerName.trim().isEmpty()) {
            tvCenterName.setText(centerName);
        }

        // 반 이름 표시
        if (className != null && !className.trim().isEmpty()) {
            tvClassName.setText(className);
        }

        // 다시 입력하기 클릭 → 이전 화면으로 돌아가기
        tvRetryCode.setOnClickListener(v -> finish());
    }
}
