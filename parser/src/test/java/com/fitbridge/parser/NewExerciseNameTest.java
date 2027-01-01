package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 종목 아래에 나온 처음 보는 이름과, 앞 종목에 이어 적은 말. 입력은 모두 합성 메모다. */
class NewExerciseNameTest {

    private static final String KEY = "NEW_EXERCISE:막판스퍼트";
    private static final String MEMO = "벤치프레스 60kg 10회;막판 스퍼트 60kg 8회;50kg 12회;스쿼트 80kg 5회";

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    // ---- 처음 보는 이름

    @Test
    @DisplayName("종목 아래에 처음 보는 이름이 나오면 새 종목으로 확정하지 않고 묻는다")
    void asksUnknownName() {
        ParsedMemo result = parse(MEMO, Map.of(), UserRules.NONE);

        assertThat(describe(result)).isEqualTo("벤치프레스 10@60 | 스쿼트 5@80");
        assertThat(result.questions()).singleElement().satisfies(question -> {
            assertThat(question.key()).isEqualTo(KEY);
            assertThat(question.type()).isEqualTo(QuestionType.NEW_EXERCISE);
            assertThat(question.message()).contains("막판 스퍼트");
            assertThat(question.choices()).extracting(Question.Choice::value)
                    .containsExactly("NEW", "PREVIOUS", Question.EXCLUDE);
            assertThat(question.lines()).extracting(LineRef::number).containsExactly(3, 4);
        });
        assertThat(result.lines()).extracting(MemoLine::verdict)
                .containsExactly(Verdict.READY, Verdict.READY, Verdict.REVIEW, Verdict.REVIEW, Verdict.READY);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '!', textBlock = """
            NEW      ! 벤치프레스 10@60 | 막판 스퍼트 8@60 12@50 | 스쿼트 5@80
            PREVIOUS ! 벤치프레스 10@60 8@60 12@50 | 스쿼트 5@80
            EXCLUDE  ! 벤치프레스 10@60 | 스쿼트 5@80
            """)
    @DisplayName("답하면 아래에 이어지는 세트까지 그 종목으로 기록한다")
    void appliesAnswer(String answer, String expected) {
        assertThat(describe(parse(MEMO, Map.of(KEY, answer), UserRules.NONE))).isEqualTo(expected);
        if (!answer.equals(Question.EXCLUDE)) {
            assertThat(describe(parse(MEMO, Map.of(), new UserRules(Map.of(KEY, answer), Map.of())))).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("앞 종목의 세트로 답하면 적힌 이름은 저장하지 않는 말로 알린다")
    void tellsNameIsLeftOut() {
        ParsedMemo result = parse(MEMO, Map.of(KEY, "PREVIOUS"), UserRules.NONE);

        assertThat(result.lines().get(2).leftOut()).containsExactly("막판 스퍼트");
    }

    @Test
    @DisplayName("이름만 적은 줄 바로 아래에 세트가 이어져도 처음 보는 이름이면 묻는다")
    void asksUnknownTitle() {
        String memo = "벤치프레스;60kg 10회;집중 모드;60kg 8회";

        ParsedMemo asked = parse(memo, Map.of(), UserRules.NONE);
        assertThat(describe(asked)).isEqualTo("벤치프레스 10@60");
        assertThat(asked.lines().get(3).verdict()).isEqualTo(Verdict.REVIEW);
        assertThat(asked.lines().get(4).verdict()).isEqualTo(Verdict.REVIEW);

        assertThat(describe(parse(memo, Map.of("NEW_EXERCISE:집중모드", "PREVIOUS"), UserRules.NONE)))
                .isEqualTo("벤치프레스 10@60 8@60");
        assertThat(describe(parse(memo, Map.of("NEW_EXERCISE:집중모드", "NEW"), UserRules.NONE)))
                .isEqualTo("벤치프레스 10@60 | 집중 모드 8@60");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // 그날의 첫 종목, 빈 줄로 나눈 제목, 부위 제목 아래의 첫 종목
            "특수기구 60kg 10회", "벤치프레스;60kg 10회;;특수기구;60kg 8회", "벤치프레스 60kg 10회;등;특수기구 60kg 10회",
            // 같은 메모에서 이미 종목으로 나온 이름
            "특수기구 60kg 10회;벤치프레스 60kg 10회;특수기구 50kg 10회",
            // 이름의 일부가 종목인 이름, 종목 열이 있는 표
            "벤치프레스 60kg 10회;우리집 프레스 60kg 10회", "종목 | 무게 | 횟수;벤치프레스 | 60 | 10;특수기구 | 50 | 10"})
    @DisplayName("종목이라는 근거가 따로 있으면 처음 보는 이름이어도 묻지 않는다")
    void doesNotAskWithEvidence(String memo) {
        assertThat(parse(memo, Map.of(), UserRules.NONE).questions()).isEmpty();
    }

    @Test
    @DisplayName("별칭이나 부위를 정해 둔 이름은 묻지 않는다")
    void doesNotAskNamedByUser() {
        String memo = "벤치프레스 60kg 10회;특수 기구 60kg 8회";

        assertThat(parse(memo, Map.of(), UserRules.NONE).questions()).hasSize(1);
        assertThat(parse(memo, Map.of(), new UserRules(Map.of(), Map.of("특수기구", "체스트프레스"))).questions()).isEmpty();
        assertThat(parse(memo, Map.of(), new UserRules(Map.of(), Map.of(), Set.of("특수기구"))).questions()).isEmpty();
    }

    @Test
    @DisplayName("답하기 전에는 앞 종목의 세트 수와 합계를 비교하지 않는다")
    void waitsBeforeComparingTotals() {
        ParsedMemo result = parse("벤치프레스 3세트;60kg 10회;막판 스퍼트 60kg 8회;총 30회", Map.of(), UserRules.NONE);

        assertThat(result.questions()).extracting(Question::type).containsExactly(QuestionType.NEW_EXERCISE);
    }

    @Test
    @DisplayName("저장할 수 있는 질문이지만 기록하지 않음은 저장할 수 없다")
    void isSavable() {
        assertThat(NotationRules.isSavable(KEY)).isTrue();
        assertThat(NotationRules.isSavable(KEY, "NEW")).isTrue();
        assertThat(NotationRules.isSavable(KEY, "PREVIOUS")).isTrue();
        assertThat(NotationRules.isSavable(KEY, Question.EXCLUDE)).isFalse();
        assertThat(NotationRules.isSavable("NEW_EXERCISE:")).isFalse();
        assertThat(NotationRules.isSavable("NEW_EXERCISE:막판 스퍼트")).isFalse();
        assertThat(NotationRules.isSavable("NEW_EXERCISE:" + "가".repeat(51))).isFalse();
    }

    // ---- 앞 종목에 이어 적은 말

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '!', textBlock = """
            동일 8회                ! 벤치프레스 10@60 8@60
            같은 무게 8회             ! 벤치프레스 10@60 8@60
            같은 무게로 8회           ! 벤치프레스 10@60 8@60
            또 8회                  ! 벤치프레스 10@60 8@60
            다시 50kg 8회            ! 벤치프레스 10@60 8@50
            막세트 70kg 8회          ! 벤치프레스 10@60 8@70
            막셋 70kg 8회            ! 벤치프레스 10@60 8@70
            마지막 70kg 8회          ! 벤치프레스 10@60 8@70
            둘째 70kg 8회            ! 벤치프레스 10@60 8@70
            두 번째 세트 70kg 8회      ! 벤치프레스 10@60 8@70
            추가로 50kg 8회          ! 벤치프레스 10@60 8@50
            이어서 50kg 8회          ! 벤치프레스 10@60 8@50
            한 번 더 60kg 8회         ! 벤치프레스 10@60 8@60
            〃 8회                  ! 벤치프레스 10@60 8@60
            " 8회                   ! 벤치프레스 10@60 8@60
            동일                    ! 벤치프레스 10@60 10@60
            위와 동일                 ! 벤치프레스 10@60 10@60
            2. 동일                 ! 벤치프레스 10@60 10@60
            """)
    @DisplayName("앞 세트에 이어 적은 말을 새 종목으로 만들지 않는다")
    void continuesPreviousExercise(String line, String expected) {
        ParsedMemo result = parse("벤치프레스 60kg 10회;" + line, Map.of(), UserRules.NONE);

        assertThat(result.questions()).isEmpty();
        assertThat(describe(result)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스;동일", "벤치프레스 60kg 10회 3세트;동일", "벤치프레스 60kg 10회 정도;동일", "벤치프레스 60kg 10회;2세트 동일", "동일", "동일 8회"})
    @DisplayName("무엇과 같은지 하나로 정할 수 없는 동일은 메모로 넘기지 않고 알린다")
    void reportsUnclearRepeat(String memo) {
        assertThat(parse(memo, Map.of(), UserRules.NONE).lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @Test
    @DisplayName("세트 번호를 적은 동일은 번호가 이어지면 한 세트이고, 2세트까지만 있으면 순번인지 묻는다")
    void repeatsNumberedSets() {
        assertThat(describe(parse("벤치프레스;1세트 60kg 10회;2세트 동일;3세트 〃 8회;4세트: 동일", Map.of(), UserRules.NONE)))
                .isEqualTo("벤치프레스 10@60 10@60 8@60 8@60");

        String memo = "벤치프레스;1세트 60kg 10회;2세트 동일";
        ParsedMemo asked = parse(memo, Map.of(), UserRules.NONE);
        String key = asked.questions().getFirst().key();
        assertThat(asked.sessions()).isEmpty();
        assertThat(asked.questions()).singleElement().satisfies(question ->
                assertThat(question.type()).isEqualTo(QuestionType.SET_NUMBER));
        assertThat(describe(parse(memo, Map.of(key, "ORDER"), UserRules.NONE))).isEqualTo("벤치프레스 10@60 10@60");
        assertThat(describe(parse(memo, Map.of(key, "COUNT"), UserRules.NONE))).isEqualTo("벤치프레스 10@60 10@60 10@60");
    }

    @Test
    @DisplayName("동일은 앞 줄의 질문에 답한 뒤에 정한다")
    void repeatWaitsForAnswer() {
        String memo = "벤치프레스;60 10;동일";
        ParsedMemo asked = parse(memo, Map.of(), UserRules.NONE);

        assertThat(asked.sessions()).isEmpty();
        assertThat(asked.lines().getLast().verdict()).isEqualTo(Verdict.REVIEW);
        assertThat(describe(parse(memo, Map.of(asked.questions().getFirst().key(), "WEIGHT_REPS"), UserRules.NONE)))
                .isEqualTo("벤치프레스 10@60 10@60");
    }

    // ---- 한쪽씩 적은 세트

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '!', textBlock = """
            덤벨컬;오른손 12kg 10회;왼손 12kg 10회                            ! 덤벨컬 10@12
            덤벨컬;왼쪽 12kg 10회;오른쪽 12kg 10회;왼쪽 14kg 8회;오른쪽 14kg 8회   ! 덤벨컬 10@12 8@14
            덤벨컬;왼팔 12kg 10회;왼팔 14kg 8회;오른팔 12kg 10회;오른팔 14kg 8회   ! 덤벨컬 10@12 8@14
            덤벨컬;왼손;12kg 10회;12kg 8회;오른손;12kg 10회;12kg 8회           ! 덤벨컬 10@12 8@12
            오른쪽 덤벨컬 12kg 10회;왼쪽 덤벨컬 12kg 10회                       ! 덤벨컬 10@12
            덤벨컬 오른손;12kg 10회;덤벨컬 왼손;12kg 10회                      ! 덤벨컬 10@12
            덤벨컬(오른손) 12kg 10회;덤벨컬(왼손) 12kg 10회                    ! 덤벨컬 10@12
            덤벨컬;오른손 12kg 10회                                       ! 덤벨컬 10@12
            덤벨컬 왼쪽 12kg 10회 오른쪽 12kg 10회                           ! 덤벨컬 10@12
            덤벨컬 12kg L10 R10                                         ! 덤벨컬 10@12
            덤벨컬 좌우 각 10회 12kg                                      ! 덤벨컬 10@12
            덤벨컬 12kg 좌우 각각 10회 3세트                                 ! 덤벨컬 10@12 10@12 10@12
            """)
    @DisplayName("양쪽을 같은 값으로 따로 적으면 한 세트로 기록한다")
    void joinsSides(String memo, String expected) {
        ParsedMemo result = parse(memo, Map.of(), UserRules.NONE);

        assertThat(result.questions()).isEmpty();
        assertThat(describe(result)).isEqualTo(expected);
        assertThat(result.lines()).noneMatch(line -> line.verdict() == Verdict.UNPARSED || line.verdict() == Verdict.REVIEW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"덤벨컬;왼손 12kg 10회;오른손 12kg 8회", "덤벨컬 왼쪽 12kg 10회 오른쪽 12kg 8회"})
    @DisplayName("양쪽의 값이 다르면 어느 쪽으로 기록할지 묻는다")
    void asksDifferentSides(String memo) {
        ParsedMemo asked = parse(memo, Map.of(), UserRules.NONE);
        assertThat(asked.sessions()).isEmpty();
        String key = asked.questions().getFirst().key();

        assertThat(describe(parse(memo, Map.of(key, "LEFT"), UserRules.NONE))).isEqualTo("덤벨컬 10@12");
        ParsedMemo right = parse(memo, Map.of(key, "RIGHT"), UserRules.NONE);
        assertThat(describe(right)).isEqualTo("덤벨컬 8@12");
        assertThat(right.lines()).allMatch(line -> line.verdict() == Verdict.READY);
    }

    @Test
    @DisplayName("양쪽의 줄 수가 다르면 짝을 짐작하지 않는다")
    void reportsUnpairedSides() {
        ParsedMemo result = parse("덤벨컬;왼손 12kg 10회;왼손 12kg 8회;오른손 12kg 10회", Map.of(), UserRules.NONE);

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().subList(2, 5)).allMatch(line -> line.verdict() == Verdict.UNPARSED);
    }

    // ---- 종목이 아닌 말

    @ParameterizedTest
    @ValueSource(strings = {"AMRAP 20분", "EMOM 10분", "타바타 4분", "서킷 15분"})
    @DisplayName("운동 방식은 종목으로 기록하지 않고 읽지 못했다고 알린다")
    void reportsWorkoutStyle(String line) {
        ParsedMemo result = parse("벤치프레스 60kg 10회;" + line, Map.of(), UserRules.NONE);

        assertThat(describe(result)).isEqualTo("벤치프레스 10@60");
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"샤워 10분", "사우나 20분", "이동 30분"})
    @DisplayName("운동이 아닌 일은 기록에서 뺀다")
    void excludesDailyLife(String line) {
        for (String memo : List.of(line, "벤치프레스 60kg 10회;" + line)) {
            ParsedMemo result = parse(memo, Map.of(), UserRules.NONE);

            assertThat(result.questions()).isEmpty();
            assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.EXCLUDED);
        }
    }

    private ParsedMemo parse(String memo, Map<String, String> answers, UserRules rules) {
        return parser.parse(List.of(new Memo("memo-1", "2026-12-21\n" + memo.replace(';', '\n'))),
                LocalDate.of(2026, 12, 29), answers, rules);
    }

    private static String describe(ParsedMemo result) {
        return NoSilentLossTest.describe(result);
    }
}
