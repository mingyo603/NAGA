package com.example.naga.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.user.UserRepository;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.TeacherEnrollmentRepository;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.TeacherRequest;
import com.example.naga.data.noti.PushTokenRepository;

import com.example.naga.ui.center.JoinCenterActivity;
import com.example.naga.ui.center.JoinCenterWaitingActivity;
import com.example.naga.ui.center.JoinCenterWaitingTActivity;
import com.example.naga.ui.teacher.SelectRoleActivity;
import com.example.naga.ui.teacher.MainTeacherActivity;
import com.example.naga.MainActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    private static final int TEACHER_PENDING = 0;

    TextView tvSignUp;
    EditText etId;
    EditText etPassword;
    ImageView btnShowPassword;
    Button btnLogin;

    boolean PasswordVisible = false;

    AuthRepository authRepository;
    UserRepository userRepository;

    private ChildRepository childRepository;
    private KindergartenRepository kindergartenRepository;
    private TeacherEnrollmentRepository teacherEnrollmentRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login);

        authRepository = new AuthRepository();
        userRepository = new UserRepository();

        childRepository = new ChildRepository();
        kindergartenRepository = new KindergartenRepository();
        teacherEnrollmentRepository = new TeacherEnrollmentRepository();

        tvSignUp = findViewById(R.id.tvSignUp);
        etId = findViewById(R.id.etId);
        etPassword = findViewById(R.id.etPassword);

        btnLogin = findViewById(R.id.btnLogin);
        btnShowPassword = findViewById(R.id.btnShowPassword);

        etId.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        );

        btnLogin.setOnClickListener(v -> login());

        findViewById(R.id.tvFindId).setOnClickListener(v -> {
            Intent intent = new Intent(
                    LoginActivity.this,
                    FindIdActivity.class
            );
            startActivity(intent);
        });

        findViewById(R.id.tvFindPassword).setOnClickListener(v -> {
            Intent intent = new Intent(
                    LoginActivity.this,
                    FindPWDActivity.class
            );
            startActivity(intent);
        });

        tvSignUp.setOnClickListener(v -> {
            Intent intent = new Intent(
                    LoginActivity.this,
                    SignupActivity.class
            );
            startActivity(intent);
        });

        btnShowPassword.setOnClickListener(v -> {

            if (PasswordVisible) {
                etPassword.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(R.drawable.ic_eye_off);
                PasswordVisible = false;

            } else {
                etPassword.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(R.drawable.ic_eye);
                PasswordVisible = true;
            }

            etPassword.setSelection(etPassword.length());
        });

        checkAutoLogin();
    }

    // 자동 로그인 확인
    void checkAutoLogin() {

        FirebaseUser currentUser = authRepository.getCurrentUser();

        if (currentUser == null) {
            return;
        }

        btnLogin.setEnabled(false);

        userRepository.getUser(currentUser.getUid())
                .addOnSuccessListener(user -> {

                    if (user == null || user.role == null) {

                        FirebaseAuth.getInstance().signOut();
                        btnLogin.setEnabled(true);

                        Toast.makeText(
                                this,
                                "회원정보를 확인할 수 없습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    moveByRole(user);
                })
                .addOnFailureListener(e -> {

                    FirebaseAuth.getInstance().signOut();
                    btnLogin.setEnabled(true);

                    Toast.makeText(
                            this,
                            "회원정보를 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    // 로그인
    void login() {

        String email = etId.getText().toString().trim();
        String password = etPassword.getText().toString();

        if (email.isEmpty()) {
            etId.setError("아이디를 입력해주세요.");
            etId.requestFocus();
            return;
        }

        if (password.isEmpty()) {
            etPassword.setError("비밀번호를 입력해주세요.");
            etPassword.requestFocus();
            return;
        }

        btnLogin.setEnabled(false);

        authRepository.login(email, password)
                .addOnSuccessListener(authResult -> {

                    FirebaseUser firebaseUser =
                            authRepository.getCurrentUser();

                    if (firebaseUser == null) {
                        loginFailed("로그인 정보를 확인할 수 없습니다.");
                        return;
                    }

                    String uid = firebaseUser.getUid();

                    userRepository.getUser(uid)
                            .addOnSuccessListener(user -> {

                                if (user == null || user.role == null) {

                                    FirebaseAuth.getInstance().signOut();

                                    loginFailed(
                                            "회원정보를 확인할 수 없습니다."
                                    );
                                    return;
                                }

                                moveByRole(user);
                            })
                            .addOnFailureListener(e -> {

                                FirebaseAuth.getInstance().signOut();

                                loginFailed(
                                        "회원정보를 불러오지 못했습니다."
                                );
                            });
                })
                .addOnFailureListener(e -> {

                    loginFailed(
                            "아이디 또는 비밀번호를 확인해주세요."
                    );
                });
    }

    /**
     * 로그인한 사용자의 가입 대기 상태를 먼저 확인한다.
     * 대기 신청이 없으면 기존 역할별 화면으로 이동한다.
     */
    void moveByRole(User user) {

        FirebaseUser firebaseUser =
                FirebaseAuth.getInstance().getCurrentUser();

        if (firebaseUser == null) {
            loginFailed("로그인 정보를 확인할 수 없습니다.");
            return;
        }

        String uid = firebaseUser.getUid();

        new PushTokenRepository(FirebaseFirestore.getInstance())
                .registerCurrentToken(uid)
                .addOnFailureListener(e ->
                        android.util.Log.e(
                                "LoginActivity",
                                "FCM 토큰 등록 실패",
                                e
                        )
                );

        if (UserRole.PARENT.name().equals(user.role)) {

            checkParentPendingRequest(uid, user);

        } else if (UserRole.TEACHER.name().equals(user.role)) {

            checkTeacherPendingRequest(user);

        } else {

            FirebaseAuth.getInstance().signOut();
            loginFailed("등록되지 않은 회원 유형입니다.");
        }
    }

    /**
     * 학부모의 원생 가입 승인 대기 여부 확인
     */
    private void checkParentPendingRequest(String uid, User user) {

        childRepository.getChildrenByGuardian(uid)
                .addOnSuccessListener(querySnapshot -> {

                    Child pendingChild = null;
                    String pendingChildId = null;

                    for (DocumentSnapshot document : querySnapshot.getDocuments()) {

                        Child child = document.toObject(Child.class);

                        if (child == null) {
                            continue;
                        }

                        if (child.status == ChildStatus.PENDING) {
                            pendingChild = child;
                            pendingChildId = document.getId();
                            break;
                        }
                    }

                    if (pendingChild != null) {

                        openParentWaiting(
                                pendingChildId,
                                pendingChild.kg_id,
                                pendingChild.class_id
                        );

                    } else {

                        continueMoveByRole(user);
                    }
                })
                .addOnFailureListener(e -> {

                    android.util.Log.e(
                            "LoginActivity",
                            "학부모 가입 대기 상태 조회 실패",
                            e
                    );

                    routingFailed("가입 상태를 확인하지 못했습니다. 다시 시도해주세요.");
                });
    }

    /**
     * 학부모 대기 화면에 필요한 원·반 정보를 조회한다.
     */
    private void openParentWaiting(
            String childId,
            String kgId,
            String classId
    ) {

        if (childId == null || childId.trim().isEmpty()) {
            routingFailed("원생 정보를 확인할 수 없습니다.");
            return;
        }

        if (kgId == null || kgId.trim().isEmpty()) {

            startParentWaiting(
                    childId,
                    null,
                    classId,
                    null,
                    null
            );
            return;
        }

        kindergartenRepository.getKindergarten(kgId)
                .addOnSuccessListener(kindergarten -> {

                    String centerName =
                            kindergarten != null ? kindergarten.name : null;

                    if (classId == null || classId.trim().isEmpty()) {

                        startParentWaiting(
                                childId,
                                kgId,
                                classId,
                                centerName,
                                null
                        );
                        return;
                    }

                    kindergartenRepository.getClass(kgId, classId)
                            .addOnSuccessListener(kindergartenClass -> {

                                String className =
                                        kindergartenClass != null
                                                ? kindergartenClass.name
                                                : null;

                                startParentWaiting(
                                        childId,
                                        kgId,
                                        classId,
                                        centerName,
                                        className
                                );
                            })
                            .addOnFailureListener(e -> {

                                android.util.Log.e(
                                        "LoginActivity",
                                        "반 정보 조회 실패",
                                        e
                                );

                                startParentWaiting(
                                        childId,
                                        kgId,
                                        classId,
                                        centerName,
                                        null
                                );
                            });
                })
                .addOnFailureListener(e -> {

                    android.util.Log.e(
                            "LoginActivity",
                            "원 정보 조회 실패",
                            e
                    );

                    startParentWaiting(
                            childId,
                            kgId,
                            classId,
                            null,
                            null
                    );
                });
    }

    /**
     * 학부모 가입 대기 화면으로 이동
     */
    private void startParentWaiting(
            String childId,
            String kgId,
            String classId,
            String centerName,
            String className
    ) {

        Intent intent = new Intent(
                LoginActivity.this,
                JoinCenterWaitingActivity.class
        );

        intent.putExtra("childId", childId);
        intent.putExtra("centerId", kgId);
        intent.putExtra("centerName", centerName);
        intent.putExtra("classId", classId);
        intent.putExtra("selectedClass", className);

        startActivity(intent);
        finish();
    }

    /**
     * 교사의 원 가입 승인 대기 여부 확인
     */
    private void checkTeacherPendingRequest(User user) {

        teacherEnrollmentRepository.getMyTeacherRequests()
                .addOnSuccessListener(requests -> {

                    String pendingKgId = null;

                    for (Map.Entry<String, TeacherRequest> entry
                            : requests.entrySet()) {

                        TeacherRequest request = entry.getValue();

                        if (request != null
                                && request.status == TEACHER_PENDING) {

                            pendingKgId = entry.getKey();
                            break;
                        }
                    }

                    if (pendingKgId != null) {

                        openTeacherWaiting(pendingKgId);

                    } else {

                        continueMoveByRole(user);
                    }
                })
                .addOnFailureListener(e -> {

                    android.util.Log.e(
                            "LoginActivity",
                            "교사 가입 대기 상태 조회 실패",
                            e
                    );

                    routingFailed("가입 상태를 확인하지 못했습니다. 다시 시도해주세요.");
                });
    }

    /**
     * 교사 대기 화면에 표시할 원 이름 조회
     */
    private void openTeacherWaiting(String kgId) {

        kindergartenRepository.getKindergarten(kgId)
                .addOnSuccessListener(kindergarten -> {

                    String centerName =
                            kindergarten != null ? kindergarten.name : null;

                    startTeacherWaiting(
                            kgId,
                            centerName
                    );
                })
                .addOnFailureListener(e -> {

                    android.util.Log.e(
                            "LoginActivity",
                            "교사 대기 원 정보 조회 실패",
                            e
                    );

                    // 원 이름 조회에 실패해도 원 ID가 있으면 대기 화면 진입 가능
                    startTeacherWaiting(kgId, null);
                });
    }

    /**
     * 교사 가입 대기 화면으로 이동
     */
    private void startTeacherWaiting(
            String kgId,
            String centerName
    ) {

        Intent intent = new Intent(
                LoginActivity.this,
                JoinCenterWaitingTActivity.class
        );

        intent.putExtra(
                JoinCenterWaitingTActivity.EXTRA_CENTER_ID,
                kgId
        );

        intent.putExtra(
                JoinCenterWaitingTActivity.EXTRA_CENTER_NAME,
                centerName
        );

        startActivity(intent);
        finish();
    }

    /**
     * 가입 대기 신청이 없을 때 기존 역할별 화면으로 이동
     */
    private void continueMoveByRole(User user) {

        String kgId = user.kg_id;

        boolean hasKindergarten =
                kgId != null && !kgId.trim().isEmpty();

        Intent intent;

        if (UserRole.PARENT.name().equals(user.role)) {

            if (hasKindergarten) {
                intent = new Intent(
                        LoginActivity.this,
                        MainActivity.class
                );
            } else {
                intent = new Intent(
                        LoginActivity.this,
                        JoinCenterActivity.class
                );
            }

        } else if (UserRole.TEACHER.name().equals(user.role)) {

            if (hasKindergarten) {
                intent = new Intent(
                        LoginActivity.this,
                        MainTeacherActivity.class
                );
            } else {
                intent = new Intent(
                        LoginActivity.this,
                        SelectRoleActivity.class
                );
            }

        } else {

            FirebaseAuth.getInstance().signOut();
            loginFailed("등록되지 않은 회원 유형입니다.");
            return;
        }

        startActivity(intent);
        finish();
    }

    /**
     * 가입 상태 조회 실패 시 로그인 화면에 머무른다.
     */
    private void routingFailed(String message) {

        btnLogin.setEnabled(true);

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    // 로그인 실패 처리: 입력창에 오류 표시
    void loginFailed(String message) {

        btnLogin.setEnabled(true);

        etPassword.setError(message);
    }
}
