package com.fitbridge.parser;

import static com.fitbridge.parser.SetOutcome.FAILURE;
import static com.fitbridge.parser.SetOutcome.SUCCESS;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** README의 기준 예제. 입력은 직접 만든 합성 메모다. */
@DisplayName("기준 예제 메모")
class BaselineMemoTest {

    private static final String MEMO = """
            2026-12-21 가슴
            벤치프레스
            40kg × 10회
            60kg × 8회 × 2세트
            70kg 1회 실패
            다음주 72.5kg 도전

            2026-12-23 등
            랫풀다운 45kg 12회, 10회, 8회
            풀업 7/6/5
            휴식 90초
            """;

    private static final LocalDate CHEST_DAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate BACK_DAY = LocalDate.of(2026, 12, 23);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @Test
    @DisplayName("날짜별로 세션을 나눈다")
    void splitsSessionsByDate() {
        assertThat(parseConfirmed().sessions())
                .extracting(WorkoutSession::date)
                .containsExactly(CHEST_DAY, BACK_DAY);
    }

    @Test
    @DisplayName("벤치프레스: 세트 수를 펼치고 70kg 실패는 실패한 시도로 보존한다")
    void benchPressKeepsFailedAttempt() {
        assertThat(setsOf(parseConfirmed(), CHEST_DAY, "벤치프레스")).containsExactly(
                set(3, SUCCESS, 10, kg("40")),
                set(4, SUCCESS, 8, kg("60")),
                set(4, SUCCESS, 8, kg("60")),
                set(5, FAILURE, 1, kg("70")));
    }

    @Test
    @DisplayName("다음주 도전: 계획이므로 실적에서 제외하고 이유를 남긴다")
    void planIsExcluded() {
        ParsedMemo result = parseConfirmed();

        assertExcludedWithReason(result, 6);
    }

    @Test
    @DisplayName("랫풀다운: 한 번 적은 45kg을 세 세트에 모두 적용한다")
    void latPulldownSharesWeightAcrossSets() {
        assertThat(setsOf(parseConfirmed(), BACK_DAY, "랫풀다운")).containsExactly(
                set(9, SUCCESS, 12, kg("45")),
                set(9, SUCCESS, 10, kg("45")),
                set(9, SUCCESS, 8, kg("45")));
    }

    @Test
    @DisplayName("풀업: 슬래시의 뜻을 확인하기 전에는 확정하지 않고 이유를 알린다")
    void slashNotationNeedsReviewUntilConfirmed() {
        ParsedMemo result = parse(Map.of());

        MemoLine pullUp = line(result, 10);
        assertThat(pullUp.verdict()).isEqualTo(Verdict.REVIEW);
        assertThat(pullUp.reason().message()).isNotBlank();
        assertThat(allSets(result)).noneMatch(set -> set.lineNumber() == 10);
    }

    @Test
    @DisplayName("풀업: 확인한 뒤에는 3세트이며 외부 중량은 비워 둔다")
    void confirmedSlashNotationBecomesSetsWithoutWeight() {
        ParsedMemo result = parseConfirmed();

        assertThat(line(result, 10).verdict()).isEqualTo(Verdict.READY);
        assertThat(setsOf(result, BACK_DAY, "풀업")).containsExactly(
                set(10, SUCCESS, 7, null),
                set(10, SUCCESS, 6, null),
                set(10, SUCCESS, 5, null));
    }

    @Test
    @DisplayName("휴식: 운동 기록에 포함하지 않고 이유를 남긴다")
    void restIsExcluded() {
        assertExcludedWithReason(parseConfirmed(), 11);
    }

    @Test
    @DisplayName("빈 줄을 제외한 원문의 모든 줄을 줄 번호와 함께 보존한다")
    void keepsEveryOriginalLine() {
        assertThat(parseConfirmed().lines())
                .extracting(line -> line.number() + ":" + line.text())
                .containsExactly(
                        "1:2026-12-21 가슴",
                        "2:벤치프레스",
                        "3:40kg × 10회",
                        "4:60kg × 8회 × 2세트",
                        "5:70kg 1회 실패",
                        "6:다음주 72.5kg 도전",
                        "8:2026-12-23 등",
                        "9:랫풀다운 45kg 12회, 10회, 8회",
                        "10:풀업 7/6/5",
                        "11:휴식 90초");
    }

    @Test
    @DisplayName("확인 후 합계: 2일, 9세트, 74회, 실패 1건, 볼륨 2,710kg, 볼륨 제외 3세트")
    void summarizesConfirmedRecords() {
        WorkoutSummary summary = WorkoutSummary.of(parseConfirmed().sessions());

        assertThat(summary.workoutDays()).isEqualTo(2);
        assertThat(summary.successfulSets()).isEqualTo(9);
        assertThat(summary.successfulReps()).isEqualTo(74);
        assertThat(summary.failedAttempts()).isEqualTo(1);
        assertThat(summary.volumeKg()).isEqualByComparingTo("2710");
        assertThat(summary.setsWithoutVolume()).isEqualTo(3);
    }

    private ParsedMemo parseConfirmed() {
        return parse(Map.of("SLASH_MEANING:N(/N)+", "REPS_PER_SET"));
    }

    private ParsedMemo parse(Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", MEMO), LocalDate.of(2026, 12, 29), answers);
    }

    private static void assertExcludedWithReason(ParsedMemo result, int lineNumber) {
        MemoLine line = line(result, lineNumber);
        assertThat(line.verdict()).isEqualTo(Verdict.EXCLUDED);
        assertThat(line.reason().message()).isNotBlank();
        assertThat(allSets(result)).noneMatch(set -> set.lineNumber() == lineNumber);
    }

    private static List<Performed> setsOf(ParsedMemo result, LocalDate date, String exerciseName) {
        return result.sessions().stream()
                .filter(session -> session.date().equals(date))
                .flatMap(session -> session.exercises().stream())
                .filter(exercise -> exercise.name().equals(exerciseName))
                .flatMap(exercise -> exercise.sets().stream())
                .map(set -> set(set.lineNumber(), set.outcome(), set.reps(), set.weight()))
                .toList();
    }

    private static List<WorkoutSet> allSets(ParsedMemo result) {
        return result.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream())
                .toList();
    }

    private static MemoLine line(ParsedMemo result, int number) {
        return result.lines().stream()
                .filter(line -> line.number() == number)
                .findFirst()
                .orElseThrow(() -> new AssertionError(number + "번째 줄이 결과에 없습니다."));
    }

    private static Weight kg(String value) {
        return new Weight(new BigDecimal(value), Weight.Unit.KG);
    }

    /** 기준 예제에서 비교하는 세트의 값 */
    private record Performed(int lineNumber, SetOutcome outcome, int reps, Weight weight) {
    }

    private static Performed set(int lineNumber, SetOutcome outcome, int reps, Weight weight) {
        return new Performed(lineNumber, outcome, reps, weight);
    }
}
