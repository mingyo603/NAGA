package com.example.naga.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

public class SignupActivity extends AppCompatActivity {

    private MaterialCardView cardParent, cardTeacher;
    private MaterialButton btnNext;
    private String select = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.signup_select);

        // 뒤로가기
        ImageView icBack = findViewById(R.id.ic_back);
        icBack.setOnClickListener(v -> finish());

        // 카드 연결
        cardParent = findViewById(R.id.card_parent);
        cardTeacher = findViewById(R.id.card_teacher);

        // 다음 버튼 연결
        btnNext = findViewById(R.id.btn_next);

        // 초기 카드 상태
        resetCards();

        // 학부모 선택
        cardParent.setOnClickListener(v -> {
            select = "parent";

            cardParent.setStrokeColor(0xFFFFB21E);
            cardParent.setCardBackgroundColor(0xFFFDEFCB);

            setDefault(cardTeacher);
        });

        // 교사 선택
        cardTeacher.setOnClickListener(v -> {
            select = "teacher";

            cardTeacher.setStrokeColor(0xFF3BA55C);
            cardTeacher.setCardBackgroundColor(0xFFF7FFF4);

            setDefault(cardParent);
        });

        // 다음 버튼
        btnNext.setOnClickListener(v -> {

            if (select.equals("parent")) {

                Intent intent = new Intent(
                        SignupActivity.this,
                        SignupInputActivity.class
                );

                startActivity(intent);

            } else if (select.equals("teacher")) {

                Intent intent = new Intent(
                        SignupActivity.this,
                        SignupInputTActivity.class
                );

                startActivity(intent);
            }
        });
    }

    // 기본 카드 상태
    void resetCards() {
        setDefault(cardParent);
        setDefault(cardTeacher);
    }

    // 선택되지 않은 카드 상태
    void setDefault(MaterialCardView card) {
        card.setStrokeColor(0xFFF0E3C0);
        card.setCardBackgroundColor(0xFFFFFFFF);
    }
}
