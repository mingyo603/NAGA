package com.example.naga.ui.child;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;

import com.example.naga.R;
import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.child.ChildPhotoRepository;
import com.google.android.gms.tasks.Tasks;
import com.example.naga.data.common.model.Child;
import com.example.naga.ui.auth.SignupCompleteActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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

    AuthRepository authRepository;
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();
    private static final int MAX_PHOTO_BYTES = 2 * 1024 * 1024;
    private byte[] selectedPhoto;
    private boolean isReadingPhoto = false;
    private String registeredChildId;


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

        authRepository = new AuthRepository();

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
                    if (uri != null && !isSaving) {
                        loadSelectedPhoto(uri);
                    }
                }
        );

        layoutProfileImage.setOnClickListener(v -> {
            if (!isSaving && !isReadingPhoto) {
                galleryLauncher.launch("image/*");
            }
        });

        etName.setText("");
        etBirth.setText("");

        // 뒤로가기
        icBack.setOnClickListener(v -> { if (!isSaving) finish(); });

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
                        && !isSaving
                        && !isReadingPhoto;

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

        if (isSaving || isReadingPhoto) {
            return;
        }

        String childName = etName.getText().toString().trim();

        if (childName.isEmpty()
                || selectedBirth.isEmpty()
                || selectedGender.isEmpty()
                || selectedRelation.isEmpty()) {

            Toast.makeText(
                    this,
                    "자녀 정보와 아이와의 관계를 모두 입력해주세요.",
                    Toast.LENGTH_SHORT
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

        // AuthRepository의 회원가입 자녀 등록 재시도 함수 호출
        authRepository.retrySignupChildWithId(
                child,
                selectedRelation
        ).addOnSuccessListener(this, childId -> {
            registeredChildId = childId;
            if (selectedPhoto == null) {
                completeRegistration(childName);
            } else {
                uploadSelectedPhoto(childName);
            }
        }).addOnFailureListener(this, e -> {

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

    // 선택한 사진은 최대 2MB만 읽고, 미리보기는 축소하여 디코딩한다.
    private void loadSelectedPhoto(Uri uri) {
        isReadingPhoto = true;
        updateSaveButton();
        Tasks.call(photoExecutor, () -> {
            try (InputStream input = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (input == null) throw new IOException("사진을 읽을 수 없습니다.");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_PHOTO_BYTES) {
                        throw new IOException("사진은 2MB 이하로 선택해주세요.");
                    }
                    output.write(buffer, 0, count);
                }
                byte[] bytes = output.toByteArray();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                if (!("image/jpeg".equals(bounds.outMimeType) || "image/png".equals(bounds.outMimeType))
                        || bounds.outWidth <= 0 || bounds.outHeight <= 0
                        || (long) bounds.outWidth * bounds.outHeight > 16_000_000L) {
                    throw new IOException("2MB 이하의 JPEG 또는 PNG 사진을 선택해주세요.");
                }
                return bytes;
            }
        }).addOnSuccessListener(this, bytes -> {
            isReadingPhoto = false;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 4;
            Bitmap preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (preview == null) {
                Toast.makeText(this, "사진을 표시할 수 없습니다.", Toast.LENGTH_LONG).show();
            } else {
                selectedPhoto = bytes;
                ivProfileImage.setImageBitmap(preview);
                ivProfileImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            }
            updateSaveButton();
        }).addOnFailureListener(this, e -> {
            isReadingPhoto = false;
            updateSaveButton();
            Toast.makeText(this, e.getMessage() == null ? "사진을 읽을 수 없습니다." : e.getMessage(),
                    Toast.LENGTH_LONG).show();
        });
    }

    private void uploadSelectedPhoto(String childName) {
        btnSave.setText("사진 저장 중...");
        new ChildPhotoRepository().saveStoredChildPhoto(registeredChildId, selectedPhoto)
                .addOnSuccessListener(this, unused -> completeRegistration(childName))
                .addOnFailureListener(this, e -> new AlertDialog.Builder(this)
                        .setTitle("사진 저장 실패")
                        .setMessage("아이 등록은 완료되었습니다. 사진만 다시 저장하거나 나중에 등록할 수 있습니다.")
                        .setCancelable(false)
                        .setPositiveButton("다시 시도", (dialog, which) -> uploadSelectedPhoto(childName))
                        .setNegativeButton("나중에 등록", (dialog, which) -> completeRegistration(childName))
                        .show());
    }

    private void completeRegistration(String childName) {
        isSaving = false;
        selectedPhoto = null;
        Toast.makeText(this, "아이 등록이 완료되었습니다.", Toast.LENGTH_SHORT).show();
        goToSignupComplete(registeredChildId, childName);
    }

    @Override
    protected void onDestroy() {
        photoExecutor.shutdownNow();
        super.onDestroy();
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

        // 서버에서 반환한 아이 ID 전달
        intent.putExtra("childId", childId);
        intent.putExtra("childName", childName);
        intent.putExtra("childBirth", selectedBirth);
        intent.putExtra("childGender", selectedGender);
        intent.putExtra("childRelation", selectedRelation);

        startActivity(intent);
        finish();
    }
}
