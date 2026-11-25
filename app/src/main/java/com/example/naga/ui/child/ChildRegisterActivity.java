package com.example.naga.ui.child;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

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

        icBack.setOnClickListener(v -> finish());

        etBirth.setOnClickListener(v -> showDatePicker());

        cardFemale.setOnClickListener(v -> selectGender("여아"));
        cardMale.setOnClickListener(v -> selectGender("남아"));

        etName.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                updateSaveButton();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        updateSaveButton();

        btnSave.setOnClickListener(v -> {

            String childName = etName.getText().toString().trim();

            if (childName.isEmpty()
                    || selectedBirth.isEmpty()
                    || selectedGender.isEmpty()) {
                return;
            }

            // ===== 테스트용 아이 정보 저장 시작 =====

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

            Intent intent = new Intent(
                    ChildRegisterActivity.this,
                    SignupCompleteActivity.class
            );

            startActivity(intent);
        });
    }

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
