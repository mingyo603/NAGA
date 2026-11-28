package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import java.util.Calendar;
import java.util.Locale;

public class HallOfFameActivity extends AppCompatActivity {

    // 기간 선택 버튼
    private TextView btnCurrent;
    private TextView btnPrevious;
    private TextView btnAll;

    // 상단 배너
    private TextView bannerMonth;
    private TextView bannerSchool;
    private String originalSchoolText;

    // 순위 표시 영역
    private View parentRanking;
    private View centerRankingPlaceholder;

    private static final int SELECTED_COLOR =
            Color.parseColor("#FFAD00");

    private static final int DEFAULT_TEXT_COLOR =
            Color.parseColor("#555555");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_hall_of_fame);

        // 상태바 및 하단 시스템 내비게이션 바 여백
        BottomTabNavigator.applySystemBars(
                findViewById(R.id.hof_root)
        );

        // 공통 TabBar 연결
        // 홈의 하위 화면이므로 홈 탭 선택 색상 유지
        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.HOME
        );

        // 상단 뒤로가기
        findViewById(R.id.btn_hof_back)
                .setOnClickListener(v -> finish());

        // 하단 홈 탭 클릭 시 실제 홈으로 이동
        findViewById(R.id.tab_home)
                .setOnClickListener(v -> goHome());

        // 기간 선택 버튼 연결
        btnCurrent = findViewById(R.id.btn_hof_current);
        btnPrevious = findViewById(R.id.btn_hof_previous);
        btnAll = findViewById(R.id.btn_hof_all);

        // 배너 연결
        bannerMonth = findViewById(R.id.text_hof_banner_month);
        bannerSchool = findViewById(R.id.text_hof_banner_school);

        originalSchoolText = bannerSchool.getText().toString();

        // 개인 순위 / 어린이집 순위 영역 연결
        parentRanking = findViewById(R.id.hof_parent_ranking);

        centerRankingPlaceholder = findViewById(
                R.id.hof_center_ranking_placeholder
        );

        btnCurrent.setOnClickListener(v -> showPeriod(0));
        btnPrevious.setOnClickListener(v -> showPeriod(1));
        btnAll.setOnClickListener(v -> showPeriod(2));

        // 처음에는 이번 달 선택
        showPeriod(0);
    }

    // 명예의 전당에서 하단 홈 탭을 눌렀을 때
    private void goHome() {

        Intent intent = new Intent(
                this,
                MainActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        startActivity(intent);
        finish();
    }

    // 0: 이번 달, 1: 지난 달, 2: 전체
    private void showPeriod(int period) {

        // 선택 버튼 디자인 변경
        updateFilterButton(btnCurrent, period == 0);
        updateFilterButton(btnPrevious, period == 1);
        updateFilterButton(btnAll, period == 2);

        // 전체는 어린이집 단위 순위
        if (period == 2) {

            parentRanking.setVisibility(View.GONE);

            centerRankingPlaceholder.setVisibility(
                    View.VISIBLE
            );

            bannerMonth.setText("전체 어린이집 순위");

            bannerSchool.setText(
                    "순위 기준 확정 후 적용 예정"
            );

            return;
        }

        // 이번 달 또는 지난 달 개인 순위
        parentRanking.setVisibility(View.VISIBLE);

        centerRankingPlaceholder.setVisibility(
                View.GONE
        );

        Calendar targetMonth = Calendar.getInstance();

        if (period == 1) {
            targetMonth.add(Calendar.MONTH, -1);
        }

        int month = targetMonth.get(Calendar.MONTH) + 1;

        String monthTitle = String.format(
                Locale.KOREAN,
                "%d월 %s",
                month,
                period == 0
                        ? "이달의 하원 천사"
                        : "지난달의 하원 천사"
        );

        bannerMonth.setText(monthTitle);
        bannerSchool.setText(originalSchoolText);

        if (period == 0) {

            // 이번 달: Figma 기준 임시 데이터
            setRankingItem(
                    R.id.text_hof_first_initial,
                    R.id.text_hof_first_name,
                    R.id.text_hof_first_count,
                    "이", "이지은", 14
            );

            setRankingItem(
                    R.id.text_hof_second_initial,
                    R.id.text_hof_second_name,
                    R.id.text_hof_second_count,
                    "박", "박소연", 11
            );

            setRankingItem(
                    R.id.text_hof_third_initial,
                    R.id.text_hof_third_name,
                    R.id.text_hof_third_count,
                    "최", "최은지", 9
            );

        } else {

            // 지난 달: 화면 전환 테스트용 임시 데이터
            setRankingItem(
                    R.id.text_hof_first_initial,
                    R.id.text_hof_first_name,
                    R.id.text_hof_first_count,
                    "박", "박소연", 12
            );

            setRankingItem(
                    R.id.text_hof_second_initial,
                    R.id.text_hof_second_name,
                    R.id.text_hof_second_count,
                    "최", "최은지", 10
            );

            setRankingItem(
                    R.id.text_hof_third_initial,
                    R.id.text_hof_third_name,
                    R.id.text_hof_third_count,
                    "이", "이지은", 8
            );
        }
    }

    // 기간 선택 버튼 색상 변경
    private void updateFilterButton(
            TextView button,
            boolean selected
    ) {

        button.setBackgroundResource(
                selected
                        ? R.drawable.bg_hof_filter_selected
                        : R.drawable.bg_hof_filter_default
        );

        button.setTextColor(
                selected
                        ? Color.WHITE
                        : DEFAULT_TEXT_COLOR
        );
    }

    // 순위 한 명의 정보 표시
    private void setRankingItem(
            int initialId,
            int nameId,
            int countId,
            String initial,
            String name,
            int count
    ) {

        TextView initialView = findViewById(initialId);
        TextView nameView = findViewById(nameId);
        TextView countView = findViewById(countId);

        initialView.setText(initial);
        nameView.setText(name);

        countView.setText(
                "하원 도움 " + count + "회"
        );
    }
}
