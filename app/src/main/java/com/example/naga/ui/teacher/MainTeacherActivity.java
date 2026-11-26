package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;

public class MainTeacherActivity extends AppCompatActivity {

    TextView tvTotalPickupCount;
    TextView tvCompletedCount;
    TextView tvWaitingCount;
    TextView tvEmptyPickup;
    TextView tvNewRequestCount;
    TextView tvCenterClassInfo;
    TextView tvRequestIcon;

    LinearLayout layoutPickupList;
    MaterialCardView cardNewRequest;

    ArrayList<PickupItem> pickupList = new ArrayList<>();

    // 가입 요청 테스트 데이터
    int newJoinRequestCount = 3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main_teacher);

        // 하단 탭바 설정
        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.HOME
        );

        tvTotalPickupCount = findViewById(R.id.tv_total_pickup_count);
        tvCompletedCount = findViewById(R.id.tv_completed_count);
        tvWaitingCount = findViewById(R.id.tv_waiting_count);
        tvEmptyPickup = findViewById(R.id.tv_empty_pickup);
        tvNewRequestCount = findViewById(R.id.tv_new_request_count);
        tvCenterClassInfo = findViewById(R.id.tv_center_class_info);
        tvRequestIcon = findViewById(R.id.tv_request_icon);

        layoutPickupList = findViewById(R.id.layout_pickup_list);
        cardNewRequest = findViewById(R.id.card_new_request);

        // 원 / 반 배지 배경
        GradientDrawable badge = new GradientDrawable();
        badge.setColor(Color.parseColor("#E8F5E9"));
        badge.setCornerRadius(dp(30));
        tvCenterClassInfo.setBackground(badge);

        // 가입 요청 아이콘 배경
        GradientDrawable requestIconBg = new GradientDrawable();
        requestIconBg.setColor(Color.WHITE);
        requestIconBg.setCornerRadius(dp(50));
        tvRequestIcon.setBackground(requestIconBg);

        // 새 가입 요청 카드 클릭
        cardNewRequest.setOnClickListener(v -> openJoinRequest());

        // 테스트용 하원 명단
        pickupList.add(new PickupItem(
                "오후", "3:30",
                "박지우", "엄마 하원"
        ));

        pickupList.add(new PickupItem(
                "오후", "4:00",
                "최하리", "할머니 하원"
        ));

        pickupList.add(new PickupItem(
                "오후", "4:00",
                "김서연", "이지은님 (~ 엄마)"
        ));

        pickupList.add(new PickupItem(
                "오후", "4:30",
                "김준호", "아빠 하원"
        ));

        pickupList.add(new PickupItem(
                "오후", "5:00",
                "이하은", "박소연님 (~ 엄마)"
        ));

        updateNewRequestCount();
        setupPickupList();
        updateSummary();
    }

    // 마이페이지와 동일한 교사 이름 사용
    @Override
    protected void onResume() {
        super.onResume();
        loadTeacherName();
    }

    void loadTeacherName() {

        String teacherName = getSharedPreferences(
                "teacher_profile",
                MODE_PRIVATE
        ).getString("name", "김민지");

        if (teacherName == null || teacherName.trim().isEmpty()) {
            teacherName = "김민지";
        }

        TextView tvTeacherName = findViewById(R.id.tv_teacher_name);

        if (tvTeacherName != null) {
            tvTeacherName.setText(teacherName);
        }
    }

    // 가입 요청 화면 열기
    void openJoinRequest() {

        Intent intent = new Intent(
                MainTeacherActivity.this,
                JoinRequestActivity.class
        );

        // 메인 화면은 백스택에 유지
        startActivity(intent);
    }

    // 새 가입 요청 숫자
    void updateNewRequestCount() {

        tvNewRequestCount.setText(
                "새 가입 요청 " + newJoinRequestCount + "건"
        );
    }

    // 하원 목록 생성
    void setupPickupList() {

        layoutPickupList.removeAllViews();

        if (pickupList.isEmpty()) {
            tvEmptyPickup.setVisibility(View.VISIBLE);
            return;
        }

        tvEmptyPickup.setVisibility(View.GONE);

        for (int i = 0; i < pickupList.size(); i++) {

            PickupItem item = pickupList.get(i);

            // 한 줄 전체
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(11), dp(10), dp(11));

            // 시간 영역
            LinearLayout timeLayout = new LinearLayout(this);
            timeLayout.setOrientation(LinearLayout.VERTICAL);
            timeLayout.setGravity(Gravity.CENTER);

            LinearLayout.LayoutParams timeParams =
                    new LinearLayout.LayoutParams(
                            dp(56),
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            timeLayout.setLayoutParams(timeParams);

            TextView tvPeriod = new TextView(this);
            tvPeriod.setText(item.period);
            tvPeriod.setTextColor(Color.parseColor("#999999"));
            tvPeriod.setTextSize(11);
            tvPeriod.setGravity(Gravity.CENTER);

            TextView tvTime = new TextView(this);
            tvTime.setText(item.time);
            tvTime.setTextColor(Color.parseColor("#212121"));
            tvTime.setTextSize(18);
            tvTime.setTypeface(null, Typeface.BOLD);
            tvTime.setGravity(Gravity.CENTER);

            timeLayout.addView(tvPeriod);
            timeLayout.addView(tvTime);

            row.addView(timeLayout);

            // 원아 이름 및 보호자 정보
            LinearLayout infoLayout = new LinearLayout(this);
            infoLayout.setOrientation(LinearLayout.VERTICAL);
            infoLayout.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout.LayoutParams infoParams =
                    new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1
                    );

            infoParams.leftMargin = dp(8);
            infoLayout.setLayoutParams(infoParams);

            TextView tvName = new TextView(this);
            tvName.setText(item.childName);
            tvName.setTextColor(Color.parseColor("#292929"));
            tvName.setTextSize(16);
            tvName.setTypeface(null, Typeface.BOLD);

            TextView tvGuardian = new TextView(this);
            tvGuardian.setText(item.guardianInfo);
            tvGuardian.setTextColor(Color.parseColor("#999999"));
            tvGuardian.setTextSize(12);

            LinearLayout.LayoutParams guardianParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            guardianParams.topMargin = dp(3);
            tvGuardian.setLayoutParams(guardianParams);

            infoLayout.addView(tvName);
            infoLayout.addView(tvGuardian);

            row.addView(infoLayout);

            // 인계 버튼
            MaterialButton btnHandover = new MaterialButton(this);

            btnHandover.setText(
                    item.isCompleted ? "인계완료" : "인계확인"
            );

            btnHandover.setTextSize(13);
            btnHandover.setTypeface(null, Typeface.BOLD);
            btnHandover.setAllCaps(false);
            btnHandover.setCornerRadius(dp(12));
            btnHandover.setElevation(0);
            btnHandover.setInsetTop(0);
            btnHandover.setInsetBottom(0);
            btnHandover.setMinHeight(0);
            btnHandover.setMinimumHeight(0);
            btnHandover.setPadding(dp(3), 0, dp(3), 0);

            setHandoverButtonStyle(btnHandover, item.isCompleted);

            LinearLayout.LayoutParams buttonParams =
                    new LinearLayout.LayoutParams(dp(78), dp(32));

            buttonParams.leftMargin = dp(4);
            btnHandover.setLayoutParams(buttonParams);

            // 인계 확인 버튼 클릭
            btnHandover.setOnClickListener(v -> {

                if (!item.isCompleted) {
                    showHandoverConfirmDialog(item, btnHandover);
                }
            });

            row.addView(btnHandover);

            layoutPickupList.addView(row);

            // 항목 사이 구분선
            if (i < pickupList.size() - 1) {

                View divider = new View(this);

                divider.setBackgroundColor(
                        Color.parseColor("#F1E9DD")
                );

                LinearLayout.LayoutParams dividerParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(1)
                        );

                divider.setLayoutParams(dividerParams);

                layoutPickupList.addView(divider);
            }
        }
    }

    // 인계 확인 다이얼로그
    void showHandoverConfirmDialog(
            PickupItem item,
            MaterialButton button
    ) {

        new AlertDialog.Builder(this)
                .setTitle("인계 확인")
                .setMessage(
                        item.childName
                                + " 아동을 보호자에게 안전하게 인계하셨나요?\n\n"
                                + "인계 완료 후에는 상태를 되돌릴 수 없습니다."
                )
                .setNegativeButton("취소", (dialog, which) -> {
                    dialog.dismiss();
                })
                .setPositiveButton("인계 완료", (dialog, which) -> {

                    item.isCompleted = true;

                    button.setText("인계완료");

                    setHandoverButtonStyle(button, true);

                    updateSummary();
                })
                .show();
    }

    // 인계 버튼 색상 설정
    void setHandoverButtonStyle(
            MaterialButton button,
            boolean completed
    ) {

        if (completed) {

            button.setBackgroundTintList(
                    ColorStateList.valueOf(
                            Color.parseColor("#E8F5E9")
                    )
            );

            button.setTextColor(
                    Color.parseColor("#35A85B")
            );

        } else {

            button.setBackgroundTintList(
                    ColorStateList.valueOf(
                            Color.parseColor("#FFAD16")
                    )
            );

            button.setTextColor(Color.WHITE);
        }
    }

    // 상단 요약 숫자 자동 계산
    void updateSummary() {

        int total = pickupList.size();
        int completed = 0;

        for (PickupItem item : pickupList) {

            if (item.isCompleted) {
                completed++;
            }
        }

        int waiting = total - completed;

        tvTotalPickupCount.setText(String.valueOf(total));
        tvCompletedCount.setText(String.valueOf(completed));
        tvWaitingCount.setText(String.valueOf(waiting));
    }

    // dp 변환
    int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    // 하원 데이터 클래스
    class PickupItem {

        String period;
        String time;
        String childName;
        String guardianInfo;
        boolean isCompleted = false;

        PickupItem(
                String period,
                String time,
                String childName,
                String guardianInfo
        ) {
            this.period = period;
            this.time = time;
            this.childName = childName;
            this.guardianInfo = guardianInfo;

            // 기본은 전부 인계확인
            this.isCompleted = false;
        }
    }
}
