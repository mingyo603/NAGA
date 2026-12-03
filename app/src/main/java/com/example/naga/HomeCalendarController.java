package com.example.naga;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.app.TimePickerDialog;

import androidx.appcompat.app.AlertDialog;

import com.example.naga.data.chat.ChatRepository;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.example.naga.data.pickup.PickupRequestRepository;
import com.example.naga.data.user.UserRepository;
import com.example.naga.data.location.TmapClient;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.Timestamp;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.text.ParseException;

public class HomeCalendarController {

    private static final String TAG = "HomeCalendar";

    private static final TimeZone KST =
            TimeZone.getTimeZone("Asia/Seoul");

    private static final int COLOR_YELLOW =
            Color.parseColor("#FFAD00");

    private static final int COLOR_PURPLE =
            Color.parseColor("#AD8BE8");

    private final MainActivity activity;

    private final TextView monthText;
    private final LinearLayout daysContainer;
    private final LinearLayout dailyCardsContainer;
    private final TextView emptyText;

    // 백엔드 Repository
    private final UserRepository userRepository;
    private final ChildRepository childRepository;
    private final PickupRepository pickupRepository;
    private final PickupRequestRepository requestRepository;

    // 현재 화면에 표시 중인 월
    private final Calendar visibleMonth =
            Calendar.getInstance(KST);

    private int selectedDay;

    // 현재 로그인한 사용자
    private String myUid;

    // 내 아이 목록
    private final Map<String, Child> myChildren =
            new LinkedHashMap<>();

    // 보호자 이름 캐시
    private final Map<String, String> userNames =
            new HashMap<>();

    private final Set<String> requestedUserNames =
            new HashSet<>();

    // 조회 경로별 하원 일정
    private final Map<String, List<DailyPickup>> pickupSources =
            new LinkedHashMap<>();

    // 실시간 구독 목록
    private final List<ListenerRegistration> registrations =
            new ArrayList<>();

    private final Set<String> pendingSources =
            new HashSet<>();

    private final Set<String> failedSources =
            new HashSet<>();

    // 취소 처리 중인 일정
    private final Set<String> cancelingPickups =
            new HashSet<>();
    // 하원 시간 중복 저장 방지
    private final Set<String> savingPickups =
            new HashSet<>();

    // 동일한 기간의 일정 반복 생성 방지
    private final Set<String> ensuredRanges =
            new HashSet<>();

    private boolean started;
    private boolean loadingChildren;

    // 이전 달의 늦은 응답이 현재 화면에 반영되지 않도록 관리
    private int generation;

    public HomeCalendarController(MainActivity activity) {

        this.activity = activity;

        monthText = activity.findViewById(
                R.id.text_home_calendar_month
        );

        daysContainer = activity.findViewById(
                R.id.home_calendar_days
        );

        dailyCardsContainer = activity.findViewById(
                R.id.home_calendar_daily_cards
        );

        emptyText = activity.findViewById(
                R.id.text_home_calendar_empty
        );

        // 백엔드 초기화
        FirebaseFirestore db =
                FirebaseFirestore.getInstance();

        FirestoreNotificationSender notificationSender =
                new FirestoreNotificationSender(db);

        ChatRepository chatRepository =
                new ChatRepository(db, notificationSender);

        userRepository = new UserRepository();

        childRepository = new ChildRepository();

        pickupRepository = new PickupRepository(
                db,
                notificationSender
        );

        requestRepository = new PickupRequestRepository(
                db,
                notificationSender,
                chatRepository,
                new TmapClient(BuildConfig.TMAP_APP_KEY)
        );

        // 처음에는 이번 달 오늘 날짜 선택
        Calendar today = Calendar.getInstance(KST);

        selectedDay = today.get(Calendar.DAY_OF_MONTH);

        visibleMonth.setTimeInMillis(
                today.getTimeInMillis()
        );

        visibleMonth.set(Calendar.DAY_OF_MONTH, 1);

        // 이전 달
        activity.findViewById(
                R.id.btn_home_calendar_prev
        ).setOnClickListener(v -> changeMonth(-1));

        // 다음 달
        activity.findViewById(
                R.id.btn_home_calendar_next
        ).setOnClickListener(v -> changeMonth(1));

        renderCalendar();
    }

