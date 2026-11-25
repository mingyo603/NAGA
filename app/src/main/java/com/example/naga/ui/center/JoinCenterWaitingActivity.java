package com.example.naga.ui.center;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class JoinCenterWaitingActivity extends AppCompatActivity {

    TextView tvCenterName;
    TextView tvClassName;
    TextView tvChildInfo;
    TextView tvRetryCode;

    String centerId = "";
    String classId = "";
    String childId = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_waiting);

        tvCenterName = findViewById(R.id.tv_center_name);
        tvClassName = findViewById(R.id.tv_class_name);
        tvChildInfo = findViewById(R.id.tv_child_info);
        tvRetryCode = findViewById(R.id.tv_retry_code);

        // 이전 화면에서 전달받은 정보
        String centerName =
                getIntent().getStringExtra("centerName");

        String selectedClass =
                getIntent().getStringExtra("selectedClass");

        centerId =
                getIntent().getStringExtra("centerId");

        classId =
                getIntent().getStringExtra("classId");

        childId =
                getIntent().getStringExtra("childId");

        // ===== 테스트용 아이 정보 조회 =====

        SharedPreferences preferences =
                getSharedPreferences("child_info", MODE_PRIVATE);

        String savedChildId =
                preferences.getString("childId", "");

        String childName = "";
        String childBirth = "";

        if (childId != null && childId.equals(savedChildId)) {

            childName = preferences.getString("childName", "");
            childBirth = preferences.getString("childBirth", "");
        }

        // 아이 등록 전 테스트 데이터
        if (childName.isEmpty()) {
            childName = "김하늘";
            childBirth = "2021.11.21";
        }

        // ===== 테스트용 아이 정보 조회 끝 =====

        // 만 나이 계산
        int age = calculateAge(childBirth);

        // 화면 표시
        if (centerName != null && !centerName.isEmpty()) {
            tvCenterName.setText(centerName);
        }

        if (selectedClass != null && !selectedClass.isEmpty()) {
            tvClassName.setText(selectedClass);
        }

        tvChildInfo.setText(
                childName + " (만 " + age + "세)"
        );

        // 다시 입력하기
        tvRetryCode.setOnClickListener(v -> retryCenterCode());
    }

    // ===== 다시 입력하기 =====

    void retryCenterCode() {

        Intent intent = new Intent(
                JoinCenterWaitingActivity.this,
                JoinCenterActivity.class
        );

        // 기존 대기 화면을 스택에서 제거
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);

        startActivity(intent);

        finish();
    }

    // ===== 생년월일로 만 나이 계산 =====

    int calculateAge(String birthDate) {

        SimpleDateFormat dateFormat =
                new SimpleDateFormat("yyyy.MM.dd", Locale.KOREA);

        dateFormat.setLenient(false);

        try {

            Date birth = dateFormat.parse(birthDate);

            if (birth == null) {
                return 0;
            }

            Calendar birthCalendar = Calendar.getInstance();
            birthCalendar.setTime(birth);

            Calendar today = Calendar.getInstance();

            int age = today.get(Calendar.YEAR)
                    - birthCalendar.get(Calendar.YEAR);

            int currentMonth = today.get(Calendar.MONTH);
            int birthMonth = birthCalendar.get(Calendar.MONTH);

            if (currentMonth < birthMonth
                    || (currentMonth == birthMonth
                    && today.get(Calendar.DAY_OF_MONTH)
                    < birthCalendar.get(Calendar.DAY_OF_MONTH))) {

                age--;
            }

            return Math.max(age, 0);

        } catch (ParseException e) {
            return 0;
        }
    }
}
