package com.example.naga.ui.center;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.example.naga.R;
import com.google.android.material.card.MaterialCardView;

import java.util.Locale;

public class JoinCenterActivity extends AppCompatActivity {

    EditText[] codeInputs = new EditText[6];

    MaterialCardView cardCenterInfo;
    MaterialCardView cardClassSelect;
    MaterialCardView cardNotice;

    TextView tvCenterName;
    TextView tvCenterAddress;
    TextView tvClassLabel;
    TextView tvSelectedClass;

    View btnRequestJoin;

    String selectedClass = "";
    String selectedClassId = "";

    String selectedCenterId = "";
    String selectedCenterName = "";

    String childId = "";

    // ===== 테스트용 원 데이터 시작 =====

    String TEST_CENTER_CODE_1 = "SKY247";
    String TEST_CENTER_CODE_2 = "SUN135";

    String[][] TEST_CENTERS = {
            {
                    "center_001",
                    "하늘유치원",
                    "서울시 강남구 햇살로 12"
            },
            {
                    "center_002",
                    "햇살어린이집",
                    "서울시 송파구 올림픽로 25"
            }
    };

    String[][] TEST_CLASSES_1 = {
            {"class_001", "햇살반 (만 5세)"},
            {"class_002", "새싹반 (만 4세)"},
            {"class_003", "꽃잎반 (만 3세)"}
    };

    String[][] TEST_CLASSES_2 = {
            {"class_004", "구름반 (만 5세)"},
            {"class_005", "바다반 (만 4세)"},
            {"class_006", "별님반 (만 3세)"}
    };

    String[][] currentClasses = TEST_CLASSES_1;

    // ===== 테스트용 원 데이터 끝 =====

