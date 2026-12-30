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

/** 저장한 규칙과 종목 별칭. 입력은 모두 합성 메모다. */
class UserRulesTest {

    private static final String DAY = "2026-12-21\n";
    private static final String SLASH = "SLASH_MEANING:N(/N)+";
    private static final String ORDER = "NUMBER_ORDER:N N N";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    // ---- 표기 규칙

    @Test
    @DisplayName("저장한 규칙이 있으면 묻지 않고 적용하고, 규칙을 썼다고 남긴다")
    void appliesSavedRule() {
        ParsedMemo result = parse("풀업 7/6/5", Map.of(), Map.of(SLASH, "REPS_PER_SET"));

        assertThat(sets(result)).extracting(WorkoutSet::reps).containsExactly(7, 6, 5);
        assertThat(sets(result)).extracting(WorkoutSet::resolvedBy).containsOnly(ResolvedBy.USER_RULE);
        assertThat(result.questions()).singleElement().satisfies(question -> {
            assertThat(question.selected()).isEqualTo("REPS_PER_SET");
            assertThat(question.byRule()).isTrue();
        });
    }

    @Test
    @DisplayName("이번에 고른 답은 저장한 규칙보다 먼저 적용한다")
    void answerWinsOverRule() {
        ParsedMemo result = parse(
                "벤치 60kg 10 3", Map.of("NUMBER_ORDER:W N N", "WEIGHT_SETS_REPS"),
                Map.of("NUMBER_ORDER:W N N", "WEIGHT_REPS_SETS"));

        assertThat(sets(result)).hasSize(10).allMatch(set -> set.reps() == 3);
        assertThat(sets(result)).extracting(WorkoutSet::resolvedBy).containsOnly(ResolvedBy.ANSWER);
        assertThat(result.questions().getFirst().byRule()).isFalse();
    }

    @Test
    @DisplayName("이번에 기록하지 않음을 고르면 규칙이 있어도 뺀다")
    void excludeWinsOverRule() {
        ParsedMemo result = parse("풀업 7/6/5", Map.of(SLASH, Question.EXCLUDE), Map.of(SLASH, "REPS_PER_SET"));

        assertThat(result.sessions()).isEmpty();
    }

    @Test
    @DisplayName("규칙은 줄에 적힌 단위를 덮어쓰지 않는다")
    void keepsWrittenUnit() {
        ParsedMemo result = parse("벤치 135lb 10 3\n스쿼트 80kg 8/6", Map.of(),
                Map.of("NUMBER_ORDER:W N N", "WEIGHT_REPS_SETS", SLASH, "WEIGHT_PER_SET"));

        assertThat(sets(result)).extracting(set -> set.weight().unit())
                .containsExactly(Weight.Unit.LB, Weight.Unit.LB, Weight.Unit.LB, Weight.Unit.KG, Weight.Unit.KG);
        assertThat(sets(result)).extracting(WorkoutSet::reps).containsExactly(10, 10, 10, 8, 6);
    }

    @Test
    @DisplayName("답이나 규칙으로 순서를 정했어도 단위를 kg으로 봤으면 가장 약한 근거를 남긴다")
    void keepsWeakestEvidence() {
        assertThat(sets(parse("벤치 60 10 3", Map.of(ORDER, "WEIGHT_REPS_SETS"), Map.of())))
                .extracting(WorkoutSet::resolvedBy).containsOnly(ResolvedBy.DEFAULT);
        assertThat(sets(parse("벤치 60 10 3", Map.of(), Map.of(ORDER, "WEIGHT_REPS_SETS"))))
                .extracting(WorkoutSet::resolvedBy).containsOnly(ResolvedBy.DEFAULT);
    }

    @Test
    @DisplayName("한 줄이나 한 종목, 날짜에 대한 질문과 기록하지 않음은 규칙으로 저장할 수 없다")
    void limitsSavableQuestions() {
        assertThat(NotationRules.isSavable(SLASH, "REPS_PER_SET")).isTrue();
        assertThat(NotationRules.isSavable(SLASH, Question.EXCLUDE)).isFalse();
        assertThat(NotationRules.isSavable(SLASH, "DATE")).isFalse();
        for (String key : List.of("SLASH_MEANING:M/D", "MISSING_YEAR:memo-1", "TRAILING_WEIGHT:memo-1:4",
                "SAME_DAY_SESSION:memo-1:2026-12-21", "NUMBER_ORDER:memo-1:2:N N")) {
            assertThat(NotationRules.isSavable(key)).as(key).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "60 10 3", "10 10 8", "60x10x3", "60kg 10 3", "60kg 10 10", "60kgx10x3", "7/6/5", "60 10", "60x10", "12/10/8"})
    @DisplayName("형태로 묻는 질문의 키와 선택지가 저장할 수 있는 규칙의 목록과 같다")
    void catalogMatchesQuestions(String notation) {
        Question question = parse("풀업 " + notation, Map.of(), Map.of()).questions().getFirst();

        assertThat(NotationRules.isSavable(question.key())).as(question.key()).isEqualTo(!question.key().contains("memo-1"));
        if (NotationRules.isSavable(question.key())) {
            assertThat(question.choices()).allMatch(choice ->
                    NotationRules.isSavable(question.key(), choice.value()) != choice.value().equals(Question.EXCLUDE));
        }
    }

    // ---- 종목 별칭

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "벤치프레스, 벤치프레스",
            "벤치, 벤치프레스",
            "벤치 프레스, 벤치프레스",
            "Bench Press, 벤치프레스",
            "턱걸이, 풀업",
            "OHP, 오버헤드프레스",
            "로우,",
            "벤트오버 로우,",
            "원암로우,",
            "프레스 머신,",
            "우리체육관 특수기구,",
    })
    @DisplayName("아는 이름은 표준 이름을 붙이고, 모르거나 여러 종목일 수 있는 이름은 비워 둔다")
    void findsStandardName(String name, String standard) {
        Exercise exercise = parse(name + " 60kg 10회", Map.of(), Map.of()).sessions().getFirst().exercises().getFirst();

        assertThat(exercise.name()).isEqualTo(name);
        assertThat(exercise.standardName()).isEqualTo(standard);
    }

    @Test
    @DisplayName("개인 별칭이 공통 사전보다 먼저다. 띄어쓰기와 대소문자는 구분하지 않는다")
    void personalAliasWins() {
        UserRules rules = new UserRules(Map.of(), Map.of("벤치", "스미스 벤치프레스", "Smith A", "스미스 스쿼트"));
        ParsedMemo result = parser.parse(
                List.of(new Memo("memo-1", DAY + "벤치 60kg 10회\nsmitha 80kg 5회")), TODAY, Map.of(), rules);

        assertThat(result.sessions().getFirst().exercises())
                .extracting(Exercise::standardName).containsExactly("스미스 벤치프레스", "스미스 스쿼트");
        assertThat(rules.toString()).doesNotContain("벤치");
    }

    private ParsedMemo parse(String line, Map<String, String> answers, Map<String, String> rules) {
        return parser.parse(List.of(new Memo("memo-1", DAY + line)), TODAY, answers, new UserRules(rules, Map.of()));
    }

    private static List<WorkoutSet> sets(ParsedMemo result) {
        return result.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream())
                .toList();
    }
}
