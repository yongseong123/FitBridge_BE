package com.fitbridge.api.workouts;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 저장한 기록을 엑셀에서 열 수 있는 CSV로 바꾼다. 세트 하나가 한 줄이다. */
final class WorkoutCsv {

    /** 엑셀이 UTF-8로 읽도록 맨 앞에 붙인다. */
    private static final String BOM = "\uFEFF";
    private static final String HEADER = "날짜,회차,종목(원문),표준 종목,세트 순서,결과,횟수,시간(초),거리(m),중량,단위,워밍업";

    private WorkoutCsv() {
    }

    static String write(List<SavedSession> sessions) {
        StringBuilder csv = new StringBuilder(BOM).append(HEADER).append("\r\n");
        for (SavedSession session : sessions) {
            for (ExerciseContent exercise : session.content().exercises()) {
                for (int i = 0; i < exercise.sets().size(); i++) {
                    csv.append(row(session, exercise, i)).append("\r\n");
                }
            }
        }
        return csv.toString();
    }

    private static String row(SavedSession session, ExerciseContent exercise, int index) {
        SetContent set = exercise.sets().get(index);
        String outcome = switch (set.outcome()) {
            case SUCCESS -> "성공";
            case FAILURE -> "실패";
            case UNKNOWN -> "모름";
        };
        return Stream.of(session.date(), session.sequence(), text(exercise.name()), text(exercise.standardName()), index + 1,
                        outcome, set.reps(), set.durationSeconds(), set.distanceMeters(),
                        set.weight() == null ? null : set.weight().toPlainString(), set.unit(), set.warmup() ? "예" : "")
                .map(value -> value == null ? "" : value.toString())
                .collect(Collectors.joining(","));
    }

    /** 사용자가 적은 글. 엑셀이 수식으로 실행하지 않게 하고, 쉼표와 따옴표를 감싼다. */
    private static String text(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return safe.matches("(?s).*[,\"\r\n].*") ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
    }
}
