package com.fitbridge.api.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.workouts.Totals;
import com.fitbridge.parser.BodyPart;
import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.ExerciseNames;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
import com.fitbridge.parser.WorkoutSummary;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 저장한 기록의 통계. 미리보기와 어긋나지 않도록 합계는 {@code parser}의 {@link WorkoutSummary}로만 계산한다.
 *
 * @param days      기록이 있는 날짜만 날짜순으로 담는다
 * @param bodyParts 기록이 있는 부위. 부위를 모르는 종목은 {@code bodyPart}가 {@code null}인 한 줄로 모아 마지막에 둔다
 * @param exercises 기록에 처음 나온 순서
 * @param trend     이 기간까지 이어진 기간들의 합계를 오래된 것부터. 기록이 없는 기간은 0이고, 마지막이 이 기간이다
 * @param progress  월간 통계에만 있다. 주간이면 {@code null}
 */
record ReportResponse(
        LocalDate start,
        LocalDate end,
        Totals totals,
        ReportExclusions exclusions,
        List<ReportDay> days,
        List<BodyPartTotal> bodyParts,
        List<ExerciseTotal> exercises,
        RepDistribution reps,
        List<PeriodTotal> trend,
        @Schema(nullable = true) MonthlyProgress progress) {

    /** @param periods 이어진 기간들. 마지막이 통계를 낼 기간이다 */
    static ReportResponse of(List<DateRange> periods, List<WorkoutSession> saved, boolean monthly) {
        DateRange range = periods.getLast();
        List<WorkoutSession> sessions = within(range, saved);
        WorkoutSummary total = WorkoutSummary.of(sessions);
        return new ReportResponse(range.start(), range.end(), Totals.of(total),
                new ReportExclusions(total.setsWithoutVolume(), total.unknownOutcomeSets()),
                sessions.stream().map(WorkoutSession::date).distinct()
                        .map(date -> ReportDay.of(date, within(new DateRange(date, date), sessions)))
                        .toList(),
                BodyPartTotal.of(sessions),
                splitBy(sessions, ReportResponse::exerciseKey).values().stream().map(ExerciseTotal::of).toList(),
                RepDistribution.of(sessions),
                periods.stream()
                        .map(period -> PeriodTotal.of(period, WorkoutSummary.of(within(period, saved))))
                        .toList(),
                monthly ? MonthlyProgress.of(periods, saved) : null);
    }

    static List<WorkoutSession> within(DateRange range, List<WorkoutSession> sessions) {
        return sessions.stream()
                .filter(session -> !session.date().isBefore(range.start()) && !session.date().isAfter(range.end()))
                .toList();
    }

    /** 종목마다 값을 구해 같은 값끼리 모은다. 기록에 처음 나온 순서를 지킨다. */
    static <K> Map<K, List<WorkoutSession>> splitBy(List<WorkoutSession> sessions, Function<Exercise, K> key) {
        Map<K, List<WorkoutSession>> groups = new LinkedHashMap<>();
        for (WorkoutSession session : sessions) {
            for (Exercise exercise : session.exercises()) {
                groups.computeIfAbsent(key.apply(exercise), group -> new ArrayList<>())
                        .add(new WorkoutSession(session.key(), session.date(), session.sequence(), List.of(exercise)));
            }
        }
        return groups;
    }

    /** 표준 이름이 같으면 같은 종목이다. 모르는 종목은 적힌 이름으로 모으고 띄어쓰기는 구분하지 않는다. */
    static String exerciseKey(Exercise exercise) {
        return ExerciseNames.normalize(displayName(exercise));
    }

    /** 한 종목만 담은 기록들의 이름. 여러 가지로 적었으면 먼저 적은 이름을 쓴다. */
    static String exerciseName(List<WorkoutSession> sessions) {
        return displayName(sessions.getFirst().exercises().getFirst());
    }

    private static String displayName(Exercise exercise) {
        return exercise.standardName() != null ? exercise.standardName() : exercise.name();
    }

    /** 합계에서 빠진 세트 수 */
    record ReportExclusions(int setsWithoutVolume, int unknownOutcomeSets) {
    }

    record ReportDay(LocalDate date, int successfulSets, int successfulReps, BigDecimal volumeKg) {

        static ReportDay of(LocalDate date, List<WorkoutSession> sessions) {
            WorkoutSummary summary = WorkoutSummary.of(sessions);
            return new ReportDay(date, summary.successfulSets(), summary.successfulReps(), summary.volumeKg());
        }
    }

    record PeriodTotal(LocalDate start, LocalDate end, int successfulSets, int successfulReps, BigDecimal volumeKg) {

        static PeriodTotal of(DateRange period, WorkoutSummary summary) {
            return new PeriodTotal(period.start(), period.end(),
                    summary.successfulSets(), summary.successfulReps(), summary.volumeKg());
        }
    }

    record ExerciseTotal(String name, int successfulSets, int successfulReps, BigDecimal volumeKg) {

        static ExerciseTotal of(List<WorkoutSession> sessions) {
            WorkoutSummary summary = WorkoutSummary.of(sessions);
            return new ExerciseTotal(exerciseName(sessions),
                    summary.successfulSets(), summary.successfulReps(), summary.volumeKg());
        }
    }

    record BodyPartTotal(
            @Schema(nullable = true) BodyPart bodyPart, int successfulSets, int successfulReps, BigDecimal volumeKg) {

        static List<BodyPartTotal> of(List<WorkoutSession> sessions) {
            return splitBy(sessions, exercise -> ExerciseNames.bodyPart(displayName(exercise))).entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(entry -> {
                        WorkoutSummary summary = WorkoutSummary.of(entry.getValue());
                        return new BodyPartTotal(entry.getKey(),
                                summary.successfulSets(), summary.successfulReps(), summary.volumeKg());
                    })
                    .toList();
        }
    }

    /**
     * 성공한 세트를 한 세트의 횟수로 나눈 개수
     *
     * @param setsWithoutReps 시간으로 한 운동처럼 횟수가 없어 어느 구간에도 넣지 않은 성공 세트 수
     */
    record RepDistribution(List<RepRange> ranges, int setsWithoutReps) {

        private static final int LOW_MAX = 5;
        private static final int MIDDLE_MAX = 12;

        static RepDistribution of(List<WorkoutSession> sessions) {
            List<WorkoutSet> successes = sessions.stream()
                    .flatMap(session -> session.exercises().stream())
                    .flatMap(exercise -> exercise.sets().stream())
                    .filter(set -> set.outcome() == SetOutcome.SUCCESS)
                    .toList();
            List<Integer> reps = successes.stream().map(WorkoutSet::reps).filter(count -> count != null).toList();
            return new RepDistribution(
                    List.of(RepRange.of(0, LOW_MAX, reps),
                            RepRange.of(LOW_MAX + 1, MIDDLE_MAX, reps),
                            RepRange.of(MIDDLE_MAX + 1, null, reps)),
                    successes.size() - reps.size());
        }
    }

    /** @param maxReps 이 횟수까지 포함한다. 끝이 없으면 {@code null} */
    record RepRange(int minReps, @Schema(nullable = true) Integer maxReps, int sets) {

        static RepRange of(int min, Integer max, List<Integer> reps) {
            return new RepRange(min, max,
                    (int) reps.stream().filter(count -> count >= min && (max == null || count <= max)).count());
        }
    }
}
