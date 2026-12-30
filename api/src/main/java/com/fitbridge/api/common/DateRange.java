package com.fitbridge.api.common;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** 조회할 기간. 첫날과 마지막 날을 모두 포함한다. */
public record DateRange(LocalDate start, LocalDate end) {

    private static final int MAX_DAYS = 366;

    public DateRange {
        requireSupported(start);
        requireSupported(end);
        if (end.isBefore(start)) {
            throw ApiException.invalid("시작일이 종료일보다 늦습니다.");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw ApiException.invalid("한 번에 " + MAX_DAYS + "일까지 조회할 수 있습니다.");
        }
    }

    /** DB와 계산이 다룰 수 있는 날짜인지 확인한다. */
    public static LocalDate requireSupported(LocalDate date) {
        if (!isSupported(date)) {
            throw ApiException.invalid("1900년부터 2999년까지의 날짜를 쓸 수 있습니다.");
        }
        return date;
    }

    public static boolean isSupported(LocalDate date) {
        return date.getYear() >= 1900 && date.getYear() <= 2999;
    }
}
