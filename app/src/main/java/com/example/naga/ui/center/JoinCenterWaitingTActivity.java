package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

public class JoinCenterWaitingTActivity extends AppCompatActivity {

    public static final String EXTRA_CENTER_ID = "centerId";
    public static final String EXTRA_CENTER_NAME = "centerName";

    private static final int TEACHER_PENDING = 0;
    private static final int TEACHER_APPROVED = 1;
    private static final int TEACHER_REJECTED = 2;

    private TextView tvCenterName;
    private TextView tvRetryCode;

    private String centerId;
    private String centerName;
    private String uid;

    private FirebaseFirestore db;
    private KindergartenRepository kindergartenRepository;
    private ListenerRegistration requestStatusListener;

    private boolean hasNavigated = false;
    private Integer lastStatus = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_waiting_teacher);

        tvCenterName = findViewById(R.id.tv_center_name);
        tvRetryCode = findViewById(R.id.tv_retry_code);

        centerId = getIntent().getStringExtra(EXTRA_CENTER_ID);
        centerName = getIntent().getStringExtra(EXTRA_CENTER_NAME);

        if (centerId == null || centerId.trim().isEmpty()) {
            Toast.makeText(this, "원 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        FirebaseAuth auth = FirebaseAuth.getInstance();

        if (auth.getCurrentUser() == null) {
            Toast.makeText(this, "로그인 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        uid = auth.getCurrentUser().getUid();

        db = FirebaseFirestore.getInstance();
        kindergartenRepository = new KindergartenRepository();

        tvCenterName.setText("신청한 원을 불러오는 중...");

        loadCenterInfo();

        tvRetryCode.setOnClickListener(v -> finish());
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenTeacherApproval();
    }

    @Override
    protected void onStop() {
        removeRequestStatusListener();
        super.onStop();
    }

    // 신청한 원 이름 조회
    private void loadCenterInfo() {

        kindergartenRepository.getKindergarten(centerId)
                .addOnSuccessListener(kindergarten -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (kindergarten != null
                            && kindergarten.name != null
                            && !kindergarten.name.trim().isEmpty()) {

                        centerName = kindergarten.name;
                        tvCenterName.setText(centerName);

                    } else {
                        tvCenterName.setText("원 정보를 찾을 수 없습니다.");
                    }
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) return;

                    tvCenterName.setText("원 정보를 불러오지 못했습니다.");
                });
    }

    // 교사 가입 승인 상태 실시간 확인
    private void listenTeacherApproval() {

        if (hasNavigated || uid == null || db == null) {
            return;
        }

        removeRequestStatusListener();

        requestStatusListener = db.collection("kindergartens")
                .document(centerId)
                .collection("teacher_requests")
                .document(uid)
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (snapshot, error) -> {

                            if (isFinishing() || isDestroyed()
                                    || hasNavigated) {
                                return;
                            }

                            if (error != null) {
                                Toast.makeText(
                                        this,
                                        "가입 승인 상태를 확인하지 못했습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();
                                return;
                            }

                            if (snapshot == null || !snapshot.exists()) {
                                return;
                            }

                            // 캐시 데이터는 승인 상태 판단에 사용하지 않음
                            if (snapshot.getMetadata().isFromCache()) {
                                return;
                            }

                            Long statusValue = snapshot.getLong("status");

                            if (statusValue == null) {
                                return;
                            }

                            int status = statusValue.intValue();

                            if (lastStatus != null && lastStatus == status) {
                                return;
                            }

                            lastStatus = status;

                            if (status == TEACHER_PENDING) {
                                // 재신청 또는 승인 대기 상태
                                return;

                            } else if (status == TEACHER_APPROVED) {
                                moveToSuccess();

                            } else if (status == TEACHER_REJECTED) {
                                moveToRejected();
                            }
                        }
                );
    }

    private void removeRequestStatusListener() {

        if (requestStatusListener != null) {
            requestStatusListener.remove();
            requestStatusListener = null;
        }
    }

    // 가입 승인 화면으로 이동
    private void moveToSuccess() {

        if (hasNavigated) return;

        hasNavigated = true;
        removeRequestStatusListener();

        Intent intent = new Intent(
                JoinCenterWaitingTActivity.this,
                CenterJoinSuccessActivity.class
        );

        intent.putExtra(EXTRA_CENTER_ID, centerId);
        intent.putExtra(EXTRA_CENTER_NAME, centerName);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                        Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }

    // 가입 거절 화면으로 이동
    private void moveToRejected() {

        if (hasNavigated) return;

        hasNavigated = true;
        removeRequestStatusListener();

        Intent intent = new Intent(
                JoinCenterWaitingTActivity.this,
                CenterJoinRejectedActivity.class
        );

        intent.putExtra(
                CenterJoinRejectedActivity.EXTRA_IS_TEACHER,
                true
        );

        intent.putExtra(
                CenterJoinRejectedActivity.EXTRA_CENTER_ID,
                centerId
        );

        intent.putExtra(
                CenterJoinRejectedActivity.EXTRA_CENTER_NAME,
                centerName
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                        Intent.FLAG_ACTIVITY_NEW_TASK
        );

        startActivity(intent);
        finish();
    }
}
