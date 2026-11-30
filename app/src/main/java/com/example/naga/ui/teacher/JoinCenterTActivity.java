package com.example.naga.ui.teacher;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.Intent;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.TeacherEnrollmentRepository;
import com.example.naga.ui.center.JoinCenterWaitingTActivity;
import com.google.android.material.button.MaterialButton;

public class JoinCenterTActivity extends AppCompatActivity {

    private EditText[] codeInputs;

    private View cardCenterInfo;
    private View cardNotice;

    private TextView tvCenterName;
    private TextView tvCenterAddress;

    private MaterialButton btnRequestJoin;

    private KindergartenRepository kindergartenRepository;
    private TeacherEnrollmentRepository teacherEnrollmentRepository;

    private String enteredInviteCode = "";
    private String lastLookupCode = "";

    private boolean isUpdatingCode = false;
    private boolean isLookingUp = false;
    private boolean isSubmitting = false;
    private boolean isCenterVerified = false;

    private Kindergarten selectedKindergarten;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_teacher);

        initRepositories();
        initViews();
        setupCodeInputs();
        setupRequestButton();

        hideCenterInfo();
    }

    /**
     * Repository 초기화
     */
    private void initRepositories() {
        kindergartenRepository = new KindergartenRepository();
        teacherEnrollmentRepository = new TeacherEnrollmentRepository();
    }

    /**
     * View 연결
     */
    private void initViews() {

        codeInputs = new EditText[]{
                findViewById(R.id.et_code_1),
                findViewById(R.id.et_code_2),
                findViewById(R.id.et_code_3),
                findViewById(R.id.et_code_4),
                findViewById(R.id.et_code_5),
                findViewById(R.id.et_code_6)
        };

        cardCenterInfo = findViewById(R.id.card_center_info);
        cardNotice = findViewById(R.id.card_notice);

        tvCenterName = findViewById(R.id.tv_center_name);
        tvCenterAddress = findViewById(R.id.tv_center_address);

        btnRequestJoin = findViewById(R.id.btn_request_join);
    }

    /**
     * 초대 코드 입력 설정
     */
    private void setupCodeInputs() {

        for (int i = 0; i < codeInputs.length; i++) {

            final int position = i;
            EditText editText = codeInputs[i];

            editText.setFilters(new InputFilter[]{
                    new InputFilter.AllCaps(),
                    new InputFilter.LengthFilter(6)
            });

            editText.addTextChangedListener(new TextWatcher() {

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
                }

                @Override
                public void afterTextChanged(Editable editable) {

                    if (isUpdatingCode) {
                        return;
                    }

                    String value = editable.toString()
                            .toUpperCase()
                            .replaceAll("[^A-Z0-9]", "");

                    if (!value.equals(editable.toString())) {
                        isUpdatingCode = true;
                        editText.setText(value);
                        editText.setSelection(value.length());
                        isUpdatingCode = false;
                    }

                    // 여러 글자가 붙여넣어진 경우
                    if (value.length() > 1) {
                        distributePastedCode(position, value);
                        return;
                    }

                    // 한 글자 입력 시 다음 칸으로 이동
                    if (value.length() == 1 && position < 5) {
                        codeInputs[position + 1].requestFocus();
                    }

                    refreshCenterCode();
                }
            });

            editText.setOnKeyListener((v, keyCode, event) -> {

                if (keyCode == KeyEvent.KEYCODE_DEL
                        && event.getAction() == KeyEvent.ACTION_DOWN
                        && editText.getText().length() == 0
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

    /**
     * 붙여넣기 처리
     */
    private void distributePastedCode(int startPosition, String pastedText) {

        isUpdatingCode = true;

        String code = pastedText
                .toUpperCase()
                .replaceAll("[^A-Z0-9]", "");

        int index = startPosition;

        for (int i = 0; i < code.length() && index < 6; i++) {

            codeInputs[index].setText(
                    String.valueOf(code.charAt(i))
            );

            index++;
        }

        int focusIndex = Math.min(index, 5);

        codeInputs[focusIndex].requestFocus();

        if (codeInputs[focusIndex].length() > 0) {
            codeInputs[focusIndex].setSelection(
                    codeInputs[focusIndex].length()
            );
        }

        isUpdatingCode = false;

        refreshCenterCode();
    }

    /**
     * 6자리 초대 코드 확인
     */
    private void refreshCenterCode() {

        StringBuilder builder = new StringBuilder();

        for (EditText editText : codeInputs) {
            builder.append(
                    editText.getText().toString().trim()
            );
        }

        String code = builder.toString().toUpperCase();

        enteredInviteCode = code;

        // 코드가 변경되면 이전 유치원 정보 제거
        if (!code.equals(lastLookupCode)) {
            hideCenterInfo();
        }

        if (code.length() != 6) {
            return;
        }

        if (!code.matches("[A-Z0-9]{6}")) {
            return;
        }

        if (isLookingUp || code.equals(lastLookupCode)) {
            return;
        }

        checkCenterCode(code);
    }

    /**
     * 백엔드에 초대 코드 검증 요청
     */
    private void checkCenterCode(String code) {

        isLookingUp = true;
        lastLookupCode = code;

        hideCenterInfo();

        kindergartenRepository
                .getKindergartenByInviteCode(code)
                .addOnSuccessListener(kindergarten -> {

                    isLookingUp = false;

                    // 사용자가 조회 도중 코드를 변경한 경우
                    if (!code.equals(enteredInviteCode)) {
                        refreshCenterCode();
                        return;
                    }

                    if (kindergarten == null
                            || kindergarten.kg_id == null
                            || kindergarten.kg_id.trim().isEmpty()) {

                        lastLookupCode = "";
                        showLookupError("일치하는 유치원을 찾을 수 없습니다.");
                        return;
                    }

                    selectedKindergarten = kindergarten;

                    showCenterInfo(kindergarten);
                })
                .addOnFailureListener(e -> {

                    isLookingUp = false;

                    if (!code.equals(enteredInviteCode)) {
                        refreshCenterCode();
                        return;
                    }

                    lastLookupCode = "";

                    showLookupError(
                            "초대 코드를 확인할 수 없습니다."
                    );
                });
    }

    /**
     * 유치원 정보 표시
     */
    private void showCenterInfo(Kindergarten kindergarten) {

        if (kindergarten == null) {
            return;
        }

        isCenterVerified = true;

        cardCenterInfo.setVisibility(View.VISIBLE);
        cardNotice.setVisibility(View.VISIBLE);
        btnRequestJoin.setVisibility(View.VISIBLE);

        tvCenterName.setVisibility(View.VISIBLE);
        tvCenterAddress.setVisibility(View.VISIBLE);

        tvCenterName.setText(kindergarten.name != null
                ? kindergarten.name
                : "유치원 이름");

        tvCenterAddress.setText(kindergarten.address != null
                ? kindergarten.address
                : "주소 정보 없음");

        setRequestButtonEnabled(true);
    }

    /**
     * 유치원 정보 조회 실패 표시
     */
    private void showLookupError(String message) {

        isCenterVerified = false;
        selectedKindergarten = null;

        cardCenterInfo.setVisibility(View.VISIBLE);
        cardNotice.setVisibility(View.GONE);
        btnRequestJoin.setVisibility(View.GONE);

        tvCenterName.setVisibility(View.VISIBLE);
        tvCenterAddress.setVisibility(View.GONE);

        tvCenterName.setText(message);
    }

    /**
     * 유치원 정보 숨김
     */
    private void hideCenterInfo() {

        isCenterVerified = false;
        selectedKindergarten = null;

        cardCenterInfo.setVisibility(View.GONE);
        cardNotice.setVisibility(View.GONE);
        btnRequestJoin.setVisibility(View.GONE);

        setRequestButtonEnabled(false);
    }

    /**
     * 가입 요청 버튼
     */
    private void setupRequestButton() {

        btnRequestJoin.setOnClickListener(v -> submitEnrollment());
    }

    /**
     * 백엔드에 선생님 가입 요청
     */
    private void submitEnrollment() {

        if (isSubmitting) {
            return;
        }

        if (!isCenterVerified || selectedKindergarten == null) {

            Toast.makeText(
                    this,
                    "먼저 유치원 초대 코드를 확인해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (enteredInviteCode.length() != 6) {
            return;
        }

        isSubmitting = true;
        setRequestButtonEnabled(false);

        btnRequestJoin.setText("요청 중...");

        teacherEnrollmentRepository
                .requestJoinByInviteCode(enteredInviteCode)
                .addOnSuccessListener(unused -> {

                    isSubmitting = false;

                    hideKeyboard();

                    Intent intent = new Intent(
                            JoinCenterTActivity.this,
                            JoinCenterWaitingTActivity.class
                    );

                    // 기존 화면 스택을 제거하고 대기 화면을 새 루트로 설정
                    intent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    );

                    startActivity(intent);
                    finish();
                })
                .addOnFailureListener(e -> {

                    isSubmitting = false;

                    btnRequestJoin.setText("가입 요청하기");
                    setRequestButtonEnabled(true);

                    String errorMessage = e.getMessage();

                    if (errorMessage == null
                            || errorMessage.trim().isEmpty()) {
                        errorMessage = "가입 요청에 실패했습니다.";
                    }

                    Toast.makeText(
                            this,
                            errorMessage,
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    /**
     * 버튼 활성화 상태
     */
    private void setRequestButtonEnabled(boolean enabled) {

        if (btnRequestJoin == null) {
            return;
        }

        btnRequestJoin.setEnabled(enabled);

        btnRequestJoin.setAlpha(enabled ? 1.0f : 0.5f);
    }

    /**
     * 키보드 숨김
     */
    private void hideKeyboard() {

        try {
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE
                    );

            if (imm != null && getCurrentFocus() != null) {
                imm.hideSoftInputFromWindow(
                        getCurrentFocus().getWindowToken(),
                        0
                );
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
