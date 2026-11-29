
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
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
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
import com.example.naga.ui.child.ChildRegisterActivity;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.firestore.GeoPoint;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SignupTermsActivity extends AppCompatActivity {

    static final String TERMS_VERSION = "1.0";

    static final String PREF_PERMISSION = "permission_request_history";
    static final String KEY_NOTIFICATION_REQUESTED = "notification_requested";
    static final String KEY_LOCATION_REQUESTED = "location_requested";

    private static final int COLOR_PRIMARY = Color.rgb(255, 179, 0);
    private static final int COLOR_SUB_TEXT = Color.rgb(120, 120, 120);

    private static final String POST_NOTIFICATIONS_PERMISSION =
            "android.permission.POST_NOTIFICATIONS";

    private static final int SETTINGS_NONE = 0;
    private static final int SETTINGS_NOTIFICATION = 1;
    private static final int SETTINGS_LOCATION = 2;

    SharedPreferences permissionPrefs;

    SwitchCompat switchNotification;
    SwitchCompat switchLocation;

    boolean updatingSwitches = false;
    boolean isRequestingNotification = false;
    boolean isRequestingLocation = false;

    // 앱 설정에서 돌아왔을 때 갱신할 권한
    int settingsPermissionTarget = SETTINGS_NONE;

    ActivityResultLauncher<String> notificationLauncher;
    ActivityResultLauncher<String[]> locationLauncher;

    CheckBox cbAll;
    CheckBox cbTermService;
    CheckBox cbTermPrivacy;
    CheckBox cbTermLocation;
    CheckBox cbTermAge;

    boolean isUpdating = false;
    boolean isSigningUp = false;
    boolean retrySave = false;

    MaterialButton btnAgreeSignup;

    static final int BUTTON_ACTIVE_COLOR =
            Color.parseColor("#FFB300");

    static final int BUTTON_DISABLED_COLOR =
            Color.parseColor("#BDBDBD");

    AuthRepository authRepository;

    User pendingUser;
    UserPrivate pendingUserPrivate;

    PhoneAuthCredential phoneCredential;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.signup_terms);

        authRepository = new AuthRepository();

        permissionPrefs = getSharedPreferences(
                PREF_PERMISSION,
                MODE_PRIVATE
        );

        switchNotification = findViewById(R.id.switch_notification);
        switchLocation = findViewById(R.id.switch_location);

        cbAll = findViewById(R.id.cb_all);
        cbTermService = findViewById(R.id.cb_term_service);
        cbTermPrivacy = findViewById(R.id.cb_term_privacy);
        cbTermLocation = findViewById(R.id.cb_term_location);
        cbTermAge = findViewById(R.id.cb_term_age);

        btnAgreeSignup = findViewById(R.id.btn_agree_signup);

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

        // 알림 권한 결과
        notificationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {

                    isRequestingNotification = false;

                    setSwitchChecked(
                            switchNotification,
                            granted && hasNotificationPermission()
                    );

                    updateSignupButton();

                    if (!hasNotificationPermission()) {
                        showPermissionDeniedDialog(true);
                    }
                }
        );

        // 위치 권한 결과
        locationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {

                    isRequestingLocation = false;

                    boolean granted = hasLocationPermission();

                    setSwitchChecked(
                            switchLocation,
                            granted
                    );

                    updateSignupButton();

                    if (!granted) {
                        showPermissionDeniedDialog(false);
                    }
                }
        );

        // 최초 진입 시 실제 권한 상태로 초기화
        updatePermissionSwitches();

        // 알림 스위치
        switchNotification.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (updatingSwitches) {
                        return;
                    }

                    if (isChecked) {

                        requestNotificationPermission();

                    } else {

                        // OFF 상태를 그대로 유지
                        // Android 시스템 권한 자체는 변경하지 않음
                        updateSignupButton();
                    }
                }
        );

        // 위치 스위치
        switchLocation.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (updatingSwitches) {
                        return;
                    }

                    if (isChecked) {

                        requestLocationPermission();

                    } else {

                        // OFF 상태를 그대로 유지
                        updateSignupButton();
                    }
                }
        );

        updateCheckBoxImage(cbAll);
        updateCheckBoxImage(cbTermService);
        updateCheckBoxImage(cbTermPrivacy);
        updateCheckBoxImage(cbTermLocation);
        updateCheckBoxImage(cbTermAge);

        ImageView icBack = findViewById(R.id.ic_back);
        icBack.setOnClickListener(v -> finish());

        // 전체 동의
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

        // 개별 약관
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

        btnAgreeSignup.setOnClickListener(v -> startSignup());

        updateSignupButton();
    }

    // 알림 권한 요청
    void requestNotificationPermission() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {

            setSwitchChecked(switchNotification, true);
            updateSignupButton();
            return;
        }

        if (hasNotificationPermission()) {

            setSwitchChecked(switchNotification, true);
            updateSignupButton();
            return;
        }

        boolean alreadyRequested = permissionPrefs.getBoolean(
                KEY_NOTIFICATION_REQUESTED,
                false
        );

        boolean showRationale = shouldShowRequestPermissionRationale(
                POST_NOTIFICATIONS_PERMISSION
        );

        if (alreadyRequested && !showRationale) {

            setSwitchChecked(switchNotification, false);
            showPermissionSettingsDialog(true);
            updateSignupButton();
            return;
        }

        permissionPrefs.edit()
                .putBoolean(KEY_NOTIFICATION_REQUESTED, true)
                .apply();

        isRequestingNotification = true;

        notificationLauncher.launch(
                POST_NOTIFICATIONS_PERMISSION
        );
    }

    // 위치 권한 요청
    void requestLocationPermission() {

        if (hasLocationPermission()) {

            setSwitchChecked(switchLocation, true);
            updateSignupButton();
            return;
        }

        boolean alreadyRequested = permissionPrefs.getBoolean(
                KEY_LOCATION_REQUESTED,
                false
        );

        boolean showRationale =
                shouldShowRequestPermissionRationale(
                        Manifest.permission.ACCESS_FINE_LOCATION
                )
                        || shouldShowRequestPermissionRationale(
                        Manifest.permission.ACCESS_COARSE_LOCATION
                );

        if (alreadyRequested && !showRationale) {

            setSwitchChecked(switchLocation, false);
            showPermissionSettingsDialog(false);
            updateSignupButton();
            return;
        }

        permissionPrefs.edit()
                .putBoolean(KEY_LOCATION_REQUESTED, true)
                .apply();

        isRequestingLocation = true;

        locationLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        });
    }

    // 권한 거부 후 안내 팝업
    void showPermissionDeniedDialog(boolean notification) {

        boolean canRequestAgain;

        if (notification) {

            canRequestAgain = shouldShowRequestPermissionRationale(
                    POST_NOTIFICATIONS_PERMISSION
            );

        } else {

            canRequestAgain =
                    shouldShowRequestPermissionRationale(
                            Manifest.permission.ACCESS_FINE_LOCATION
                    )
                            || shouldShowRequestPermissionRationale(
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    );
        }

        showPermissionDialog(
                notification,
                canRequestAgain
        );
    }

    // 앱 설정 안내 팝업
    void showPermissionSettingsDialog(boolean notification) {
        showPermissionDialog(notification, false);
    }

    // 권한 안내 팝업
    void showPermissionDialog(
            boolean notification,
            boolean canRequestAgain
    ) {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        String title = notification
                ? "알림 권한 안내"
                : "위치 권한 안내";

        String description = notification
                ? "알림을 받으려면 권한을 허용해주세요."
                : "위치 기반 기능을 이용하려면 권한을 허용해주세요.";

        if (!canRequestAgain) {
            description += "\n앱 설정에서 권한을 허용해주세요.";
        }

        TextView messageView = new TextView(this);
        messageView.setText(description);
        messageView.setTextColor(COLOR_SUB_TEXT);
        messageView.setTextSize(15);
        messageView.setGravity(Gravity.CENTER);
        messageView.setPadding(
                dp(24),
                dp(20),
                dp(24),
                dp(12)
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(messageView)
                .setNegativeButton("취소", (d, which) -> {

                    // 다른 스위치의 선택 상태를 초기화하지 않음
                    updateSignupButton();
                })
                .setPositiveButton(
                        canRequestAgain ? "다시 요청" : "설정",
                        null
                )
                .create();

        dialog.setOnShowListener(unused -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTextColor(COLOR_PRIMARY);

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                    .setTextColor(COLOR_SUB_TEXT);

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {

                        dialog.dismiss();

                        if (canRequestAgain) {

                            if (notification) {
                                requestNotificationPermission();
                            } else {
                                requestLocationPermission();
                            }

                        } else {

                            openAppSettings(notification);
                        }
                    });
        });

        dialog.show();

        if (dialog.getWindow() != null) {

            dialog.getWindow().setBackgroundDrawable(
                    new ColorDrawable(Color.WHITE)
            );
        }
    }

    // 앱 권한 설정 화면 이동
    void openAppSettings(boolean notification) {

        settingsPermissionTarget = notification
                ? SETTINGS_NOTIFICATION
                : SETTINGS_LOCATION;

        Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)
        );

        startActivity(intent);
    }

    int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    // 알림 권한 확인
    boolean hasNotificationPermission() {

        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(
                this,
                POST_NOTIFICATIONS_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED;
    }

    // 위치 권한 확인
    boolean hasLocationPermission() {

        return ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

                || ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (switchNotification == null) {
            return;
        }

        // 설정 화면에서 돌아온 경우 해당 스위치만 갱신
        if (settingsPermissionTarget == SETTINGS_NOTIFICATION) {

            setSwitchChecked(
                    switchNotification,
                    hasNotificationPermission()
            );

            settingsPermissionTarget = SETTINGS_NONE;

        } else if (settingsPermissionTarget == SETTINGS_LOCATION) {

            setSwitchChecked(
                    switchLocation,
                    hasLocationPermission()
            );

            settingsPermissionTarget = SETTINGS_NONE;
        }

        // 일반적인 화면 복귀에서는 사용자가 끈 스위치를 유지
        if (!isRequestingNotification && !isRequestingLocation) {
            updateSignupButton();
        }
    }

    // 최초 진입 시 실제 권한 상태를 스위치에 반영
    void updatePermissionSwitches() {

        setSwitchChecked(
                switchNotification,
                hasNotificationPermission()
        );

        setSwitchChecked(
                switchLocation,
                hasLocationPermission()
        );
    }

    void setSwitchChecked(
            SwitchCompat switchView,
            boolean checked
    ) {

        updatingSwitches = true;

        switchView.setChecked(checked);

        updatingSwitches = false;
    }

    // 체크박스 이미지
    void updateCheckBoxImage(CheckBox checkBox) {

        if (checkBox.isChecked()) {
            checkBox.setButtonDrawable(R.drawable.checkbox_checked);
        } else {
            checkBox.setButtonDrawable(R.drawable.checkbox_unchecked);
        }
    }

    // 전체 동의 상태 갱신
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

    // 약관 상세 펼치기 / 접기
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
                arrow.animate().rotation(0).setDuration(200).start();

            } else {

                content.setVisibility(View.VISIBLE);
                arrow.animate().rotation(180).setDuration(200).start();
            }
        });
    }

    // 회원가입 버튼 활성화 조건
    void updateSignupButton() {

        if (btnAgreeSignup == null) {
            return;
        }

        boolean allRequiredChecked =
                cbTermService.isChecked()
                        && cbTermPrivacy.isChecked()
                        && cbTermLocation.isChecked()
                        && cbTermAge.isChecked();

        // 스위치 선택 상태와 실제 Android 권한 모두 확인
        boolean notificationReady =
                switchNotification.isChecked()
                        && hasNotificationPermission();

        boolean locationReady =
                switchLocation.isChecked()
                        && hasLocationPermission();

        boolean allPermissionsGranted =
                notificationReady && locationReady;

        boolean canSignup =
                allRequiredChecked
                        && allPermissionsGranted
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

        if (!switchNotification.isChecked()) {

            Toast.makeText(
                    this,
                    "알림 권한에 동의해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (!switchLocation.isChecked()) {

            Toast.makeText(
                    this,
                    "위치 권한에 동의해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (!hasNotificationPermission()) {

            Toast.makeText(
                    this,
                    "알림 권한을 허용해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            setSwitchChecked(switchNotification, false);
            requestNotificationPermission();
            return;
        }

        if (!hasLocationPermission()) {

            Toast.makeText(
                    this,
                    "위치 권한을 허용해주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            setSwitchChecked(switchLocation, false);
            requestLocationPermission();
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
        String addressDetail = previousIntent.getStringExtra("addressDetail");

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

        final String cleanName = name.trim();
        final String cleanPhone = phone.trim();
        final String cleanEmail = email.trim();
        final String cleanPassword = password.trim();
        final String cleanAddress = address.trim();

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

        User user = new User();

        user.role = UserRole.PARENT.name();
        user.name = cleanName;
        user.accepts_requests = false;

        UserPrivate userPrivate = new UserPrivate();

        userPrivate.phone = cleanPhone;
        userPrivate.email = cleanEmail;

        UserPrivate.Address homeAddress =
                new UserPrivate.Address();

        homeAddress.nickname = "집";
        homeAddress.road_address = cleanAddress;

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

        isSigningUp = true;
        updateSignupButton();

        btnAgreeSignup.setText("가입 처리 중...");

        Task<Void> signupTask =
                authRepository.registerWithVerifiedPhone(
                        cleanEmail,
                        cleanPassword,
                        phoneCredential,
                        user,
                        userPrivate
                );

        signupTask.addOnSuccessListener(unused -> {

            isSigningUp = false;
            retrySave = false;

            Toast.makeText(
                    SignupTermsActivity.this,
                    "회원가입이 완료되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            goToChildRegister();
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
                            cleanPhone
                    )
                            && currentUser.getEmail() != null
                            && currentUser.getEmail().equalsIgnoreCase(
                            cleanEmail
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
                    SignupTermsActivity.this,
                    message == null
                            ? "회원가입에 실패했습니다."
                            : message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // 자녀 등록 화면 이동
    void goToChildRegister() {

        Intent previousIntent = getIntent();

        Intent intent = new Intent(
                SignupTermsActivity.this,
                ChildRegisterActivity.class
        );

        intent.putExtra(
                "name",
                previousIntent.getStringExtra("name")
        );

        intent.putExtra(
                "phone",
                previousIntent.getStringExtra("phone")
        );

        intent.putExtra(
                "email",
                previousIntent.getStringExtra("email")
        );

        intent.putExtra(
                "address",
                previousIntent.getStringExtra("address")
        );

        intent.putExtra(
                "addressDetail",
                previousIntent.getStringExtra("addressDetail")
        );

        intent.putExtra(
                "zipcode",
                previousIntent.getStringExtra("zipcode")
        );

        intent.putExtra(
                "latitude",
                previousIntent.getDoubleExtra("latitude", Double.NaN)
        );

        intent.putExtra(
                "longitude",
                previousIntent.getDoubleExtra("longitude", Double.NaN)
        );

        startActivity(intent);
        finish();
    }

    // 약관 동의 객체 생성
    UserPrivate.Consent createConsent() {

        UserPrivate.Consent consent =
                new UserPrivate.Consent();

        consent.agreed = true;
        consent.responded_at = Timestamp.now();
        consent.terms_version = TERMS_VERSION;

        return consent;
    }

    // Firestore 저장 재시도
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
                    SignupTermsActivity.this,
                    "회원정보 저장이 완료되었습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            goToChildRegister();

        }).addOnFailureListener(e -> {

            isSigningUp = false;
            retrySave = true;

            btnAgreeSignup.setText("정보 저장 재시도");
            updateSignupButton();

            Toast.makeText(
                    SignupTermsActivity.this,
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
}
