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
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.noti.PushTokenRepository;

import com.example.naga.ui.center.JoinCenterActivity;
import com.example.naga.ui.teacher.SelectRoleActivity;
import com.example.naga.ui.teacher.MainTeacherActivity;
import com.example.naga.MainActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class LoginActivity extends AppCompatActivity {

    TextView tvSignUp;
    EditText etId;
    EditText etPassword;
    ImageView btnShowPassword;
    Button btnLogin;

    boolean PasswordVisible = false;

    AuthRepository authRepository;
    UserRepository userRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login);

        authRepository = new AuthRepository();
        userRepository = new UserRepository();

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

    void moveByRole(User user) {

        FirebaseUser firebaseUser =
                FirebaseAuth.getInstance().getCurrentUser();

        if (firebaseUser != null) {

            new PushTokenRepository(FirebaseFirestore.getInstance())
                    .registerCurrentToken(firebaseUser.getUid())
                    .addOnFailureListener(e ->
                            android.util.Log.e(
                                    "LoginActivity",
                                    "FCM 토큰 등록 실패",
                                    e
                            )
                    );
        }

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

    // 로그인 실패 처리: Toast 없이 입력창에만 오류 표시
    void loginFailed(String message) {

        btnLogin.setEnabled(true);

        etPassword.setError(message);
    }
}
