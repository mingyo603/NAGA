package com.example.naga;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HomeCalendarController {

    // 현재는 화면 테스트용 데이터 사용
    // 실제 Firestore 연결은 나중에 진행
    private static final boolean USE_TEST_DATA = true;

    // 일정 종류
    private static final int TYPE_DELEGATED = 0;
    private static final int TYPE_HELPING = 1;

    private static final int COLOR_YELLOW =
            Color.parseColor("#FFAD00");

    private static final int COLOR_PURPLE =
            Color.parseColor("#AD8BE8");

    private final MainActivity activity;

    private final TextView monthText;
    private final LinearLayout daysContainer;
    private final LinearLayout dailyCardsContainer;
    private final TextView emptyText;

    // 현재 화면에 표시 중인 월
    private final Calendar visibleMonth =
            Calendar.getInstance();

    // 현재 선택한 날짜 (날짜 미선택 시 -1)
    private int selectedDay;

    // 임시 하원 일정 목록
    private final List<ScheduleItem> testSchedules =
            new ArrayList<>();

    // 하원 일정 한 건
    private static class ScheduleItem {

        String dateKey;
        String timeText;
        String description;
        int type;
        String requestId; // 실제 수락한 요청의 ID, 테스트 일정은 null

        ScheduleItem(
                String dateKey,
                String timeText,
                String description,
                int type
        ) {
            this.dateKey = dateKey;
            this.timeText = timeText;
            this.description = description;
            this.type = type;
        }
    }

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

        // 처음 실행하면 이번 달의 오늘 날짜 선택
        Calendar today = Calendar.getInstance();

        selectedDay = today.get(Calendar.DAY_OF_MONTH);

        visibleMonth.setTimeInMillis(
                today.getTimeInMillis()
        );

        visibleMonth.set(Calendar.DAY_OF_MONTH, 1);

        if (USE_TEST_DATA) {
            prepareTestSchedules(today);
        }

        // 이전 달
        activity.findViewById(
                R.id.btn_home_calendar_prev
        ).setOnClickListener(v -> changeMonth(-1));

        // 다음 달
        activity.findViewById(
                R.id.btn_home_calendar_next
        ).setOnClickListener(v -> changeMonth(1));

        // 처음 화면 표시
        renderCalendar();
    }

    // 이전 달 또는 다음 달 이동
    private void changeMonth(int offset) {

        visibleMonth.add(Calendar.MONTH, offset);

        // 다른 달로 이동하면 날짜 선택 해제
        selectedDay = -1;

        renderCalendar();
    }

    // 해당 월의 캘린더 그리기
    private void renderCalendar() {

        int year = visibleMonth.get(Calendar.YEAR);
        int month = visibleMonth.get(Calendar.MONTH) + 1;

        monthText.setText(
                String.format(
                        Locale.KOREAN,
                        "%d년 %d월",
                        year,
                        month
                )
        );

        // 이전 달의 날짜를 지우고 다시 생성
        daysContainer.removeAllViews();

        // 해당 월 1일의 요일
        // 일요일 = 0, 월요일 = 1 ... 토요일 = 6
        int firstWeekday =
                visibleMonth.get(Calendar.DAY_OF_WEEK) - 1;

        // 해당 월의 마지막 날짜
        int lastDay = visibleMonth.getActualMaximum(
                Calendar.DAY_OF_MONTH
        );

        // 달력에 필요한 행 개수
        int rowCount =
                (firstWeekday + lastDay + 6) / 7;

        for (int row = 0; row < rowCount; row++) {

            LinearLayout weekRow = new LinearLayout(activity);

            weekRow.setOrientation(LinearLayout.HORIZONTAL);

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

                createDayCell(weekRow, day, column, lastDay);
            }
        }

        // 선택한 날짜의 하원 일정도 갱신
        renderDailySchedules();
    }

    // 날짜 칸 하나 만들기
    private void createDayCell(
            LinearLayout weekRow,
            int day,
            int weekday,
            int lastDay
    ) {

        LinearLayout dayCell = new LinearLayout(activity);

        dayCell.setOrientation(LinearLayout.VERTICAL);

        dayCell.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams cellParams =
                new LinearLayout.LayoutParams(
                        0,
                        dp(46),
                        1f
                );

        weekRow.addView(dayCell, cellParams);

        // 이번 달에 속하지 않는 빈 칸
        if (day < 1 || day > lastDay) {
            return;
        }

        // 날짜 숫자
        TextView dayText = new TextView(activity);

        dayText.setText(String.valueOf(day));

        dayText.setTextSize(13);

        dayText.setGravity(Gravity.CENTER);

        if (weekday == 0) {

            // 일요일
            dayText.setTextColor(
                    Color.parseColor("#F05B68")
            );

        } else if (weekday == 6) {

            // 토요일
            dayText.setTextColor(
                    Color.parseColor("#4B8EFF")
            );

        } else {

            dayText.setTextColor(
                    Color.parseColor("#252525")
            );
        }

        // 선택한 날짜는 노란색 원 표시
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

        // 해당 날짜에 일정이 있다면 작은 점 표시
        View dot = new View(activity);

        LinearLayout.LayoutParams dotParams =
                new LinearLayout.LayoutParams(
                        dp(4),
                        dp(4)
                );

        dotParams.topMargin = dp(2);

        int dotColor = getScheduleDotColor(day);

        if (dotColor == -1) {

            dot.setVisibility(View.INVISIBLE);

        } else {

            dot.setBackground(
                    createCircle(dotColor)
            );
        }

        dayCell.addView(dot, dotParams);

        // 날짜 클릭
        dayCell.setContentDescription(
                day + "일 하원 일정 조회"
        );

        dayCell.setOnClickListener(v -> {

            selectedDay = day;

            // 날짜 강조와 일별 카드 갱신
            renderCalendar();
        });
    }

    // 해당 날짜에 표시할 일정 점 색상

    private int getScheduleDotColor(int day) {

        String selectedKey = getDateKeyForDay(day);

        int dotColor = -1;

        for (ScheduleItem item : getDisplaySchedules()) {

            if (item.dateKey.equals(selectedKey)) {

                // 도움 일정이 있는 날짜는 보라색 우선
                if (item.type == TYPE_HELPING) {
                    return COLOR_PURPLE;
                }

                dotColor = COLOR_YELLOW;
            }
        }

        return dotColor;
    }


    // 선택한 날짜의 하원 일정 표시
    private void renderDailySchedules() {

        dailyCardsContainer.removeAllViews();

        // 다른 달로 이동한 후 아직 날짜를 선택하지 않음
        if (selectedDay == -1) {

            showEmptyMessage(
                    "날짜를 선택하면 하원 일정이 표시됩니다."
            );

            return;
        }

        String selectedKey =
                getDateKeyForDay(selectedDay);

        List<ScheduleItem> daySchedules =
                new ArrayList<>();

        // 선택 날짜와 일치하는 일정만 조회
        for (ScheduleItem item : getDisplaySchedules()) {

            if (item.dateKey.equals(selectedKey)) {
                daySchedules.add(item);
            }
        }

        if (daySchedules.isEmpty()) {

            showEmptyMessage(
                    "선택한 날짜에 하원 일정이 없습니다."
            );

            return;
        }

        emptyText.setVisibility(View.GONE);

        // 날짜 텍스트 생성
        Calendar selectedDate =
                (Calendar) visibleMonth.clone();

        selectedDate.set(
                Calendar.DAY_OF_MONTH,
                selectedDay
        );

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        "M월 d일 (E)",
                        Locale.KOREAN
                );

        String dateLabel =
                formatter.format(selectedDate.getTime());

        // 일정이 여러 건이면 각각 카드 생성
        for (ScheduleItem item : daySchedules) {

            View card = activity.getLayoutInflater().inflate(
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

            dateText.setText(dateLabel);

            timeText.setText(item.timeText);

            descriptionText.setText(
                    item.description
            );

            accent.setBackgroundColor(
                    item.type == TYPE_HELPING
                            ? COLOR_PURPLE
                            : COLOR_YELLOW
            );


            // 일정 카드의 취소 버튼
            TextView cancelButton = card.findViewById(
                    R.id.btn_home_daily_cancel
            );

            if (item.requestId == null
                    || !ReceivedRequestStore.canCancelAcceptedRequest(item.requestId)) {

                // 고정 테스트 일정은 실제 요청이 아니므로 취소 버튼 숨김
                cancelButton.setVisibility(View.GONE);

            } else {

                // 수락한 대리 하원 요청만 취소 가능
                cancelButton.setVisibility(View.VISIBLE);

                cancelButton.setOnClickListener(v ->
                        showCancelConfirmation(item.requestId)
                );
            }


            dailyCardsContainer.addView(card);
        }
    }

    // 대리 하원 일정 취소 확인창
    private void showCancelConfirmation(String requestId) {

        new AlertDialog.Builder(activity)
                .setTitle("대리 하원 취소")
                .setMessage("수락한 대리 하원 일정을 취소하시겠습니까?")
                .setNegativeButton("돌아가기", (dialog, which) -> {
                    dialog.dismiss();
                })
                .setPositiveButton("취소하기", (dialog, which) -> {

                    boolean canceled =
                            ReceivedRequestStore.cancelAcceptedRequest(
                                    requestId
                            );

                    if (canceled) {

                        Toast.makeText(
                                activity,
                                "대리 하원 일정이 취소되었습니다. (테스트)",
                                Toast.LENGTH_SHORT
                        ).show();

                        refreshSchedules();

                    } else {

                        Toast.makeText(
                                activity,
                                "현재 취소할 수 없는 요청입니다.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                })
                .show();
    }


    // 일정이 없을 때 안내 문구
    private void showEmptyMessage(String message) {

        emptyText.setText(message);

        emptyText.setVisibility(View.VISIBLE);
    }

    // 선택 날짜를 YYYY-MM-DD 형태로 변환
    private String getDateKeyForDay(int day) {

        Calendar date = (Calendar) visibleMonth.clone();

        date.set(Calendar.DAY_OF_MONTH, day);

        return getDateKey(date);
    }

    private String getDateKey(Calendar date) {

        return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                date.get(Calendar.YEAR),
                date.get(Calendar.MONTH) + 1,
                date.get(Calendar.DAY_OF_MONTH)
        );
    }

    // 노란 날짜 원, 일정 표시 점 생성
    private GradientDrawable createCircle(int color) {

        GradientDrawable drawable =
                new GradientDrawable();

        drawable.setShape(GradientDrawable.OVAL);

        drawable.setColor(color);

        return drawable;
    }

    // dp를 실제 픽셀로 변환
    private int dp(float value) {

        return Math.round(
                value * activity.getResources()
                        .getDisplayMetrics().density
        );
    }

    // 테스트용 하원 일정 준비
    private void prepareTestSchedules(Calendar today) {

        // 오늘 : 다른 보호자에게 맡긴 내 아이 일정
        addTestSchedule(
                today,
                "오후 4:00",
                "하원 · 이지은님 (지우 엄마)",
                TYPE_DELEGATED
        );

        // 이틀 뒤 : 내가 맡은 다른 아이 일정
        Calendar helpingDate = (Calendar) today.clone();

        helpingDate.add(Calendar.DAY_OF_MONTH, 2);

        addTestSchedule(
                helpingDate,
                "오후 5:00",
                "도움 · 김지우 (다른 아이 하원)",
                TYPE_HELPING
        );

        // 닷새 뒤 : 다른 보호자에게 맡긴 일정
        Calendar nextDate = (Calendar) today.clone();

        nextDate.add(Calendar.DAY_OF_MONTH, 5);

        addTestSchedule(
                nextDate,
                "오후 3:30",
                "하원 · 박소연님 (수아 엄마)",
                TYPE_DELEGATED
        );

        // 이전 달 조회 테스트용
        Calendar previousMonth = (Calendar) today.clone();

        previousMonth.add(Calendar.MONTH, -1);
        previousMonth.set(Calendar.DAY_OF_MONTH, 8);

        addTestSchedule(
                previousMonth,
                "오후 4:00",
                "하원 · 테스트 보호자",
                TYPE_DELEGATED
        );

        // 다음 달 조회 테스트용
        Calendar nextMonth = (Calendar) today.clone();

        nextMonth.add(Calendar.MONTH, 1);
        nextMonth.set(Calendar.DAY_OF_MONTH, 8);

        addTestSchedule(
                nextMonth,
                "오후 4:30",
                "도움 · 테스트 아동",
                TYPE_HELPING
        );
    }

    private void addTestSchedule(
            Calendar date,
            String time,
            String description,
            int type
    ) {

        testSchedules.add(
                new ScheduleItem(
                        getDateKey(date),
                        time,
                        description,
                        type
                )
        );
    }

    // 기존 테스트 일정과 수락한 하원 요청을 함께 가져오기
    private List<ScheduleItem> getDisplaySchedules() {

        // 기존 테스트 일정은 삭제하거나 변경하지 않음
        List<ScheduleItem> schedules =
                new ArrayList<>(testSchedules);

        SimpleDateFormat timeFormat =
                new SimpleDateFormat("a h:mm", Locale.KOREAN);

        // 수락한 하원 요청을 홈 일정에 추가
        for (ReceivedRequest request :
                ReceivedRequestStore.getAcceptedRequests()) {

            // 현재 테스트 사용자가 맡은 하원만 표시
            if (!DemoScenarioData.CURRENT_USER_UID.equals(request.guardianUid)
                    || request.pickupDateKey == null
                    || request.pickupTimeMillis <= 0L) {
                continue;
            }


            ScheduleItem acceptedSchedule = new ScheduleItem(
                    request.pickupDateKey,
                    timeFormat.format(
                            new Date(request.pickupTimeMillis)
                    ),
                    "도움 · " + request.childName
                            + " (" + request.guardianName + " 요청)",
                    TYPE_HELPING
            );

            // 해당 일정이 어떤 수락 요청인지 구별
            acceptedSchedule.requestId = request.id;

            schedules.add(acceptedSchedule);

        }

        return schedules;
    }

    // 다른 화면에서 돌아오거나 요청을 수락했을 때 캘린더 갱신
    public void refreshSchedules() {
        renderCalendar();
    }

}

