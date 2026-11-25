package com.example.naga.ui.auth;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.firestore.GeoPoint;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SignupTermsTActivity extends AppCompatActivity {

    static final String TERMS_VERSION = "1.0";

    static final int BUTTON_ACTIVE_COLOR =
            Color.parseColor("#FFB300");

    static final int BUTTON_DISABLED_COLOR =
            Color.parseColor("#BDBDBD");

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

        phoneCredential = (PhoneAuthCredential)
                getIntent().getParcelableExtra("phoneCredential");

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

    void initNotificationPermission() {

        notificationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    setSwitchChecked(switchNotification, granted);
                    updateSignupButton();
                }
        );

        switchNotification.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (updatingSwitches) {
                        return;
                    }

                    if (Build.VERSION.SDK_INT >= 33) {

                        if (isChecked) {

                            if (ContextCompat.checkSelfPermission(
                                    this,
                                    Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED) {

                                updateSignupButton();

                            } else {

                                notificationLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                );
                            }

                        } else {

                            // 앱에서 이미 허용된 시스템 알림 권한을
                            // 직접 해제할 수 없으므로 실제 권한 상태로 복구
                            updatePermissionSwitches();
                        }

                    } else {

                        updatePermissionSwitches();
                    }
                }
        );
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

    void updatePermissionSwitches() {

        if (switchNotification == null) {
            return;
        }

        boolean notificationGranted =
                Build.VERSION.SDK_INT < 33
                        || ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED;

        setSwitchChecked(switchNotification, notificationGranted);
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

    void updateSignupButton() {

        if (btnAgreeSignup == null) {
            return;
        }

        boolean allRequiredChecked =
                cbTermService.isChecked()
                        && cbTermPrivacy.isChecked()
                        && cbTermLocation.isChecked()
                        && cbTermAge.isChecked();

        boolean canSignup =
                allRequiredChecked && !isSigningUp;

        btnAgreeSignup.setEnabled(canSignup);

        int buttonColor = canSignup
                ? BUTTON_ACTIVE_COLOR
                : BUTTON_DISABLED_COLOR;

        btnAgreeSignup.setBackgroundTintList(
                ColorStateList.valueOf(buttonColor)
        );

        btnAgreeSignup.setAlpha(1.0f);
    }

    void startSignup() {

        if (isSigningUp) {
            return;
        }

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

        String address = previousIntent.getStringExtra("address");
        String addressDetail =
                previousIntent.getStringExtra("addressDetail");

        double latitude = previousIntent.getDoubleExtra(
                "latitude",
                Double.NaN
        );

        double longitude = previousIntent.getDoubleExtra(
                "longitude",
                Double.NaN
        );

        if (isBlank(name)
                || isBlank(phone)
                || isBlank(email)
                || isBlank(password)
                || isBlank(address)) {

            Toast.makeText(
                    this,
                    "회원가입 정보가 누락되었습니다. 이전 화면을 확인해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        boolean validGeo =
                Double.isFinite(latitude)
                        && Double.isFinite(longitude)
                        && latitude >= -90
                        && latitude <= 90
                        && longitude >= -180
                        && longitude <= 180;

        if (!validGeo) {

            Toast.makeText(
                    this,
                    "주소 좌표가 올바르지 않습니다. 주소를 다시 검색해주세요.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        createPendingUser(
                name,
                phone,
                email,
                address,
                addressDetail,
                latitude,
                longitude
        );

        registerUser(email, password);
    }

    void createPendingUser(
            String name,
            String phone,
            String email,
            String address,
            String addressDetail,
            double latitude,
            double longitude
    ) {

        User user = new User();

        user.role = UserRole.TEACHER.name();
        user.name = name.trim();
        user.accepts_requests = false;

        UserPrivate userPrivate = new UserPrivate();

        userPrivate.phone = phone.trim();
        userPrivate.email = email.trim();

        UserPrivate.Address homeAddress =
                new UserPrivate.Address();

        homeAddress.nickname = "집";
        homeAddress.road_address = address.trim();

        homeAddress.detail = addressDetail == null
                ? ""
                : addressDetail.trim();

        homeAddress.geo = new GeoPoint(latitude, longitude);
        homeAddress.is_primary = true;

        Map<String, UserPrivate.Address> addresses =
                new HashMap<>();

        addresses.put(
                UUID.randomUUID().toString(),
                homeAddress
        );

        userPrivate.addresses = addresses;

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
                    FirebaseAuth.getInstance().getCurrentUser();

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

        if (switchNotification != null) {
            updatePermissionSwitches();
            updateSignupButton();
        }
    }
}