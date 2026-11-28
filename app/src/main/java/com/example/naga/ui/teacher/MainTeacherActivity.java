package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.User;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class MainTeacherActivity extends AppCompatActivity {

    TextView tvTotalPickupCount;
    TextView tvCompletedCount;
    TextView tvWaitingCount;
    TextView tvEmptyPickup;
    TextView tvNewRequestCount;
    TextView tvCenterClassInfo;
    TextView tvRequestIcon;

    LinearLayout layoutPickupList;
    MaterialCardView cardNewRequest;

    private final ArrayList<PickupItem> pickupList = new ArrayList<>();

    private FirebaseFirestore db;
    private PickupRepository pickupRepository;

    private ListenerRegistration pickupListener;

    private String teacherUid;
    private String kindergartenId;
    private String classId;

    private boolean activityActive = false;
    private int pickupLoadVersion = 0;

    private final Map<String, Child> childCache = new HashMap<>();

    // 실제 가입 요청 조회 기능 연결 전까지는 0건
    private int newJoinRequestCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main_teacher);

        TeacherBottomNavHelper.setup(
                this,
                TeacherBottomNavHelper.HOME
        );

        tvTotalPickupCount = findViewById(R.id.tv_total_pickup_count);
        tvCompletedCount = findViewById(R.id.tv_completed_count);
        tvWaitingCount = findViewById(R.id.tv_waiting_count);
        tvEmptyPickup = findViewById(R.id.tv_empty_pickup);
        tvNewRequestCount = findViewById(R.id.tv_new_request_count);
        tvCenterClassInfo = findViewById(R.id.tv_center_class_info);
        tvRequestIcon = findViewById(R.id.tv_request_icon);

        layoutPickupList = findViewById(R.id.layout_pickup_list);
        cardNewRequest = findViewById(R.id.card_new_request);

        // Firebase 초기화
        db = FirebaseFirestore.getInstance();

        FirestoreNotificationSender sender =
                new FirestoreNotificationSender(db);

        pickupRepository = new PickupRepository(db, sender);

        // 원 / 반 배지 배경
        GradientDrawable badge = new GradientDrawable();
        badge.setColor(Color.parseColor("#E8F5E9"));
        badge.setCornerRadius(dp(30));
        tvCenterClassInfo.setBackground(badge);

        // 가입 요청 아이콘 배경
        GradientDrawable requestIconBg = new GradientDrawable();
        requestIconBg.setColor(Color.WHITE);
        requestIconBg.setCornerRadius(dp(50));
        tvRequestIcon.setBackground(requestIconBg);

        // 새 가입 요청 카드 클릭
        cardNewRequest.setOnClickListener(v -> openJoinRequest());

        updateNewRequestCount();

        // 초기 요약 숫자
        updateSummary();
    }

    @Override
    protected void onStart() {
        super.onStart();

        activityActive = true;

        // 화면에 다시 진입할 때 실시간 데이터 구독
        loadTeacherClass();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadTeacherName();
    }

    @Override
    protected void onStop() {
        super.onStop();

        activityActive = false;

        if (pickupListener != null) {
            pickupListener.remove();
            pickupListener = null;
        }
    }

    // 마이페이지와 동일한 교사 이름 사용
    void loadTeacherName() {

        String teacherName = getSharedPreferences(
                "teacher_profile",
                MODE_PRIVATE
        ).getString("name", "김민지");

        if (teacherName == null || teacherName.trim().isEmpty()) {
            teacherName = "김민지";
        }

        TextView tvTeacherName = findViewById(R.id.tv_teacher_name);

        if (tvTeacherName != null) {
            tvTeacherName.setText(teacherName);
        }
    }

    // 로그인한 교사의 원 / 담당 반 조회
    private void loadTeacherClass() {

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            showToast("로그인 정보를 확인할 수 없어요.");
            return;
        }

        teacherUid = FirebaseAuth.getInstance()
                .getCurrentUser()
                .getUid();

        db.collection("users")
                .document(teacherUid)
                .get()
                .addOnSuccessListener(userSnapshot -> {

                    if (!activityActive || isFinishing()) return;

                    User user = userSnapshot.toObject(User.class);

                    if (user == null || user.kg_id == null
                            || user.kg_id.trim().isEmpty()) {

                        showToast("소속 기관 정보를 찾을 수 없어요.");
                        showEmptyPickup();
                        return;
                    }

                    kindergartenId = user.kg_id;

                    findTeacherClass();
                })
                .addOnFailureListener(e -> {

                    if (!activityActive) return;

                    showToast("교사 정보를 불러오지 못했어요.");
                    showEmptyPickup();
                });
    }

    // 교사의 UID와 일치하는 담당 반 조회
    private void findTeacherClass() {

        db.collection("kindergartens")
                .document(kindergartenId)
                .collection("classes")
                .whereEqualTo("teacher_id", teacherUid)
                .limit(1)
                .get()
                .addOnSuccessListener(classSnapshots -> {

                    if (!activityActive || isFinishing()) return;

                    if (classSnapshots.isEmpty()) {

                        tvCenterClassInfo.setText("담당 반 없음");
                        showEmptyPickup();

                        showToast("담당 반 정보를 찾을 수 없어요.");
                        return;
                    }

                    KindergartenClass kindergartenClass =
                            classSnapshots.getDocuments()
                                    .get(0)
                                    .toObject(KindergartenClass.class);

                    if (kindergartenClass == null) {
                        showEmptyPickup();
                        return;
                    }

                    classId = kindergartenClass.class_id;

                    if (classId == null || classId.isEmpty()) {
                        classId = classSnapshots.getDocuments()
                                .get(0)
                                .getId();
                    }

                    // 기존 원 / 반 배지에 반 이름 표시
                    tvCenterClassInfo.setText(
                            kindergartenClass.name != null
                                    ? kindergartenClass.name
                                    : "담당 반"
                    );

                    listenTodayPickups();
                })
                .addOnFailureListener(e -> {

                    if (!activityActive) return;

                    showToast("담당 반 정보를 불러오지 못했어요.");
                    showEmptyPickup();
                });
    }

    // 오늘 하원 명단 실시간 구독
    private void listenTodayPickups() {

        if (pickupListener != null) {
            pickupListener.remove();
            pickupListener = null;
        }

        pickupListener = pickupRepository.listenClassPickups(
                kindergartenId,
                classId,
                new PickupRepository.Listener<List<DailyPickup>>() {

                    @Override
                    public void onChanged(List<DailyPickup> pickups) {

                        if (!activityActive || isFinishing()) return;

                        loadPickupItems(pickups);
                    }

                    @Override
                    public void onError(Exception e) {

                        if (!activityActive) return;

                        showToast("하원 명단을 불러오지 못했어요.");
                    }
                }
        );
    }

    // 하원 문서에서 원아 정보까지 조회
    private void loadPickupItems(List<DailyPickup> pickups) {

        final int version = ++pickupLoadVersion;

        pickupList.clear();

        if (pickups == null || pickups.isEmpty()) {
            setupPickupList();
            updateSummary();
            return;
        }

        List<DailyPickup> sortedPickups = new ArrayList<>(pickups);

        // 예정 시간이 빠른 순서로 정렬
        Collections.sort(sortedPickups, (a, b) -> {

            if (a.scheduled_time == null) return 1;
            if (b.scheduled_time == null) return -1;

            return a.scheduled_time.compareTo(b.scheduled_time);
        });

        final int[] completedCount = {0};
        final int total = sortedPickups.size();

        for (DailyPickup pickup : sortedPickups) {

            if (pickup.child_id == null || pickup.child_id.isEmpty()) {

                addPickupItem(
                        pickup,
                        null,
                        version,
                        completedCount,
                        total
                );

                continue;
            }

            Child cachedChild = childCache.get(pickup.child_id);

            if (cachedChild != null) {

                addPickupItem(
                        pickup,
                        cachedChild,
                        version,
                        completedCount,
                        total
                );

            } else {

                db.collection("children")
                        .document(pickup.child_id)
                        .get()
                        .addOnSuccessListener(childSnapshot -> {

                            if (!activityActive || version != pickupLoadVersion) {
                                return;
                            }

                            Child child = childSnapshot.toObject(Child.class);

                            if (child != null) {
                                childCache.put(pickup.child_id, child);
                            }

                            addPickupItem(
                                    pickup,
                                    child,
                                    version,
                                    completedCount,
                                    total
                            );
                        })
                        .addOnFailureListener(e -> {

                            if (!activityActive || version != pickupLoadVersion) {
                                return;
                            }

                            addPickupItem(
                                    pickup,
                                    null,
                                    version,
                                    completedCount,
                                    total
                            );
                        });
            }
        }
    }

    // 원아 조회가 끝난 하원 항목 추가
    private void addPickupItem(
            DailyPickup pickup,
            Child child,
            int version,
            int[] completedCount,
            int total
    ) {

        if (!activityActive || version != pickupLoadVersion) {
            return;
        }

        String childName = "원아 정보 없음";
        String guardianInfo = "보호자 정보 없음";

        if (child != null) {

            if (child.name != null && !child.name.trim().isEmpty()) {
                childName = child.name;
            }

            guardianInfo = getGuardianInfo(child, pickup.guardian_id);
        }

        String[] timeInfo = formatPickupTime(pickup);

        PickupItem item = new PickupItem(
                pickup.pickup_id,
                timeInfo[0],
                timeInfo[1],
                childName,
                guardianInfo,
                pickup.status
        );

        pickupList.add(item);

        completedCount[0]++;

        if (completedCount[0] == total) {

            // 시간순 정렬 유지
            setupPickupList();
            updateSummary();
        }
    }

    // 보호자 관계 표시
    private String getGuardianInfo(Child child, String guardianId) {

        if (child.guardians == null
                || guardianId == null
                || guardianId.isEmpty()) {

            return "보호자 정보 없음";
        }

        ChildGuardian guardian = child.guardians.get(guardianId);

        if (guardian == null
                || guardian.relation == null
                || guardian.relation.trim().isEmpty()) {

            return "보호자 하원";
        }

        return guardian.relation + " 하원";
    }

    // 하원 예정 시간 표시
    private String[] formatPickupTime(DailyPickup pickup) {

        if (pickup.scheduled_time == null) {
            return new String[]{"", "미정"};
        }

        Date date = pickup.scheduled_time.toDate();

        SimpleDateFormat periodFormat =
                new SimpleDateFormat("a", Locale.KOREA);

        SimpleDateFormat timeFormat =
                new SimpleDateFormat("h:mm", Locale.KOREA);

        periodFormat.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        timeFormat.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));

        return new String[]{
                periodFormat.format(date),
                timeFormat.format(date)
        };
    }

    // 가입 요청 화면 열기
    void openJoinRequest() {

        Intent intent = new Intent(
                MainTeacherActivity.this,
                JoinRequestActivity.class
        );

        startActivity(intent);
    }

    // 새 가입 요청 숫자
    void updateNewRequestCount() {

        tvNewRequestCount.setText(
                "새 가입 요청 " + newJoinRequestCount + "건"
        );
    }

    // 하원 목록 생성
    void setupPickupList() {

        layoutPickupList.removeAllViews();

        if (pickupList.isEmpty()) {

            tvEmptyPickup.setVisibility(View.VISIBLE);
            return;
        }

        tvEmptyPickup.setVisibility(View.GONE);

        for (int i = 0; i < pickupList.size(); i++) {

            PickupItem item = pickupList.get(i);

            // 한 줄 전체
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(11), dp(10), dp(11));

            // 시간 영역
            LinearLayout timeLayout = new LinearLayout(this);
            timeLayout.setOrientation(LinearLayout.VERTICAL);
            timeLayout.setGravity(Gravity.CENTER);

            LinearLayout.LayoutParams timeParams =
                    new LinearLayout.LayoutParams(
                            dp(56),
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            timeLayout.setLayoutParams(timeParams);

            TextView tvPeriod = new TextView(this);
            tvPeriod.setText(item.period);
            tvPeriod.setTextColor(Color.parseColor("#999999"));
            tvPeriod.setTextSize(11);
            tvPeriod.setGravity(Gravity.CENTER);

            TextView tvTime = new TextView(this);
            tvTime.setText(item.time);
            tvTime.setTextColor(Color.parseColor("#212121"));
            tvTime.setTextSize(18);
            tvTime.setTypeface(null, Typeface.BOLD);
            tvTime.setGravity(Gravity.CENTER);

            timeLayout.addView(tvPeriod);
            timeLayout.addView(tvTime);

            row.addView(timeLayout);

            // 원아 이름 및 보호자 정보
            LinearLayout infoLayout = new LinearLayout(this);
            infoLayout.setOrientation(LinearLayout.VERTICAL);
            infoLayout.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout.LayoutParams infoParams =
                    new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1
                    );

            infoParams.leftMargin = dp(8);
            infoLayout.setLayoutParams(infoParams);

            TextView tvName = new TextView(this);
            tvName.setText(item.childName);
            tvName.setTextColor(Color.parseColor("#292929"));
            tvName.setTextSize(16);
            tvName.setTypeface(null, Typeface.BOLD);

            TextView tvGuardian = new TextView(this);
            tvGuardian.setText(item.guardianInfo);
            tvGuardian.setTextColor(Color.parseColor("#999999"));
            tvGuardian.setTextSize(12);

            LinearLayout.LayoutParams guardianParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            guardianParams.topMargin = dp(3);
            tvGuardian.setLayoutParams(guardianParams);

            infoLayout.addView(tvName);
            infoLayout.addView(tvGuardian);

            row.addView(infoLayout);

            // 인계 버튼
            MaterialButton btnHandover = new MaterialButton(this);

            boolean completed = item.isCompleted();
            boolean absent = item.status == PickupStatus.ABSENT;

            if (completed) {
                btnHandover.setText("인계완료");
            } else if (absent) {
                btnHandover.setText("결석");
            } else {
                btnHandover.setText("인계확인");
            }

            btnHandover.setTextSize(13);
            btnHandover.setTypeface(null, Typeface.BOLD);
            btnHandover.setAllCaps(false);
            btnHandover.setCornerRadius(dp(12));
            btnHandover.setElevation(0);
            btnHandover.setInsetTop(0);
            btnHandover.setInsetBottom(0);
            btnHandover.setMinHeight(0);
            btnHandover.setMinimumHeight(0);
            btnHandover.setPadding(dp(3), 0, dp(3), 0);

            setHandoverButtonStyle(btnHandover, completed);

            if (absent) {
                btnHandover.setBackgroundTintList(
                        ColorStateList.valueOf(
                                Color.parseColor("#EEEEEE")
                        )
                );

                btnHandover.setTextColor(
                        Color.parseColor("#999999")
                );
            }

            LinearLayout.LayoutParams buttonParams =
                    new LinearLayout.LayoutParams(dp(78), dp(32));

            buttonParams.leftMargin = dp(4);
            btnHandover.setLayoutParams(buttonParams);

            boolean canHandover = item.canHandover();

            btnHandover.setEnabled(canHandover);

            // 인계 확인 버튼 클릭
            btnHandover.setOnClickListener(v -> {

                if (item.canHandover()) {
                    showHandoverConfirmDialog(item, btnHandover);
                }
            });

            row.addView(btnHandover);

            layoutPickupList.addView(row);

            // 항목 사이 구분선
            if (i < pickupList.size() - 1) {

                View divider = new View(this);

                divider.setBackgroundColor(
                        Color.parseColor("#F1E9DD")
                );

                LinearLayout.LayoutParams dividerParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(1)
                        );

                divider.setLayoutParams(dividerParams);

                layoutPickupList.addView(divider);
            }
        }
    }

    // 인계 확인 다이얼로그
    void showHandoverConfirmDialog(
            PickupItem item,
            MaterialButton button
    ) {

        new AlertDialog.Builder(this)
                .setTitle("인계 확인")
                .setMessage(
                        item.childName
                                + " 아동을 보호자에게 안전하게 인계하셨나요?\n\n"
                                + "인계 완료 후에는 상태를 되돌릴 수 없습니다."
                )
                .setNegativeButton("취소", (dialog, which) -> {
                    dialog.dismiss();
                })
                .setPositiveButton("인계 완료", (dialog, which) -> {

                    if (teacherUid == null || item.pickupId == null) {
                        showToast("인계 정보를 확인할 수 없어요.");
                        return;
                    }

                    button.setEnabled(false);
                    button.setText("처리중");

                    // 실제 Firestore 인계 완료 처리
                    pickupRepository.completeHandover(
                            item.pickupId,
                            teacherUid
                    ).addOnSuccessListener(unused -> {

                        if (isFinishing()) return;

                        item.status = PickupStatus.HANDED_OVER;

                        setupPickupList();
                        updateSummary();

                        showToast("인계가 완료됐어요.");

                    }).addOnFailureListener(e -> {

                        if (isFinishing()) return;

                        setupPickupList();

                        showToast(
                                e.getMessage() != null
                                        ? e.getMessage()
                                        : "인계 처리에 실패했어요."
                        );
                    });
                })
                .show();
    }

    // 인계 버튼 색상 설정
    void setHandoverButtonStyle(
            MaterialButton button,
            boolean completed
    ) {

        if (completed) {

            button.setBackgroundTintList(
                    ColorStateList.valueOf(
                            Color.parseColor("#E8F5E9")
                    )
            );

            button.setTextColor(
                    Color.parseColor("#35A85B")
            );

        } else {

            button.setBackgroundTintList(
                    ColorStateList.valueOf(
                            Color.parseColor("#FFAD16")
                    )
            );

            button.setTextColor(Color.WHITE);
        }
    }

    // 상단 요약 숫자 자동 계산
    void updateSummary() {

        int total = pickupList.size();
        int completed = 0;
        int waiting = 0;

        for (PickupItem item : pickupList) {

            if (item.isCompleted()) {
                completed++;
            } else if (item.canHandover()) {
                waiting++;
            }
        }

        tvTotalPickupCount.setText(String.valueOf(total));
        tvCompletedCount.setText(String.valueOf(completed));
        tvWaitingCount.setText(String.valueOf(waiting));
    }

    // 하원 목록이 없을 때
    private void showEmptyPickup() {

        pickupList.clear();

        setupPickupList();
        updateSummary();
    }

    private void showToast(String message) {

        if (!isFinishing()) {
            Toast.makeText(
                    this,
                    message,
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    // dp 변환
    int dp(float value) {

        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    // 하원 화면 데이터 클래스
    class PickupItem {

        String pickupId;
        String period;
        String time;
        String childName;
        String guardianInfo;

        int status;

        PickupItem(
                String pickupId,
                String period,
                String time,
                String childName,
                String guardianInfo,
                int status
        ) {

            this.pickupId = pickupId;
            this.period = period;
            this.time = time;
            this.childName = childName;
            this.guardianInfo = guardianInfo;
            this.status = status;
        }

        boolean isCompleted() {

            return status == PickupStatus.HANDED_OVER
                    || status == PickupStatus.ARRIVED_HOME;
        }

        boolean canHandover() {

            return status == PickupStatus.WAITING
                    || status == PickupStatus.MOVING;
        }
    }
}
