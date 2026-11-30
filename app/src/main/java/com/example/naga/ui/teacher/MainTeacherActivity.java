package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildGuardian;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.KindergartenClass;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.User;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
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

    ImageView tvRequestIcon;
    ImageView btnTeacherNotifications;

    LinearLayout layoutPickupList;
    MaterialCardView cardNewRequest;

    private final ArrayList<PickupItem> pickupList = new ArrayList<>();

    private FirebaseFirestore db;
    private PickupRepository pickupRepository;

    private ListenerRegistration teacherProfileListener;
    private ListenerRegistration kindergartenListener;
    private ListenerRegistration pickupListener;

    private ListenerRegistration childRequestListener;
    private ListenerRegistration teacherRequestListener;

    private String teacherUid;
    private String kindergartenId;
    private String classId;

    private String kindergartenName;
    private String teacherClassName;

    private boolean activityActive = false;

    // 담당 반 조회 완료 여부
    private boolean classCheckCompleted = false;

    // 반 생성 중복 실행 방지
    private boolean isCreatingClass = false;

    private int pickupLoadVersion = 0;
    private int classLoadVersion = 0;

    private final Map<String, Child> childCache = new HashMap<>();

    private int childJoinRequestCount = 0;
    private int teacherJoinRequestCount = 0;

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

        btnTeacherNotifications =
                findViewById(R.id.btn_teacher_notifications);

        btnTeacherNotifications.setOnClickListener(v -> {
            Intent intent = new Intent(
                    MainTeacherActivity.this,
                    TeacherNotificationActivity.class
            );
            startActivity(intent);
        });

        db = FirebaseFirestore.getInstance();

        FirestoreNotificationSender sender =
                new FirestoreNotificationSender(db);

        pickupRepository = new PickupRepository(db, sender);

        GradientDrawable badge = new GradientDrawable();
        badge.setColor(Color.parseColor("#E8F5E9"));
        badge.setCornerRadius(dp(30));
        tvCenterClassInfo.setBackground(badge);

        tvRequestIcon.setImageResource(R.drawable.ic_mail);
        tvRequestIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);

        cardNewRequest.setOnClickListener(v -> openJoinRequest());

        // 담당 반이 없는 경우 반 만들기 버튼으로 사용
        tvCenterClassInfo.setOnClickListener(v -> {

            if (kindergartenId != null
                    && classCheckCompleted
                    && classId == null
                    && !isCreatingClass) {

                showCreateClassDialog();
            }
        });

        tvNewRequestCount.setText("새 가입 요청 확인 중...");

        updateSummary();
    }

    @Override
    protected void onStart() {
        super.onStart();

        activityActive = true;

        loadTeacherClass();
    }

    @Override
    protected void onStop() {
        super.onStop();

        activityActive = false;

        pickupLoadVersion++;
        classLoadVersion++;

        removeTeacherProfileListener();
        removeKindergartenListener();
        removePickupListener();
        removeRequestListeners();
    }

    // 교사 프로필 실시간 구독
    private void loadTeacherClass() {

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            showToast("로그인 정보를 확인할 수 없어요.");
            tvNewRequestCount.setText("새 가입 요청 0건");
            return;
        }

        teacherUid = FirebaseAuth.getInstance()
                .getCurrentUser()
                .getUid();

        removeTeacherProfileListener();

        teacherProfileListener = db.collection("users")
                .document(teacherUid)
                .addSnapshotListener((userSnapshot, error) -> {

                    if (!activityActive || isFinishing()) {
                        return;
                    }

                    if (error != null) {
                        showToast("교사 정보를 불러오지 못했어요.");
                        return;
                    }

                    if (userSnapshot == null || !userSnapshot.exists()) {
                        showToast("교사 정보를 찾을 수 없어요.");
                        showEmptyPickup();
                        resetJoinRequestCounts();
                        return;
                    }

                    User user = userSnapshot.toObject(User.class);

                    if (user == null) {
                        return;
                    }

                    updateTeacherName(user.name);

                    if (user.kg_id == null
                            || user.kg_id.trim().isEmpty()) {

                        kindergartenId = null;
                        classId = null;
                        classCheckCompleted = false;

                        kindergartenName = null;
                        teacherClassName = null;

                        removeKindergartenListener();
                        removePickupListener();
                        removeRequestListeners();

                        resetJoinRequestCounts();

                        tvCenterClassInfo.setText("소속 기관 없음");
                        tvCenterClassInfo.setTextColor(
                                Color.parseColor("#999999")
                        );
                        tvCenterClassInfo.setClickable(false);

                        showEmptyPickup();
                        return;
                    }

                    String newKindergartenId = user.kg_id.trim();

                    // 소속 원이 변경되었거나 아직 담당 반을 조회하지 않은 경우
                    if (!newKindergartenId.equals(kindergartenId)
                            || !classCheckCompleted) {

                        kindergartenId = newKindergartenId;
                        classId = null;
                        classCheckCompleted = false;

                        kindergartenName = null;
                        teacherClassName = null;

                        removeKindergartenListener();
                        removePickupListener();
                        removeRequestListeners();

                        resetJoinRequestCounts();

                        tvCenterClassInfo.setText("기관 정보 확인 중...");
                        tvCenterClassInfo.setTextColor(
                                Color.parseColor("#999999")
                        );
                        tvCenterClassInfo.setClickable(false);

                        listenKindergartenName();
                        findTeacherClass();
                    }
                });
    }

    // 교사 이름 화면 갱신
    private void updateTeacherName(String name) {

        TextView tvTeacherName = findViewById(R.id.tv_teacher_name);

        if (tvTeacherName == null) {
            return;
        }

        if (name == null || name.trim().isEmpty()) {
            name = "선생님";
        } else {
            name = name.trim() + " 선생님";
        }

        tvTeacherName.setText(name);
    }

    // 유치원 이름 실시간 조회
    private void listenKindergartenName() {

        removeKindergartenListener();

        if (kindergartenId == null) {
            return;
        }

        final String requestedKgId = kindergartenId;

        kindergartenListener = db.collection("kindergartens")
                .document(requestedKgId)
                .addSnapshotListener((snapshot, error) -> {

                    if (!activityActive
                            || isFinishing()
                            || !requestedKgId.equals(kindergartenId)) {
                        return;
                    }

                    if (error != null) {
                        kindergartenName = null;
                        updateCenterClassInfo();
                        return;
                    }

                    if (snapshot == null || !snapshot.exists()) {
                        kindergartenName = null;
                        updateCenterClassInfo();
                        return;
                    }

                    kindergartenName = snapshot.getString("name");

                    updateCenterClassInfo();
                });
    }

    // 유치원 이름과 담당 반 이름 함께 표시
    private void updateCenterClassInfo() {

        if (tvCenterClassInfo == null) {
            return;
        }

        String centerName =
                kindergartenName != null
                        && !kindergartenName.trim().isEmpty()
                        ? kindergartenName.trim()
                        : "유치원";

        // 담당 반 조회가 아직 끝나지 않은 경우
        if (!classCheckCompleted) {

            tvCenterClassInfo.setText("담당 반 확인 중...");
            tvCenterClassInfo.setTextColor(
                    Color.parseColor("#999999")
            );
            tvCenterClassInfo.setClickable(false);
            return;
        }

        // 담당 반이 없는 경우
        if (classId == null) {

            tvCenterClassInfo.setText("＋ 반 만들기");
            tvCenterClassInfo.setTextColor(
                    Color.parseColor("#7E57C2")
            );
            tvCenterClassInfo.setClickable(true);
            return;
        }

        String className =
                teacherClassName != null
                        && !teacherClassName.trim().isEmpty()
                        ? teacherClassName.trim()
                        : "담당 반";

        tvCenterClassInfo.setText(centerName + " " + className);
        tvCenterClassInfo.setTextColor(
                Color.parseColor("#333333")
        );
        tvCenterClassInfo.setClickable(false);
    }

    // 교사의 UID와 일치하는 담당 반 조회
    private void findTeacherClass() {

        if (kindergartenId == null || teacherUid == null) {
            return;
        }

        final String requestedKgId = kindergartenId;
        final int version = ++classLoadVersion;

        classCheckCompleted = false;
        updateCenterClassInfo();

        db.collection("kindergartens")
                .document(requestedKgId)
                .collection("classes")
                .whereEqualTo("teacher_id", teacherUid)
                .limit(1)
                .get()
                .addOnSuccessListener(classSnapshots -> {

                    if (!activityActive
                            || isFinishing()
                            || version != classLoadVersion
                            || !requestedKgId.equals(kindergartenId)) {
                        return;
                    }

                    // 담당 반이 없는 경우
                    if (classSnapshots.isEmpty()) {

                        classId = null;
                        teacherClassName = null;
                        classCheckCompleted = true;

                        removePickupListener();
                        removeRequestListeners();
                        resetJoinRequestCounts();

                        updateCenterClassInfo();
                        showEmptyPickup();
                        return;
                    }

                    KindergartenClass kindergartenClass =
                            classSnapshots.getDocuments()
                                    .get(0)
                                    .toObject(KindergartenClass.class);

                    if (kindergartenClass == null) {
                        classCheckCompleted = false;
                        updateCenterClassInfo();
                        showEmptyPickup();
                        return;
                    }

                    classId = classSnapshots.getDocuments()
                            .get(0)
                            .getId();

                    teacherClassName = kindergartenClass.name;
                    classCheckCompleted = true;

                    updateCenterClassInfo();

                    listenTodayPickups();
                    listenNewJoinRequests();
                })
                .addOnFailureListener(e -> {

                    if (!activityActive
                            || version != classLoadVersion) {
                        return;
                    }

                    classCheckCompleted = false;

                    tvCenterClassInfo.setText("담당 반 조회 실패");
                    tvCenterClassInfo.setTextColor(
                            Color.parseColor("#999999")
                    );
                    tvCenterClassInfo.setClickable(false);

                    showToast("담당 반 정보를 불러오지 못했어요.");
                    showEmptyPickup();
                });
    }

    // 반 이름 입력 다이얼로그
    private void showCreateClassDialog() {

        if (kindergartenId == null || teacherUid == null) {
            showToast("소속 기관 정보를 확인할 수 없어요.");
            return;
        }

        if (!classCheckCompleted || classId != null) {
            return;
        }

        EditText input = new EditText(this);
        input.setHint("예: 햇살반");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(16), dp(12), dp(16), dp(12));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("담당 반 만들기")
                .setMessage("담당할 반 이름을 입력해 주세요.")
                .setView(input)
                .setNegativeButton("취소", null)
                .setPositiveButton("만들기", null)
                .create();

        dialog.setOnShowListener(unused -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {

                        String className = input.getText()
                                .toString()
                                .trim();

                        if (className.isEmpty()) {
                            input.setError("반 이름을 입력해 주세요.");
                            return;
                        }

                        if (className.length() > 20) {
                            input.setError("반 이름은 20자 이내로 입력해 주세요.");
                            return;
                        }

                        createTeacherClass(className, dialog);
                    });
        });

        dialog.show();
    }

    // Firestore에 담당 반 생성
    private void createTeacherClass(
            String className,
            AlertDialog dialog
    ) {

        if (isCreatingClass) {
            return;
        }

        if (kindergartenId == null || teacherUid == null) {
            showToast("기관 정보를 확인할 수 없어요.");
            return;
        }

        if (!classCheckCompleted || classId != null) {
            showToast("담당 반 정보를 다시 확인해 주세요.");
            return;
        }

        isCreatingClass = true;

        String requestedKgId = kindergartenId;
        String requestedTeacherUid = teacherUid;

        // 이미 담당 반이 있는지 한 번 더 확인
        db.collection("kindergartens")
                .document(requestedKgId)
                .collection("classes")
                .whereEqualTo("teacher_id", requestedTeacherUid)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshots -> {

                    if (isFinishing()
                            || !requestedKgId.equals(kindergartenId)
                            || !requestedTeacherUid.equals(teacherUid)) {
                        isCreatingClass = false;
                        return;
                    }

                    if (!snapshots.isEmpty()) {

                        isCreatingClass = false;
                        dialog.dismiss();

                        showToast("이미 담당 반이 등록되어 있어요.");
                        findTeacherClass();
                        return;
                    }

                    Map<String, Object> classData = new HashMap<>();
                    classData.put("name", className);
                    classData.put("teacher_id", requestedTeacherUid);

                    db.collection("kindergartens")
                            .document(requestedKgId)
                            .collection("classes")
                            .add(classData)
                            .addOnSuccessListener(documentReference -> {

                                isCreatingClass = false;

                                if (isFinishing()
                                        || !requestedKgId.equals(kindergartenId)
                                        || !requestedTeacherUid.equals(teacherUid)) {
                                    return;
                                }

                                classId = documentReference.getId();
                                teacherClassName = className;
                                classCheckCompleted = true;

                                dialog.dismiss();

                                updateCenterClassInfo();

                                listenTodayPickups();
                                listenNewJoinRequests();

                                showToast(className + " 생성이 완료됐어요.");
                            })
                            .addOnFailureListener(e -> {

                                isCreatingClass = false;

                                if (isFinishing()) {
                                    return;
                                }

                                showToast("반 생성에 실패했어요.");
                            });
                })
                .addOnFailureListener(e -> {

                    isCreatingClass = false;

                    if (!isFinishing()) {
                        showToast("담당 반 정보를 확인하지 못했어요.");
                    }
                });
    }

    // 원생 및 교사 가입 요청 실시간 구독
    private void listenNewJoinRequests() {

        removeRequestListeners();

        if (kindergartenId == null) {
            resetJoinRequestCounts();
            return;
        }

        final String requestedKgId = kindergartenId;
        final String requestedClassId = classId;

        // 1. 원생 가입 요청: 담당 반의 승인 대기 원생
        if (requestedClassId != null
                && !requestedClassId.trim().isEmpty()) {

            childRequestListener = db.collection("children")
                    .whereEqualTo("kg_id", requestedKgId)
                    .whereEqualTo("class_id", requestedClassId)
                    .whereEqualTo("status", ChildStatus.PENDING)
                    .addSnapshotListener((snapshot, error) -> {

                        if (!activityActive
                                || isFinishing()
                                || !requestedKgId.equals(kindergartenId)
                                || !requestedClassId.equals(classId)) {
                            return;
                        }

                        if (error != null) {
                            showToast("원생 가입 요청을 불러오지 못했어요.");
                            return;
                        }

                        if (snapshot == null) {
                            return;
                        }

                        childJoinRequestCount = snapshot.size();

                        updateNewRequestCount();
                    });
        } else {
            childJoinRequestCount = 0;
        }

        // 2. 교사 가입 요청: 해당 원의 승인 대기 교사
        teacherRequestListener = db.collection("kindergartens")
                .document(requestedKgId)
                .collection("teacher_requests")
                .whereEqualTo("status", 0)
                .addSnapshotListener((snapshot, error) -> {

                    if (!activityActive
                            || isFinishing()
                            || !requestedKgId.equals(kindergartenId)) {
                        return;
                    }

                    if (error != null) {
                        showToast("교사 가입 요청을 불러오지 못했어요.");
                        return;
                    }

                    if (snapshot == null) {
                        return;
                    }

                    teacherJoinRequestCount = snapshot.size();

                    updateNewRequestCount();
                });

        updateNewRequestCount();
    }

    // 가입 요청 숫자 초기화
    private void resetJoinRequestCounts() {

        childJoinRequestCount = 0;
        teacherJoinRequestCount = 0;

        updateNewRequestCount();
    }

    // 가입 요청 숫자 화면 갱신
    private void updateNewRequestCount() {

        if (tvNewRequestCount == null) {
            return;
        }

        int totalRequestCount =
                childJoinRequestCount + teacherJoinRequestCount;

        tvNewRequestCount.setText(
                "새 가입 요청 " + totalRequestCount + "건"
        );
    }

    private void removeTeacherProfileListener() {

        if (teacherProfileListener != null) {
            teacherProfileListener.remove();
            teacherProfileListener = null;
        }
    }

    private void removeKindergartenListener() {

        if (kindergartenListener != null) {
            kindergartenListener.remove();
            kindergartenListener = null;
        }
    }

    private void removePickupListener() {

        if (pickupListener != null) {
            pickupListener.remove();
            pickupListener = null;
        }
    }

    private void removeRequestListeners() {

        if (childRequestListener != null) {
            childRequestListener.remove();
            childRequestListener = null;
        }

        if (teacherRequestListener != null) {
            teacherRequestListener.remove();
            teacherRequestListener = null;
        }
    }

    // 오늘 하원 명단 실시간 구독
    private void listenTodayPickups() {

        removePickupListener();

        pickupListener = pickupRepository.listenClassPickups(
                kindergartenId,
                classId,
                new PickupRepository.Listener<List<DailyPickup>>() {

                    @Override
                    public void onChanged(List<DailyPickup> pickups) {

                        if (!activityActive || isFinishing()) {
                            return;
                        }

                        loadPickupItems(pickups);
                    }

                    @Override
                    public void onError(Exception e) {

                        if (!activityActive) {
                            return;
                        }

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

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createHandoverDialogBackground());

        card.setPadding(
                dp(24),
                dp(22),
                dp(24),
                dp(20)
        );

        TextView titleView = new TextView(this);
        titleView.setText("인계 확인");
        titleView.setTextColor(Color.parseColor("#333333"));
        titleView.setTextSize(18);
        titleView.setTypeface(null, Typeface.BOLD);

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        titleParams.bottomMargin = dp(12);
        card.addView(titleView, titleParams);

        TextView messageView = new TextView(this);
        messageView.setText(
                item.childName
                        + " 아동을 보호자에게 안전하게 인계하셨나요?\n\n"
                        + "인계 완료 후에는 상태를 되돌릴 수 없습니다."
        );

        messageView.setTextColor(Color.parseColor("#666666"));
        messageView.setTextSize(14);
        messageView.setLineSpacing(dp(3), 1f);

        LinearLayout.LayoutParams messageParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        messageParams.bottomMargin = dp(18);
        card.addView(messageView, messageParams);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER);

        TextView cancelButton = createHandoverDialogButton(
                "취소",
                false
        );

        TextView confirmButton = createHandoverDialogButton(
                "인계 완료",
                true
        );

        LinearLayout.LayoutParams dialogButtonParams =
                new LinearLayout.LayoutParams(
                        0,
                        dp(44),
                        1
                );

        dialogButtonParams.setMargins(
                dp(4),
                0,
                dp(4),
                0
        );

        buttonRow.addView(cancelButton, dialogButtonParams);
        buttonRow.addView(confirmButton, dialogButtonParams);

        card.addView(buttonRow);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(card)
                .create();

        cancelButton.setOnClickListener(v ->
                dialog.dismiss()
        );

        confirmButton.setOnClickListener(v -> {

            dialog.dismiss();

            if (teacherUid == null || item.pickupId == null) {
                showToast("인계 정보를 확인할 수 없어요.");
                return;
            }

            button.setEnabled(false);
            button.setText("처리중");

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
        });

        dialog.show();

        if (dialog.getWindow() != null) {

            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );

            dialog.getWindow().setLayout(
                    getResources().getDisplayMetrics().widthPixels
                            - dp(48),
                    -2
            );
        }
    }

    // 인계 확인 다이얼로그 배경
    private GradientDrawable createHandoverDialogBackground() {

        GradientDrawable background = new GradientDrawable();

        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(22));
        background.setStroke(
                dp(1),
                Color.parseColor("#F0E3C0")
        );

        return background;
    }

    // 인계 확인 다이얼로그 버튼
    private TextView createHandoverDialogButton(
            String text,
            boolean positive
    ) {

        TextView button = new TextView(this);

        button.setText(text);
        button.setTextSize(14);
        button.setTypeface(null, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(24));

        if (positive) {

            background.setColor(Color.parseColor("#FFB21E"));
            button.setTextColor(Color.WHITE);

        } else {

            background.setColor(Color.parseColor("#F5F1E8"));
            button.setTextColor(Color.parseColor("#777777"));
        }

        button.setBackground(background);

        return button;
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
