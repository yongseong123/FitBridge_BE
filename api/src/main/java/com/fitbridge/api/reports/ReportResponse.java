package com.fitbridge.api.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.Totals;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSummary;

/**
 * 저장한 기록의 통계. 미리보기와 어긋나지 않도록 합계는 {@code parser}의 {@link WorkoutSummary}로만 계산한다.
 *
 * @param days 기록이 있는 날짜만 날짜순으로 담는다
 */
record ReportResponse(LocalDate start, LocalDate end, Totals totals, ReportExclusions exclusions, List<ReportDay> days) {

    static ReportResponse of(DateRange range, List<SavedSession> saved) {
        List<WorkoutSession> sessions = saved.stream().map(SavedSession::toWorkoutSession).toList();
        WorkoutSummary total = WorkoutSummary.of(sessions);
        Map<LocalDate, List<WorkoutSession>> byDate = new TreeMap<>();
        for (WorkoutSession session : sessions) {
            byDate.computeIfAbsent(session.date(), date -> new ArrayList<>()).add(session);
        }
        return new ReportResponse(range.start(), range.end(), Totals.of(total),
                new ReportExclusions(total.setsWithoutVolume(), total.unknownOutcomeSets()),
                byDate.entrySet().stream()
                        .map(day -> ReportDay.of(day.getKey(), WorkoutSummary.of(day.getValue())))
                        .toList());
    }

    /** 합계에서 빠진 세트 수 */
    record ReportExclusions(int setsWithoutVolume, int unknownOutcomeSets) {
    }

    record ReportDay(LocalDate date, int successfulSets, int successfulReps, BigDecimal volumeKg) {

        static ReportDay of(LocalDate date, WorkoutSummary summary) {
            return new ReportDay(date, summary.successfulSets(), summary.successfulReps(), summary.volumeKg());
        }
    }
}
