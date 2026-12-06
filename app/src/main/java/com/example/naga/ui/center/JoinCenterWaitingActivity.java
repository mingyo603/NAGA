package com.example.naga.ui.center;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildStatus;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class JoinCenterWaitingActivity extends AppCompatActivity {

    private TextView tvCenterName;
    private TextView tvClassName;
    private TextView tvChildInfo;
    private TextView tvRetryCode;

    private String centerId = "";
    private String centerName = "";
    private String classId = "";
    private String selectedClass = "";
    private String childId = "";

    private ChildRepository childRepository;
    private KindergartenRepository kindergartenRepository;

    private FirebaseFirestore db;
    private ListenerRegistration childStatusListener;

    private boolean hasNavigated = false;
    private Integer lastStatus = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.center_join_waiting);

        childRepository = new ChildRepository();
        kindergartenRepository = new KindergartenRepository();
        db = FirebaseFirestore.getInstance();

        tvCenterName = findViewById(R.id.tv_center_name);
        tvClassName = findViewById(R.id.tv_class_name);
        tvChildInfo = findViewById(R.id.tv_child_info);
        tvRetryCode = findViewById(R.id.tv_retry_code);

        // 이전 화면에서 전달받은 값
        centerName = getIntent().getStringExtra("centerName");
        selectedClass = getIntent().getStringExtra("selectedClass");
        centerId = getIntent().getStringExtra("centerId");
        classId = getIntent().getStringExtra("classId");
        childId = getIntent().getStringExtra("childId");

        // 전달받은 원 이름 먼저 표시
        if (centerName != null && !centerName.trim().isEmpty()) {
            tvCenterName.setText(centerName);
        } else {
            tvCenterName.setText("신청한 원을 불러오는 중...");
        }

        // 전달받은 반 이름 먼저 표시
        if (selectedClass != null && !selectedClass.trim().isEmpty()) {
            tvClassName.setText(selectedClass);
        } else {
            tvClassName.setText("신청한 반을 불러오는 중...");
        }

        loadChildInfo();

        tvRetryCode.setOnClickListener(v -> retryCenterCode());
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenChildApproval();
    }

    @Override
    protected void onStop() {
        removeChildStatusListener();
        super.onStop();
    }

    // 원생 승인 상태 실시간 확인
    private void listenChildApproval() {

        if (hasNavigated) return;

        if (childId == null || childId.trim().isEmpty()) {
            return;
        }

        removeChildStatusListener();

        childStatusListener = db.collection(FirestorePaths.CHILDREN)
                .document(childId)
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (snapshot, error) -> {

                            if (isFinishing() || isDestroyed() || hasNavigated) {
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

                            // 서버와 동기화되지 않은 캐시 데이터는 무시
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

                            if (status == ChildStatus.APPROVED) {
                                moveToSuccess();

                            } else if (status == ChildStatus.REJECTED) {
                                moveToRejected();
                            }

                            // 승인 대기 상태라면 현재 화면 유지
                        }
                );
    }

    private void removeChildStatusListener() {

        if (childStatusListener != null) {
            childStatusListener.remove();
            childStatusListener = null;
        }
    }

    // 승인 완료 화면으로 이동
    private void moveToSuccess() {

        if (hasNavigated) return;

        hasNavigated = true;
        removeChildStatusListener();

        Intent intent = new Intent(
                JoinCenterWaitingActivity.this,
                CenterJoinSuccessActivity.class
        );

        intent.putExtra("centerId", centerId);
        intent.putExtra("centerName", centerName);
        intent.putExtra("classId", classId);
        intent.putExtra("selectedClass", selectedClass);
        intent.putExtra("childId", childId);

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
        removeChildStatusListener();

        Intent intent = new Intent(
                JoinCenterWaitingActivity.this,
                CenterJoinRejectedActivity.class
        );

        intent.putExtra(
                CenterJoinRejectedActivity.EXTRA_IS_TEACHER,
                false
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

    // 아이 정보 및 신청한 원, 반 정보 조회
    private void loadChildInfo() {

        if (childId == null || childId.trim().isEmpty()) {

            tvChildInfo.setText("아이 정보를 찾을 수 없습니다.");

            Toast.makeText(
                    this,
                    "아이 ID가 전달되지 않았습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        tvChildInfo.setText("아이 정보를 불러오는 중...");

        childRepository.getChild(childId)
                .addOnSuccessListener(child -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (child == null) {
                        showChildInfoError("아이 정보를 찾을 수 없습니다.");
                        return;
                    }

                    // 원생 문서의 원 ID를 우선 사용
                    if (child.kg_id != null
                            && !child.kg_id.trim().isEmpty()) {

                        centerId = child.kg_id.trim();
                    }

                    // 원생 문서의 반 ID를 우선 사용
                    if (child.class_id != null
                            && !child.class_id.trim().isEmpty()) {

                        classId = child.class_id.trim();
                    }

                    // 유치원 정보 조회
                    if (centerId != null
                            && !centerId.trim().isEmpty()) {

                        loadCenterInfo(centerId);

                    } else if (centerName == null
                            || centerName.trim().isEmpty()) {

                        tvCenterName.setText("원 정보를 찾을 수 없습니다.");

                    } else {
                        tvCenterName.setText(centerName);
                    }

                    // 반 정보 조회
                    if (classId != null
                            && !classId.trim().isEmpty()
                            && centerId != null
                            && !centerId.trim().isEmpty()) {

                        loadClassInfo(centerId, classId);

                    } else if (selectedClass == null
                            || selectedClass.trim().isEmpty()) {

                        tvClassName.setText("반 정보를 찾을 수 없습니다.");

                    } else {
                        tvClassName.setText(selectedClass);
                    }

                    // 아이 이름과 생년월일 확인
                    if (child.name == null
                            || child.name.trim().isEmpty()
                            || child.birth_date == null
                            || child.birth_date.trim().isEmpty()) {

                        showChildInfoError("아이 정보가 올바르지 않습니다.");
                        return;
                    }

                    String childName = child.name.trim();
                    String childBirth = child.birth_date.trim();

                    int age = calculateAge(childBirth);

                    if (age < 0) {
                        showChildInfoError("생년월일을 확인할 수 없습니다.");
                        return;
                    }

                    tvChildInfo.setText(
                            childName + " (만 " + age + "세)"
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) return;

                    showChildInfoError("아이 정보를 불러오지 못했습니다.");
                });
    }

    // 신청한 원 이름 조회
    private void loadCenterInfo(String kgId) {

        if (kgId == null || kgId.trim().isEmpty()) {
            return;
        }

        kindergartenRepository.getKindergarten(kgId)
                .addOnSuccessListener(kindergarten -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (kindergarten != null
                            && kindergarten.name != null
                            && !kindergarten.name.trim().isEmpty()) {

                        centerName = kindergarten.name.trim();
                        tvCenterName.setText(centerName);

                    } else if (centerName == null
                            || centerName.trim().isEmpty()) {

                        tvCenterName.setText("원 정보를 찾을 수 없습니다.");
                    }
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (centerName == null
                            || centerName.trim().isEmpty()) {

                        tvCenterName.setText("원 정보를 불러오지 못했습니다.");
                    }
                });
    }

    // 신청한 반 이름 조회
    private void loadClassInfo(String kgId, String classId) {

        if (kgId == null || kgId.trim().isEmpty()
                || classId == null || classId.trim().isEmpty()) {
            return;
        }

        kindergartenRepository.getClass(kgId, classId)
                .addOnSuccessListener(kindergartenClass -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (kindergartenClass != null
                            && kindergartenClass.name != null
                            && !kindergartenClass.name.trim().isEmpty()) {

                        selectedClass = kindergartenClass.name.trim();
                        tvClassName.setText(selectedClass);

                    } else if (selectedClass == null
                            || selectedClass.trim().isEmpty()) {

                        tvClassName.setText("반 정보를 찾을 수 없습니다.");
                    }
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (selectedClass == null
                            || selectedClass.trim().isEmpty()) {

                        tvClassName.setText("반 정보를 불러오지 못했습니다.");
                    }
                });
    }

    private void showChildInfoError(String message) {

        tvChildInfo.setText(message);

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    // 원 코드 다시 입력
    private void retryCenterCode() {

        Intent intent = new Intent(
                JoinCenterWaitingActivity.this,
                JoinCenterActivity.class
        );

        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);

        startActivity(intent);
        finish();
    }

    // 만 나이 계산
    private int calculateAge(String birthDate) {

        SimpleDateFormat dateFormat =
                new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);

        dateFormat.setLenient(false);

        try {

            Date birth = dateFormat.parse(birthDate);

            if (birth == null) return -1;

            Calendar birthCalendar = Calendar.getInstance();
            birthCalendar.setTime(birth);

            Calendar today = Calendar.getInstance();

            int age = today.get(Calendar.YEAR)
                    - birthCalendar.get(Calendar.YEAR);

            int currentMonth = today.get(Calendar.MONTH);
            int birthMonth = birthCalendar.get(Calendar.MONTH);

            if (currentMonth < birthMonth
                    || (currentMonth == birthMonth
                    && today.get(Calendar.DAY_OF_MONTH)
                    < birthCalendar.get(Calendar.DAY_OF_MONTH))) {

                age--;
            }

            return Math.max(age, 0);

        } catch (ParseException e) {
            return -1;
        }
    }
}
