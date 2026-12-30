package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 읽지 못했거나 기록하지 않은 줄 다음의 세트를 앞 종목, 앞 날짜, 앞 중량으로 잘못 기록하지 않는지 확인한다. */
class UnreadLineTest {

    private static final String SLASH = "SLASH_MEANING:N(/N)+";

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "~~스쿼트~~", "- ~~스쿼트~~", "~~스쿼트 80kg 5회~~", "스쿼트 ~~80kg~~ 85kg 5회", "- [ ] 스쿼트", "- [ ] 스쿼트 80kg 5회",
            "□ 스쿼트", "스쿼트 (보조 20kg) 8회", "스쿼트 -20kg 8회", "스쿼트 실패", "스쿼트 60kg 10회 휴식 없이 8회", "다음주 스쿼트"})
    @DisplayName("종목 이름이 있는 줄을 기록하지 못하면 다음 세트를 앞 종목에 넣지 않는다")
    void endsExercise(String line) {
        ParsedMemo result = parse("벤치프레스\n60kg 10회\n" + line + "\n6회\n풀업 5회", Map.of());

        assertThat(sets(result)).containsExactly("벤치프레스 10@60", "풀업 5");
        assertThat(result.lines().get(4).reason()).isEqualTo(ReasonCode.NO_EXERCISE);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"무슨 말인지 모르는 줄 99", "새로 산 신발 270", "사물함 12, 34"})
    @DisplayName("종목인지 알 수 없는 글과 뜻 모를 숫자만 있는 줄을 다음 세트의 종목 이름으로 쓰지 않는다")
    void doesNotNameExercise(String line) {
        ParsedMemo result = parse("벤치프레스\n60kg 10회\n" + line + "\n70kg 5회\n풀업 5회", Map.of());

        assertThat(sets(result)).containsExactly("벤치프레스 10@60", "풀업 5");
        assertThat(result.lines().get(3).verdict()).isEqualTo(Verdict.UNPARSED);
        assertThat(result.lines().get(4).reason()).isEqualTo(ReasonCode.NO_EXERCISE);
    }

    @Test
    @DisplayName("날짜 뒤에 종목인지 알 수 없는 글과 숫자가 있어도 날짜는 읽고, 그 글을 종목 이름으로 쓰지 않는다")
    void keepsDateBeforeUnsureName() {
        ParsedMemo result = parser.parse(new Memo("memo-1", "2026-12-21 헬스장 3호점\n60kg 10회\n벤치 60kg 8회"),
                LocalDate.of(2026, 12, 29), Map.of());

        assertThat(sets(result)).containsExactly("벤치 8@60");
        assertThat(result.sessions().getFirst().date()).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(result.lines().get(1).reason()).isEqualTo(ReasonCode.NO_EXERCISE);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            스쿼트 99;70kg 5회      | 스쿼트 5@70
            페이스풀 20kg;15회      | 페이스풀 15@20
            페이스풀 3세트;20kg 15회 3세트 | 페이스풀 15@20
            """)
    @DisplayName("아는 종목이거나 단위를 함께 적었으면 다음 세트의 종목 이름으로 쓴다")
    void keepsNamedExercise(String memo, String expected) {
        assertThat(sets(parse(memo.replace(';', '\n'), Map.of()))).isNotEmpty().containsOnly(expected);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"~~스쿼트~~", "- [ ] 스쿼트"})
    @DisplayName("기록하지 못한 제목 다음의 세트를 그 앞의 제목에 넣지 않는다")
    void doesNotUseEarlierTitle(String line) {
        assertThat(sets(parse("벤치프레스\n" + line + "\n80kg 5회", Map.of()))).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"~~2026-12-22~~", "~~12/22 하체~~", "- [ ] 2026-12-22 하체"})
    @DisplayName("지웠거나 하지 않은 날짜 아래의 기록을 앞 날짜에 넣지 않는다")
    void endsDate(String line) {
        ParsedMemo result = parse("벤치 60kg 10회\n" + line + "\n스쿼트 80kg 5회", Map.of());

        assertThat(sets(result)).containsExactly("벤치 10@60");
        assertThat(result.lines().getLast().reason()).isEqualTo(ReasonCode.NO_DATE);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"~~70kg 8회~~", "70kg 10회 휴식 없이 8회", "(보조 20kg) 8회", "오늘은 70kg 8회"})
    @DisplayName("이름 없는 세트를 읽지 못하면 다음 세트에 그 앞의 중량을 잇지 않는다")
    void stopsCarryingWeight(String line) {
        ParsedMemo result = parse("벤치\n60kg 10회\n" + line + "\n6회\n50kg 5회", Map.of());

        assertThat(sets(result)).containsExactly("벤치 10@60", "벤치 5@50");
        assertThat(result.lines().get(4).verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"~~힘들었다~~", "마지막 실패", "다음주 72.5kg 도전", "- [ ] 다음에 할 것 20kg 10회", "컨디션 좋았다"})
    @DisplayName("종목과 상관없는 줄은 기록하던 종목을 끊지 않는다")
    void keepsExercise(String line) {
        assertThat(sets(parse("벤치\n60kg 10회\n" + line + "\n6회", Map.of())))
                .containsExactly("벤치 10@60", "벤치 6@60");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "1. [ ] 벤치 60kg 10회", "1) [ ] 벤치 60kg 10회", "+ [ ] 벤치 60kg 10회", "• [ ] 벤치 60kg 10회", "- ☐ 벤치 60kg 10회"})
    @DisplayName("어떤 목록 기호 뒤에서도 체크하지 않은 항목은 실적이 아니다")
    void excludesUnchecked(String line) {
        ParsedMemo result = parse(line, Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().reason()).isEqualTo(ReasonCode.PLAN);
    }

    // ---- 도와준 무게

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"풀업 보조 20kg 8회", "풀업\n(보조 20kg) 8회", "풀업\n보조 20kg 8회", "풀업\n-20kg 8회", "딥스\n10회\n-20kg 8회"})
    @DisplayName("도와준 무게일 수 있는 중량을 든 무게로 기록하지 않는다")
    void doesNotRecordAssistance(String memo) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(sets(result)).noneMatch(set -> set.contains("@"));
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            벤치;-60kg 10회          | 벤치 10@60
            풀업;- 20kg 8회          | 풀업 8@20
            벤치;(60kg) 10회         | 벤치 10@60
            벤치 (60kg) 10회         | 벤치 10@60
            (벤치 60kg 10회)         | 벤치 10@60
            보조운동;케이블 20kg 8회   | 케이블 8@20
            """)
    @DisplayName("목록 기호와 괄호로 적은 중량은 그대로 읽는다")
    void keepsListedWeight(String memo, String expected) {
        assertThat(sets(parse(memo.replace(';', '\n'), Map.of()))).containsExactly(expected);
    }

    // ---- 슬래시로 적은 중량

    @Test
    @DisplayName("70/80/90이 중량일 수 있으면 다음 세트에 더 앞의 중량을 잇지 않는다")
    void doesNotSkipSlashWeights() {
        String memo = "벤치\n60kg 10회\n70/80/90\n8회";

        ParsedMemo before = parse(memo, Map.of());
        assertThat(sets(before)).containsExactly("벤치 10@60");
        assertThat(before.lines().getLast().questionKey()).isEqualTo(SLASH);

        ParsedMemo weights = parse(memo, Map.of(SLASH, "WEIGHT_PER_SET"));
        assertThat(sets(weights)).containsExactly("벤치 10@60");
        assertThat(weights.lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);

        assertThat(sets(parse(memo, Map.of(SLASH, "REPS_PER_SET"))))
                .containsExactly("벤치 10@60", "벤치 70@60", "벤치 80@60", "벤치 90@60", "벤치 8@60");
    }

    @Test
    @DisplayName("12/10을 중량이라고 답해도 다음 세트에 더 앞의 중량을 잇지 않는다")
    void doesNotSkipSlashWeightsLikeDate() {
        ParsedMemo result = parse("벤치\n60kg 10회\n12/10\n8회", Map.of(MemoReader.DATE_OR_VALUES, "WEIGHT_PER_SET"));

        assertThat(sets(result)).containsExactly("벤치 10@60");
    }

    @Test
    @DisplayName("규칙으로 읽은 세트에 답으로 중량을 붙이면 더 약한 근거인 규칙을 남긴다")
    void keepsWeakestEvidence() {
        ParsedMemo result = parser.parse(List.of(new Memo("memo-1", "2026-12-21\n풀업\n7/6/5\n20kg")),
                LocalDate.of(2026, 12, 29), Map.of("TRAILING_WEIGHT:memo-1:4", "APPLY_TO_PREVIOUS"),
                new UserRules(Map.of(SLASH, "REPS_PER_SET"), Map.of()));

        assertThat(result.sessions().getFirst().exercises().getFirst().sets()).hasSize(3)
                .allMatch(set -> set.weight() != null && set.resolvedBy() == ResolvedBy.USER_RULE);
    }

    private ParsedMemo parse(String memo, Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", "2026-12-21\n" + memo), LocalDate.of(2026, 12, 29), answers);
    }

    private static List<String> sets(ParsedMemo result) {
        return result.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream().map(set -> exercise.name() + " " + set.reps()
                        + (set.weight() == null ? "" : "@" + set.weight().value().toPlainString())))
                .toList();
    }
}
