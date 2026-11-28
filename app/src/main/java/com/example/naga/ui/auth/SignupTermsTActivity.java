package com.example.naga.ui.auth;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.example.naga.R;
import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.common.model.UserRole;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;

import java.util.HashMap;
import java.util.Map;

public class SignupTermsTActivity extends AppCompatActivity {

    static final String TERMS_VERSION = "1.0";

    static final int BUTTON_ACTIVE_COLOR =
            Color.parseColor("#FFB300");

    static final int BUTTON_DISABLED_COLOR =
            Color.parseColor("#BDBDBD");

    private static final String PERMISSION_PREFS =
            "teacher_permission_prefs";

    private static final String KEY_NOTIFICATION_REQUESTED =
            "notification_requested";

    AuthRepository authRepository;

    SwitchCompat switchNotification;

    CheckBox cbAll;
    CheckBox cbTermService;
    CheckBox cbTermPrivacy;
    CheckBox cbTermLocation;
    CheckBox cbTermAge;

    MaterialButton btnAgreeSignup;

    ActivityResultLauncher<String> notificationLauncher;

    boolean updatingSwitches = false;
    boolean isUpdating = false;
    boolean isSigningUp = false;
    boolean retrySave = false;

    boolean isRequestingNotificationPermission = false;

    PhoneAuthCredential phoneCredential;

