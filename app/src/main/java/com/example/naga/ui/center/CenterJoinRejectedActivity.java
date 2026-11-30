package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.teacher.JoinCenterTActivity;
import com.google.android.material.button.MaterialButton;

public class CenterJoinRejectedActivity extends AppCompatActivity {

    public static final String EXTRA_IS_TEACHER = "isTeacher";
    public static final String EXTRA_CENTER_ID = "centerId";
    public static final String EXTRA_CENTER_NAME = "centerName";

    private TextView tvCenterName;
    private MaterialButton btnRetry;

    private boolean isTeacher;
    private String centerId;
    private String centerName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.request_rejected);

        tvCenterName = findViewById(R.id.tv_center_name);
        btnRetry = findViewById(R.id.btn_retry);

        // 이전 화면에서 전달받은 정보
        isTeacher = getIntent().getBooleanExtra(
                EXTRA_IS_TEACHER,
                false
        );

        centerId = getIntent().getStringExtra(EXTRA_CENTER_ID);
        centerName = getIntent().getStringExtra(EXTRA_CENTER_NAME);

        // 원 이름 표시
        if (centerName != null && !centerName.trim().isEmpty()) {
            tvCenterName.setText(centerName);
        }

        // 다시 신청하기
        btnRetry.setOnClickListener(v -> moveToRetryActivity());
    }

    private void moveToRetryActivity() {

        Class<?> targetActivity;

        if (isTeacher) {
            targetActivity = JoinCenterTActivity.class;
        } else {
            targetActivity = JoinCenterActivity.class;
        }

        Intent intent = new Intent(
                CenterJoinRejectedActivity.this,
                targetActivity
        );

        if (centerId != null) {
            intent.putExtra(EXTRA_CENTER_ID, centerId);
        }

        if (centerName != null) {
            intent.putExtra(EXTRA_CENTER_NAME, centerName);
        }

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                        Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }
}
