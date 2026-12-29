package com.fitbridge.parser;

import java.time.LocalDate;
import java.util.List;

/**
 * 하루 중 한 번의 운동.
 *
 * @param key       {@code 메모 구분값:날짜 줄 번호}
 * @param date      운동한 날짜
 * @param sequence  같은 날의 회차 (1부터 시작)
 * @param exercises 수행한 종목
 */
public record WorkoutSession(String key, LocalDate date, int sequence, List<Exercise> exercises) {

    public WorkoutSession {
        exercises = List.copyOf(exercises);
    }
}
