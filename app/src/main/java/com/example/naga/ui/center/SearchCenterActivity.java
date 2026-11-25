package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;

public class SearchCenterActivity extends AppCompatActivity {

    ImageView icBack;
    EditText etSearchCenter;
    TextView tvEmptyResult;

    ScrollView scrollCenterList;
    LinearLayout layoutCenterList;

    ArrayList<Center> centerList = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_search);

        icBack = findViewById(R.id.ic_back);
        etSearchCenter = findViewById(R.id.et_search_center);
        tvEmptyResult = findViewById(R.id.tv_empty_result);

        scrollCenterList = findViewById(R.id.scroll_center_list);
        layoutCenterList = findViewById(R.id.layout_center_list);

        icBack.setOnClickListener(v -> finish());

        addTestData();

        etSearchCenter.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {

                searchCenter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    // 테스트 데이터
    void addTestData() {

        centerList.add(new Center(
                "center_001",
                "하늘유치원",
                "서울시 강남구 햇살로 12",
                48
        ));

        centerList.add(new Center(
                "center_002",
                "햇살어린이집",
                "서울시 송파구 올림픽로 25",
                32
        ));

        centerList.add(new Center(
                "center_003",
                "새싹유치원",
                "서울시 서초구 서초대로 30",
                56
        ));

        centerList.add(new Center(
                "center_004",
                "꿈나무어린이집",
                "서울시 마포구 월드컵로 15",
                24
        ));

        centerList.add(new Center(
                "center_005",
                "사랑유치원",
                "서울시 강동구 천호대로 40",
                41
        ));
    }

    // 원 검색
    void searchCenter(String keyword) {

        ArrayList<Center> resultList = new ArrayList<>();

        String searchText = keyword.trim();

        if (!searchText.isEmpty()) {

            for (Center center : centerList) {

                if (center.name.contains(searchText)) {
                    resultList.add(center);
                }
            }
        }

        showSearchResult(searchText, resultList);
    }

    // 검색 결과 표시
    void showSearchResult(
            String keyword,
            ArrayList<Center> resultList) {

        layoutCenterList.removeAllViews();

        if (keyword.isEmpty()) {
            scrollCenterList.setVisibility(View.GONE);
            tvEmptyResult.setVisibility(View.GONE);
            return;
        }

        if (resultList.isEmpty()) {
            scrollCenterList.setVisibility(View.GONE);
            tvEmptyResult.setVisibility(View.VISIBLE);
            return;
        }

        tvEmptyResult.setVisibility(View.GONE);
        scrollCenterList.setVisibility(View.VISIBLE);

        for (Center center : resultList) {
            addCenterCard(center);
        }
    }

    // 원 카드 생성
    void addCenterCard(Center center) {

        MaterialCardView card = new MaterialCardView(this);

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        cardParams.bottomMargin = dp(12);

        card.setLayoutParams(cardParams);
        card.setRadius(dp(14));
        card.setCardElevation(0);
        card.setCardBackgroundColor(0xFFFFFFFF);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(0xFFF0E3C0);
        card.setClickable(true);
        card.setFocusable(true);

        // 카드 내부 가로 레이아웃
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(
                dp(16),
                dp(17),
                dp(16),
                dp(17)
        );

        // 왼쪽 원 아이콘
        ImageView centerIcon = new ImageView(this);

        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(
                        dp(52),
                        dp(52)
                );

        centerIcon.setLayoutParams(iconParams);
        centerIcon.setImageResource(R.drawable.ic_center_join);
        centerIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);

        // 오른쪽 정보 영역
        LinearLayout infoLayout = new LinearLayout(this);
        infoLayout.setOrientation(LinearLayout.VERTICAL);
        infoLayout.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams infoLayoutParams =
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1
                );

        infoLayoutParams.leftMargin = dp(14);
        infoLayout.setLayoutParams(infoLayoutParams);

        // 원 이름
        TextView tvName = new TextView(this);
        tvName.setText(center.name);
        tvName.setTextSize(16);
        tvName.setTextColor(0xFF212121);
        tvName.setTypeface(
                null,
                android.graphics.Typeface.BOLD
        );
        tvName.setSingleLine(true);

        // 주소와 인원
        TextView tvInfo = new TextView(this);

        LinearLayout.LayoutParams infoParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        infoParams.topMargin = dp(7);

        tvInfo.setLayoutParams(infoParams);
        tvInfo.setText(
                center.address + "  ·  " + center.memberCount + "명"
        );
        tvInfo.setTextSize(12);
        tvInfo.setTextColor(0xFF888888);
        tvInfo.setSingleLine(true);

        infoLayout.addView(tvName);
        infoLayout.addView(tvInfo);

        content.addView(centerIcon);
        content.addView(infoLayout);

        card.addView(content);

        // 카드 클릭: 선택한 원 정보 전달
        card.setOnClickListener(v -> {

            Intent intent = new Intent(
                    SearchCenterActivity.this,
                    SelectClassActivity.class
            );

            // 원 고유 ID 추가
            intent.putExtra("centerId", center.centerId);

            // 화면 표시용 정보
            intent.putExtra("centerName", center.name);
            intent.putExtra("centerAddress", center.address);
            intent.putExtra("memberCount", center.memberCount);

            startActivity(intent);
        });

        layoutCenterList.addView(card);
    }

    // dp 변환
    int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    // 원 정보
    class Center {

        String centerId;
        String name;
        String address;
        int memberCount;

        Center(
                String centerId,
                String name,
                String address,
                int memberCount
        ) {
            this.centerId = centerId;
            this.name = name;
            this.address = address;
            this.memberCount = memberCount;
        }
    }
}
