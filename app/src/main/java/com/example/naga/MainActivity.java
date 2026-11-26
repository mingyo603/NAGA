package com.example.naga;

import android.os.Bundle;
import android.util.Log;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.data.noti.PushTokenRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.main),
                (v, insets) -> {
                    Insets systemBars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );

                    v.setPadding(
                            systemBars.left,
                            systemBars.top,
                            systemBars.right,
                            systemBars.bottom
                    );

                    return insets;
                }
        );

        registerPushTokenIfLoggedIn();
    }

    // 앱 시작 시 이미 로그인한 사용자라면 FCM 토큰 등록
    private void registerPushTokenIfLoggedIn() {
        FirebaseUser currentUser =
                FirebaseAuth.getInstance().getCurrentUser();

        if (currentUser == null) {
            return;
        }

        String uid = currentUser.getUid();

        PushTokenRepository pushTokenRepository =
                new PushTokenRepository(
                        FirebaseFirestore.getInstance()
                );

        pushTokenRepository.registerCurrentToken(uid)
                .addOnFailureListener(e ->
                        Log.w(TAG, "FCM 토큰 등록 실패", e)
                );
    }
}