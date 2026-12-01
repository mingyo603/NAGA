package com.example.naga.ui.center;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.MainActivity;
import com.example.naga.R;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.UserRole;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.ui.teacher.MainTeacherActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class CenterJoinSuccessActivity extends AppCompatActivity {

    private TextView tvCenterName;
    private View btnConfirm;

    private FirebaseAuth firebaseAuth;
    private FirebaseFirestore db;

    private KindergartenRepository kindergartenRepository;

    private String centerId;
    private String centerName;
    private String userRole;

    private boolean isProcessing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.request_accepted);

        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        kindergartenRepository = new KindergartenRepository();

        tvCenterName = findViewById(R.id.tv_center_name);
        btnConfirm = findViewById(R.id.btn_confirm);

        tvCenterName.setText("유치원 정보를 불러오는 중...");

        btnConfirm.setOnClickListener(v -> handleConfirm());

        loadJoinedKindergarten();
    }

    // 가입 완료된 유치원 정보 조회
    private void loadJoinedKindergarten() {

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            showError("로그인이 필요합니다.");
            return;
        }

        String uid = currentUser.getUid();

        db.collection(FirestorePaths.USERS)
                .document(uid)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!snapshot.exists()) {
                        showError("사용자 정보를 찾을 수 없습니다.");
                        return;
                    }

                    userRole = snapshot.getString("role");

                    String kgId = snapshot.getString("kg_id");

                    if (kgId == null || kgId.trim().isEmpty()) {
                        showError("가입된 유치원 정보를 찾을 수 없습니다.");
                        return;
                    }

                    centerId = kgId;

                    // 실제 가입된 유치원 정보 조회
                    kindergartenRepository.getKindergarten(kgId)
                            .addOnSuccessListener(kindergarten -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                if (kindergarten == null
                                        || kindergarten.name == null
                                        || kindergarten.name.trim().isEmpty()) {

                                    showError("유치원 이름을 확인할 수 없습니다.");
                                    return;
                                }

                                centerName = kindergarten.name;

                                // Firestore에서 가져온 유치원 이름 표시
                                tvCenterName.setText(centerName);

                                btnConfirm.setEnabled(true);
                            })
                            .addOnFailureListener(e -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                showError(
                                        "유치원 정보를 불러오지 못했습니다."
                                );
                            });
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    showError("사용자 정보를 불러오지 못했습니다.");
                });
    }

    // 확인 버튼
    private void handleConfirm() {

        if (isProcessing) {
            return;
        }

        if (centerId == null || centerName == null) {
            Toast.makeText(
                    this,
                    "유치원 정보를 불러오는 중입니다.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        isProcessing = true;
        btnConfirm.setEnabled(false);

        if (UserRole.PARENT.name().equals(userRole)) {

            moveToParentMain();

        } else if (UserRole.TEACHER.name().equals(userRole)) {

            moveToTeacherMain();

        } else {

            showError("사용자 역할을 확인할 수 없습니다.");
        }
    }

    // 학부모 메인 화면 이동
    private void moveToParentMain() {

        Intent intent = new Intent(
                CenterJoinSuccessActivity.this,
                MainActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }

    // 교사 메인 화면 이동
    private void moveToTeacherMain() {

        Intent intent = new Intent(
                CenterJoinSuccessActivity.this,
                MainTeacherActivity.class
        );

        intent.putExtra("centerId", centerId);
        intent.putExtra("centerName", centerName);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }

    // 오류 표시
    private void showError(String message) {

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
        ).show();

        resetProcessing();
    }

    // 처리 상태 초기화
    private void resetProcessing() {

        isProcessing = false;

        if (btnConfirm != null) {
            btnConfirm.setEnabled(true);
        }
    }
}
