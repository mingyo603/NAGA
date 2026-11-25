package com.example.naga.ui.center;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.google.android.material.button.MaterialButton;

public class SelectClassActivity extends AppCompatActivity {

    ImageView icBack;
    TextView tvCenterName;
    TextView tvCenterAddress;
    EditText etClassName;
    MaterialButton btnRequestJoin;

    String centerName;
    String centerAddress;
    int memberCount;
    String className;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.class_select);

        // ===== 화면 연결 시작 =====

        icBack = findViewById(R.id.ic_back);
        tvCenterName = findViewById(R.id.tv_center_name);
        tvCenterAddress = findViewById(R.id.tv_center_address);
        etClassName = findViewById(R.id.et_class_name);
        btnRequestJoin = findViewById(R.id.btn_request_join);

        // ===== 화면 연결 끝 =====


        // ===== 이전 화면에서 선택한 원 정보 가져오기 시작 =====

        Intent receivedIntent = getIntent();

        centerName = receivedIntent.getStringExtra("centerName");
        centerAddress = receivedIntent.getStringExtra("centerAddress");
        memberCount = receivedIntent.getIntExtra("memberCount", 0);

        if (centerName == null) {
            centerName = "";
        }

        if (centerAddress == null) {
            centerAddress = "";
        }

        tvCenterName.setText(centerName);

        if (memberCount > 0) {
            tvCenterAddress.setText(
                    centerAddress + " ·  " + memberCount + "명"
            );
        } else {
            tvCenterAddress.setText(centerAddress);
        }

        // ===== 이전 화면 정보 가져오기 끝 =====


        // ===== 뒤로 가기 시작 =====

        icBack.setOnClickListener(v -> finish());

        // ===== 뒤로 가기 끝 =====


        // ===== 처음에는 가입 요청 버튼 비활성화 시작 =====

        btnRequestJoin.setEnabled(false);
        btnRequestJoin.setBackgroundTintList(
                ColorStateList.valueOf(0xFFCCCCCC)
        );

        // ===== 처음에는 가입 요청 버튼 비활성화 끝 =====


        // ===== 반 이름 입력 감지 시작 =====

        etClassName.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
            ) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
            ) {
                checkClassName();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // ===== 반 이름 입력 감지 끝 =====


        // ===== 가입 요청 버튼 클릭 시작 =====

        btnRequestJoin.setOnClickListener(v -> {

            className = etClassName.getText().toString().trim();

            if (className.isEmpty()) {
                Toast.makeText(
                        SelectClassActivity.this,
                        "반 이름을 입력해 주세요.",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            Intent intent = new Intent(
                    SelectClassActivity.this,
                    JoinCenterWaitingTActivity.class
            );

            intent.putExtra("centerName", centerName);
            intent.putExtra("centerAddress", centerAddress);
            intent.putExtra("memberCount", memberCount);
            intent.putExtra("className", className);

            startActivity(intent);
        });

        // ===== 가입 요청 버튼 클릭 끝 =====
    }


    // ===== 반 이름에 따라 버튼 상태 변경 =====

    void checkClassName() {

        String input = etClassName.getText().toString().trim();

        if (!input.isEmpty()) {

            btnRequestJoin.setEnabled(true);

            btnRequestJoin.setBackgroundTintList(
                    ColorStateList.valueOf(0xFFFFB300)
            );

        } else {

            btnRequestJoin.setEnabled(false);

            btnRequestJoin.setBackgroundTintList(
                    ColorStateList.valueOf(0xFFCCCCCC)
            );
        }
    }

    // ===== 버튼 상태 변경 끝 =====
}