    final int orange = 0xFFFFB21E;
    final int gray = 0xFFCCCCCC;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join);

        codeInputs[0] = findViewById(R.id.et_code_1);
        codeInputs[1] = findViewById(R.id.et_code_2);
        codeInputs[2] = findViewById(R.id.et_code_3);
        codeInputs[3] = findViewById(R.id.et_code_4);
        codeInputs[4] = findViewById(R.id.et_code_5);
        codeInputs[5] = findViewById(R.id.et_code_6);

        cardCenterInfo = findViewById(R.id.card_center_info);
        tvCenterName = findViewById(R.id.tv_center_name);
        tvCenterAddress = findViewById(R.id.tv_center_address);

        tvClassLabel = findViewById(R.id.tv_class_label);
        cardClassSelect = findViewById(R.id.card_class_select);
        tvSelectedClass = findViewById(R.id.tv_selected_class);

        cardNotice = findViewById(R.id.card_notice);
        btnRequestJoin = findViewById(R.id.btn_request_join);

        // 등록된 테스트 아이 ID 가져오기
        SharedPreferences preferences =
                getSharedPreferences("child_info", MODE_PRIVATE);

        childId = preferences.getString(
                "childId",
                "test_child_001"
        );

        hideCenterInfo();
        setRequestButtonEnabled(false);

        for (int i = 0; i < codeInputs.length; i++) {

            final int position = i;

            codeInputs[i].setFilters(new InputFilter[]{
                    (source, start, end, dest, dstart, dend) ->
                            source.toString().toUpperCase(Locale.KOREA),
                    new InputFilter.LengthFilter(1)
            });

            codeInputs[i].setBackground(createCodeBackground(false));

            codeInputs[i].setOnFocusChangeListener((v, hasFocus) -> {
                codeInputs[position].setBackground(
                        createCodeBackground(hasFocus)
                );
            });

            codeInputs[i].addTextChangedListener(new TextWatcher() {

                @Override
                public void beforeTextChanged(
                        CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(
                        CharSequence s, int start, int before, int count) {

                    hideCenterInfo();

                    if (s.length() == 1 && position < 5) {
                        codeInputs[position + 1].requestFocus();
                    }

                    if (position == 5 && s.length() == 1) {
                        checkCenterCode();
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });

            codeInputs[i].setOnKeyListener((v, keyCode, event) -> {

                if (keyCode == KeyEvent.KEYCODE_DEL
                        && event.getAction() == KeyEvent.ACTION_DOWN
                        && codeInputs[position].getText().length() == 0
                        && position > 0) {

                    codeInputs[position - 1].requestFocus();

                    codeInputs[position - 1].setSelection(
                            codeInputs[position - 1].length()
                    );

                    return true;
                }

                return false;
            });
        }

        cardClassSelect.setOnClickListener(v -> showClassList());

        btnRequestJoin.setOnClickListener(v -> {

            if (selectedClass.isEmpty()
                    || selectedCenterId.isEmpty()) {
                return;
            }

            Intent intent = new Intent(
                    JoinCenterActivity.this,
                    JoinCenterWaitingActivity.class
            );

            intent.putExtra("centerId", selectedCenterId);
            intent.putExtra("centerName", selectedCenterName);

            intent.putExtra("classId", selectedClassId);
            intent.putExtra("selectedClass", selectedClass);

            intent.putExtra("childId", childId);

            startActivity(intent);
        });
    }

    GradientDrawable createCodeBackground(boolean focused) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(Color.WHITE);
        drawable.setCornerRadius(dp(10));

        if (focused) {
            drawable.setStroke(dp(2), Color.parseColor("#FFB300"));
        } else {
            drawable.setStroke(dp(1), Color.parseColor("#F0E3C0"));
        }

        return drawable;
    }

    // ===== 테스트용 원 코드 확인 =====

    void checkCenterCode() {

        StringBuilder inputCode = new StringBuilder();

        for (EditText editText : codeInputs) {
            inputCode.append(
                    editText.getText().toString()
                            .trim()
                            .toUpperCase(Locale.KOREA)
            );
        }

        String enteredCode = inputCode.toString();

        if (enteredCode.equals(TEST_CENTER_CODE_1)) {

            showCenterInfo(
                    TEST_CENTERS[0],
                    TEST_CLASSES_1
            );

        } else if (enteredCode.equals(TEST_CENTER_CODE_2)) {

            showCenterInfo(
                    TEST_CENTERS[1],
                    TEST_CLASSES_2
            );

        } else {

            hideCenterInfo();

            cardCenterInfo.setVisibility(View.VISIBLE);
            tvCenterName.setText("일치하는 원이 없습니다.");
            tvCenterAddress.setVisibility(View.GONE);
        }
    }

    void showCenterInfo(
            String[] center,
            String[][] classes) {

        selectedCenterId = center[0];
        selectedCenterName = center[1];

        currentClasses = classes;

        selectedClass = "";
        selectedClassId = "";
        tvSelectedClass.setText("");

        tvCenterName.setText(center[1]);
        tvCenterAddress.setText(center[2]);

        cardCenterInfo.setVisibility(View.VISIBLE);
        tvCenterName.setVisibility(View.VISIBLE);
        tvCenterAddress.setVisibility(View.VISIBLE);

        tvClassLabel.setVisibility(View.VISIBLE);
        cardClassSelect.setVisibility(View.VISIBLE);
        cardNotice.setVisibility(View.VISIBLE);
        btnRequestJoin.setVisibility(View.VISIBLE);

        setRequestButtonEnabled(false);
    }

    // 원 정보 숨기기
    void hideCenterInfo() {

        cardCenterInfo.setVisibility(View.GONE);

        tvCenterName.setVisibility(View.VISIBLE);
        tvCenterAddress.setVisibility(View.VISIBLE);

        tvClassLabel.setVisibility(View.GONE);
        cardClassSelect.setVisibility(View.GONE);
        cardNotice.setVisibility(View.GONE);
        btnRequestJoin.setVisibility(View.GONE);

        selectedClass = "";
        selectedClassId = "";
        selectedCenterId = "";
        selectedCenterName = "";

        tvSelectedClass.setText("");

        setRequestButtonEnabled(false);
    }

    // ===== 반 선택 목록 =====

    void showClassList() {

        if (cardCenterInfo.getVisibility() != View.VISIBLE) {
            return;
        }

        LinearLayout menuLayout = new LinearLayout(this);
        menuLayout.setOrientation(LinearLayout.VERTICAL);
        menuLayout.setPadding(dp(6), dp(6), dp(6), dp(6));

        GradientDrawable menuBackground = new GradientDrawable();
        menuBackground.setColor(Color.WHITE);
        menuBackground.setCornerRadius(dp(14));
        menuBackground.setStroke(dp(1), 0xFFF0E3C0);

        menuLayout.setBackground(menuBackground);

        PopupWindow popupWindow = new PopupWindow(
                menuLayout,
                cardClassSelect.getWidth(),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );

        popupWindow.setBackgroundDrawable(menuBackground);
        popupWindow.setOutsideTouchable(true);
        popupWindow.setElevation(dp(8));

        for (int i = 0; i < currentClasses.length; i++) {

            final String classId = currentClasses[i][0];
            final String className = currentClasses[i][1];

            boolean isSelected = className.equals(selectedClass);

            LinearLayout itemLayout = new LinearLayout(this);
            itemLayout.setOrientation(LinearLayout.HORIZONTAL);
            itemLayout.setGravity(Gravity.CENTER_VERTICAL);
            itemLayout.setPadding(dp(14), 0, dp(14), 0);

            GradientDrawable itemBackground = new GradientDrawable();

            if (isSelected) {
                itemBackground.setColor(0xFFFFF7E6);
                itemBackground.setCornerRadius(dp(9));
            } else {
                itemBackground.setColor(Color.TRANSPARENT);
            }

            itemLayout.setBackground(itemBackground);
            itemLayout.setClickable(true);
            itemLayout.setFocusable(true);

            TextView classText = new TextView(this);
            classText.setText(className);
            classText.setTextSize(14);
            classText.setTextColor(
                    isSelected ? 0xFFD98B00 : 0xFF333333
            );
            classText.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout.LayoutParams textParams =
                    new LinearLayout.LayoutParams(
                            0,
                            dp(48),
                            1
                    );

            itemLayout.addView(classText, textParams);

            TextView checkText = new TextView(this);
            checkText.setText(isSelected ? "✓" : "");
            checkText.setTextSize(17);
            checkText.setTypeface(
                    null,
                    android.graphics.Typeface.BOLD
            );
            checkText.setTextColor(orange);
            checkText.setGravity(Gravity.CENTER);

            itemLayout.addView(
                    checkText,
                    new LinearLayout.LayoutParams(
                            dp(24),
                            dp(48)
                    )
            );

            itemLayout.setOnClickListener(v -> {

                selectedClass = className;
                selectedClassId = classId;

                tvSelectedClass.setText(selectedClass);

                setRequestButtonEnabled(true);

                popupWindow.dismiss();
            });

            menuLayout.addView(
                    itemLayout,
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(48)
                    )
            );

            if (i < currentClasses.length - 1) {

                View divider = new View(this);
                divider.setBackgroundColor(0xFFF5F0E5);

                LinearLayout.LayoutParams dividerParams =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                dp(1)
                        );

                dividerParams.setMargins(dp(10), 0, dp(10), 0);

                menuLayout.addView(divider, dividerParams);
            }
        }

        popupWindow.showAsDropDown(
                cardClassSelect,
                0,
                dp(6)
        );
    }

    // 가입 요청 버튼 활성화 / 비활성화
    void setRequestButtonEnabled(boolean enabled) {

        btnRequestJoin.setEnabled(enabled);

        ViewCompat.setBackgroundTintList(
                btnRequestJoin,
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }
}
