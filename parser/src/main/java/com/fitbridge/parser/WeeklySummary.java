package com.fitbridge.parser;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 월요일부터 7일씩 묶은 합계.
 *
 * @param start           월요일
 * @param summary         확정된 기록의 합계
 * @param unresolvedLines 그 주에서 확인이 필요하거나 해석하지 못한 줄 수
 */
public record WeeklySummary(LocalDate start, WorkoutSummary summary, int unresolvedLines) {

    public LocalDate end() {
        return start.plusDays(6);
    }

    /** 기록이나 확인할 줄이 있는 주를 날짜순으로 돌려준다. */
    public static List<WeeklySummary> of(ParsedMemo memo) {
        Map<LocalDate, List<WorkoutSession>> sessions = new TreeMap<>();
        for (WorkoutSession session : memo.sessions()) {
            sessions.computeIfAbsent(monday(session.date()), week -> new ArrayList<>()).add(session);
        }
        Map<LocalDate, Integer> unresolved = new TreeMap<>();
        for (MemoLine line : memo.lines()) {
            if (line.date() != null && line.verdict().isUnresolved()) {
                unresolved.merge(monday(line.date()), 1, Integer::sum);
                sessions.computeIfAbsent(monday(line.date()), week -> new ArrayList<>());
            }
        }
        return sessions.entrySet().stream()
                .map(week -> new WeeklySummary(
                        week.getKey(), WorkoutSummary.of(week.getValue()), unresolved.getOrDefault(week.getKey(), 0)))
                .toList();
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
