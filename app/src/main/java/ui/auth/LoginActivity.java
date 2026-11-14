package ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;

public class LoginActivity extends AppCompatActivity {

    private TextView tvSignUp;
    private EditText etPassword;
    private ImageView btnShowPassword;

    //기본 비밀번호 안 보이게
    private boolean PasswordVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login);

        tvSignUp = findViewById(R.id.tvSignUp);

        tvSignUp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 회원가입 화면으로 이동
                Intent intent = new Intent(LoginActivity.this, SignupActivity.class);
                startActivity(intent);
            }
        });

        etPassword = findViewById(R.id.etPassword);
        btnShowPassword = findViewById(R.id.btnShowPassword);

        btnShowPassword.setOnClickListener(v->{
            if (PasswordVisible) {
                etPassword.setTransformationMethod(
                        PasswordTransformationMethod.getInstance()
                );
                PasswordVisible = false;
            } else{
                etPassword.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance()
                );
                PasswordVisible = true;
            }
        });
    }
}