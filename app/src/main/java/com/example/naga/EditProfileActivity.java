package com.example.naga;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.example.naga.data.child.ChildPhotoRepository;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.data.user.UserRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class EditProfileActivity extends AppCompatActivity {

    private static final int ORANGE = 0xFFFFB300;
    private static final int GRAY = 0xFFD6D6D6;
    private static final int GREEN = 0xFF3BA55C;
    private static final int RED = 0xFFE53935;

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final UserRepository repository = new UserRepository();
    private final ChildRepository childRepository = new ChildRepository();

    private final ChildPhotoRepository photoRepository = new ChildPhotoRepository();
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<String> childPhotoPicker;
    private ImageView childPhotoView;
    private View childPhotoChange, childPhotoDelete;
    private TextView childPhotoStatus;
    private boolean photoBusy;
    private int photoVersion;

    private String childId = "";
    private boolean childEditable = false;

    private EditText name, phone, code, childName;
    private EditText currentPassword, password, confirm;

    private TextView nameError, phoneError, codeError, childNameError;
    private TextView currentPasswordError, passwordError, confirmError;
    private TextView timerView;

    private MaterialButton send, verify, save;
    private MaterialButton verifyCurrentPassword;

    private ImageView back;
    private ImageView passwordEye, confirmEye;

    private String uid;

    private String originalName = "";
    private String originalPhone = "";
    private String originalChildName = "";

    private boolean phoneNeedsSync;
    private boolean loading = true;
    private boolean saving;
    private boolean loaded;

    // 현재 비밀번호 인증 여부
    private boolean passwordVerified = false;
    private boolean checkingPassword = false;
    private String verificationId = "";
    private String requestedPhone = "";

    private PhoneAuthCredential phoneCredential;
    private PhoneAuthProvider.ForceResendingToken resendToken;

    private boolean sending;
    private int verificationGeneration;

    private CountDownTimer timer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);

        getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        );

        setContentView(R.layout.edit_profile_parent);

        // 시스템 UI 및 키보드 여백 처리
        View root = findViewById(R.id.edit_profile_parent_root);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {

            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
            );

            int bottom = Math.max(
                    bars.bottom,
                    insets.getInsets(
                            WindowInsetsCompat.Type.ime()
                    ).bottom
            );

            v.setPadding(
                    bars.left,
                    bars.top,
                    bars.right,
                    bottom
            );

            return insets;
        });

        ViewCompat.requestApplyInsets(root);

        // 입력란 연결
        name = findViewById(R.id.et_name);
        phone = findViewById(R.id.et_phone);
        code = findViewById(R.id.et_code);
        childName = findViewById(R.id.et_child_name);
        childPhotoView = findViewById(R.id.iv_edit_child_photo);
        childPhotoChange = findViewById(R.id.btn_edit_child_photo);
        childPhotoDelete = findViewById(R.id.btn_delete_child_photo);
        childPhotoStatus = findViewById(R.id.tv_edit_child_photo_status);
        childPhotoView.setClipToOutline(true);
        childPhotoPicker = registerForActivityResult(
                new ActivityResultContracts.GetContent(), this::onChildPhotoPicked);
        childPhotoChange.setOnClickListener(v -> {
            if (canManagePhoto()) childPhotoPicker.launch("image/*");
        });
        childPhotoDelete.setOnClickListener(v -> {
            if (!canManagePhoto()) return;
            new AlertDialog.Builder(this)
                    .setTitle("아이 사진 삭제")
                    .setMessage("아이 사진과 연동된 프로필 사진이 삭제됩니다. 계속할까요?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("삭제", (dialog, which) -> deleteChildPhoto())
                    .show();
        });

        currentPassword =
                findViewById(R.id.et_current_password);

        password = findViewById(R.id.et_password);
        confirm = findViewById(R.id.et_password_confirm);

        // 안내 메시지 연결
        nameError = findViewById(R.id.tv_name_error);
        phoneError = findViewById(R.id.tv_phone_error);
        codeError = findViewById(R.id.tv_code_error);
        childNameError = findViewById(R.id.tv_child_name_error);

        currentPasswordError =
                findViewById(R.id.tv_current_password_error);

        passwordError = findViewById(R.id.tv_password_error);

        confirmError =
                findViewById(R.id.tv_password_confirm_error);

        timerView = findViewById(R.id.tv_timer);

        // 버튼 연결
        send = findViewById(R.id.btn_resend);
        verify = findViewById(R.id.btn_verify);
        save = findViewById(R.id.btn_save);

        verifyCurrentPassword =
                findViewById(R.id.btn_verify_current_password);

        back = findViewById(R.id.ic_back);

        passwordEye = findViewById(R.id.iv_password_eye);
        confirmEye = findViewById(R.id.iv_password_confirm_eye);

        setupEye(password, passwordEye);
        setupEye(confirm, confirmEye);

        for (EditText field : new EditText[]{
                name, childName, password, confirm, code
        }) {
            watch(field, this::refresh);
        }

        // 현재 비밀번호 입력 감지
        watch(currentPassword, () -> {

            if (!passwordVerified && !checkingPassword) {
                message(currentPasswordError, "", RED);
            }

            refresh();
        });

        // 전화번호 변경 시 기존 인증 정보 초기화
        watch(phone, () -> {

            if (!loading && !saving
                    && !requestedPhone.isEmpty()
                    && !requestedPhone.equals(text(phone))) {

                resetPhoneVerification();
            }

            refresh();
        });

        send.setOnClickListener(v -> sendCode());

        verify.setOnClickListener(v -> prepareCode());

        verifyCurrentPassword.setOnClickListener(
                v -> checkCurrentPassword()
        );

        save.setOnClickListener(v -> saveProfile());

        back.setOnClickListener(v -> {

            if (!saving && !checkingPassword && !photoBusy) {
                finish();
            }
        });

        getOnBackPressedDispatcher().addCallback(
                this,
                new androidx.activity.OnBackPressedCallback(true) {

                    @Override
                    public void handleOnBackPressed() {

                        if (!saving && !checkingPassword && !photoBusy) {
                            finish();
                        }
                    }
                }
        );

        FirebaseUser user = auth.getCurrentUser();

        if (user == null) {

            toast("로그인 정보를 확인할 수 없습니다.");

            finish();
            return;
        }

        uid = user.getUid();

        loadProfile();
    }

    private boolean active() {

        return !isFinishing() && !isDestroyed();
    }

    // 현재 로그인한 사용자 확인
    private FirebaseUser current() {

        FirebaseUser user = auth.getCurrentUser();

        if (user == null || !user.getUid().equals(uid)) {

            throw new IllegalStateException(
                    "로그인 정보가 변경되었습니다."
            );
        }

        return user;
    }

    private String value(String s) {

        return s == null ? "" : s;
    }

    private String text(EditText e) {

        return e.getText().toString().trim();
    }

    private String raw(EditText e) {

        return e.getText().toString();
    }

    // 전화번호 형식 통일
    private String normalizePhone(String s) {

        String n = value(s).replaceAll("[^0-9]", "");

        return n.startsWith("82")
                ? "0" + n.substring(2)
                : n;
    }

    private boolean validPhone(String s) {

        return s.matches("010[0-9]{8}");
    }

    private boolean validPassword(String s) {

        return s.length() >= 8
                && s.matches(
                "[A-Za-z0-9!@#$%^&*()_+=\\-\\[\\]{}|\\\\:;\"'<>,.?/~`]+"
        );
    }

    private void toast(String s) {

        if (active()) {

            Toast.makeText(
                    this,
                    s,
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // 버튼 활성화 및 색상 변경
    private void button(
            MaterialButton b,
            boolean enabled
    ) {

        b.setEnabled(enabled);

        b.setBackgroundTintList(
                ColorStateList.valueOf(
                        enabled ? ORANGE : GRAY
                )
        );
    }

    // 안내 메시지 표시
    private void message(
            TextView v,
            String s,
            int color
    ) {

        v.setText(s);
        v.setTextColor(color);

        v.setVisibility(
                s.isEmpty() ? View.GONE : View.VISIBLE
        );
    }

    // 입력값 변경 감지
    private void watch(
            EditText field,
            Runnable action
    ) {

        field.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
            ) {

                action.run();
            }

            @Override
            public void afterTextChanged(
                    Editable s
            ) {}
        });
    }

    // 비밀번호 표시 및 숨김
    private void setupEye(
            EditText field,
            ImageView eye
    ) {

        eye.setImageResource(R.drawable.ic_eye_off);

        eye.setOnClickListener(v -> {

            if (!field.isEnabled()) return;

            boolean hidden =
                    field.getTransformationMethod()
                            instanceof PasswordTransformationMethod;

            int cursor = field.getSelectionStart();

            field.setTransformationMethod(
                    hidden
                            ? HideReturnsTransformationMethod.getInstance()
                            : PasswordTransformationMethod.getInstance()
            );

            eye.setImageResource(
                    hidden
                            ? R.drawable.ic_eye
                            : R.drawable.ic_eye_off
            );

            if (cursor >= 0) {

                field.setSelection(
                        Math.min(cursor, field.length())
                );
            }
        });
    }

    // 이름 유효성 검사
    private boolean nameValid() {

        String n = text(name);

        return !n.isEmpty()
                && (n.equals(originalName) || n.length() <= 5);
    }

    private boolean phoneChanged() {

        return !text(phone).equals(originalPhone);
    }

    private boolean credentialReady() {

        return phoneCredential != null
                && requestedPhone.equals(text(phone));
    }

    // 새 비밀번호 검사
    private boolean passwordValid() {

        String p = raw(password);
        String c = raw(confirm);

        // 비밀번호를 변경하지 않는 경우
        if (p.isEmpty() && c.isEmpty()) {

            return true;
        }

        // 현재 비밀번호 인증 및 새 비밀번호 확인
        return passwordVerified
                && validPassword(p)
                && p.equals(c);
    }

    // 아이 이름 변경 여부
    private boolean childNameChanged() {

        return childEditable
                && !text(childName).equals(originalChildName);
    }


    // 아이 이름 유효성 검사
    private boolean childNameValid() {

        if (!childEditable) return true;

        String n = text(childName);

        return !n.isEmpty() && n.length() <= 100;
    }


    // 변경 사항 존재 여부
    private boolean hasChanges() {

        return !text(name).equals(originalName)
                || childNameChanged()
                || phoneChanged()
                || (phoneNeedsSync && passwordVerified)
                || !raw(password).isEmpty();
    }


    // 저장 가능 여부 검사
    private boolean canSave() {

        return loaded
                && !loading
                && !saving
                && !photoBusy
                && !checkingPassword
                && nameValid()
                && childNameValid()
                && (!phoneChanged()
                || (validPhone(text(phone))
                && credentialReady()
                && passwordVerified))
                && passwordValid()
                && hasChanges();
    }

    // 입력란 및 버튼 활성화 상태 갱신
    private void refresh() {

        if (save == null) return;

        boolean enabled =
                loaded
                        && !loading
                        && !saving
                        && !photoBusy
                        && !checkingPassword;

        for (EditText e : new EditText[]{
                name, phone
        }) {

            e.setEnabled(enabled);
        }

        childName.setEnabled(enabled && childEditable);
        if (childPhotoChange != null) {
            childPhotoChange.setEnabled(canManagePhoto());
            childPhotoDelete.setEnabled(canManagePhoto());
        }

        // 현재 비밀번호 인증 전에는 새 비밀번호 입력 금지
        currentPassword.setEnabled(
                enabled && !passwordVerified
        );

        password.setEnabled(
                enabled && passwordVerified
        );

        confirm.setEnabled(
                enabled && passwordVerified
        );

        passwordEye.setEnabled(
                enabled && passwordVerified
        );

        confirmEye.setEnabled(
                enabled && passwordVerified
        );

        code.setEnabled(
                enabled
                        && !verificationId.isEmpty()
                        && !credentialReady()
        );

        back.setEnabled(
                !saving && !checkingPassword && !photoBusy
        );

        // 현재 비밀번호 확인 버튼
        button(
                verifyCurrentPassword,
                enabled
                        && !passwordVerified
                        && !raw(currentPassword).isEmpty()
        );

        verifyCurrentPassword.setText(
                checkingPassword
                        ? "확인 중"
                        : passwordVerified
                          ? "확인 완료"
                          : "확인"
        );

        // 휴대폰 인증번호 전송 버튼
        button(
                send,
                enabled
                        && passwordVerified
                        && !sending
                        && phoneChanged()
                        && validPhone(text(phone))
        );

        // 휴대폰 인증번호 확인 버튼
        button(
                verify,
                enabled
                        && !verificationId.isEmpty()
                        && !credentialReady()
                        && text(code).matches("[0-9]{6}")
        );

        button(save, canSave());

        if (!enabled) return;

        message(
                nameError,
                nameValid()
                        ? ""
                        : "이름을 1~5글자로 입력해주세요.",
                RED
        );

        message(
                phoneError,
                !phoneChanged()
                        ? (phoneNeedsSync
                           ? "인증된 번호를 저장해주세요."
                           : "기존 전화번호입니다. 변경 시 먼저 정확한 현재 비밀번호를 입력해주세요.")
                        : !validPhone(text(phone))
                          ? "010으로 시작하는 11자리를 입력해주세요."
                          : !passwordVerified
                            ? "현재 비밀번호를 먼저 확인해주세요."
                            : "전화번호 형식이 올바릅니다.",
                !phoneChanged()
                        || (validPhone(text(phone)) && passwordVerified)
                        ? GREEN : RED
        );

        // 아이 이름 입력 안내
        if (childEditable) {

            message(
                    childNameError,
                    childNameValid()
                            ? ""
                            : "아이 이름을 1~100글자로 입력해주세요.",
                    RED
            );
        }

        // 새 비밀번호 입력 안내
        if (!passwordVerified) {

            message(
                    passwordError,
                    "현재 비밀번호를 먼저 확인해주세요.",
                    RED
            );

            message(confirmError, "", RED);

            return;
        }

        String p = raw(password);
        String c = raw(confirm);

        if (p.isEmpty()) {

            message(passwordError, "", RED);

        } else if (validPassword(p)) {

            message(
                    passwordError,
                    "사용 가능한 비밀번호입니다.",
                    GREEN
            );

        } else {

            message(
                    passwordError,
                    "영문·숫자·특수문자 사용 가능 (8자 이상)",
                    RED
            );
        }

        if (c.isEmpty()) {

            message(confirmError, "", RED);

        } else if (p.equals(c) && validPassword(p)) {

            message(
                    confirmError,
                    "비밀번호가 일치합니다.",
                    GREEN
            );

        } else {

            message(
                    confirmError,
                    "비밀번호가 일치하지 않습니다.",
                    RED
            );
        }
    }

    // 현재 비밀번호 실제 Firebase 인증
    private void checkCurrentPassword() {

        if (loading
                || saving
                || checkingPassword
                || passwordVerified
                || !loaded) {

            return;
        }

        String enteredPassword = raw(currentPassword);

        if (enteredPassword.isEmpty()) {

            message(
                    currentPasswordError,
                    "현재 비밀번호를 입력해주세요.",
                    RED
            );

            return;
        }

        checkingPassword = true;

        refresh();

        try {

            FirebaseUser user = current();

            String loginEmail = user.getEmail();

            if (loginEmail == null || loginEmail.isEmpty()) {

                checkingPassword = false;

                message(
                        currentPasswordError,
                        "로그인 계정을 확인할 수 없습니다.",
                        RED
                );

                refresh();
                return;
            }

            // 실제 현재 비밀번호 검증
            user.reauthenticate(
                            EmailAuthProvider.getCredential(
                                    loginEmail,
                                    enteredPassword
                            )
                    )
                    .addOnSuccessListener(unused -> {

                        if (!active()) return;

                        try {

                            current();

                        } catch (Exception e) {

                            checkingPassword = false;

                            message(
                                    currentPasswordError,
                                    "로그인 정보가 변경되었습니다.",
                                    RED
                            );

                            refresh();
                            return;
                        }

                        passwordVerified = true;

                        // 인증 후 현재 비밀번호 입력값 삭제
                        currentPassword.setText("");

                        checkingPassword = false;

                        message(
                                currentPasswordError,
                                "현재 비밀번호가 일치합니다.",
                                GREEN
                        );

                        refresh();

                        password.requestFocus();

                    })
                    .addOnFailureListener(e -> {

                        if (!active()) return;

                        checkingPassword = false;
                        passwordVerified = false;

                        message(
                                currentPasswordError,
                                "현재 비밀번호 확인 실패: "
                                        + e.getMessage(),
                                RED
                        );

                        refresh();
                    });

        } catch (Exception e) {

            checkingPassword = false;
            passwordVerified = false;

            message(
                    currentPasswordError,
                    "비밀번호 확인에 실패했습니다.",
                    RED
            );

            refresh();
        }
    }

    // 비밀번호 인증 상태 초기화
    private void resetPasswordVerification() {

        passwordVerified = false;
        checkingPassword = false;

        currentPassword.setText("");
        password.setText("");
        confirm.setText("");

        password.setTransformationMethod(
                PasswordTransformationMethod.getInstance()
        );

        confirm.setTransformationMethod(
                PasswordTransformationMethod.getInstance()
        );

        passwordEye.setImageResource(
                R.drawable.ic_eye_off
        );

        confirmEye.setImageResource(
                R.drawable.ic_eye_off
        );

        message(currentPasswordError, "", RED);

        refresh();
    }

    // 기존 회원정보 불러오기
    private void loadProfile() {

        loading = true;
        loaded = false;

        childEditable = false;
        childId = "";
        originalChildName = "";
        photoVersion++;
        photoBusy = false;
        childPhotoView.setImageResource(R.drawable.ic_profile);
        childPhotoStatus.setText("아이 사진 확인 중");

        childName.setText("");
        message(childNameError, "", RED);

        resetPasswordVerification();

        refresh();

        try {

            current().reload()
                    .onSuccessTask(unused -> {

                        current();

                        return repository.getCurrentUserInfo();

                    })
                    .addOnSuccessListener(user -> {

                        if (!active()) return;

                        repository.getCurrentUserPrivate()
                                .addOnSuccessListener(info -> {

                                    if (!active()) return;

                                    try {

                                        FirebaseUser u = current();

                                        originalName =
                                                value(user.name);

                                        String authPhone =
                                                normalizePhone(
                                                        u.getPhoneNumber()
                                                );

                                        originalPhone =
                                                authPhone.isEmpty()
                                                        ? normalizePhone(info.phone)
                                                        : authPhone;

                                        phoneNeedsSync =
                                                !authPhone.isEmpty()
                                                        && !authPhone.equals(
                                                        normalizePhone(info.phone)
                                                );

                                        resetPhoneVerification();

                                        name.setText(originalName);
                                        phone.setText(originalPhone);

                                        // 아이 이름 불러오기
                                        loadChildProfile();

                                    } catch (Exception e) {

                                        loadFailed(e);
                                    }

                                })
                                .addOnFailureListener(this::loadFailed);

                    })
                    .addOnFailureListener(this::loadFailed);

        } catch (Exception e) {

            loadFailed(e);
        }
    }


    // 현재 보호자에게 등록된 아이 조회
    private void loadChildProfile() {

        childRepository.getChildrenByGuardian(uid)
                .addOnSuccessListener(snapshot -> {

                    if (!active()) return;

                    try {

                        current();

                        // 보호자 1명당 아이 1명 정책
                        if (snapshot.size() != 1) {

                            message(
                                    childNameError,
                                    snapshot.isEmpty()
                                            ? "등록된 아이가 없습니다."
                                            : "등록된 아이 정보를 확인해주세요.",
                                    RED
                            );

                            ready();
                            return;
                        }

                        Child child = snapshot.getDocuments()
                                .get(0)
                                .toObject(Child.class);

                        if (child == null) {

                            message(
                                    childNameError,
                                    "아이 정보를 불러올 수 없습니다.",
                                    RED
                            );

                            ready();
                            return;
                        }

                        childId = snapshot.getDocuments()
                                .get(0)
                                .getId();

                        originalChildName = value(child.name);
                        loadChildPhoto();

                        childName.setText(originalChildName);

                        // 기존 백엔드 수정 메서드에 필요한 정보 확인
                        childEditable =
                                !value(child.birth_date).trim().isEmpty()
                                        && !value(child.gender).trim().isEmpty();

                        if (!childEditable) {

                            message(
                                    childNameError,
                                    "아이의 기존 생년월일 또는 성별 정보가 필요합니다.",
                                    RED
                            );
                        }

                        ready();

                    } catch (Exception e) {

                        loadFailed(e);
                    }

                })
                .addOnFailureListener(e -> {

                    if (!active()) return;

                    message(
                            childNameError,
                            "아이 정보 조회에 실패했습니다.",
                            RED
                    );

                    ready();

                });
    }

    private boolean photoSessionActive(int version, String id) {
        return active() && version == photoVersion && id.equals(childId)
                && uid != null && uid.equals(auth.getUid());
    }

    private boolean canManagePhoto() {
        return active() && loaded && !loading && !saving && !checkingPassword
                && !photoBusy && !childId.isEmpty() && uid != null && uid.equals(auth.getUid());
    }

    private void loadChildPhoto() {
        final String id = childId;
        final int version = ++photoVersion;
        photoBusy = true;
        childPhotoStatus.setText("사진 확인 중");
        refresh();
        photoRepository.readStoredChildPhoto(id).addOnCompleteListener(task -> {
            if (!photoSessionActive(version, id)) return;
            photoBusy = false;
            byte[] bytes = task.isSuccessful() ? task.getResult() : null;
            Bitmap bitmap = bytes == null ? null : BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap != null) childPhotoView.setImageBitmap(bitmap);
            else childPhotoView.setImageResource(R.drawable.ic_profile);
            childPhotoStatus.setText(!task.isSuccessful() || (bytes != null && bitmap == null)
                    ? "사진 조회 실패" : bitmap == null ? "등록된 사진 없음" : "등록된 아이 사진");
            refresh();
        });
    }

    private void onChildPhotoPicked(Uri uri) {
        if (uri == null || !canManagePhoto()) return;
        final String id = childId;
        final int version = ++photoVersion;
        photoBusy = true;
        childPhotoStatus.setText("사진 저장 중");
        refresh();
        Tasks.call(photoExecutor, () -> {
            try (InputStream input = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (input == null) throw new java.io.IOException("사진을 열 수 없습니다.");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > 2 * 1024 * 1024)
                        throw new java.io.IOException("2MB 이하 사진을 선택해주세요.");
                    output.write(buffer, 0, count);
                }
                byte[] bytes = output.toByteArray();
                boolean jpeg = bytes.length >= 3 && (bytes[0] & 255) == 255
                        && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255;
                boolean png = bytes.length >= 8 && (bytes[0] & 255) == 137
                        && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71
                        && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10;
                if (!jpeg && !png) throw new java.io.IOException("JPEG 또는 PNG 사진을 선택해주세요.");
                return bytes;
            }
        }).addOnCompleteListener(task -> {
            if (!photoSessionActive(version, id)) return;
            if (!task.isSuccessful()) {
                photoBusy = false;
                childPhotoStatus.setText("사진 선택 실패");
                toast(task.getException() == null ? "사진을 선택할 수 없습니다." : task.getException().getMessage());
                refresh();
                return;
            }
            photoRepository.saveStoredChildPhoto(id, task.getResult(), true)
                    .addOnCompleteListener(result -> finishPhotoMutation(version, id, result, "사진을 저장했습니다."));
        });
    }

    private void deleteChildPhoto() {
        if (!canManagePhoto()) return;
        final String id = childId;
        final int version = ++photoVersion;
        photoBusy = true;
        childPhotoStatus.setText("사진 삭제 중");
        refresh();
        photoRepository.deleteStoredChildPhoto(id)
                .addOnCompleteListener(task -> finishPhotoMutation(version, id, task, "사진을 삭제했습니다."));
    }

    private void finishPhotoMutation(int version, String id, Task<Void> task, String success) {
        // 저장·삭제가 성공하면 채팅·명예의 전당의 내 프로필 사진 캐시를 비운다 (화면이 닫혀도)
        if (task.isSuccessful()) ProfileAvatar.invalidate(uid);
        if (!photoSessionActive(version, id)) return;
        toast(task.isSuccessful() ? success : "사진 처리에 실패했습니다. 다시 시도해주세요.");
        loadChildPhoto();
    }

    private void ready() {

        loading = false;
        loaded = true;
        if (childId.isEmpty()) childPhotoStatus.setText("등록된 아이 정보 없음");

        refresh();
    }

    private void loadFailed(Exception e) {

        if (!active()) return;

        loading = false;
        loaded = false;

        refresh();

        toast(
                "회원정보 조회 실패: "
                        + e.getMessage()
        );
    }

    // 기존 휴대폰 인증 정보 초기화
    private void resetPhoneVerification() {

        verificationGeneration++;

        sending = false;
        verificationId = "";
        requestedPhone = "";

        phoneCredential = null;
        resendToken = null;

        stopTimer();

        code.setText("");

        send.setText("전송");
        verify.setText("인증 완료");

        message(codeError, "", RED);
    }

    private void stopTimer() {

        if (timer != null) {

            timer.cancel();
            timer = null;
        }

        timerView.setVisibility(View.GONE);
    }

    private boolean currentRequest(
            int generation,
            String number
    ) {

        return active()
                && generation == verificationGeneration
                && number.equals(text(phone));
    }

    // 휴대폰 SMS 인증번호 전송
    private void sendCode() {

        if (loading
                || saving
                || checkingPassword
                || !passwordVerified
                || sending
                || !phoneChanged()
                || !validPhone(text(phone))) {

            return;
        }

        String number = text(phone);

        PhoneAuthProvider.ForceResendingToken token =
                number.equals(requestedPhone)
                        ? resendToken : null;

        resetPhoneVerification();

        requestedPhone = number;
        sending = true;

        int generation = verificationGeneration;

        refresh();

        try {

            current();

            PhoneAuthOptions.Builder builder =
                    PhoneAuthOptions.newBuilder(auth)
                            .setPhoneNumber(
                                    "+82" + number.substring(1)
                            )
                            .setTimeout(
                                    60L,
                                    TimeUnit.SECONDS
                            )
                            .setActivity(this)
                            .setCallbacks(
                                    new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {

                                        @Override
                                        public void onVerificationCompleted(
                                                @NonNull PhoneAuthCredential credential
                                        ) {

                                            if (!currentRequest(
                                                    generation,
                                                    number
                                            ) || saving) {

                                                return;
                                            }

                                            sending = false;
                                            phoneCredential = credential;

                                            stopTimer();

                                            verify.setText("확인 완료");

                                            message(
                                                    codeError,
                                                    "인증 정보 준비 완료. 저장 시 최종 확인합니다.",
                                                    GREEN
                                            );

                                            refresh();
                                        }

                                        @Override
                                        public void onVerificationFailed(
                                                @NonNull FirebaseException e
                                        ) {

                                            if (!currentRequest(
                                                    generation,
                                                    number
                                            ) || saving) {

                                                return;
                                            }

                                            resetPhoneVerification();

                                            message(
                                                    codeError,
                                                    "인증번호 전송 실패: "
                                                            + e.getMessage(),
                                                    RED
                                            );

                                            refresh();
                                        }

                                        @Override
                                        public void onCodeSent(
                                                @NonNull String id,
                                                @NonNull PhoneAuthProvider
                                                        .ForceResendingToken resend
                                        ) {

                                            if (!currentRequest(
                                                    generation,
                                                    number
                                            ) || credentialReady()) {

                                                return;
                                            }

                                            sending = false;

                                            verificationId = id;
                                            resendToken = resend;

                                            send.setText("재전송");

                                            message(
                                                    codeError,
                                                    "문자로 받은 인증번호를 입력해주세요.",
                                                    GREEN
                                            );

                                            startTimer(generation);

                                            refresh();
                                        }
                                    }
                            );

            if (token != null) {

                builder.setForceResendingToken(token);
            }

            PhoneAuthProvider.verifyPhoneNumber(
                    builder.build()
            );

        } catch (Exception e) {

            resetPhoneVerification();

            refresh();

            toast(
                    "인증 요청 실패: "
                            + e.getMessage()
            );
        }
    }

    // 휴대폰 인증번호 타이머
    private void startTimer(int generation) {

        stopTimer();

        timerView.setVisibility(View.VISIBLE);
        timerView.setText("05:00");

        timer = new CountDownTimer(300000, 1000) {

            @Override
            public void onTick(long ms) {

                timerView.setText(
                        String.format(
                                Locale.KOREA,
                                "%02d:%02d",
                                ms / 60000,
                                ms / 1000 % 60
                        )
                );
            }

            @Override
            public void onFinish() {

                if (generation != verificationGeneration) {

                    return;
                }

                resetPhoneVerification();

                message(
                        codeError,
                        "인증 시간이 지났습니다. 다시 전송해주세요.",
                        RED
                );

                refresh();
            }

        }.start();
    }

    // 휴대폰 인증번호 준비
    private void prepareCode() {

        if (verificationId.isEmpty()
                || !requestedPhone.equals(text(phone))
                || !text(code).matches("[0-9]{6}")) {

            return;
        }

        phoneCredential =
                PhoneAuthProvider.getCredential(
                        verificationId,
                        text(code)
                );

        stopTimer();

        verify.setText("확인 완료");

        message(
                codeError,
                "인증번호 입력 완료. 저장 시 최종 인증합니다.",
                GREEN
        );

        refresh();
    }

    // 회원정보 저장 요청
    private void saveProfile() {

        if (!canSave()) return;

        final String newName = text(name);
        final String newChildName = text(childName);
        final String newPhone = text(phone);
        final String newPassword = raw(password);

        final boolean changeName =
                !newName.equals(originalName);

        final boolean changeChildName =
                childNameChanged();

        final boolean changePhone =
                phoneChanged();

        final boolean syncPhone =
                phoneNeedsSync && passwordVerified;

        final PhoneAuthCredential credential =
                phoneCredential;

        runSave(
                newName,
                newChildName,
                newPhone,
                newPassword,
                changeName,
                changeChildName,
                changePhone,
                syncPhone,
                credential
        );
    }


    // Firebase Auth 및 Firestore 저장
    private void runSave(
            String newName,
            String newChildName,
            String newPhone,
            String newPassword,
            boolean changeName,
            boolean changeChildName,
            boolean changePhone,
            boolean syncPhone,
            PhoneAuthCredential credential
    ) {

        if (saving) return;

        // 휴대폰 또는 비밀번호 변경 시 본인 확인 필수
        if ((changePhone || syncPhone || !newPassword.isEmpty())
                && !passwordVerified) {

            toast("현재 비밀번호를 먼저 확인해주세요.");
            return;
        }

        // 휴대폰 변경 시 SMS 인증 정보 확인
        if (changePhone && !credentialReady()) {

            toast("휴대폰 인증을 먼저 완료해주세요.");
            return;
        }

        saving = true;

        refresh();

        final StringBuilder completed =
                new StringBuilder();

        final String[] step = {"본인 확인"};

        try {

            current();

            Task<Void> task = Tasks.forResult(null);

            // 1. Firebase Authentication 전화번호 변경
            if (changePhone) {

                task = task.onSuccessTask(v -> {

                    step[0] = "전화번호 인증 및 변경";

                    return current().updatePhoneNumber(credential);

                }).onSuccessTask(v -> {

                    completed.append("전화번호(Auth), ");

                    return current().reload();
                });
            }

            // 2. 이름 및 전화번호 Firestore 저장
            if (changePhone || syncPhone) {

                task = task.onSuccessTask(v -> {

                    step[0] = "전화번호 인증 토큰 갱신";

                    return current().getIdToken(true)
                            .onSuccessTask(token -> {

                                current();

                                step[0] = "전화번호 및 이름 저장";

                                return repository.getCurrentUserInfo();

                            }).onSuccessTask(user -> {

                                current();

                                return repository.updateMyInfo(
                                        newName,
                                        value(user.profile_img),
                                        newPhone
                                );
                            });

                }).onSuccessTask(v -> {

                    completed.append("전화번호/이름 저장, ");

                    return Tasks.forResult(null);
                });

            } else if (changeName) {

                // 보호자 이름만 변경할 경우 비밀번호 인증 불필요
                task = task.onSuccessTask(v -> {

                    step[0] = "이름 저장";

                    current();

                    return repository.updateUserName(
                            uid,
                            newName
                    );

                }).onSuccessTask(v -> {

                    completed.append("이름, ");

                    return Tasks.forResult(null);
                });
            }

            // 3. 아이 이름 변경
            if (changeChildName) {

                task = task.onSuccessTask(v -> {

                    step[0] = "아이 이름 저장";

                    current();

                    // 기존 생년월일과 성별은 변경하지 않음
                    return childRepository.getChild(childId)
                            .onSuccessTask(child -> {

                                current();

                                return childRepository.updateChildInfo(
                                        childId,
                                        newChildName,
                                        child.birth_date,
                                        child.gender
                                );
                            });

                }).onSuccessTask(v -> {

                    completed.append("아이 이름, ");

                    return Tasks.forResult(null);
                });
            }

            // 4. Firebase Authentication 비밀번호 변경
            if (!newPassword.isEmpty()) {

                task = task.onSuccessTask(v -> {

                    step[0] = "비밀번호 변경";

                    return current().updatePassword(newPassword);

                }).onSuccessTask(v -> {

                    completed.append("비밀번호, ");

                    return Tasks.forResult(null);
                });
            }

            // 모든 변경 사항 저장 완료
            task.addOnSuccessListener(v -> {

                if (!active()) return;

                saving = false;

                setResult(RESULT_OK);

                resetPasswordVerification();

                toast("회원정보가 저장되었습니다.");

                finish();

            }).addOnFailureListener(e ->

                    saveFailed(
                            step[0],
                            completed.toString(),
                            e
                    )
            );

        } catch (Exception e) {

            saveFailed(
                    step[0],
                    completed.toString(),
                    e
            );
        }
    }

    // 저장 실패 처리
    private void saveFailed(
            String step,
            String completed,
            Exception e
    ) {

        if (!active()) return;

        saving = false;

        // 최근 로그인 인증 만료 시 현재 비밀번호 재확인
        if (e instanceof
                com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
                && completed.isEmpty()) {

            resetPasswordVerification();

            message(
                    currentPasswordError,
                    "인증이 만료되었습니다. 현재 비밀번호를 다시 확인해주세요.",
                    RED
            );

            refresh();

            return;
        }

        if (!completed.isEmpty()) {

            setResult(RESULT_OK);
        }

        if (completed.isEmpty()
                && step.equals("본인 확인")) {

            refresh();

            toast(
                    "본인 확인 실패: "
                            + e.getMessage()
            );

            return;
        }

        if (completed.isEmpty()
                && step.equals("전화번호 인증 및 변경")) {

            resetPhoneVerification();

            refresh();

            toast(
                    "전화번호 변경 실패. 다시 인증해주세요: "
                            + e.getMessage()
            );

            return;
        }

        // 일부 변경이 성공했다면 실제 저장 정보 재조회
        new AlertDialog.Builder(this)
                .setTitle("저장 중 오류")
                .setMessage(
                        step + " 실패: "
                                + e.getMessage()
                                + (completed.isEmpty()
                                ? ""
                                : "\n이미 완료된 변경: "
                                  + completed)
                                + "\n현재 저장된 정보를 다시 불러옵니다."
                )
                .setCancelable(false)
                .setPositiveButton(
                        "확인",
                        (d, w) -> loadProfile()
                )
                .show();
    }

    @Override
    protected void onDestroy() {

        if (timer != null) {

            timer.cancel();
        }

        photoExecutor.shutdown();
        super.onDestroy();
    }
}