    // ─────────────────────────────────────
    // 화면 생명주기
    // ─────────────────────────────────────

    // 홈 화면 진입 시 실행
    public void start() {

        if (started) return;

        started = true;

        loadSchedules();
    }

    // 홈 화면 이탈 시 실행
    public void stop() {

        started = false;

        generation++;

        removeListeners();
    }

    private void removeListeners() {

        for (ListenerRegistration registration :
                registrations) {

            registration.remove();
        }

        registrations.clear();
    }

    private boolean isCurrent(int token) {

        return started
                && token == generation
                && myUid != null
                && myUid.equals(
                userRepository.getCurrentUserId()
        )
                && !activity.isFinishing()
                && !activity.isDestroyed();
    }

    // ─────────────────────────────────────
    // Firebase 일정 조회
    // ─────────────────────────────────────


    private void loadSchedules() {

        removeListeners();

        final int token = ++generation;

        myUid = userRepository.getCurrentUserId();

        myChildren.clear();
        pickupSources.clear();

        pendingSources.clear();
        failedSources.clear();

        userNames.clear();
        requestedUserNames.clear();

        loadingChildren = true;

        if (myUid == null) {

            loadingChildren = false;

            failedSources.add("login");

            renderCalendar();

            return;
        }

        renderCalendar();

        // 현재 로그인한 학부모의 자녀 조회
        childRepository.getChildrenByGuardian(myUid)
                .addOnSuccessListener(snapshot -> {

                    if (!isCurrent(token)) return;

                    for (QueryDocumentSnapshot doc : snapshot) {

                        Child child = doc.toObject(Child.class);

                        if (child != null) {

                            String childId = doc.getId();

                            myChildren.put(
                                    childId,
                                    child
                            );

                            // 승인된 자녀의 오늘 포함 7일간 기본 하원 일정 생성
                            if (child.status == ChildStatus.APPROVED) {
                                ensureUpcomingSchedules(childId);
                            }
                        }
                    }

                    loadingChildren = false;

                    subscribeMonthPickups(token);
                })
                .addOnFailureListener(e -> {

                    if (!isCurrent(token)) return;

                    loadingChildren = false;

                    failedSources.add("children");

                    Log.e(TAG, "자녀 목록 조회 실패", e);

                    renderCalendar();
                });
    }

