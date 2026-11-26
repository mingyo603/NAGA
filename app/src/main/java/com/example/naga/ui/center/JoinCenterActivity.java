package com.example.naga.ui.center;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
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
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;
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
    String enteredInviteCode = "";

    boolean isUpdatingCode = false;
    boolean isLookingUp = false;
    boolean isSubmitting = false;

    List<KindergartenClass> currentClasses = new ArrayList<>();

    final int orange = 0xFFFFB21E;
    final int gray = 0xFFCCCCCC;

    KindergartenRepository kindergartenRepository;
    ChildRepository childRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join);

        kindergartenRepository = new KindergartenRepository();
        childRepository = new ChildRepository();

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

        // 실제 아이 ID 전달값 또는 저장된 값 사용
        childId = getIntent().getStringExtra("childId");

        if (childId == null || childId.trim().isEmpty()) {
            SharedPreferences preferences =
                    getSharedPreferences("child_info", MODE_PRIVATE);

            childId = preferences.getString("childId", "");
        }

        if (childId != null) {
            childId = childId.trim();
        }

        hideCenterInfo();
        setRequestButtonEnabled(false);

        setupCodeInputs();

        cardClassSelect.setOnClickListener(v -> showClassList());

        btnRequestJoin.setOnClickListener(v -> submitEnrollment());
    }

    // 코드 입력창 설정
    void setupCodeInputs() {

        for (int i = 0; i < codeInputs.length; i++) {

            final int position = i;

            // 영문 대문자와 숫자만 입력 허용
            // 소문자는 자동으로 대문자로 변환
            codeInputs[i].setFilters(new InputFilter[]{
                    (source, start, end, dest, dstart, dend) -> {

                        StringBuilder filtered = new StringBuilder();

                        for (int j = start; j < end; j++) {

                            char c = Character.toUpperCase(
                                    source.charAt(j)
                            );

                            if ((c >= 'A' && c <= 'Z')
                                    || (c >= '0' && c <= '9')) {

                                filtered.append(c);
                            }
                        }

                        String result = filtered.toString();

                        if (result.equals(
                                source.subSequence(start, end).toString()
                        )) {
                            return null;
                        }

                        return result;
                    }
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
                        CharSequence s,
                        int start,
                        int count,
                        int after) {
                }

                @Override
                public void onTextChanged(
                        CharSequence s,
                        int start,
                        int before,
                        int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {

                    if (isUpdatingCode) {
                        return;
                    }

                    String input = s.toString();

                    if (input.length() > 1) {
                        distributePastedCode(input, position);
                        return;
                    }

                    if (input.length() == 1 && position < 5) {
                        codeInputs[position + 1].requestFocus();
                    }

                    refreshCenterCode();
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
    }

    // 붙여넣은 코드 분배
    void distributePastedCode(String input, int startPosition) {

        // 영문 대문자와 숫자만 추출
        String code = input
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]", "");

        int availableLength = 6 - startPosition;
        int inputLength = Math.min(code.length(), availableLength);

        isUpdatingCode = true;

        for (int i = startPosition; i < 6; i++) {
            codeInputs[i].setText("");
        }

        for (int i = 0; i < inputLength; i++) {
            codeInputs[startPosition + i].setText(
                    String.valueOf(code.charAt(i))
            );
        }

        isUpdatingCode = false;

        int focusPosition = Math.min(
                startPosition + inputLength,
                5
        );

        codeInputs[focusPosition].requestFocus();

        refreshCenterCode();
    }

    // 현재 입력된 초대코드 확인
    void refreshCenterCode() {

        StringBuilder inputCode = new StringBuilder();

        for (EditText editText : codeInputs) {
            inputCode.append(
                    editText.getText().toString().trim()
            );
        }

        String enteredCode = inputCode.toString();

        if (enteredCode.length() != 6) {
            enteredInviteCode = "";
            hideCenterInfo();
            return;
        }

        // 영문 대문자 + 숫자 6자리 검사
        if (!enteredCode.matches("[A-Z0-9]{6}")) {
            enteredInviteCode = "";
            hideCenterInfo();
            return;
        }

        if (enteredCode.equals(enteredInviteCode)) {
            return;
        }

        enteredInviteCode = enteredCode;

        checkCenterCode(enteredCode);
    }

    // 실제 서버에서 초대코드로 원 조회
    void checkCenterCode(String enteredCode) {

        isLookingUp = true;

        hideCenterInfo();

        kindergartenRepository
                .getKindergartenByInviteCode(enteredCode)
                .addOnSuccessListener(kindergarten -> {

                    if (!enteredCode.equals(getCurrentInviteCode())) {
                        return;
                    }

                    if (kindergarten == null
                            || kindergarten.kg_id == null
                            || kindergarten.kg_id.trim().isEmpty()) {

                        showLookupError("일치하는 원이 없습니다.");
                        return;
                    }

                    loadCenterClasses(
                            enteredCode,
                            kindergarten
                    );
                })
                .addOnFailureListener(e -> {

                    if (!enteredCode.equals(getCurrentInviteCode())) {
                        return;
                    }

                    showLookupError("초대코드를 확인할 수 없습니다.");
                });
    }

    // 실제 서버에서 해당 원의 반 목록 조회
    void loadCenterClasses(
            String enteredCode,
            Kindergarten kindergarten) {

        kindergartenRepository
                .getClassesByInviteCode(enteredCode)
                .addOnSuccessListener(classes -> {

                    if (!enteredCode.equals(getCurrentInviteCode())) {
                        return;
                    }

                    isLookingUp = false;

                    if (classes == null || classes.isEmpty()) {
                        showLookupError("등록된 반이 없습니다.");
                        return;
                    }

                    showCenterInfo(kindergarten, classes);
                })
                .addOnFailureListener(e -> {

                    if (!enteredCode.equals(getCurrentInviteCode())) {
                        return;
                    }

                    showLookupError("반 정보를 불러오지 못했습니다.");
                });
    }

    // 현재 입력된 초대코드 가져오기
    String getCurrentInviteCode() {

        StringBuilder code = new StringBuilder();

        for (EditText editText : codeInputs) {
            code.append(editText.getText().toString().trim());
        }

        return code.toString();
    }

    // 조회 실패 표시
    void showLookupError(String message) {

        isLookingUp = false;

        hideCenterInfo();

        cardCenterInfo.setVisibility(View.VISIBLE);
        tvCenterName.setText(message);
        tvCenterAddress.setVisibility(View.GONE);

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    // 원 정보 표시
    void showCenterInfo(
            Kindergarten kindergarten,
            List<KindergartenClass> classes) {

        selectedCenterId = kindergarten.kg_id;
        selectedCenterName = kindergarten.name;

        currentClasses = new ArrayList<>(classes);

        selectedClass = "";
        selectedClassId = "";

        tvSelectedClass.setText("");

        tvCenterName.setText(kindergarten.name);
        tvCenterAddress.setText(kindergarten.address);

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

        currentClasses.clear();

        tvSelectedClass.setText("");

        setRequestButtonEnabled(false);
    }

    // 코드 입력창 배경
    GradientDrawable createCodeBackground(boolean focused) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(Color.WHITE);
        drawable.setCornerRadius(dp(10));

        if (focused) {
            drawable.setStroke(
                    dp(2),
                    Color.parseColor("#FFB300")
            );
        } else {
            drawable.setStroke(
                    dp(1),
                    Color.parseColor("#F0E3C0")
            );
        }

        return drawable;
    }

    // 반 선택 목록
    void showClassList() {

        if (cardCenterInfo.getVisibility() != View.VISIBLE
                || selectedCenterId.isEmpty()
                || currentClasses.isEmpty()) {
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

        for (int i = 0; i < currentClasses.size(); i++) {

            KindergartenClass kindergartenClass = currentClasses.get(i);

            final String classId = kindergartenClass.class_id;
            final String className = kindergartenClass.name;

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
            checkText.setTypeface(null, Typeface.BOLD);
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

            if (i < currentClasses.size() - 1) {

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

    // 실제 원 가입 신청
    void submitEnrollment() {

        if (isSubmitting) {
            return;
        }

        if (childId == null || childId.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "등록된 아이 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        if (selectedCenterId.isEmpty()
                || selectedClassId.isEmpty()
                || enteredInviteCode.isEmpty()) {
            return;
        }

        isSubmitting = true;
        setRequestButtonEnabled(false);

        childRepository.requestEnrollment(
                childId,
                selectedCenterId,
                selectedClassId,
                enteredInviteCode
        ).addOnSuccessListener(unused -> {

            isSubmitting = false;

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

        }).addOnFailureListener(e -> {

            isSubmitting = false;
            setRequestButtonEnabled(true);

            String message = e.getMessage();

            if (message == null || message.trim().isEmpty()) {
                message = "가입 신청에 실패했습니다.";
            }

            Toast.makeText(
                    JoinCenterActivity.this,
                    message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // 가입 요청 버튼 활성화 / 비활성화
    void setRequestButtonEnabled(boolean enabled) {

        btnRequestJoin.setEnabled(enabled && !isSubmitting);

        ViewCompat.setBackgroundTintList(
                btnRequestJoin,
                ColorStateList.valueOf(enabled ? orange : gray)
        );
    }

    // dp 변환
    int dp(float value) {

        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }
}
