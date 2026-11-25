package com.example.naga.ui.auth;

import android.Manifest;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.content.Intent;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.example.naga.R;
import com.example.naga.ui.child.ChildRegisterActivity;
import com.google.android.material.button.MaterialButton;

public class SignupTermsActivity extends AppCompatActivity {

    // 접근 권한 스위치
    private SwitchCompat switchNotification;
    private SwitchCompat switchLocation;

    private boolean updatingSwitches = false;

    // 권한 요청 런처
    private ActivityResultLauncher<String> notificationLauncher;
    private ActivityResultLauncher<String[]> locationLauncher;

    // 약관 체크박스
    private CheckBox cbAll;
    private CheckBox cbTermService;
    private CheckBox cbTermPrivacy;
    private CheckBox cbTermLocation;
    private CheckBox cbTermAge;

    private boolean isUpdating = false;

    // 회원가입 버튼
    private MaterialButton btnAgreeSignup;

    // 버튼 색상
    private static final int BUTTON_ACTIVE_COLOR = Color.parseColor("#FFB300");
    private static final int BUTTON_DISABLED_COLOR = Color.parseColor("#BDBDBD");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.signup_terms);

        // 스위치 연결
        switchNotification = findViewById(R.id.switch_notification);
        switchLocation = findViewById(R.id.switch_location);

        // 체크박스 연결
        cbAll = findViewById(R.id.cb_all);
        cbTermService = findViewById(R.id.cb_term_service);
        cbTermPrivacy = findViewById(R.id.cb_term_privacy);
        cbTermLocation = findViewById(R.id.cb_term_location);
        cbTermAge = findViewById(R.id.cb_term_age);

        // 회원가입 버튼 연결
        btnAgreeSignup = findViewById(R.id.btn_agree_signup);

        // 다음 화면
        btnAgreeSignup.setOnClickListener(v -> {
            Intent intent = new Intent(
                    SignupTermsActivity.this,
                    ChildRegisterActivity.class
            );
            startActivity(intent);
        });

        // 알림 권한 요청 런처
        notificationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    setSwitchChecked(switchNotification, granted);
                    updateSignupButton();
                }
        );

        // 위치 권한 요청 런처
        locationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    boolean granted =
                            Boolean.TRUE.equals(
                                    result.get(Manifest.permission.ACCESS_FINE_LOCATION)
                            )
                                    || Boolean.TRUE.equals(
                                    result.get(Manifest.permission.ACCESS_COARSE_LOCATION)
                            );

                    setSwitchChecked(switchLocation, granted);
                    updateSignupButton();
                }
        );

        // 기존 권한 상태 확인
        updatePermissionSwitches();

        // 알림 스위치
        switchNotification.setOnCheckedChangeListener((buttonView, isChecked) -> {

            if (updatingSwitches) return;

            if (Build.VERSION.SDK_INT >= 33) {

                if (isChecked) {

                    // 이미 권한이 있다면 바로 ON 유지
                    if (ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED) {

                        updateSignupButton();

                    } else {
                        // 권한이 없다면 권한 요청
                        notificationLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                        );
                    }

                } else {
                    // 사용자가 직접 OFF로 변경
                    updateSignupButton();
                }

            } else {
                // Android 12 이하에서는 별도 권한 요청 없이 사용
                updateSignupButton();
            }
        });

        // 위치 스위치
        switchLocation.setOnCheckedChangeListener((buttonView, isChecked) -> {

            if (updatingSwitches) return;

            if (isChecked) {

                if (hasLocationPermission()) {
                    updateSignupButton();
                } else {
                    locationLauncher.launch(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    });
                }

            } else {
                updateSignupButton();
            }
        });

        // 초기 체크박스 이미지
        updateCheckBoxImage(cbAll);
        updateCheckBoxImage(cbTermService);
        updateCheckBoxImage(cbTermPrivacy);
        updateCheckBoxImage(cbTermLocation);
        updateCheckBoxImage(cbTermAge);

        // 뒤로가기
        ImageView icBack = findViewById(R.id.ic_back);
        icBack.setOnClickListener(v -> finish());

        // 전체 동의 클릭
        cbAll.setOnCheckedChangeListener((buttonView, isChecked) -> {

            if (isUpdating) return;

            isUpdating = true;

            cbTermService.setChecked(isChecked);
            cbTermPrivacy.setChecked(isChecked);
            cbTermLocation.setChecked(isChecked);
            cbTermAge.setChecked(isChecked);

            updateCheckBoxImage(cbAll);
            updateCheckBoxImage(cbTermService);
            updateCheckBoxImage(cbTermPrivacy);
            updateCheckBoxImage(cbTermLocation);
            updateCheckBoxImage(cbTermAge);

            isUpdating = false;

            updateSignupButton();
        });

        // 개별 약관 클릭
        cbTermService.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateCheckBoxImage(cbTermService);
            updateAllCheck();
        });

        cbTermPrivacy.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateCheckBoxImage(cbTermPrivacy);
            updateAllCheck();
        });

        cbTermLocation.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateCheckBoxImage(cbTermLocation);
            updateAllCheck();
        });

        cbTermAge.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateCheckBoxImage(cbTermAge);
            updateAllCheck();
        });

        // 약관 상세 펼치기 / 접기
        setupTermToggle(
                R.id.layout_term_service_header,
                R.id.layout_term_service_content,
                R.id.iv_arrow_service
        );

        setupTermToggle(
                R.id.layout_term_privacy_header,
                R.id.layout_term_privacy_content,
                R.id.iv_arrow_privacy
        );

        setupTermToggle(
                R.id.layout_term_location_header,
                R.id.layout_term_location_content,
                R.id.iv_arrow_location
        );

        setupTermToggle(
                R.id.layout_term_age_header,
                R.id.layout_term_age_content,
                R.id.iv_arrow_age
        );

        // 최초 회원가입 버튼 상태 확인
        updateSignupButton();
    }

    // 앱으로 돌아올 때 권한 상태 다시 확인
    @Override
    protected void onResume() {
        super.onResume();

        if (switchNotification != null) {
            updatePermissionSwitches();
            updateSignupButton();
        }
    }

    // 권한 상태에 따라 스위치 설정
    private void updatePermissionSwitches() {

        boolean notificationGranted =
                Build.VERSION.SDK_INT < 33
                        || ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED;

        setSwitchChecked(switchNotification, notificationGranted);
        setSwitchChecked(switchLocation, hasLocationPermission());
    }

    // 체크 상태에 따라 체크박스 이미지 변경
    private void updateCheckBoxImage(CheckBox checkBox) {

        if (checkBox.isChecked()) {
            checkBox.setButtonDrawable(R.drawable.checkbox_checked);
        } else {
            checkBox.setButtonDrawable(R.drawable.checkbox_unchecked);
        }
    }

    // 개별 약관 상태에 따라 전체 동의 변경
    private void updateAllCheck() {

        if (isUpdating) return;

        boolean allChecked =
                cbTermService.isChecked()
                        && cbTermPrivacy.isChecked()
                        && cbTermLocation.isChecked()
                        && cbTermAge.isChecked();

        isUpdating = true;

        cbAll.setChecked(allChecked);
        updateCheckBoxImage(cbAll);

        isUpdating = false;

        updateSignupButton();
    }

    // 약관 상세 펼치기 / 접기
    private void setupTermToggle(int headerId, int contentId, int arrowId) {

        View header = findViewById(headerId);
        View content = findViewById(contentId);
        ImageView arrow = findViewById(arrowId);

        header.setOnClickListener(v -> {

            if (content.getVisibility() == View.VISIBLE) {

                content.setVisibility(View.GONE);
                arrow.animate().rotation(0).setDuration(200).start();

            } else {

                content.setVisibility(View.VISIBLE);
                arrow.animate().rotation(180).setDuration(200).start();
            }
        });
    }

    // 위치 권한 확인
    private boolean hasLocationPermission() {

        return ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
    }

    // 스위치 상태 변경
    private void setSwitchChecked(SwitchCompat switchView, boolean checked) {

        updatingSwitches = true;
        switchView.setChecked(checked);
        updatingSwitches = false;
    }

    // 회원가입 버튼 활성화 조건 및 색상 변경
    private void updateSignupButton() {

        // 필수 약관 4개 확인
        boolean allRequiredChecked =
                cbTermService.isChecked()
                        && cbTermPrivacy.isChecked()
                        && cbTermLocation.isChecked()
                        && cbTermAge.isChecked();

        // 실제 알림 권한 확인
        boolean notificationGranted =
                Build.VERSION.SDK_INT < 33
                        || ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED;

        // 실제 위치 권한 확인
        boolean locationGranted = hasLocationPermission();

        // 모든 필수 조건 확인
        boolean canSignup =
                allRequiredChecked
                        && switchNotification.isChecked()
                        && notificationGranted
                        && switchLocation.isChecked()
                        && locationGranted;

        // 버튼 활성화 / 비활성화
        btnAgreeSignup.setEnabled(canSignup);

        // 활성화: 주황색 / 비활성화: 회색
        int buttonColor = canSignup
                ? BUTTON_ACTIVE_COLOR
                : BUTTON_DISABLED_COLOR;

        btnAgreeSignup.setBackgroundTintList(
                ColorStateList.valueOf(buttonColor)
        );

        btnAgreeSignup.setAlpha(1.0f);
    }
}
