package com.example.naga.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.content.pm.ApplicationInfo;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.ui.center.JoinCenterActivity;
import com.example.naga.ui.teacher.MainTeacherActivity;
import com.example.naga.ui.teacher.SelectRoleActivity;

public class LoginActivity extends AppCompatActivity {

    TextView tvSignUp;
    EditText etPassword;
    ImageView btnShowPassword;
    boolean PasswordVisible = false;

    // 테스트용
    EditText etId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login);

        tvSignUp = findViewById(R.id.tvSignUp);
        etPassword = findViewById(R.id.etPassword);

        // ===== 테스트 로그인 시작 =====
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {

            etId = findViewById(R.id.etId);

            etId.setInputType(
                    android.text.InputType.TYPE_CLASS_TEXT |
                            android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            );

            findViewById(R.id.btnLogin).setOnClickListener(v -> {

                String id = etId.getText().toString().trim();
                String pw = etPassword.getText().toString();

                // 학부모 계정
                if (id.equals("p") && pw.equals("1")) {

                    startActivity(new Intent(
                            LoginActivity.this,
                            JoinCenterActivity.class
                    ));

                    // 교사 계정
                } else if (id.equals("t") && pw.equals("1")) {

                    startActivity(new Intent(
                            LoginActivity.this,
                            SelectRoleActivity.class
                    ));

                    // 교사 메인 계정
                } else if (id.equals("m") && pw.equals("1")) {

                    startActivity(new Intent(
                            LoginActivity.this,
                            MainTeacherActivity.class
                    ));

                } else {
                    // 로그인 실패
                    etPassword.setError("아이디 또는 비밀번호를 확인해주세요.");
                }
            });
        }
        // ===== 테스트 로그인 끝 =====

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
        btnShowPassword = findViewById(R.id.btnShowPassword);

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
}
