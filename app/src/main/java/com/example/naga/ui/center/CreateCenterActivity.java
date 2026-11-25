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
import android.widget.Toast;

import android.content.res.ColorStateList;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.kindergarten.KindergartenManagementRepository;
import com.example.naga.ui.auth.AddressSearchActivity;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.GeoPoint;

public class CreateCenterActivity extends AppCompatActivity {

    ImageView icBack;

    EditText etCenterName;

    TextView tvCenterAddress;

    MaterialButton btnSearchAddress;
    MaterialButton btnCreateCenter;

    ScrollView scrollCreateCenter;

    String centerName = "";
    String centerAddress = "";

    Double centerLatitude = null;
    Double centerLongitude = null;

    ActivityResultLauncher<Intent> addressSearchLauncher;

    KindergartenManagementRepository kindergartenManagementRepository;

    boolean isCreating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_create);

        getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        );

        kindergartenManagementRepository =
                new KindergartenManagementRepository();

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

                        String address =
                                data.getStringExtra("address");

                        if (address == null || address.trim().isEmpty()) {
                            Toast.makeText(
                                    this,
                                    "주소를 확인할 수 없습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        if (!data.hasExtra("latitude")
                                || !data.hasExtra("longitude")) {

                            Toast.makeText(
                                    this,
                                    "주소의 위치 좌표를 확인할 수 없습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        double latitude =
                                data.getDoubleExtra("latitude", 0);

                        double longitude =
                                data.getDoubleExtra("longitude", 0);

                        if (latitude < -90 || latitude > 90
                                || longitude < -180 || longitude > 180) {

                            Toast.makeText(
                                    this,
                                    "올바르지 않은 주소 좌표입니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        centerAddress = address.trim();
                        centerLatitude = latitude;
                        centerLongitude = longitude;

                        tvCenterAddress.setText(centerAddress);
                        tvCenterAddress.setTextColor(0xFF333333);

                        checkInput();
                    }
                }
        );

        // 처음에는 원 개설 버튼 비활성화
        btnCreateCenter.setEnabled(false);
        btnCreateCenter.setBackgroundTintList(
                ColorStateList.valueOf(0xFFCCCCCC)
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
        btnCreateCenter.setOnClickListener(v -> createCenter());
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

    // 실제 원 생성
    void createCenter() {

        if (isCreating) {
            return;
        }

        centerName = etCenterName.getText().toString().trim();

        if (centerName.isEmpty()) {
            Toast.makeText(
                    this,
                    "원 이름을 입력해주세요.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (centerAddress.isEmpty()
                || centerLatitude == null
                || centerLongitude == null) {

            Toast.makeText(
                    this,
                    "원 주소를 검색해주세요.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        GeoPoint geoPoint = new GeoPoint(
                centerLatitude,
                centerLongitude
        );

        isCreating = true;

        btnCreateCenter.setEnabled(false);
        btnCreateCenter.setText("원 개설 중...");

        Task<String> task =
                kindergartenManagementRepository.createKindergarten(
                        centerName,
                        centerAddress,
                        geoPoint
                );

        task.addOnSuccessListener(kgId -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (kgId == null || kgId.trim().isEmpty()) {

                isCreating = false;
                btnCreateCenter.setText("원 개설");
                checkInput();

                Toast.makeText(
                        this,
                        "원 생성 결과를 확인할 수 없습니다.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            Toast.makeText(
                    this,
                    "원이 성공적으로 개설되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            // 다음 화면으로 이동
            Intent intent = new Intent(
                    CreateCenterActivity.this,
                    CreateCompleteActivity.class
            );

            intent.putExtra("centerName", centerName);
            intent.putExtra("centerAddress", centerAddress);
            intent.putExtra("kg_id", kgId);

            startActivity(intent);

        }).addOnFailureListener(e -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            isCreating = false;

            btnCreateCenter.setText("원 개설");
            checkInput();

            String message = e.getMessage();

            Toast.makeText(
                    this,
                    message == null || message.trim().isEmpty()
                            ? "원 개설에 실패했습니다. 다시 시도해주세요."
                            : "원 개설 실패: " + message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // 입력 상태 확인
    void checkInput() {

        boolean isNameEntered =
                !etCenterName.getText().toString().trim().isEmpty();

        boolean isAddressEntered =
                !centerAddress.isEmpty()
                        && centerLatitude != null
                        && centerLongitude != null;

        boolean isAllEntered =
                isNameEntered && isAddressEntered;

        boolean isEnabled = isAllEntered && !isCreating;

        btnCreateCenter.setEnabled(isEnabled);

        if (isEnabled) {

            btnCreateCenter.setBackgroundTintList(
                    ColorStateList.valueOf(0xFFFFB21E)
            );

        } else {

            btnCreateCenter.setBackgroundTintList(
                    ColorStateList.valueOf(0xFFCCCCCC)
            );
        }
    }
}
