package com.example.naga.ui.teacher;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.center.CreateCenterActivity;
import com.example.naga.ui.center.JoinCenterActivity;
import com.example.naga.ui.center.SearchCenterActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

public class SelectRoleActivity extends AppCompatActivity {

    MaterialCardView cardCreateCenter, cardJoinCenter;
    MaterialButton btnNext;

    String select = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.teacher_role_select);

        // 카드 연결
        cardCreateCenter = findViewById(R.id.card_create_center);
        cardJoinCenter = findViewById(R.id.card_join_center);

        // 다음 버튼 연결
        btnNext = findViewById(R.id.btn_next);

        // 처음 기본 상태
        resetCards();

        // 원 만들기 선택
        cardCreateCenter.setOnClickListener(v -> {

            select = "create";

            cardCreateCenter.setStrokeColor(0xFFFFB21E);
            cardCreateCenter.setCardBackgroundColor(0xFFFFF9E8);

            setDefault(cardJoinCenter);
        });

        // 원 가입하기 선택
        cardJoinCenter.setOnClickListener(v -> {

            select = "join";

            cardJoinCenter.setStrokeColor(0xFF3BA55C);
            cardJoinCenter.setCardBackgroundColor(0xFFF7FFF4);

            setDefault(cardCreateCenter);
        });

        // 다음 버튼
        btnNext.setOnClickListener(v -> {

            if (select.equals("create")) {

                Intent intent = new Intent(
                        SelectRoleActivity.this,
                        CreateCenterActivity.class
                );

                startActivity(intent);

            } else if (select.equals("join")) {

                Intent intent = new Intent(
                        SelectRoleActivity.this,
                        SearchCenterActivity.class
                );

                startActivity(intent);
            }
        });
    }

    // 기본 상태로 초기화
    void resetCards() {
        setDefault(cardCreateCenter);
        setDefault(cardJoinCenter);
    }

    // 선택되지 않은 카드 기본 색상
    void setDefault(MaterialCardView card) {
        card.setStrokeColor(0xFFF0E3C0);
        card.setCardBackgroundColor(0xFFFFFFFF);
    }
}
