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
import com.example.naga.ui.child.ChildRegisterActivity;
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

public class SignupTermsActivity extends AppCompatActivity {

    // 약관 버전
    static final String TERMS_VERSION = "1.0";

    // 접근 권한 스위치
    SwitchCompat switchNotification;
    SwitchCompat switchLocation;

    boolean updatingSwitches = false;

    // 권한 요청 런처
    ActivityResultLauncher<String> notificationLauncher;
    ActivityResultLauncher<String[]> locationLauncher;

    // 약관 체크박스
    CheckBox cbAll;
    CheckBox cbTermService;
    CheckBox cbTermPrivacy;
    CheckBox cbTermLocation;
    CheckBox cbTermAge;

    boolean isUpdating = false;
    boolean isSigningUp = false;
    boolean retrySave = false;

    // 회원가입 버튼
    MaterialButton btnAgreeSignup;

    // 버튼 색상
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

        // 앞 화면에서 전달한 Firebase 휴대폰 인증 결과
        phoneCredential = getIntent().getParcelableExtra(
                "phoneCredential"
        );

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
                                    result.get(
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                    )
                            )
                                    || Boolean.TRUE.equals(
                                    result.get(
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                            );

                    setSwitchChecked(switchLocation, granted);
                    updateSignupButton();
                }
        );

        updatePermissionSwitches();

        // 알림 스위치
        switchNotification.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    if (updatingSwitches) {
                        return;
                    }

                    if (isChecked) {

                        if (Build.VERSION.SDK_INT >= 33) {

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

                            updateSignupButton();
                        }

                    } else {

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
                }
        );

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

        // 실제 회원가입 실행
        btnAgreeSignup.setOnClickListener(v -> startSignup());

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
    void updatePermissionSwitches() {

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
    void updateCheckBoxImage(CheckBox checkBox) {

        if (checkBox.isChecked()) {

            checkBox.setButtonDrawable(R.drawable.checkbox_checked);

        } else {

            checkBox.setButtonDrawable(R.drawable.checkbox_unchecked);
        }
    }

    // 개별 약관 상태에 따라 전체 동의 변경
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

    // 스위치 상태 변경
    void setSwitchChecked(
            SwitchCompat switchView,
            boolean checked
    ) {

        updatingSwitches = true;
        switchView.setChecked(checked);
        updatingSwitches = false;
    }

    // 회원가입 버튼 활성화 조건 및 색상 변경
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

        // Firestore users/{uid}에 저장할 기본 사용자 정보
        User user = new User();

        user.role = UserRole.PARENT.name();
        user.name = name.trim();
        user.accepts_requests = false;

        // Firestore users/{uid}/private/info에 저장할 개인정보
        UserPrivate userPrivate = new UserPrivate();

        userPrivate.phone = phone.trim();
        userPrivate.email = email.trim();

        // 최초 주소를 대표 주소로 저장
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

        // 필수 약관 동의 정보
        Map<String, UserPrivate.Consent> consents =
                new HashMap<>();

        consents.put("TERMS", createConsent());
        consents.put("PRIVACY", createConsent());
        consents.put("LOCATION", createConsent());
        consents.put("AGE_14", createConsent());

        userPrivate.consents = consents;

        pendingUser = user;
        pendingUserPrivate = userPrivate;

        // Firebase 계정 생성 + 휴대폰 인증 연결 + Firestore 저장
        isSigningUp = true;
        updateSignupButton();

        btnAgreeSignup.setText("가입 처리 중...");

        Task<Void> signupTask =
                authRepository.registerWithVerifiedPhone(
                        email.trim(),
                        password,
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

            // 회원가입 성공 후 자녀 등록 화면으로 이동
            goToChildRegister();
        });

        signupTask.addOnFailureListener(e -> {

            isSigningUp = false;

            // 계정 생성 및 휴대폰 연결은 성공했지만
            // Firestore 저장만 실패한 상황인지 확인
            FirebaseUser currentUser =
                    FirebaseAuth.getInstance().getCurrentUser();

            boolean canRetry =
                    currentUser != null
                            && currentUser.getPhoneNumber() != null
                            && AuthRepository.isSamePhoneNumber(
                            currentUser.getPhoneNumber(),
                            phone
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
                    SignupTermsActivity.this,
                    message == null
                            ? "회원가입에 실패했습니다."
                            : message,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // 회원가입 성공 후 자녀 등록 화면으로 이동
    void goToChildRegister() {

        Intent previousIntent = getIntent();

        Intent intent = new Intent(
                SignupTermsActivity.this,
                ChildRegisterActivity.class
        );

        // 부모 기본 정보 전달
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

        // 부모 주소 정보 전달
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

        // 부모 주소 좌표 전달
        intent.putExtra(
                "latitude",
                previousIntent.getDoubleExtra("latitude", Double.NaN)
        );

        intent.putExtra(
                "longitude",
                previousIntent.getDoubleExtra("longitude", Double.NaN)
        );

        // 비밀번호와 phoneCredential은 전달하지 않음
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

    // Firestore 저장 실패 후 기존 Firebase 계정으로 저장 재시도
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

            // 저장 재시도 성공 후에도 자녀 등록 화면으로 이동
            goToChildRegister();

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
}
