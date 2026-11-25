package com.example.naga.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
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

import com.example.naga.ui.center.JoinCenterActivity;
import com.example.naga.ui.teacher.SelectRoleActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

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

        // 이메일 입력
        etId.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        );

        // 로그인
        btnLogin.setOnClickListener(v -> login());

        // 아이디 찾기
        findViewById(R.id.tvFindId).setOnClickListener(v -> {

            Intent intent = new Intent(
                    LoginActivity.this,
                    FindIdActivity.class
            );

            startActivity(intent);
        });

        // 비밀번호 찾기
        findViewById(R.id.tvFindPassword).setOnClickListener(v -> {

            Intent intent = new Intent(
                    LoginActivity.this,
                    FindPWDActivity.class
            );

            startActivity(intent);
        });

        // 회원가입
        tvSignUp.setOnClickListener(v -> {

            Intent intent = new Intent(
                    LoginActivity.this,
                    SignupActivity.class
            );

            startActivity(intent);
        });

        // 비밀번호 표시 / 숨기기
        btnShowPassword.setOnClickListener(v -> {

            if (PasswordVisible) {

                // 비밀번호 숨기기
                etPassword.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(R.drawable.ic_eye_off);

                PasswordVisible = false;

            } else {

                // 비밀번호 보이기
                etPassword.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );

                btnShowPassword.setImageResource(R.drawable.ic_eye);

                PasswordVisible = true;
            }

            etPassword.setSelection(etPassword.length());
        });
    }

    // Firebase 실제 로그인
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
                            FirebaseAuth.getInstance().getCurrentUser();

                    if (firebaseUser == null) {
                        loginFailed("로그인 정보를 확인할 수 없습니다.");
                        return;
                    }

                    String uid = firebaseUser.getUid();

                    // Firestore에서 사용자 정보 조회
                    userRepository.getUser(uid)
                            .addOnSuccessListener(user -> {

                                if (user == null || user.role == null) {

                                    FirebaseAuth.getInstance().signOut();

                                    loginFailed(
                                            "회원정보를 확인할 수 없습니다."
                                    );
                                    return;
                                }

                                moveByRole(user.role);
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

    // 사용자 역할에 따라 화면 이동
    void moveByRole(String role) {

        if (UserRole.PARENT.name().equals(role)) {

            Intent intent = new Intent(
                    LoginActivity.this,
                    JoinCenterActivity.class
            );

            startActivity(intent);
            finish();

        } else if (UserRole.TEACHER.name().equals(role)) {

            Intent intent = new Intent(
                    LoginActivity.this,
                    SelectRoleActivity.class
            );

            startActivity(intent);
            finish();

        } else {

            FirebaseAuth.getInstance().signOut();

            loginFailed(
                    "등록되지 않은 회원 유형입니다."
            );
        }
    }

    // 로그인 실패 처리
    void loginFailed(String message) {

        btnLogin.setEnabled(true);

        etPassword.setError(message);

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }
}
