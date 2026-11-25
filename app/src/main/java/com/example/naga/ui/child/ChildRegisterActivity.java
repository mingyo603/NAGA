package com.example.naga.ui.child;

import android.app.DatePickerDialog;
import android.content.Intent;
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
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;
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

    MaterialCardView cardMother;
    MaterialCardView cardFather;
    MaterialCardView cardGrandparent;
    MaterialCardView cardOther;

    TextView tvMother;
    TextView tvFather;
    TextView tvGrandparent;
    TextView tvOther;

    MaterialButton btnSave;

    ChildRepository childRepository;

    String selectedGender = "";
    String selectedBirth = "";
    String selectedRelation = "";

    boolean isSaving = false;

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

        childRepository = new ChildRepository();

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

        // 관계 카드
        cardMother = findViewById(R.id.card_relation_mother);
        cardFather = findViewById(R.id.card_relation_father);
        cardGrandparent = findViewById(R.id.card_relation_grandparent);
        cardOther = findViewById(R.id.card_relation_other);

        tvMother = findViewById(R.id.tv_relation_mother);
        tvFather = findViewById(R.id.tv_relation_father);
        tvGrandparent = findViewById(R.id.tv_relation_grandparent);
        tvOther = findViewById(R.id.tv_relation_other);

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

        // 아이와의 관계 선택
        cardMother.setOnClickListener(v -> selectRelation("엄마"));
        cardFather.setOnClickListener(v -> selectRelation("아빠"));
        cardGrandparent.setOnClickListener(v -> selectRelation("조부모"));
        cardOther.setOnClickListener(v -> selectRelation("기타"));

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

        // 아이 정보 저장
        btnSave.setOnClickListener(v -> registerChild());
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

    // 아이와의 관계 선택
    void selectRelation(String relation) {

        selectedRelation = relation;

        resetRelationCards();

        if (relation.equals("엄마")) {

            cardMother.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardMother.setStrokeColor(ORANGE);
            tvMother.setTextColor(ORANGE);

        } else if (relation.equals("아빠")) {

            cardFather.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardFather.setStrokeColor(ORANGE);
            tvFather.setTextColor(ORANGE);

        } else if (relation.equals("조부모")) {

            cardGrandparent.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardGrandparent.setStrokeColor(ORANGE);
            tvGrandparent.setTextColor(ORANGE);

        } else if (relation.equals("기타")) {

            cardOther.setCardBackgroundColor(SELECTED_BACKGROUND);
            cardOther.setStrokeColor(ORANGE);
            tvOther.setTextColor(ORANGE);
        }

        updateSaveButton();
    }

    // 관계 카드 초기화
    void resetRelationCards() {

        cardMother.setCardBackgroundColor(DEFAULT_BACKGROUND);
        cardMother.setStrokeColor(DEFAULT_STROKE);
        tvMother.setTextColor(DEFAULT_TEXT);

        cardFather.setCardBackgroundColor(DEFAULT_BACKGROUND);
        cardFather.setStrokeColor(DEFAULT_STROKE);
        tvFather.setTextColor(DEFAULT_TEXT);

        cardGrandparent.setCardBackgroundColor(DEFAULT_BACKGROUND);
        cardGrandparent.setStrokeColor(DEFAULT_STROKE);
        tvGrandparent.setTextColor(DEFAULT_TEXT);

        cardOther.setCardBackgroundColor(DEFAULT_BACKGROUND);
        cardOther.setStrokeColor(DEFAULT_STROKE);
        tvOther.setTextColor(DEFAULT_TEXT);
    }

    // 저장 버튼 활성화
    void updateSaveButton() {

        if (etName == null || btnSave == null) {
            return;
        }

        String name = etName.getText().toString().trim();

        boolean canSave =
                !name.isEmpty()
                        && !selectedBirth.isEmpty()
                        && !selectedGender.isEmpty()
                        && !selectedRelation.isEmpty()
                        && !isSaving;

        btnSave.setEnabled(canSave);

        btnSave.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        canSave ? ORANGE : DISABLED_BUTTON
                )
        );

        btnSave.setAlpha(1.0f);
    }

    // 실제 아이 등록
    void registerChild() {

        if (isSaving) {
            return;
        }

        String childName = etName.getText().toString().trim();

        if (childName.isEmpty()
                || selectedBirth.isEmpty()
                || selectedGender.isEmpty()
                || selectedRelation.isEmpty()) {

            Toast.makeText(
                    this,
                    "자녀 정보와 아이와의 관계를 모두 선택해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // 기존 부모 주소 좌표 확인
        if (!hasValidSignupGeo()) {

            Toast.makeText(
                    this,
                    "주소 정보가 올바르지 않습니다. 이전 화면에서 주소를 다시 확인해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        // Child 모델 생성
        Child child = new Child();

        child.name = childName;

        // yyyy.MM.dd -> yyyy-MM-dd
        child.birth_date = selectedBirth.replace(".", "-");

        // 여아 -> F, 남아 -> M
        child.gender = selectedGender.equals("여아") ? "F" : "M";

        // 중복 요청 방지
        isSaving = true;

        btnSave.setText("등록 중...");
        updateSaveButton();

        // 실제 백엔드 아이 등록 API 호출
        childRepository.addChild(
                child,
                selectedRelation,
                ChildRepository.SIGNUP_REQUEST_ID
        ).addOnSuccessListener(childId -> {

            isSaving = false;

            Toast.makeText(
                    ChildRegisterActivity.this,
                    "아이 등록이 완료되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            // 가입 완료 화면으로 이동
            goToSignupComplete(childId, childName);

        }).addOnFailureListener(e -> {

            isSaving = false;

            btnSave.setText("저장하기");
            updateSaveButton();

            String message = e.getMessage();

            Toast.makeText(
                    ChildRegisterActivity.this,
                    message == null
                            ? "아이 등록에 실패했습니다. 다시 시도해주세요."
                            : "아이 등록 실패: " + message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // 가입 완료 화면으로 이동
    void goToSignupComplete(String childId, String childName) {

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

        // 서버에서 반환한 실제 아이 정보 전달
        intent.putExtra("childId", childId);
        intent.putExtra("childName", childName);
        intent.putExtra("childBirth", selectedBirth);
        intent.putExtra("childGender", selectedGender);
        intent.putExtra("childRelation", selectedRelation);

        startActivity(intent);
        finish();
    }
}