    private void ensureUpcomingSchedules(String childId) {

        String key = myUid + ":" + childId
                + ":" + PickupRepository.today();

        // 동일한 날짜에 반복 생성 요청 방지
        if (!ensuredRanges.add(key)) return;

        pickupRepository.ensureUpcomingPickups(childId)
                .addOnFailureListener(e -> {

                    // 실패하면 다음 홈 진입 시 재시도 가능
                    ensuredRanges.remove(key);

                    Log.e(
                            TAG,
                            "기본 하원 일정 생성 실패: " + childId,
                            e
                    );

                    if (started
                            && !activity.isFinishing()
                            && !activity.isDestroyed()) {

                        Toast.makeText(
                                activity,
                                "일부 기본 하원 일정을 만들지 못했어요. 다시 접속해 주세요.",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }


    private void subscribeMonthPickups(int token) {

        int year = visibleMonth.get(Calendar.YEAR);

        int month =
                visibleMonth.get(Calendar.MONTH) + 1;

        // 먼저 조회할 경로를 등록
        for (Map.Entry<String, Child> entry :
                myChildren.entrySet()) {

            if (entry.getValue().status
                    == ChildStatus.APPROVED) {

                pendingSources.add(
                        "child:" + entry.getKey()
                );
            }
        }

        pendingSources.add("assigned");

        // 승인된 내 아이들의 월별 하원 일정 조회
        for (Map.Entry<String, Child> entry :
                myChildren.entrySet()) {

            String childId = entry.getKey();

            Child child = entry.getValue();

            if (child.status != ChildStatus.APPROVED) {

                continue;
            }

            String source = "child:" + childId;

            ListenerRegistration registration =
                    pickupRepository.listenMonthPickups(
                            childId,
                            year,
                            month,
                            createListener(source, token)
                    );

            registrations.add(registration);
        }

        // 내가 담당하는 하원 일정 조회
        ListenerRegistration assignedRegistration =
                pickupRepository.listenMyAssignedPickups(
                        myUid,
                        year,
                        month,
                        createListener("assigned", token)
                );

        registrations.add(assignedRegistration);

        renderCalendar();
    }

    private PickupRepository.Listener<List<DailyPickup>>
    createListener(String source, int token) {

        return new PickupRepository.Listener<List<DailyPickup>>() {

            @Override
            public void onChanged(List<DailyPickup> pickups) {

                if (!isCurrent(token)) return;

                pickupSources.put(
                        source,
                        pickups == null
                                ? new ArrayList<>()
                                : pickups
                );

                pendingSources.remove(source);

                failedSources.remove(source);

                loadGuardianNames(token);

                renderCalendar();
            }

            @Override
            public void onError(Exception e) {

                if (!isCurrent(token)) return;

                pendingSources.remove(source);

                failedSources.add(source);

                pickupSources.remove(source);

                Log.e(
                        TAG,
                        "하원 일정 조회 실패: " + source,
                        e
                );

                renderCalendar();
            }
        };
    }

    // 여러 조회 결과를 합치고 pickup_id 기준 중복 제거
    private List<DailyPickup> getDisplayPickups() {

        Map<String, DailyPickup> merged =
                new LinkedHashMap<>();

        for (List<DailyPickup> pickups :
                pickupSources.values()) {

            for (DailyPickup pickup : pickups) {

                if (pickup == null
                        || pickup.pickup_id == null
                        || pickup.pickup_date == null) {

                    continue;
                }

                boolean ownChild =
                        myChildren.containsKey(
                                pickup.child_id
                        );

                // 내 아이 또는 내가 수락한 대리 하원만 표시
                boolean helping =
                        !ownChild
                                && myUid != null
                                && myUid.equals(
                                pickup.guardian_id
                        )
                                && isAccepted(pickup);

                if (ownChild || helping) {

                    merged.put(
                            pickup.pickup_id,
                            pickup
                    );
                }
            }
        }

        List<DailyPickup> result =
                new ArrayList<>(merged.values());

        // 날짜 및 하원 예정 시간순 정렬
        result.sort((a, b) -> {

            int dateCompare =
                    a.pickup_date.compareTo(
                            b.pickup_date
                    );

            if (dateCompare != 0) {

                return dateCompare;
            }

            long timeA = a.scheduled_time == null
                    ? Long.MAX_VALUE
                    : a.scheduled_time.toDate().getTime();

            long timeB = b.scheduled_time == null
                    ? Long.MAX_VALUE
                    : b.scheduled_time.toDate().getTime();

            return Long.compare(timeA, timeB);
        });

        return result;
    }

    private boolean isAccepted(DailyPickup pickup) {

        return pickup.request_status != null
                && pickup.request_status
                == PickupStatus.REQUEST_ACCEPTED;
    }

    private boolean isHelping(DailyPickup pickup) {

        return !myChildren.containsKey(
                pickup.child_id
        );
    }

    // ─────────────────────────────────────
    // 보호자 이름 조회
    // ─────────────────────────────────────

    private void loadGuardianNames(int token) {

        for (DailyPickup pickup :
                getDisplayPickups()) {

            if (isHelping(pickup)) {

                requestUserName(
                        pickup.requested_by,
                        token
                );

            } else {

                requestUserName(
                        pickup.guardian_id,
                        token
                );
            }
        }
    }

    private void requestUserName(
            String uid,
            int token
    ) {

        if (uid == null
                || uid.isEmpty()
                || uid.equals(myUid)
                || !requestedUserNames.add(uid)) {

            return;
        }

        userRepository.getUser(uid)
                .addOnSuccessListener(user -> {

                    if (!isCurrent(token)) return;

                    if (user != null
                            && user.name != null
                            && !user.name.trim().isEmpty()) {

                        userNames.put(
                                uid,
                                user.name
                        );

                        renderDailySchedules();
                    }
                })
                .addOnFailureListener(e -> {

                    if (!isCurrent(token)) return;

                    Log.w(
                            TAG,
                            "보호자 이름 조회 실패",
                            e
                    );
                });
    }

    private String getUserName(String uid) {

        if (uid == null || uid.isEmpty()) {

            return "보호자";
        }

        if (uid.equals(myUid)) {

            return "나";
        }

        String name = userNames.get(uid);

        return name == null
                ? "다른 보호자"
                : name;
    }

    // ─────────────────────────────────────
    // 월 이동
    // ─────────────────────────────────────

    private void changeMonth(int offset) {

        visibleMonth.add(
                Calendar.MONTH,
                offset
        );

        selectedDay = -1;

        if (started) {

            loadSchedules();

        } else {

            renderCalendar();
        }
    }

    // ─────────────────────────────────────
    // 캘린더 UI
    // ─────────────────────────────────────

    private void renderCalendar() {

        int year =
                visibleMonth.get(Calendar.YEAR);

        int month =
                visibleMonth.get(Calendar.MONTH) + 1;

        monthText.setText(
                String.format(
                        Locale.KOREAN,
                        "%d년 %d월",
                        year,
                        month
                )
        );

        daysContainer.removeAllViews();

        int firstWeekday =
                visibleMonth.get(
                        Calendar.DAY_OF_WEEK
                ) - 1;

        int lastDay =
                visibleMonth.getActualMaximum(
                        Calendar.DAY_OF_MONTH
                );

        int rowCount =
                (firstWeekday + lastDay + 6) / 7;

        List<DailyPickup> pickups =
                getDisplayPickups();

        for (int row = 0; row < rowCount; row++) {

            LinearLayout weekRow =
                    new LinearLayout(activity);

            weekRow.setOrientation(
                    LinearLayout.HORIZONTAL
            );

            daysContainer.addView(
                    weekRow,
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    )
            );

            for (int column = 0; column < 7; column++) {

                int day =
                        row * 7 + column - firstWeekday + 1;

                createDayCell(
                        weekRow,
                        day,
                        column,
                        lastDay,
                        pickups
                );
            }
        }

        renderDailySchedules();
    }

    private void createDayCell(
            LinearLayout weekRow,
            int day,
            int weekday,
            int lastDay,
            List<DailyPickup> pickups
    ) {

        LinearLayout dayCell =
                new LinearLayout(activity);

        dayCell.setOrientation(
                LinearLayout.VERTICAL
        );

        dayCell.setGravity(Gravity.CENTER);

        weekRow.addView(
                dayCell,
                new LinearLayout.LayoutParams(
                        0,
                        dp(46),
                        1f
                )
        );

        if (day < 1 || day > lastDay) {

            return;
        }

        TextView dayText =
                new TextView(activity);

        dayText.setText(String.valueOf(day));

        dayText.setTextSize(13);

        dayText.setGravity(Gravity.CENTER);

        if (weekday == 0) {

            dayText.setTextColor(
                    Color.parseColor("#F05B68")
            );

        } else if (weekday == 6) {

            dayText.setTextColor(
                    Color.parseColor("#4B8EFF")
            );

        } else {

            dayText.setTextColor(
                    Color.parseColor("#252525")
            );
        }

        // 선택한 날짜 강조
        if (day == selectedDay) {

            dayText.setBackground(
                    createCircle(COLOR_YELLOW)
            );

            dayText.setTextColor(Color.WHITE);
        }

        dayCell.addView(
                dayText,
                new LinearLayout.LayoutParams(
                        dp(30),
                        dp(30)
                )
        );

        // 일정 종류별 색상 표시
        LinearLayout dots =
                new LinearLayout(activity);

        dots.setOrientation(
                LinearLayout.HORIZONTAL
        );

        dots.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams dotsParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        dp(4)
                );

        dotsParams.topMargin = dp(2);

        dayCell.addView(
                dots,
                dotsParams
        );

        boolean hasOwnPickup = false;
        boolean hasHelpingPickup = false;

        String dateKey = getDateKeyForDay(day);

        for (DailyPickup pickup : pickups) {

            if (!dateKey.equals(
                    pickup.pickup_date
            )) {

                continue;
            }

            if (isHelping(pickup)) {

                hasHelpingPickup = true;

            } else {

                hasOwnPickup = true;
            }
        }

        if (hasOwnPickup) {

            addDot(dots, COLOR_YELLOW);
        }

        if (hasHelpingPickup) {

            addDot(dots, COLOR_PURPLE);
        }

        dayCell.setContentDescription(
                day + "일 하원 일정 조회"
        );

        dayCell.setOnClickListener(v -> {

            selectedDay = day;

            renderCalendar();
        });
    }

    private void addDot(
            LinearLayout container,
            int color
    ) {

        View dot = new View(activity);

        dot.setBackground(
                createCircle(color)
        );

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        dp(4),
                        dp(4)
                );

        params.leftMargin = dp(1);
        params.rightMargin = dp(1);

        container.addView(dot, params);
    }

    // ─────────────────────────────────────
    // 날짜별 상세 일정
    // ─────────────────────────────────────

    private void renderDailySchedules() {

        dailyCardsContainer.removeAllViews();

        if (loadingChildren
                || !pendingSources.isEmpty()) {

            showEmptyMessage(
                    "하원 일정을 불러오는 중입니다."
            );

            return;
        }

        if (myUid == null) {

            showEmptyMessage(
                    "로그인 정보를 확인해주세요."
            );

            return;
        }

        if (selectedDay == -1) {

            showEmptyMessage(
                    failedSources.isEmpty()
                            ? "날짜를 선택하면 하원 일정이 표시됩니다."
                            : "일부 하원 일정 조회에 실패했습니다."
            );

            return;
        }

        String selectedKey =
                getDateKeyForDay(selectedDay);

        List<DailyPickup> dayPickups =
                new ArrayList<>();

        for (DailyPickup pickup :
                getDisplayPickups()) {

            if (selectedKey.equals(
                    pickup.pickup_date
            )) {

                dayPickups.add(pickup);
            }
        }

        if (dayPickups.isEmpty()) {

            showEmptyMessage(
                    failedSources.isEmpty()
                            ? "선택한 날짜에 하원 일정이 없습니다."
                            : "하원 일정 조회에 실패했습니다. 다시 접속해주세요."
            );

            return;
        }

        emptyText.setVisibility(View.GONE);

        Calendar selectedDate =
                (Calendar) visibleMonth.clone();

        selectedDate.set(
                Calendar.DAY_OF_MONTH,
                selectedDay
        );

        String dateLabel = formatDate(
                "M월 d일 (E)",
                selectedDate.getTime()
        );

        for (DailyPickup pickup : dayPickups) {

            createScheduleCard(
                    pickup,
                    dateLabel
            );
        }

        if (!failedSources.isEmpty()) {

            showEmptyMessage(
                    "일부 하원 일정 조회에 실패했습니다."
            );
        }
    }

    private void createScheduleCard(
            DailyPickup pickup,
            String dateLabel
    ) {

        View card = activity
                .getLayoutInflater()
                .inflate(
                        R.layout.item_home_daily_schedule,
                        dailyCardsContainer,
                        false
                );

        TextView dateText = card.findViewById(
                R.id.text_home_daily_date
        );

        TextView timeText = card.findViewById(
                R.id.text_home_daily_time
        );

        TextView descriptionText = card.findViewById(
                R.id.text_home_daily_description
        );

        View accent = card.findViewById(
                R.id.home_daily_schedule_accent
        );

        TextView cancelButton = card.findViewById(
                R.id.btn_home_daily_cancel
        );

        dateText.setText(dateLabel);

        // 하원 시간이 미등록 상태라면 시간 문구 숨김
        if (pickup.scheduled_time == null) {

            timeText.setText("");
            timeText.setVisibility(View.GONE);

        } else {

            timeText.setVisibility(View.VISIBLE);

            timeText.setText(
                    formatDate(
                            "a h:mm",
                            pickup.scheduled_time.toDate()
                    )
            );
        }

// 수정 가능한 하원 일정만 카드 클릭 허용
        boolean editable =
                canEditPickupTime(pickup)
                        && !savingPickups.contains(pickup.pickup_id);

        card.setOnClickListener(
                editable
                        ? v -> showPickupTimePicker(pickup)
                        : null
        );

        card.setClickable(editable);
        card.setFocusable(editable);

        descriptionText.setText(
                getDescription(pickup)
        );

        accent.setBackgroundColor(
                isHelping(pickup)
                        ? COLOR_PURPLE
                        : COLOR_YELLOW
        );

        // 실제 취소 가능한 일정만 취소 버튼 표시
        if (canCancel(pickup)) {

            cancelButton.setVisibility(View.VISIBLE);

            boolean canceling =
                    cancelingPickups.contains(
                            pickup.pickup_id
                    );

            cancelButton.setEnabled(!canceling);

            cancelButton.setText(
                    canceling ? "처리 중" : "취소"
            );

            cancelButton.setOnClickListener(v ->
                    showCancelConfirmation(pickup)
            );

        } else {

            cancelButton.setVisibility(View.GONE);
        }

        dailyCardsContainer.addView(card);
    }

    // 하원 시간 수정 가능 여부 확인
    private boolean canEditPickupTime(DailyPickup pickup) {

        if (pickup == null
                || myUid == null
                || pickup.pickup_id == null
                || pickup.pickup_date == null
                || pickup.pickup_date.compareTo(
                PickupRepository.today()
        ) < 0
                || pickup.status != PickupStatus.WAITING) {

            return false;
        }

        // 본인의 승인된 자녀인지 확인
        Child child = myChildren.get(pickup.child_id);

        if (child == null
                || child.status != ChildStatus.APPROVED
                || child.guardian_ids == null
                || !child.guardian_ids.contains(myUid)) {

            return false;
        }

        // 하원 요청 진행 중이거나 수락된 일정은 수정 불가
        return pickup.request_status == null
                || (pickup.request_status
                != PickupStatus.REQUEST_PENDING
                && pickup.request_status
                != PickupStatus.REQUEST_ACCEPTED);
    }


    // 하원 시간 선택 팝업
    private void showPickupTimePicker(DailyPickup pickup) {

        final int token = generation;

        if (!isCurrent(token)
                || !canEditPickupTime(pickup)
                || savingPickups.contains(pickup.pickup_id)) {

            return;
        }

        // 사용자가 선택한 카드의 날짜를 기준으로 설정
        SimpleDateFormat parser =
                new SimpleDateFormat(
                        "yyyy-MM-dd",
                        Locale.KOREA
                );

        parser.setTimeZone(KST);
        parser.setLenient(false);

        Calendar selected = Calendar.getInstance(KST);

        try {

            selected.setTime(
                    parser.parse(pickup.pickup_date)
            );

        } catch (ParseException e) {

            Toast.makeText(
                    activity,
                    "하원 날짜를 확인해 주세요.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // 시간 선택 팝업의 초기 시간 설정
        Calendar initial = Calendar.getInstance(KST);

        if (pickup.scheduled_time != null) {

            initial.setTime(
                    pickup.scheduled_time.toDate()
            );

        } else {

            // 팝업에서만 오후 4시를 초기 선택값으로 사용
            // Firestore에는 저장하지 않음
            initial.set(Calendar.HOUR_OF_DAY, 16);
            initial.set(Calendar.MINUTE, 0);
        }

        TimePickerDialog dialog = new TimePickerDialog(
                activity,

                (view, hour, minute) -> {

                    if (!isCurrent(token)
                            || !canEditPickupTime(pickup)) {

                        return;
                    }

                    selected.set(
                            Calendar.HOUR_OF_DAY,
                            hour
                    );

                    selected.set(
                            Calendar.MINUTE,
                            minute
                    );

                    selected.set(Calendar.SECOND, 0);
                    selected.set(Calendar.MILLISECOND, 0);

                    // 이미 지난 시간은 등록 불가
                    if (selected.getTimeInMillis()
                            <= System.currentTimeMillis()) {

                        Toast.makeText(
                                activity,
                                "현재보다 이후의 하원 시간을 선택해 주세요.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    savePickupTime(
                            pickup,
                            new Timestamp(selected.getTime()),
                            token
                    );
                },

                initial.get(Calendar.HOUR_OF_DAY),
                initial.get(Calendar.MINUTE),
                false
        );

        dialog.setTitle("하원 시간 설정");
        dialog.show();
    }


    // 선택한 하원 시간을 Firestore에 저장
    private void savePickupTime(
            DailyPickup pickup,
            Timestamp time,
            int token
    ) {

        if (!isCurrent(token)
                || !canEditPickupTime(pickup)
                || !savingPickups.add(pickup.pickup_id)) {

            return;
        }

        renderDailySchedules();

        // 마지막 인자 null: 기존 하원 담당 보호자 유지
        pickupRepository.saveSchedule(
                pickup.child_id,
                time,
                null
        ).addOnCompleteListener(task -> {

            savingPickups.remove(pickup.pickup_id);

            if (!started
                    || activity.isFinishing()
                    || activity.isDestroyed()) {

                return;
            }

            if (isCurrent(token)) {

                if (task.isSuccessful()) {

                    Toast.makeText(
                            activity,
                            "하원 시간을 저장했어요.",
                            Toast.LENGTH_SHORT
                    ).show();

                } else {

                    Log.e(
                            TAG,
                            "하원 시간 저장 실패",
                            task.getException()
                    );

                    String message =
                            task.getException() == null
                                    ? "다시 시도해 주세요."
                                    : task.getException().getMessage();

                    Toast.makeText(
                            activity,
                            "하원 시간 저장 실패: " + message,
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            // 기존 Firestore 실시간 조회를 통해 수정된 시간 반영
            renderDailySchedules();
        });
    }

    private String getDescription(DailyPickup pickup) {

        String description;

        if (isHelping(pickup)) {

            // 다른 아이 정보는 조회 권한이 제한되므로
            // 요청한 보호자 이름으로 표시
            description =
                    "도움 · "
                            + getUserName(
                            pickup.requested_by
                    )
                            + " 요청";

        } else {

            Child child = myChildren.get(
                    pickup.child_id
            );

            String childName =
                    child != null && child.name != null
                            ? child.name
                            : "내 아이";

            if (myUid.equals(
                    pickup.guardian_id
            )) {

                description =
                        "하원 · "
                                + childName
                                + " (직접 하원)";

            } else if (pickup.guardian_id != null) {

                description =
                        "하원 · "
                                + childName
                                + " ("
                                + getUserName(
                                pickup.guardian_id
                        )
                                + " 담당)";

            } else {

                description =
                        "하원 · "
                                + childName
                                + " (담당자 미정)";
            }
        }

        String status = getStatusText(pickup);

        if (!status.isEmpty()) {

            description += "\n" + status;
        }

        return description;
    }

    private String getStatusText(
            DailyPickup pickup
    ) {

        switch (pickup.status) {

            case PickupStatus.MOVING:
                return "이동 중";

            case PickupStatus.HANDED_OVER:
                return "인계 완료";

            case PickupStatus.ARRIVED_HOME:
                return "귀가 완료";

            case PickupStatus.ABSENT:
                return "결석";
        }

        if (pickup.request_status != null) {

            switch (pickup.request_status) {

                case PickupStatus.REQUEST_PENDING:

                    return PickupRequestRepository
                            .isRequestTimedOut(pickup)
                            ? "요청 만료"
                            : "하원 요청 중";

                case PickupStatus.REQUEST_ACCEPTED:
                    return "하원 요청 수락 완료";

                case PickupStatus.REQUEST_CANCELED:
                    return "하원 요청 취소";

                case PickupStatus.REQUEST_EXPIRED:
                    return "하원 요청 만료";
            }
        }

        return "";
    }

    // ─────────────────────────────────────
    // 대리 하원 취소
    // ─────────────────────────────────────

    private boolean canCancel(
            DailyPickup pickup
    ) {

        // 백엔드의 실제 취소 조건과 동일하게 적용
        return myUid != null
                && isHelping(pickup)
                && myUid.equals(pickup.guardian_id)
                && isAccepted(pickup)
                && pickup.status == PickupStatus.WAITING
                && pickup.pickup_date != null
                && pickup.pickup_date.compareTo(
                PickupRepository.today()
        ) > 0;
    }

    private void showCancelConfirmation(
            DailyPickup pickup
    ) {

        if (!canCancel(pickup)
                || cancelingPickups.contains(
                pickup.pickup_id
        )) {

            return;
        }

        new AlertDialog.Builder(activity)
                .setTitle("대리 하원 취소")
                .setMessage(
                        "수락한 대리 하원 일정을 취소하시겠습니까?"
                )
                .setNegativeButton(
                        "돌아가기",
                        null
                )
                .setPositiveButton(
                        "취소하기",
                        (dialog, which) ->
                                cancelPickup(pickup)
                )
                .show();
    }

    private void cancelPickup(
            DailyPickup pickup
    ) {

        if (!canCancel(pickup)
                || !myUid.equals(
                userRepository.getCurrentUserId()
        )
                || !cancelingPickups.add(
                pickup.pickup_id
        )) {

            return;
        }

        renderDailySchedules();

        // Firebase의 실제 대리 하원 취소 기능
        requestRepository.cancelRequest(
                        pickup.pickup_id,
                        myUid
                )
                .addOnSuccessListener(unused -> {

                    cancelingPickups.remove(
                            pickup.pickup_id
                    );

                    if (!started
                            || activity.isFinishing()
                            || activity.isDestroyed()) {

                        return;
                    }

                    Toast.makeText(
                            activity,
                            "대리 하원 일정이 취소되었습니다.",
                            Toast.LENGTH_SHORT
                    ).show();

                    // Firestore 실시간 리스너가 변경 사항 반영
                    renderCalendar();
                })
                .addOnFailureListener(e -> {

                    cancelingPickups.remove(
                            pickup.pickup_id
                    );

                    if (!started
                            || activity.isFinishing()
                            || activity.isDestroyed()) {

                        return;
                    }

                    Log.e(
                            TAG,
                            "대리 하원 취소 실패",
                            e
                    );

                    Toast.makeText(
                            activity,
                            "대리 하원 취소 실패: "
                                    + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                    renderCalendar();
                });
    }

    // ─────────────────────────────────────
    // 공통 UI 및 날짜 처리
    // ─────────────────────────────────────

    private void showEmptyMessage(
            String message
    ) {

        emptyText.setText(message);

        emptyText.setVisibility(View.VISIBLE);
    }

    private String getDateKeyForDay(int day) {

        Calendar date =
                (Calendar) visibleMonth.clone();

        date.set(Calendar.DAY_OF_MONTH, day);

        return formatDate(
                "yyyy-MM-dd",
                date.getTime()
        );
    }

    private String formatDate(
            String pattern,
            Date date
    ) {

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        pattern,
                        Locale.KOREAN
                );

        formatter.setTimeZone(KST);

        return formatter.format(date);
    }

    private GradientDrawable createCircle(
            int color
    ) {

        GradientDrawable drawable =
                new GradientDrawable();

        drawable.setShape(
                GradientDrawable.OVAL
        );

        drawable.setColor(color);

        return drawable;
    }

    private int dp(float value) {

        return Math.round(
                value
                        * activity.getResources()
                        .getDisplayMetrics().density
        );
    }

    // 기존 MainActivity와의 호환성 유지
    public void refreshSchedules() {

        renderCalendar();
    }
}