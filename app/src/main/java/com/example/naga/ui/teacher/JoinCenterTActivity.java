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
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

public class JoinCenterTActivity extends AppCompatActivity {

    private EditText[] codeInputs;
    private EditText etClassName;

    private View cardCenterInfo;
    private View cardClassInput;
    private View cardNotice;

    private TextView tvCenterName;
    private TextView tvCenterAddress;

    private MaterialButton btnRequestJoin;

    private KindergartenRepository kindergartenRepository;
    private TeacherEnrollmentRepository teacherEnrollmentRepository;

    private FirebaseFirestore db;
    private FirebaseAuth auth;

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

    private void initRepositories() {
        kindergartenRepository = new KindergartenRepository();
        teacherEnrollmentRepository = new TeacherEnrollmentRepository();

        db = FirebaseFirestore.getInstance();
        auth = FirebaseAuth.getInstance();
    }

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
        cardClassInput = findViewById(R.id.card_class_input);
        cardNotice = findViewById(R.id.card_notice);

        tvCenterName = findViewById(R.id.tv_center_name);
        tvCenterAddress = findViewById(R.id.tv_center_address);

        etClassName = findViewById(R.id.et_class_name);

        btnRequestJoin = findViewById(R.id.btn_request_join);

        etClassName.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(30)
        });
    }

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

                    if (value.length() > 1) {
                        distributePastedCode(position, value);
                        return;
                    }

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

    private void refreshCenterCode() {

        StringBuilder builder = new StringBuilder();

        for (EditText editText : codeInputs) {
            builder.append(
                    editText.getText().toString().trim()
            );
        }

        String code = builder.toString().toUpperCase();

        enteredInviteCode = code;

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

    private void checkCenterCode(String code) {

        isLookingUp = true;
        lastLookupCode = code;

        hideCenterInfo();

        kindergartenRepository
                .getKindergartenByInviteCode(code)
                .addOnSuccessListener(kindergarten -> {

                    isLookingUp = false;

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

    private void showCenterInfo(Kindergarten kindergarten) {

        if (kindergarten == null) {
            return;
        }

        isCenterVerified = true;

        cardCenterInfo.setVisibility(View.VISIBLE);
        cardClassInput.setVisibility(View.VISIBLE);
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

    private void showLookupError(String message) {

        isCenterVerified = false;
        selectedKindergarten = null;

        cardCenterInfo.setVisibility(View.VISIBLE);
        cardClassInput.setVisibility(View.GONE);
        cardNotice.setVisibility(View.GONE);
        btnRequestJoin.setVisibility(View.GONE);

        tvCenterName.setVisibility(View.VISIBLE);
        tvCenterAddress.setVisibility(View.GONE);

        tvCenterName.setText(message);
    }

    private void hideCenterInfo() {

        isCenterVerified = false;
        selectedKindergarten = null;

        cardCenterInfo.setVisibility(View.GONE);
        cardClassInput.setVisibility(View.GONE);
        cardNotice.setVisibility(View.GONE);
        btnRequestJoin.setVisibility(View.GONE);

        setRequestButtonEnabled(false);
    }

    private void setupRequestButton() {

        btnRequestJoin.setOnClickListener(v -> submitEnrollment());
    }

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

        String className = etClassName.getText()
                .toString()
                .trim();

        if (className.isEmpty()) {

            etClassName.setError("반 이름을 입력해주세요.");
            etClassName.requestFocus();

            Toast.makeText(
                    this,
                    "가입 신청에 사용할 반 이름을 입력해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (auth.getCurrentUser() == null) {

            Toast.makeText(
                    this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String kgId = selectedKindergarten.kg_id;
        String uid = auth.getCurrentUser().getUid();

        isSubmitting = true;
        setRequestButtonEnabled(false);

        btnRequestJoin.setText("요청 중...");

        teacherEnrollmentRepository
                .requestJoinByInviteCode(enteredInviteCode)
                .addOnSuccessListener(unused -> {

                    // Cloud Function에서 생성한 가입 신청 문서에
                    // 신청자가 입력한 반 이름 저장
                    db.collection("kindergartens")
                            .document(kgId)
                            .collection("teacher_requests")
                            .document(uid)
                            .update("class_name", className)
                            .addOnSuccessListener(updateResult -> {

                                isSubmitting = false;

                                hideKeyboard();

                                Toast.makeText(
                                        this,
                                        "가입 신청이 완료되었습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();

                                Intent intent = new Intent(
                                        JoinCenterTActivity.this,
                                        JoinCenterWaitingTActivity.class
                                );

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

                                Toast.makeText(
                                        this,
                                        "가입 신청은 접수되었지만 반 이름 저장에 실패했습니다. 관리자에게 문의해주세요.",
                                        Toast.LENGTH_LONG
                                ).show();
                            });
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

    private void setRequestButtonEnabled(boolean enabled) {

        if (btnRequestJoin == null) {
            return;
        }

        btnRequestJoin.setEnabled(enabled);
        btnRequestJoin.setAlpha(enabled ? 1.0f : 0.5f);
    }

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
