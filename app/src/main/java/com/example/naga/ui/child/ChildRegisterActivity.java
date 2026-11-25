package com.example.naga.ui.child;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.auth.SignupCompleteActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.Calendar;
import java.util.Locale;

public class ChildRegisterActivity extends AppCompatActivity {

    ImageView icBack;
    ImageView ivProfileImage;

    FrameLayout layoutProfileImage;

    EditText etName;
    EditText etBirth;

    MaterialCardView cardFemale;
    MaterialCardView cardMale;

    TextView tvFemale;
    TextView tvMale;

    MaterialButton btnSave;

    String selectedGender = "";
    String selectedBirth = "";

    ActivityResultLauncher<String> galleryLauncher;

    // 이전 화면에서 전달받은 부모 회원가입 정보
    String signupName = "";
    String signupPhone = "";
    String signupEmail = "";

    String signupAddress = "";
    String signupAddressDetail = "";
    String signupZipcode = "";

    double signupLatitude = Double.NaN;
    double signupLongitude = Double.NaN;

    int ORANGE = 0xFFFFB300;
    int SELECTED_BACKGROUND = 0xFFFFF4E0;
    int DEFAULT_BACKGROUND = 0xFFFFFFFF;
    int DEFAULT_STROKE = 0xFFE0E0E0;
    int DEFAULT_TEXT = 0xFF999999;
    int DISABLED_BUTTON = 0xFFBDBDBD;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.child_register);

        // 이전 화면에서 부모 정보 전달받기
        receiveSignupData();

        icBack = findViewById(R.id.ic_back);

        layoutProfileImage = findViewById(R.id.layout_profile_image);
        ivProfileImage = findViewById(R.id.iv_profile_image);

        etName = findViewById(R.id.et_name);
        etBirth = findViewById(R.id.et_birth);

        cardFemale = findViewById(R.id.card_gender_female);
        cardMale = findViewById(R.id.card_gender_male);

        tvFemale = findViewById(R.id.tv_gender_female);
        tvMale = findViewById(R.id.tv_gender_male);

        btnSave = findViewById(R.id.btn_save);

        // 갤러리 실행
        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        ivProfileImage.setImageURI(uri);
                        ivProfileImage.setScaleType(
                                ImageView.ScaleType.CENTER_CROP
                        );
                    }
                }
        );

        layoutProfileImage.setOnClickListener(v ->
                galleryLauncher.launch("image/*")
        );

        etName.setText("");
        etBirth.setText("");

        // 뒤로가기
        icBack.setOnClickListener(v -> finish());

        // 생년월일 선택
        etBirth.setOnClickListener(v -> showDatePicker());

        // 성별 선택
        cardFemale.setOnClickListener(v -> selectGender("여아"));
        cardMale.setOnClickListener(v -> selectGender("남아"));

        // 이름 입력 감지
        etName.addTextChangedListener(new android.text.TextWatcher() {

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
                updateSaveButton();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        updateSaveButton();

        // 아이 정보 저장 및 다음 화면 이동
        btnSave.setOnClickListener(v -> {

            String childName = etName.getText().toString().trim();

            if (childName.isEmpty()
                    || selectedBirth.isEmpty()
                    || selectedGender.isEmpty()) {

                Toast.makeText(
                        this,
                        "자녀 정보를 모두 입력해주세요.",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            // 부모 주소 좌표 확인
            if (!hasValidSignupGeo()) {

                Toast.makeText(
                        this,
                        "주소 정보가 올바르지 않습니다. 이전 화면에서 주소를 다시 확인해주세요.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            // ===== 테스트용 아이 정보 저장 =====

            String childId = "test_child_001";

            SharedPreferences preferences =
                    getSharedPreferences("child_info", MODE_PRIVATE);

            preferences.edit()
                    .putString("childId", childId)
                    .putString("childName", childName)
                    .putString("childBirth", selectedBirth)
                    .putString("childGender", selectedGender)
                    .apply();

            // ===== 테스트용 아이 정보 저장 끝 =====

            // 가입 완료 화면으로 이동
            Intent intent = new Intent(
                    ChildRegisterActivity.this,
                    SignupCompleteActivity.class
            );

            // 부모 정보 전달
            intent.putExtra("name", signupName);
            intent.putExtra("phone", signupPhone);
            intent.putExtra("email", signupEmail);

            // 부모 주소 정보 전달
            intent.putExtra("address", signupAddress);
            intent.putExtra("addressDetail", signupAddressDetail);
            intent.putExtra("zipcode", signupZipcode);

            // 부모 주소 좌표 전달
            intent.putExtra("latitude", signupLatitude);
            intent.putExtra("longitude", signupLongitude);

            // 자녀 정보 전달
            intent.putExtra("childId", childId);
            intent.putExtra("childName", childName);
            intent.putExtra("childBirth", selectedBirth);
            intent.putExtra("childGender", selectedGender);

            startActivity(intent);
        });
    }

    // 이전 화면에서 부모 회원가입 정보 받기
    void receiveSignupData() {

        Intent intent = getIntent();

        signupName = intent.getStringExtra("name");
        signupPhone = intent.getStringExtra("phone");
        signupEmail = intent.getStringExtra("email");

        signupAddress = intent.getStringExtra("address");
        signupAddressDetail = intent.getStringExtra("addressDetail");
        signupZipcode = intent.getStringExtra("zipcode");

        signupLatitude = intent.getDoubleExtra(
                "latitude",
                Double.NaN
        );

        signupLongitude = intent.getDoubleExtra(
                "longitude",
                Double.NaN
        );

        if (signupName == null) signupName = "";
        if (signupPhone == null) signupPhone = "";
        if (signupEmail == null) signupEmail = "";

        if (signupAddress == null) signupAddress = "";
        if (signupAddressDetail == null) signupAddressDetail = "";
        if (signupZipcode == null) signupZipcode = "";
    }

    // 주소 좌표 유효성 검사
    boolean hasValidSignupGeo() {

        return Double.isFinite(signupLatitude)
                && Double.isFinite(signupLongitude)
                && signupLatitude >= -90
                && signupLatitude <= 90
                && signupLongitude >= -180
                && signupLongitude <= 180;
    }

    // 생년월일 선택
    void showDatePicker() {

        Calendar calendar = Calendar.getInstance();

        DatePickerDialog datePickerDialog = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {

                    selectedBirth = String.format(
                            Locale.KOREA,
                            "%04d.%02d.%02d",
                            year,
                            month + 1,
                            dayOfMonth
                    );

                    etBirth.setText(selectedBirth);

                    updateSaveButton();
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        );

        datePickerDialog.getDatePicker().setMaxDate(
                System.currentTimeMillis()
        );

        datePickerDialog.show();
    }

    // 성별 선택
    void selectGender(String gender) {

        selectedGender = gender;

        if (gender.equals("여아")) {

            cardFemale.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardFemale.setStrokeColor(ORANGE);
            tvFemale.setTextColor(ORANGE);

            cardMale.setCardBackgroundColor(DEFAULT_BACKGROUND);
            cardMale.setStrokeColor(DEFAULT_STROKE);
            tvMale.setTextColor(DEFAULT_TEXT);

        } else {

            cardMale.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardMale.setStrokeColor(ORANGE);
            tvMale.setTextColor(ORANGE);

            cardFemale.setCardBackgroundColor(DEFAULT_BACKGROUND);
            cardFemale.setStrokeColor(DEFAULT_STROKE);
            tvFemale.setTextColor(DEFAULT_TEXT);
        }

        updateSaveButton();
    }

    // 저장 버튼 활성화
    void updateSaveButton() {

        String name = etName.getText().toString().trim();

        boolean canSave =
                !name.isEmpty()
                        && !selectedBirth.isEmpty()
                        && !selectedGender.isEmpty();

        btnSave.setEnabled(canSave);

        btnSave.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        canSave ? ORANGE : DISABLED_BUTTON
                )
        );

        btnSave.setAlpha(1.0f);
    }
}