    User pendingUser;
    UserPrivate pendingUserPrivate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.signup_terms_t);

        authRepository = new AuthRepository();

        initViews();
        initNotificationPermission();
        initBackButton();
        initCheckBoxes();
        initTermToggles();
        initSignupButton();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            phoneCredential = getIntent().getParcelableExtra(
                    "phoneCredential",
                    PhoneAuthCredential.class
            );
        } else {
            phoneCredential = getIntent().getParcelableExtra(
                    "phoneCredential"
            );
        }

        updatePermissionSwitches();
        updateSignupButton();
    }

    void initViews() {

        switchNotification = findViewById(R.id.switch_notification);

        cbAll = findViewById(R.id.cb_all);
        cbTermService = findViewById(R.id.cb_term_service);
        cbTermPrivacy = findViewById(R.id.cb_term_privacy);
        cbTermLocation = findViewById(R.id.cb_term_location);
        cbTermAge = findViewById(R.id.cb_term_age);

        btnAgreeSignup = findViewById(R.id.btn_agree_signup);
    }

    // 알림 권한 초기화
    void initNotificationPermission() {

        notificationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {

                    isRequestingNotificationPermission = false;

                    boolean permissionGranted =
                            hasNotificationPermission();

                    setSwitchChecked(
                            switchNotification,
                            permissionGranted
                    );

                    updateSignupButton();

                    // 권한 거부 시 안내창
                    if (!permissionGranted) {
                        showPermissionDeniedDialog();
                    }
                }
        );

        switchNotification.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (updatingSwitches) {
                        return;
                    }

                    if (isChecked) {
                        requestNotificationPermission();
                    } else {
                        // 실제 권한이 허용되어 있다면 스위치도 켜진 상태 유지
                        setSwitchChecked(
                                switchNotification,
                                hasNotificationPermission()
                        );

                        updateSignupButton();
                    }
                }
        );
    }

    // 알림 권한 확인
    boolean hasNotificationPermission() {

        return Build.VERSION.SDK_INT < 33
                || ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED;
    }

    // 알림 권한 요청
    void requestNotificationPermission() {

        // Android 13 미만에서는 런타임 알림 권한이 필요하지 않음
        if (Build.VERSION.SDK_INT < 33) {

            setSwitchChecked(switchNotification, true);
            updateSignupButton();

            return;
        }

        // 이미 권한이 허용된 경우
        if (hasNotificationPermission()) {

            setSwitchChecked(switchNotification, true);
            updateSignupButton();

            return;
        }

        // 중복 요청 방지
        if (isRequestingNotificationPermission) {
            return;
        }

        SharedPreferences prefs =
                getSharedPreferences(
                        PERMISSION_PREFS,
                        MODE_PRIVATE
                );

        boolean requestedBefore = prefs.getBoolean(
                KEY_NOTIFICATION_REQUESTED,
                false
        );

        boolean shouldShowRationale =
                shouldShowRequestPermissionRationale(
                        Manifest.permission.POST_NOTIFICATIONS
                );

        // 이전에 요청했지만 다시 권한 창을 보여줄 수 없는 경우
        if (requestedBefore && !shouldShowRationale) {

            setSwitchChecked(switchNotification, false);
            updateSignupButton();

            showPermissionSettingsDialog();

            return;
        }

        // 권한 요청 기록
        prefs.edit()
                .putBoolean(KEY_NOTIFICATION_REQUESTED, true)
                .apply();

        isRequestingNotificationPermission = true;

        notificationLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
        );
    }

    // 권한 거부 안내창
    void showPermissionDeniedDialog() {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("알림 권한 안내")
                .setMessage(
                        "알림 권한이 허용되지 않았습니다.\n" +
                                "회원가입을 완료하려면 알림 권한을 허용해주세요."
                )
                .setPositiveButton("확인", (d, which) -> {

                    setSwitchChecked(
                            switchNotification,
                            false
                    );

                    updateSignupButton();
                })
                .create();

        dialog.setOnShowListener(unused -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTextColor(BUTTON_ACTIVE_COLOR);
        });

        dialog.show();

        // 팝업 배경 흰색
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new ColorDrawable(Color.WHITE)
            );
        }
    }

    // 다시 요청할 수 없는 경우 앱 설정 안내
    void showPermissionSettingsDialog() {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("알림 권한 설정")
                .setMessage(
                        "알림 권한이 거부되어 있습니다.\n\n" +
                                "회원가입을 완료하려면 앱 설정에서 " +
                                "알림 권한을 허용해주세요."
                )
                .setNegativeButton("취소", (d, which) -> {

                    setSwitchChecked(
                            switchNotification,
                            false
                    );

                    updateSignupButton();
                })
                .setPositiveButton("설정으로 이동", (d, which) -> {
                    openAppSettings();
                })
                .create();

        dialog.setOnShowListener(unused -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTextColor(BUTTON_ACTIVE_COLOR);

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                    .setTextColor(Color.GRAY);
        });

        dialog.show();

        // 팝업 배경 흰색
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new ColorDrawable(Color.WHITE)
            );
        }
    }

    // 앱 설정 화면 이동
    void openAppSettings() {

        Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts(
                        "package",
                        getPackageName(),
                        null
                )
        );

        startActivity(intent);
    }

    void initBackButton() {

        ImageView icBack = findViewById(R.id.ic_back);

        icBack.setOnClickListener(v -> finish());
    }

    void initCheckBoxes() {

        updateCheckBoxImage(cbAll);
        updateCheckBoxImage(cbTermService);
        updateCheckBoxImage(cbTermPrivacy);
        updateCheckBoxImage(cbTermLocation);
        updateCheckBoxImage(cbTermAge);

        cbAll.setOnCheckedChangeListener((buttonView, isChecked) -> {

            if (isUpdating) {
                return;
            }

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
    }

    void initTermToggles() {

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
    }

    void initSignupButton() {

        btnAgreeSignup.setOnClickListener(v -> startSignup());
    }

    // 실제 권한 상태에 맞춰 스위치 갱신
    void updatePermissionSwitches() {

        if (switchNotification == null) {
            return;
        }

        setSwitchChecked(
                switchNotification,
                hasNotificationPermission()
        );
    }

    void setSwitchChecked(
            SwitchCompat switchView,
            boolean checked
    ) {

        if (switchView == null) {
            return;
        }

        updatingSwitches = true;

        switchView.setChecked(checked);

        updatingSwitches = false;
    }

    void updateCheckBoxImage(CheckBox checkBox) {

        if (checkBox == null) {
            return;
        }

        if (checkBox.isChecked()) {

            checkBox.setButtonDrawable(
                    R.drawable.checkbox_checked
            );

        } else {

            checkBox.setButtonDrawable(
                    R.drawable.checkbox_unchecked
            );
        }
    }

    void updateAllCheck() {

        if (isUpdating) {
            return;
        }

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

    void setupTermToggle(
            int headerId,
            int contentId,
            int arrowId
    ) {

        View header = findViewById(headerId);
        View content = findViewById(contentId);
        ImageView arrow = findViewById(arrowId);

        header.setOnClickListener(v -> {

            if (content.getVisibility() == View.VISIBLE) {

                content.setVisibility(View.GONE);

                arrow.animate()
                        .rotation(0)
                        .setDuration(200)
                        .start();

            } else {

                content.setVisibility(View.VISIBLE);

                arrow.animate()
                        .rotation(180)
                        .setDuration(200)
                        .start();
            }
        });
    }

    // 회원가입 버튼 활성화 조건
    void updateSignupButton() {

        if (btnAgreeSignup == null) {
            return;
        }

        // 필수 약관 4개 모두 동의
        boolean allRequiredChecked =
                cbTermService.isChecked()
                        && cbTermPrivacy.isChecked()
                        && cbTermLocation.isChecked()
                        && cbTermAge.isChecked();

        // 알림 권한 허용 필수
        boolean notificationGranted =
                hasNotificationPermission();

        boolean canSignup =
                allRequiredChecked
                        && notificationGranted
                        && !isSigningUp;

        btnAgreeSignup.setEnabled(canSignup);

        int buttonColor = canSignup
                ? BUTTON_ACTIVE_COLOR
                : BUTTON_DISABLED_COLOR;

        btnAgreeSignup.setBackgroundTintList(
                ColorStateList.valueOf(buttonColor)
        );

        btnAgreeSignup.setAlpha(1.0f);
    }

    // 회원가입 시작
    void startSignup() {

        if (isSigningUp) {
            return;
        }

        // 필수 약관 확인
        if (!cbTermService.isChecked()
                || !cbTermPrivacy.isChecked()
                || !cbTermLocation.isChecked()
                || !cbTermAge.isChecked()) {

            Toast.makeText(
                    this,
                    "필수 약관에 모두 동의해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // 알림 권한 확인
        if (!hasNotificationPermission()) {

            Toast.makeText(
                    this,
                    "회원가입을 완료하려면 알림 권한을 허용해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            setSwitchChecked(switchNotification, false);

            requestNotificationPermission();

            return;
        }

        if (retrySave) {
            retrySaveUserInfo();
            return;
        }

        if (phoneCredential == null) {

            Toast.makeText(
                    this,
                    "휴대폰 인증 정보가 없습니다. 이전 화면에서 다시 인증해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        Intent previousIntent = getIntent();

        String name = previousIntent.getStringExtra("name");
        String phone = previousIntent.getStringExtra("phone");
        String email = previousIntent.getStringExtra("email");
        String password = previousIntent.getStringExtra("password");

        // 교사는 주소 없이 가입하므로 이름, 전화번호,
        // 이메일, 비밀번호만 검사한다.
        if (isBlank(name)
                || isBlank(phone)
                || isBlank(email)
                || isBlank(password)) {

            Toast.makeText(
                    this,
                    "회원가입 정보가 누락되었습니다. 이전 화면을 확인해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        // 주소와 좌표 없이 교사 회원정보 생성
        createPendingUser(
                name,
                phone,
                email
        );

        registerUser(email, password);
    }

    void createPendingUser(
            String name,
            String phone,
            String email
    ) {

        User user = new User();

        user.role = UserRole.TEACHER.name();
        user.name = name.trim();
        user.accepts_requests = false;

        UserPrivate userPrivate = new UserPrivate();

        userPrivate.phone = phone.trim();
        userPrivate.email = email.trim();

        // 교사는 주소 없이 가입하므로 빈 Map 저장
        userPrivate.addresses = new HashMap<>();

        Map<String, UserPrivate.Consent> consents =
                new HashMap<>();

        consents.put("TERMS", createConsent());
        consents.put("PRIVACY", createConsent());
        consents.put("LOCATION", createConsent());
        consents.put("AGE_14", createConsent());

        userPrivate.consents = consents;

        pendingUser = user;
        pendingUserPrivate = userPrivate;
    }

    void registerUser(
            String email,
            String password
    ) {

        isSigningUp = true;
        updateSignupButton();

        btnAgreeSignup.setText("가입 처리 중...");

        Task<Void> signupTask =
                authRepository.registerWithVerifiedPhone(
                        email.trim(),
                        password,
                        phoneCredential,
                        pendingUser,
                        pendingUserPrivate
                );

        signupTask.addOnSuccessListener(unused -> {

            isSigningUp = false;
            retrySave = false;

            Toast.makeText(
                    SignupTermsTActivity.this,
                    "회원가입이 완료되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            goToSignupComplete();
        });

        signupTask.addOnFailureListener(e -> {

            isSigningUp = false;

            FirebaseUser currentUser =
                    authRepository.getCurrentUser();

            boolean canRetry =
                    currentUser != null
                            && currentUser.getPhoneNumber() != null
                            && AuthRepository.isSamePhoneNumber(
                            currentUser.getPhoneNumber(),
                            pendingUserPrivate.phone
                    )
                            && currentUser.getEmail() != null
                            && currentUser.getEmail().equalsIgnoreCase(
                            email.trim()
                    );

            if (canRetry) {

                retrySave = true;
                btnAgreeSignup.setText("정보 저장 재시도");

            } else {

                retrySave = false;
                btnAgreeSignup.setText("회원가입");
            }

            updateSignupButton();

            String message = e.getMessage();

            Toast.makeText(
                    SignupTermsTActivity.this,
                    message == null
                            ? "회원가입에 실패했습니다."
                            : message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    void goToSignupComplete() {

        Intent intent = new Intent(
                SignupTermsTActivity.this,
                SignupCompleteActivity.class
        );

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }

    UserPrivate.Consent createConsent() {

        UserPrivate.Consent consent =
                new UserPrivate.Consent();

        consent.agreed = true;
        consent.responded_at = Timestamp.now();
        consent.terms_version = TERMS_VERSION;

        return consent;
    }

    void retrySaveUserInfo() {

        if (pendingUser == null || pendingUserPrivate == null) {

            Toast.makeText(
                    this,
                    "다시 저장할 회원정보가 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        isSigningUp = true;
        updateSignupButton();

        btnAgreeSignup.setText("정보 저장 중...");

        authRepository.retrySaveCurrentUserInfo(
                pendingUser,
                pendingUserPrivate
        ).addOnSuccessListener(unused -> {

            isSigningUp = false;
            retrySave = false;

            Toast.makeText(
                    this,
                    "회원정보 저장이 완료되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            goToSignupComplete();

        }).addOnFailureListener(e -> {

            isSigningUp = false;
            retrySave = true;

            btnAgreeSignup.setText("정보 저장 재시도");
            updateSignupButton();

            Toast.makeText(
                    this,
                    e.getMessage() == null
                            ? "회원정보 저장에 실패했습니다."
                            : e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (switchNotification != null
                && !isRequestingNotificationPermission) {

            updatePermissionSwitches();
            updateSignupButton();
        }
    }
}

