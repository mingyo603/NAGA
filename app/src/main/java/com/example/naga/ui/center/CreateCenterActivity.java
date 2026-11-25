package com.example.naga.ui.center;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.auth.AddressSearchActivity;
import com.google.android.material.button.MaterialButton;

public class CreateCenterActivity extends AppCompatActivity {

    ImageView icBack;

    EditText etCenterName;

    TextView tvCenterAddress;

    MaterialButton btnSearchAddress;
    MaterialButton btnCreateCenter;

    ScrollView scrollCreateCenter;

    String centerName = "";
    String centerAddress = "";

    ActivityResultLauncher<Intent> addressSearchLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_create);

        // 키보드가 올라오면 화면 크기 조정
        getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        );

        // 화면 연결
        icBack = findViewById(R.id.ic_back);
        etCenterName = findViewById(R.id.et_center_name);
        tvCenterAddress = findViewById(R.id.tv_center_address);

        btnSearchAddress = findViewById(R.id.btn_search_address);
        btnCreateCenter = findViewById(R.id.btn_create_center);

        scrollCreateCenter = findViewById(R.id.scroll_create_center);

        // 주소 검색 결과 받기
        addressSearchLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {

                    if (result.getResultCode() == RESULT_OK
                            && result.getData() != null) {

                        Intent data = result.getData();

                        String address = data.getStringExtra("address");

                        if (address != null && !address.trim().isEmpty()) {

                            centerAddress = address;

                            tvCenterAddress.setText(centerAddress);
                            tvCenterAddress.setTextColor(0xFF333333);

                            checkInput();
                        }
                    }
                }
        );

        // 처음에는 원 개설 버튼 비활성화
        btnCreateCenter.setEnabled(false);
        btnCreateCenter.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xFFCCCCCC)
        );

        // 뒤로가기
        icBack.setOnClickListener(v -> finish());

        // 원 이름 입력 감지
        etCenterName.addTextChangedListener(new TextWatcher() {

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
                centerName = s.toString().trim();
                checkInput();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // 입력창에 포커스가 가면 화면 자동 이동
        etCenterName.setOnFocusChangeListener((v, hasFocus) -> {

            if (hasFocus) {
                scrollCreateCenter.post(() ->
                        scrollCreateCenter.smoothScrollTo(
                                0,
                                etCenterName.getBottom()
                        )
                );
            }
        });

        // 키보드 다음 버튼
        etCenterName.setOnEditorActionListener((v, actionId, event) -> {

            if (actionId == EditorInfo.IME_ACTION_NEXT) {

                etCenterName.clearFocus();

                InputMethodManager imm =
                        (InputMethodManager) getSystemService(
                                Context.INPUT_METHOD_SERVICE
                        );

                if (imm != null) {
                    imm.hideSoftInputFromWindow(
                            etCenterName.getWindowToken(),
                            0
                    );
                }

                return true;
            }

            return false;
        });

        // 주소 검색 버튼
        btnSearchAddress.setOnClickListener(v -> openAddressSearch());

        // 원 개설 버튼
        btnCreateCenter.setOnClickListener(v -> {

            centerName = etCenterName.getText().toString().trim();

            if (centerName.isEmpty() || centerAddress.isEmpty()) {
                return;
            }

            // 다음 화면으로 이동
            Intent intent = new Intent(
                    CreateCenterActivity.this,
                    CreateCompleteActivity.class
            );

            intent.putExtra("centerName", centerName);
            intent.putExtra("centerAddress", centerAddress);

            startActivity(intent);
        });
    }

    // 주소 검색 화면으로 이동
    void openAddressSearch() {

        InputMethodManager imm =
                (InputMethodManager) getSystemService(
                        Context.INPUT_METHOD_SERVICE
                );

        if (imm != null) {
            imm.hideSoftInputFromWindow(
                    etCenterName.getWindowToken(),
                    0
            );
        }

        Intent intent = new Intent(
                CreateCenterActivity.this,
                AddressSearchActivity.class
        );

        addressSearchLauncher.launch(intent);
    }

    // 입력 상태 확인
    void checkInput() {

        boolean isNameEntered =
                !etCenterName.getText().toString().trim().isEmpty();

        boolean isAddressEntered =
                !centerAddress.isEmpty();

        boolean isAllEntered =
                isNameEntered && isAddressEntered;

        btnCreateCenter.setEnabled(isAllEntered);

        if (isAllEntered) {

            btnCreateCenter.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(0xFFFFB21E)
            );

        } else {

            btnCreateCenter.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(0xFFCCCCCC)
            );
        }
    }
}
