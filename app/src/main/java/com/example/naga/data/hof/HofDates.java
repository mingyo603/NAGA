package com.example.naga.data.hof;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** 명예의 전당 월 계산 (한국 시간 기준) */
public final class HofDates {

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    private HofDates() {
    }

    /** year_month 필드용 "2026-11" */
    public static String yearMonth(Date date) {
        return format("yyyy-MM", date);
    }

    /** 문서 ID용 "202611" */
    public static String compactMonth(Date date) {
        return format("yyyyMM", date);
    }

    /** 이번 달 "2026-11" */
    public static String thisYearMonth() {
        return yearMonth(new Date());
    }

    private static String format(String pattern, Date date) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(date);
    }
}
