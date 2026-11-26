package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.teacher.MainTeacherActivity;

public class CreateCompleteActivity extends AppCompatActivity {

    Button btnStart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_create_complete);

        // 시작하기 버튼 연결
        btnStart = findViewById(R.id.btn_start);

        // 교사 메인 화면으로 이동
        btnStart.setOnClickListener(v -> {

            Intent intent = new Intent(
                    CreateCompleteActivity.this,
                    MainTeacherActivity.class
            );

            // 이전 화면 스택 모두 제거
            intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK |
                            Intent.FLAG_ACTIVITY_CLEAR_TASK
            );

            startActivity(intent);
            finish();
        });
    }
}
