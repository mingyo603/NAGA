package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Calendar;

public class PickupEditActivity extends AppCompatActivity {

    // 기존 화면에서 받을 데이터
    public static final String EXTRA_SAVED_ADDRESSES =
            "saved_addresses";
    public static final String EXTRA_CURRENT_ADDRESS =
            "current_address";
    public static final String EXTRA_REQUEST_MESSAGE =
            "request_message";

    public static final String EXTRA_CURRENT_DATE_TIME =
            "current_pickup_date_time";

    // 수정 후 돌려줄 데이터
    public static final String EXTRA_DATE_TIME_CHANGED =
            "date_time_changed";
    public static final String EXTRA_ADDRESS_CHANGED =
            "address_changed";
    public static final String EXTRA_MESSAGE_CHANGED =
            "message_changed";
    public static final String EXTRA_DATE_TIME =
            "pickup_date_time";
    public static final String EXTRA_ADDRESS =
            "pickup_address";
    public static final String EXTRA_MESSAGE =
            "pickup_message";

    private Calendar today;
    private Calendar selectedDate;
    private Calendar windowStart;
    private Calendar lastAllowedDate;

    private LinearLayout dateContainer;
    private LinearLayout addressContainer;
    private TimePicker timePicker;
    private EditText messageEdit;

    private String selectedAddress;
    private String originalMessage;

    private boolean dateTimeChanged = false;
    private boolean addressChanged = false;
    private boolean updatingTime = false;

    private int validHour;
    private int validMinute;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_pickup_edit);


        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.pickup_edit_root),
                (view, insets) -> {

                    // 상태바 및 시스템 내비게이션 바 영역
                    Insets bars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );

                    // 키보드가 차지하는 영역
                    Insets ime = insets.getInsets(
                            WindowInsetsCompat.Type.ime()
                    );

                    view.setPadding(
                            bars.left,
                            bars.top,
                            bars.right,
                            Math.max(bars.bottom, ime.bottom)
                    );

                    return insets;
                }
        );


        today = Calendar.getInstance();
        selectedDate = (Calendar) today.clone();
        windowStart = (Calendar) today.clone();

        // 오늘 포함 7일까지만 선택 가능
        lastAllowedDate = (Calendar) today.clone();
        lastAllowedDate.add(Calendar.DATE, 6);

        // 이전에 저장한 날짜·시간 불러오기
        long previousDateTime = getIntent().getLongExtra(
                EXTRA_CURRENT_DATE_TIME,
                -1L
        );

        // 이전 선택값이 아직 미래라면 복원

