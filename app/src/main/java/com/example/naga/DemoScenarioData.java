package com.example.naga;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class DemoScenarioData {

    private DemoScenarioData() {
        // 객체 생성 방지
    }

    // 테스트 유치원 및 반
    public static final String KG_ID = "test_kg";
    public static final String CLASS_ID = "test_class";
    public static final String CLASS_NAME = "테스트반";

    // 사용자 ID
    public static final String MOM_UID = "test_mom";
    public static final String HELPER_UID = "test_helper";
    public static final String MOM2_UID = "test_mom2";
    public static final String TEACHER_UID = "test_teacher";

    // 사용자 이름
    public static final String MOM_NAME = "요청 엄마";
    public static final String HELPER_NAME = "도우미";
    public static final String MOM2_NAME = "요청 엄마2";
    public static final String TEACHER_NAME = "테스트 교사";

    // 자녀 ID
    public static final String CHILD_A_ID = "test_child_a";
    public static final String CHILD_B_ID = "test_child_b";
    public static final String CHILD_C_ID = "test_child_c";

    // 자녀 이름
    public static final String CHILD_A_NAME = "아이A";
    public static final String CHILD_B_NAME = "아이B";
    public static final String CHILD_C_NAME = "아이C";

    // 현재 화면에서 사용할 테스트 사용자
    public static final String CURRENT_USER_UID = HELPER_UID;

    // 하원 진행 상태
    public static final int PICKUP_WAITING = 10;
    public static final int PICKUP_MOVING = 20;
    public static final int PICKUP_HANDED_OVER = 30;
    public static final int PICKUP_ARRIVED_HOME = 40;
    public static final int PICKUP_ABSENT = 90;

    // 하원 요청 상태
    public static final int REQUEST_PENDING = 10;
    public static final int REQUEST_ACCEPTED = 20;
    public static final int REQUEST_CANCELED = 80;
    public static final int REQUEST_EXPIRED = 90;

    // 개별 보호자의 요청 응답
    public static final int RESPONSE_WAITING = 0;
    public static final int RESPONSE_ACCEPTED = 1;
    public static final int RESPONSE_REJECTED = 2;
    public static final int RESPONSE_EXPIRED = 3;

    // 한국 시간 기준 날짜
    public static String todayDate() {
        SimpleDateFormat format =
                new SimpleDateFormat("yyyy-MM-dd", Locale.US);

        format.setTimeZone(
                TimeZone.getTimeZone("Asia/Seoul")
        );

        return format.format(new Date());
    }

    // 백엔드와 같은 형태의 하원 ID 생성
    public static String todayPickupId(String childId) {
        SimpleDateFormat format =
                new SimpleDateFormat("yyyyMMdd", Locale.US);

        format.setTimeZone(
                TimeZone.getTimeZone("Asia/Seoul")
        );

        return childId + "_" + format.format(new Date());
    }
}

