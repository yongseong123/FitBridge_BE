package com.fitbridge.api.reports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.reports.ReportResponse.ReportDay;
import com.fitbridge.api.workouts.WeightItem;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
import com.fitbridge.parser.WorkoutSummary;

/**
 * 한 달 동안 얼마나 나아갔는지 보여주는 값
 *
 * @param cumulative         1일부터 그날까지의 합계. 기록이 없는 날도 빠짐없이 담는다
 * @param previousCumulative 지난달의 같은 값
 * @param topWeights         이번 달에 자주 한 종목의 최고 중량. {@code trend}와 같은 기간에서 두 번 이상 한 종목만 담는다
 */
record MonthlyProgress(
        List<ReportDay> cumulative, List<ReportDay> previousCumulative, List<ExerciseWeights> topWeights) {

    private static final int MAX_EXERCISES = 4;

    static MonthlyProgress of(List<DateRange> months, List<WorkoutSession> saved) {
        return new MonthlyProgress(
                cumulative(months.getLast(), saved),
                months.size() > 1 ? cumulative(months.get(months.size() - 2), saved) : List.of(),
                topWeights(months.getLast(), saved));
    }

    private static List<ReportDay> cumulative(DateRange month, List<WorkoutSession> saved) {
        List<WorkoutSession> sessions = SessionGroups.within(month, saved);
        Set<LocalDate> workoutDays = sessions.stream().map(WorkoutSession::date).collect(Collectors.toSet());
        List<ReportDay> result = new ArrayList<>();
        for (LocalDate date = month.start(); !date.isAfter(month.end()); date = date.plusDays(1)) {
            // 기록이 없는 날은 전날까지의 합계와 같으므로 다시 더하지 않는다.
            result.add(result.isEmpty() || workoutDays.contains(date)
                    ? ReportDay.of(date, SessionGroups.within(new DateRange(month.start(), date), sessions))
                    : result.getLast().on(date));
        }
        return List.copyOf(result);
    }

    /** 이번 달에 한 날이 많은 종목부터, 같으면 볼륨이 큰 종목부터 고른다. */
    private static List<ExerciseWeights> topWeights(DateRange month, List<WorkoutSession> saved) {
        Map<String, List<WorkoutSession>> all = SessionGroups.byExercise(saved);
        return SessionGroups.byExercise(SessionGroups.within(month, saved)).entrySet().stream()
                .map(entry -> Map.entry(entry.getKey(), WorkoutSummary.of(entry.getValue())))
                .sorted(Comparator
                        .comparing((Map.Entry<String, WorkoutSummary> entry) -> entry.getValue().workoutDays())
                        .thenComparing(entry -> entry.getValue().volumeKg())
                        .reversed())
                .map(entry -> ExerciseWeights.of(all.get(entry.getKey())))
                .filter(exercise -> exercise.days().size() > 1)
                .limit(MAX_EXERCISES)
                .toList();
    }

    /** @param days 중량을 들어 성공한 날만 날짜순으로 담는다 */
    record ExerciseWeights(String name, List<TopWeight> days) {

        static ExerciseWeights of(List<WorkoutSession> sessions) {
            Map<LocalDate, Weight> heaviest = new TreeMap<>();
            for (WorkoutSession session : sessions) {
                session.exercises().stream()
                        .flatMap(exercise -> exercise.sets().stream())
                        .filter(set -> set.outcome() == SetOutcome.SUCCESS)
                        .map(WorkoutSet::weight)
                        .filter(weight -> weight != null && weight.value().signum() > 0)
                        .forEach(weight -> heaviest.merge(session.date(), weight,
                                (a, b) -> a.inKg().compareTo(b.inKg()) >= 0 ? a : b));
            }
            return new ExerciseWeights(SessionGroups.exerciseName(sessions), heaviest.entrySet().stream()
                    .map(day -> TopWeight.of(day.getKey(), day.getValue()))
                    .toList());
        }
    }

    /**
     * @param weight   메모에 적힌 값과 단위
     * @param weightKg 단위가 달라도 견줄 수 있게 환산한 값. 소수 첫째 자리까지 반올림
     */
    record TopWeight(LocalDate date, WeightItem weight, BigDecimal weightKg) {

        static TopWeight of(LocalDate date, Weight weight) {
            return new TopWeight(date, new WeightItem(weight.value(), weight.unit()),
                    weight.inKg().setScale(1, RoundingMode.HALF_UP));
        }
    }
}