// 이전 선택값이 허용된 7일 범위에 있으면 복원
        if (previousDateTime > System.currentTimeMillis()) {

            Calendar previous = Calendar.getInstance();
            previous.setTimeInMillis(previousDateTime);

            if (isAllowedDate(previous)) {

                selectedDate.setTimeInMillis(previousDateTime);

                // 날짜 5개씩 표시하므로 선택 날짜가
                // 5~6일 후라면 두 번째 묶음을 보여줌
                Calendar fourthDay = (Calendar) today.clone();
                fourthDay.add(Calendar.DATE, 4);

                if (compareDates(previous, fourthDay) > 0) {
                    windowStart.add(Calendar.DATE, 5);
                }
            }
        }


        dateContainer = findViewById(R.id.layout_edit_dates);
        addressContainer =
                findViewById(R.id.layout_edit_saved_addresses);

        timePicker = findViewById(R.id.time_picker_edit);
        messageEdit = findViewById(R.id.edit_pickup_message);

        // 기존 요청 메시지 불러오기
        originalMessage = getIntent().getStringExtra(
                EXTRA_REQUEST_MESSAGE
        );

        if (originalMessage == null) {
            originalMessage = "";
        }

        messageEdit.setText(originalMessage);

        // 기존 선택 주소 불러오기
        selectedAddress = getIntent().getStringExtra(
                EXTRA_CURRENT_ADDRESS
        );

        setupDateSelection();
        setupTimePicker();
        setupSavedAddresses();
        setupExpandableCards();

        // 수정 완료 버튼
        findViewById(R.id.btn_pickup_edit_save)
                .setOnClickListener(v -> returnEditedData());

        // 상단 뒤로가기
        findViewById(R.id.btn_pickup_edit_back)
                .setOnClickListener(v -> returnEditedData());

        // 휴대폰 시스템 뒤로가기
        getOnBackPressedDispatcher().addCallback(
                this,
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        returnEditedData();
                    }
                }
        );
    }

    // 날짜 목록과 이동 버튼

    private void setupDateSelection() {

        refreshDateRow();

        findViewById(R.id.btn_edit_prev_dates)
                .setOnClickListener(v -> {

                    // 첫 번째 날짜 묶음보다 이전으로 이동하지 않음
                    if (compareDates(windowStart, today) <= 0) {
                        return;
                    }

                    windowStart.add(Calendar.DATE, -5);
                    refreshDateRow();
                });

        findViewById(R.id.btn_edit_next_dates)
                .setOnClickListener(v -> {

                    Calendar nextStart =
                            (Calendar) windowStart.clone();

                    nextStart.add(Calendar.DATE, 5);

                    // 허용된 마지막 날짜를 넘는 묶음으로 이동 금지
                    if (compareDates(nextStart, lastAllowedDate) > 0) {
                        return;
                    }

                    windowStart = nextStart;
                    refreshDateRow();
                });
    }


    // 날짜 5개를 직접 생성
    private void refreshDateRow() {

        dateContainer.removeAllViews();
        // 이전·다음 날짜 버튼 활성화 상태
        View prevButton = findViewById(R.id.btn_edit_prev_dates);
        View nextButton = findViewById(R.id.btn_edit_next_dates);

        boolean canPrev = compareDates(windowStart, today) > 0;

        Calendar nextStart = (Calendar) windowStart.clone();
        nextStart.add(Calendar.DATE, 5);

        boolean canNext =
                compareDates(nextStart, lastAllowedDate) <= 0;

        prevButton.setEnabled(canPrev);
        nextButton.setEnabled(canNext);

        prevButton.setAlpha(canPrev ? 1f : 0.35f);
        nextButton.setAlpha(canNext ? 1f : 0.35f);

        String[] weekNames = {
                "", "일", "월", "화", "수", "목", "금", "토"
        };

        for (int i = 0; i < 5; i++) {

            Calendar day = (Calendar) windowStart.clone();
            day.add(Calendar.DATE, i);

            boolean isUnavailable = !isAllowedDate(day);
            boolean isSelected =
                    !isUnavailable && compareDates(day, selectedDate) == 0;

            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER);

            LinearLayout.LayoutParams columnParams =
                    new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1
                    );

            TextView dateText = new TextView(this);
            dateText.setText(
                    String.valueOf(day.get(Calendar.DAY_OF_MONTH))
            );
            dateText.setTextSize(16);
            dateText.setGravity(Gravity.CENTER);

            int dateColor = isUnavailable
                    ? Color.parseColor("#BBBBBB")
                    : Color.parseColor("#333333");

            dateText.setTextColor(
                    isSelected ? Color.WHITE : dateColor
            );

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(
                    isSelected
                            ? Color.parseColor("#FFAD00")
                            : Color.TRANSPARENT
            );

            dateText.setBackground(circle);

            LinearLayout.LayoutParams dateParams =
                    new LinearLayout.LayoutParams(
                            dp(36),
                            dp(36)
                    );

            column.addView(dateText, dateParams);

            TextView weekText = new TextView(this);
            weekText.setText(
                    weekNames[day.get(Calendar.DAY_OF_WEEK)]
            );
            weekText.setTextSize(11);
            weekText.setGravity(Gravity.CENTER);
            weekText.setTextColor(
                    isUnavailable
                            ? Color.parseColor("#BBBBBB")
                            : Color.parseColor("#888888")
            );

            column.addView(weekText);

            if (!isUnavailable) {
                column.setOnClickListener(v -> {
                    selectedDate = (Calendar) day.clone();
                    dateTimeChanged = true;

                    validateCurrentTime();
                    refreshDateRow();
                });
            } else {
                column.setEnabled(false);
            }

            dateContainer.addView(column, columnParams);
        }
    }

    // 오늘부터 6일 후까지 허용
    private boolean isAllowedDate(Calendar day) {
        return compareDates(day, today) >= 0
                && compareDates(day, lastAllowedDate) <= 0;
    }

    // 날짜 비교: 시간은 제외
    private int compareDates(Calendar a, Calendar b) {

        int yearCompare = Integer.compare(
                a.get(Calendar.YEAR),
                b.get(Calendar.YEAR)
        );

        if (yearCompare != 0) {
            return yearCompare;
        }

        return Integer.compare(
                a.get(Calendar.DAY_OF_YEAR),
                b.get(Calendar.DAY_OF_YEAR)
        );
    }

    // Spinner 방식 시간 선택
    private void setupTimePicker() {


        timePicker.setIs24HourView(false);

// 이전에 저장한 날짜·시간 확인
        long previousDateTime = getIntent().getLongExtra(
                EXTRA_CURRENT_DATE_TIME,
                -1L
        );

        Calendar previousForTime = Calendar.getInstance();
        previousForTime.setTimeInMillis(previousDateTime);

        if (previousDateTime > System.currentTimeMillis()
                && isAllowedDate(previousForTime)) {

            // 이전에 선택한 시간 복원
            Calendar previous = Calendar.getInstance();
            previous.setTimeInMillis(previousDateTime);

            validHour = previous.get(Calendar.HOUR_OF_DAY);
            validMinute = previous.get(Calendar.MINUTE);

        } else {

            // 처음 수정 화면에 들어온 경우 기존 초기화 방식 사용
            Calendar nextMinute = Calendar.getInstance();
            nextMinute.add(Calendar.MINUTE, 1);

            if (compareDates(nextMinute, today) > 0) {
                validHour = 23;
                validMinute = 59;
            } else {
                validHour = nextMinute.get(Calendar.HOUR_OF_DAY);
                validMinute = nextMinute.get(Calendar.MINUTE);
            }
        }

        setPickerTime(validHour, validMinute);


        timePicker.setOnTimeChangedListener(
                (view, hour, minute) -> {

                    if (updatingTime) {
                        return;
                    }

                    if (!isValidTime(hour, minute)) {

                        Toast.makeText(
                                this,
                                "이미 지난 시간은 선택할 수 없어요.",
                                Toast.LENGTH_SHORT
                        ).show();

                        setPickerTime(validHour, validMinute);
                        return;
                    }

                    validHour = hour;
                    validMinute = minute;
                    dateTimeChanged = true;
                }
        );
    }

    private void setPickerTime(int hour, int minute) {

        updatingTime = true;

        timePicker.setHour(hour);
        timePicker.setMinute(minute);

        updatingTime = false;
    }

    private boolean isValidTime(int hour, int minute) {

        Calendar chosen = (Calendar) selectedDate.clone();

        chosen.set(Calendar.HOUR_OF_DAY, hour);
        chosen.set(Calendar.MINUTE, minute);
        chosen.set(Calendar.SECOND, 0);
        chosen.set(Calendar.MILLISECOND, 0);

        return chosen.after(Calendar.getInstance());
    }

    private void validateCurrentTime() {

        if (isValidTime(
                timePicker.getHour(),
                timePicker.getMinute()
        )) {
            return;
        }

        Calendar nextMinute = Calendar.getInstance();
        nextMinute.add(Calendar.MINUTE, 1);

        if (compareDates(nextMinute, selectedDate) == 0) {
            validHour = nextMinute.get(Calendar.HOUR_OF_DAY);
            validMinute = nextMinute.get(Calendar.MINUTE);
            setPickerTime(validHour, validMinute);
        }
    }

    // 저장된 주소 목록
    private void setupSavedAddresses() {

        addressContainer.removeAllViews();

        ArrayList<String> addresses =
                getIntent().getStringArrayListExtra(
                        EXTRA_SAVED_ADDRESSES
                );

        // DB가 아직 연결되지 않았으면 임의 주소를 만들지 않음
        if (addresses == null || addresses.isEmpty()) {
            return;
        }

        for (String address : addresses) {

            TextView addressText = new TextView(this);

            addressText.setText(address);
            addressText.setTextSize(14);
            addressText.setTextColor(
                    Color.parseColor("#333333")
            );

            addressText.setPadding(
                    dp(12), dp(12), dp(12), dp(12)
            );

            addressText.setOnClickListener(v -> {
                selectedAddress = address;
                addressChanged = true;
                setupSavedAddresses();
            });

            GradientDrawable background =
                    new GradientDrawable();

            background.setCornerRadius(dp(12));
            background.setColor(
                    address.equals(selectedAddress)
                            ? Color.parseColor("#FFF5E2")
                            : Color.WHITE
            );

            addressText.setBackground(background);
            addressContainer.addView(addressText);
        }
    }

    // 카드 펼침 및 접힘
    private void setupExpandableCards() {

        setupExpandableCard(
                R.id.header_edit_time,
                R.id.content_edit_time,
                R.id.icon_edit_time_arrow
        );

        setupExpandableCard(
                R.id.header_edit_location,
                R.id.content_edit_location,
                R.id.icon_edit_location_arrow
        );
    }

    private void setupExpandableCard(
            int headerId,
            int contentId,
            int arrowId
    ) {

        View header = findViewById(headerId);
        View content = findViewById(contentId);
        ImageView arrow = findViewById(arrowId);

        header.setOnClickListener(v -> {

            boolean currentlyVisible =
                    content.getVisibility() == View.VISIBLE;

            content.setVisibility(
                    currentlyVisible ? View.GONE : View.VISIBLE
            );

            arrow.setImageResource(
                    currentlyVisible
                            ? R.drawable.ic_chev_down
                            : R.drawable.ic_chev_up
            );
        });
    }

    // 뒤로갈 때 변경값 반환
    private void returnEditedData() {

        Intent result = new Intent();

        Calendar chosenDateTime =
                (Calendar) selectedDate.clone();

        chosenDateTime.set(
                Calendar.HOUR_OF_DAY,
                timePicker.getHour()
        );
        chosenDateTime.set(
                Calendar.MINUTE,
                timePicker.getMinute()
        );
        chosenDateTime.set(Calendar.SECOND, 0);
        chosenDateTime.set(Calendar.MILLISECOND, 0);

        // 날짜·시간 변경 여부
        result.putExtra(
                EXTRA_DATE_TIME_CHANGED,
                dateTimeChanged
        );

        // 실제로 변경한 날짜·시간이 유효할 때만 반영
        if (dateTimeChanged) {

            if (!chosenDateTime.after(Calendar.getInstance())) {
                Toast.makeText(
                        this,
                        "미래 날짜와 시간을 선택해 주세요.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            // 허용된 7일 범위인지 최종 확인
            if (!isAllowedDate(chosenDateTime)) {
                Toast.makeText(
                        this,
                        "하원 날짜는 오늘부터 7일 이내로 선택해 주세요.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            result.putExtra(
                    EXTRA_DATE_TIME,
                    chosenDateTime.getTimeInMillis()
            );
        }

        // 주소 변경 여부 및 변경된 주소
        result.putExtra(
                EXTRA_ADDRESS_CHANGED,
                addressChanged
        );

        if (addressChanged && selectedAddress != null) {
            result.putExtra(EXTRA_ADDRESS, selectedAddress);
        }

        // 메시지 변경 여부 및 변경된 메시지
        String newMessage =
                messageEdit.getText().toString();

        boolean messageChanged =
                !newMessage.equals(originalMessage);

        result.putExtra(
                EXTRA_MESSAGE_CHANGED,
                messageChanged
        );

        if (messageChanged) {
            result.putExtra(EXTRA_MESSAGE, newMessage);
        }

        setResult(RESULT_OK, result);
        finish();
    }

    private int dp(float value) {
        return Math.round(
                value * getResources()
                        .getDisplayMetrics().density
        );
    }
}
