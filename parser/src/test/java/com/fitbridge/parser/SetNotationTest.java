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

/** 사람들이 세트를 적는 여러 방법. 물어야 하는 표기는 답하기 전과 답한 뒤를 따로 본다. 입력은 모두 합성 메모다. */
class SetNotationTest {

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    /** {@code ;}는 줄바꿈이고, 세트는 "횟수@중량", 시간은 30s, 거리는 5000m로 적는다. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '!', textBlock = """
            벤치프레스 60kgx10, 70kgx8, 80kgx5          ! 벤치프레스 10@60 8@70 5@80
            벤치프레스 60kg 10회 → 70kg 8회 → 80kg 5회    ! 벤치프레스 10@60 8@70 5@80
            벤치프레스 60kg 10회 -> 70kg 8회             ! 벤치프레스 10@60 8@70
            벤치프레스 60kg 10개 - 60kg 9개 - 65kg 4개    ! 벤치프레스 10@60 9@60 4@65
            벤치프레스 60kg 10/10/8                     ! 벤치프레스 10@60 10@60 8@60
            벤치프레스 60kg 10-10-8                     ! 벤치프레스 10@60 10@60 8@60
            벤치프레스 60kg 10 10 8                     ! 벤치프레스 10@60 10@60 8@60
            벤치프레스 40/50/60kg 12/10/8회             ! 벤치프레스 12@40 10@50 8@60
            벤치프레스 3세트 (60kg 10회 / 70kg 8회 / 80kg 5회) ! 벤치프레스 10@60 8@70 5@80
            벤치프레스 60kg로 10회 3세트                  ! 벤치프레스 10@60 10@60 10@60
            벤치프레스 60k 10r 2s                       ! 벤치프레스 10@60 10@60
            벤치프레스 3 sets of 10 reps @ 60kg         ! 벤치프레스 10@60 10@60 10@60
            벤치프레스 135# 5회                         ! 벤치프레스 5@135
            벤치프레스 육십키로 열 번 세 세트              ! 벤치프레스 10@60 10@60 10@60
            60kg 10회 3세트 벤치프레스                   ! 벤치프레스 10@60 10@60 10@60
            벤치프레스 60kg, 10회, x3                    ! 벤치프레스 10@60 10@60 10@60
            벤치프레스 무게: 60 횟수: 10 세트: 3           ! 벤치프레스 10@60 10@60 10@60
            벤치프레스;무게: 60kg, 횟수: 10회, 세트: 3세트  ! 벤치프레스 10@60 10@60 10@60
            벤치프레스;무게: 60;횟수: 10                  ! 벤치프레스 10@60
            벤치프레스;1세트: 60kg x 10회;2세트: 70kg x 8회;3세트: 80kg x 5회 ! 벤치프레스 10@60 8@70 5@80
            벤치프레스;1 세트: 60kg 10회;2 세트: 70kg 8회;3 세트: 80kg 5회 ! 벤치프레스 10@60 8@70 5@80
            벤치프레스 60kg*12개*x3                      ! 벤치프레스 12@60 12@60 12@60
            벤치프레스;무게/횟수/세트: 60kg / 10회 / 3세트   ! 벤치프레스 10@60 10@60 10@60
            풀업 BW x 10                               ! 풀업 10
            풀업 맨몸: 10회                             ! 풀업 10
            벤치프레스;맨몸 - 12개 x 3번                  ! 벤치프레스 12 12 12
            풀업 BW 10회 3세트                          ! 풀업 10 10 10
            풀업 자중 10개씩 3세트                       ! 풀업 10 10 10
            덤벨컬 좌 10 우 10 3세트                     ! 덤벨컬 10 10 10
            벤치프레스 100kg 5회 O O X                  ! 벤치프레스 5@100 5@100 F5@100
            벤치프레스 60kg 10회 ❌                      ! 벤치프레스 F10@60
            벤치프레스;60kg 10회 ✅;60kg 8회 ❌            ! 벤치프레스 10@60 F8@60
            벤치프레스 60kg x 8 (❌)                     ! 벤치프레스 F8@60
            벤치프레스 80kg 5회 ✅✅❌                    ! 벤치프레스 5@80 5@80 F5@80
            벤치프레스 80kg 5회 ❌ ✅ ✅                  ! 벤치프레스 F5@80 5@80 5@80
            벤치프레스 80kg 5회 ❌✅                     ! 벤치프레스 F5@80 5@80
            벤치프레스 80kg 5회 ○○✕                     ! 벤치프레스 5@80 5@80 F5@80
            벤치프레스 60kg 10회 3세트 (마지막 8회)        ! 벤치프레스 10@60 10@60 8@60
            벤치프레스 60kg 10회 3세트(막세트 50kg 8회)    ! 벤치프레스 10@60 10@60 8@50
            벤치프레스 60kg 10회, 인클라인 50kg 10회       ! 벤치프레스 10@60 | 인클라인 10@50
            벤치프레스 62,5kg 10회                      ! 벤치프레스 10@62.5
            플랭크 1'30" 2세트                          ! 플랭크 90s 90s
            플랭크 1분 1분                              ! 플랭크 60s 60s
            플랭크 1:30                                ! 플랭크 90s
            벤치프레스;60kg 10회;3세트                   ! 벤치프레스 10@60 10@60 10@60
            벤치프레스;1세트 60kg 10회;2세트 70kg 8회;3세트 80kg 5회 ! 벤치프레스 10@60 8@70 5@80
            벤치프레스;1. 60kg 10회;2. 70kg 8회          ! 벤치프레스 10@60 8@70
            벤치프레스;Set 1: 60kg x 10;Set 2: 70kg x 8  ! 벤치프레스 10@60 8@70
            벤치프레스 60kg 10회, 스쿼트 80kg 5회         ! 벤치프레스 10@60 | 스쿼트 5@80
            푸시업 20회 + 스쿼트 30회 2라운드             ! 푸시업 20 20 | 스쿼트 30 30
            러닝 5km 30분                              ! 러닝 5000m1800s
            러닝 5km 30:00                             ! 러닝 5000m1800s
            러닝 5키로                                 ! 러닝 5000m
            로잉머신 500m 3세트                         ! 로잉머신 500m 500m 500m
            """)
    @DisplayName("묻지 않아도 뜻이 하나인 표기를 읽는다")
    void readsWithoutAsking(String memo, String expected) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(result.questions()).isEmpty();
        assertThat(NoSilentLossTest.describe(result)).isEqualTo(expected);
        assertThat(result.lines()).allMatch(line -> line.verdict() == Verdict.READY || line.verdict() == Verdict.EXCLUDED);
    }

    @ParameterizedTest(name = "{0} {1}={2} → {3}")
    @CsvSource(delimiter = '!', textBlock = """
            벤치프레스 60/10/3      ! NUMBER_ORDER:N/N/N       ! WEIGHT_REPS_SETS  ! 벤치프레스 10@60 10@60 10@60
            벤치프레스 60/3/10      ! NUMBER_ORDER:N/N/N       ! WEIGHT_SETS_REPS  ! 벤치프레스 10@60 10@60 10@60
            스쿼트 3x5x100          ! NUMBER_ORDER:N×N×W       ! SETS_REPS_WEIGHT  ! 스쿼트 5@100 5@100 5@100
            스쿼트 5x3x100          ! NUMBER_ORDER:N×N×W       ! REPS_SETS_WEIGHT  ! 스쿼트 5@100 5@100 5@100
            스쿼트 20x2x25          ! NUMBER_ORDER:N×N×W       ! WEIGHT_SETS_REPS  ! 스쿼트 25@20 25@20
            벤치프레스 60×10, 8, 6  ! NUMBER_ORDER:N×N(,N)+    ! WEIGHT_THEN_REPS  ! 벤치프레스 10@60 8@60 6@60
            벤치프레스 60→70→80kg 10회 ! NUMBER_ORDER:W~W R    ! EACH_WEIGHT       ! 벤치프레스 10@60 10@70 10@80
            벤치프레스 60→80kg 10회 ! NUMBER_ORDER:W~W R       ! LAST_WEIGHT       ! 벤치프레스 10@80
            벤치프레스 50, 60, 70kg 2회 ! NUMBER_ORDER:W~W R   ! EACH_WEIGHT       ! 벤치프레스 2@50 2@60 2@70
            벤치프레스 60-70-80kg 10회 ! NUMBER_ORDER:W~W R    ! EACH_WEIGHT       ! 벤치프레스 10@60 10@70 10@80
            벤치프레스 60/70/80kg x 10 ! NUMBER_ORDER:W~W R    ! EACH_WEIGHT       ! 벤치프레스 10@60 10@70 10@80
            벤치프레스 12/10/8      ! SLASH_MEANING:N(/N)+     ! REPS_PER_SET      ! 벤치프레스 12 10 8
            벤치프레스 60 10 10 8   ! NUMBER_ORDER:N N N( N)+  ! WEIGHT_THEN_REPS  ! 벤치프레스 10@60 10@60 8@60
            푸시업 20 20 15 12      ! NUMBER_ORDER:N N N( N)+  ! REPS_PER_SET      ! 푸시업 20 20 15 12
            벤치프레스 40/50 12/10  ! NUMBER_ORDER:N/N N/N     ! WEIGHTS_REPS      ! 벤치프레스 12@40 10@50
            벤치프레스 12/10 40/50  ! NUMBER_ORDER:N/N N/N     ! REPS_WEIGHTS      ! 벤치프레스 12@40 10@50
            벤치프레스 20/15 25/12  ! NUMBER_ORDER:N/N N/N     ! PAIRS             ! 벤치프레스 15@20 12@25
            벤치프레스 60/10 70/8   ! NUMBER_ORDER:N/N N/N     ! PAIRS             ! 벤치프레스 10@60 8@70
            벤치프레스 40/50/60 12/10/8 ! NUMBER_ORDER:N/N/N N/N/N ! WEIGHTS_REPS  ! 벤치프레스 12@40 10@50 8@60
            벤치프레스 60kg 8+2회   ! NUMBER_ORDER:N+N         ! FIRST_ONLY        ! 벤치프레스 8@60
            벤치프레스 60kg 8+2회   ! NUMBER_ORDER:N+N         ! ONE_SET           ! 벤치프레스 10@60
            벤치프레스 60kg 10+5+3  ! NUMBER_ORDER:N+N(+N)+    ! REPS_PER_SET      ! 벤치프레스 10@60 5@60 3@60
            벤치프레스 60kg 10+5+3  ! NUMBER_ORDER:N+N(+N)+    ! ONE_SET           ! 벤치프레스 18@60
            푸시업 20, 20, 15       ! SLASH_MEANING:N(,N)+     ! REPS_PER_SET      ! 푸시업 20 20 15
            푸시업 20-20-15         ! SLASH_MEANING:N(-N)+     ! REPS_PER_SET      ! 푸시업 20 20 15
            """)
    @DisplayName("뜻이 여럿인 표기는 답하기 전에는 기록하지 않고, 답한 대로 읽는다. 규칙으로 저장할 수 있다")
    void asksThenReads(String memo, String key, String choice, String expected) {
        ParsedMemo before = parse(memo, Map.of());

        assertThat(before.sessions()).isEmpty();
        assertThat(before.questions()).extracting(Question::key).containsExactly(key);
        assertThat(before.lines().getLast().verdict()).isEqualTo(Verdict.REVIEW);
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(key, choice)))).isEqualTo(expected);
        assertThat(NotationRules.isSavable(key, choice)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스 60kg 10회 3세트, 마지막 세트 8회", "벤치프레스 60kg 10회 3세트;마지막 세트 8회", "벤치프레스 60kg 10회 3세트;막세트 60kg 8회"})
    @DisplayName("여러 세트 뒤에 이어 적은 마지막 세트는 들어 있는지, 더 한 것인지 묻는다")
    void asksLastSet(String memo) {
        ParsedMemo asked = parse(memo, Map.of());
        Question question = asked.questions().getFirst();

        assertThat(asked.sessions()).isEmpty();
        assertThat(question.type()).isEqualTo(QuestionType.LAST_SET);
        assertThat(NotationRules.isSavable(question.key())).isFalse();
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "INCLUDED")))).isEqualTo("벤치프레스 10@60 10@60 8@60");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "ADDED")))).isEqualTo("벤치프레스 10@60 10@60 10@60 8@60");
        assertThat(parse(memo, Map.of(question.key(), Question.EXCLUDE)).sessions()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스 60kg 10회 3세트, 마지막 2세트 8회", "벤치프레스 60kg 10회 3세트;마지막 2세트 8회"})
    @DisplayName("마지막 여러 세트도 들어 있는지, 더 한 것인지 묻는다")
    void asksLastSets(String memo) {
        String key = parse(memo, Map.of()).questions().getFirst().key();

        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(key, "INCLUDED")))).isEqualTo("벤치프레스 10@60 8@60 8@60");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(key, "ADDED")))).isEqualTo("벤치프레스 10@60 10@60 10@60 8@60 8@60");
    }

    @Test
    @DisplayName("좌우 횟수가 다르면 어느 쪽으로 기록할지 묻는다")
    void asksSide() {
        String memo = "덤벨컬 10kg 좌 10 우 8";
        Question question = parse(memo, Map.of()).questions().getFirst();

        assertThat(parse(memo, Map.of()).sessions()).isEmpty();
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "LEFT")))).isEqualTo("덤벨컬 10@10");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "RIGHT")))).isEqualTo("덤벨컬 8@10");
    }

    @Test
    @DisplayName("60(10) 70(8)은 괄호 안이 무엇인지 묻고, 답한 대로 짝지어 읽는다")
    void asksBracketPairs() {
        String memo = "벤치프레스 60(10) 70(8) 80(5)";
        Question question = parse(memo, Map.of()).questions().getFirst();

        assertThat(parse(memo, Map.of()).sessions()).isEmpty();
        assertThat(question.choices()).extracting(Question.Choice::value).contains("WEIGHT_REPS");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "WEIGHT_REPS"))))
                .isEqualTo("벤치프레스 10@60 8@70 5@80");
    }

    @Test
    @DisplayName("유산소의 1:30은 분과 초인지 시간과 분인지 묻는다")
    void asksTimeFormat() {
        String memo = "러닝 1:30";
        Question question = parse(memo, Map.of()).questions().getFirst();

        assertThat(question.type()).isEqualTo(QuestionType.TIME_FORMAT);
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "MINUTES_SECONDS")))).isEqualTo("러닝 90s");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "HOURS_MINUTES")))).isEqualTo("러닝 5400s");
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스 60kg/3/10회", "벤치프레스 135lb/3/12개", "벤치프레스 60kg/10/3회", "벤치프레스 60kg/8번/3번",
            "풀업 맨몸/3번/10 2번", "풀업 2세트 맨몸 / 8번 / 3 2번"})
    @DisplayName("세트 수인지 횟수인지, 중량인지 알 수 없는 숫자는 짐작하지 않고 읽지 못한 줄로 알린다")
    void doesNotGuessRole(String memo) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().reason()).isEqualTo(ReasonCode.UNKNOWN_NOTATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스;1분 (워밍업)", "벤치프레스;워밍업 1분"})
    @DisplayName("괄호로 덧붙인 워밍업은 앞 종목의 세트이고, 워밍업 1분은 따로 한 운동이다")
    void keepsExerciseOfWarmup(String memo) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(NoSilentLossTest.describe(result)).isEqualTo(memo.contains("(") ? "벤치프레스 W60s" : "워밍업 W60s");
        assertThat(result.sessions().getFirst().exercises().getFirst().sets().getFirst().warmup()).isTrue();
    }

    @Test
    @DisplayName("시간으로 적은 워밍업이 있어도 뒤에 횟수로 적은 세트를 읽는다")
    void readsRepsAfterTimedWarmup() {
        for (String memo : List.of(
                "벤치프레스;1분 (워밍업);1세트 60kg 10회;2세트 70kg 8회;3세트 80kg 5회",
                "벤치프레스;1분 (워밍업);60kg 10회;70kg 8회;80kg 5회")) {
            ParsedMemo result = parse(memo, Map.of());

            assertThat(result.lines()).extracting(MemoLine::verdict).containsOnly(Verdict.READY);
            assertThat(result.sessions().getFirst().exercises().getFirst().sets())
                    .extracting(WorkoutSet::reps).containsExactly(null, 10, 8, 5);
        }
        // 워밍업이라고 적지 않은 시간은 휴식일 수 있어 기록하지 않는다
        assertThat(parse("벤치프레스;60kg 10회;1분;60kg 8회", Map.of()).lines())
                .filteredOn(line -> line.text().equals("1분"))
                .extracting(MemoLine::verdict).containsExactly(Verdict.UNPARSED);
    }

    @Test
    @DisplayName("값의 이름이나 표의 머리글에 단위가 없으면 kg을 적었다고 보지 않는다")
    void doesNotInventUnit() {
        assertThat(weights("벤치프레스;무게: 60;횟수: 10")).containsExactly("60 KG DEFAULT");
        assertThat(weights("종목,무게,횟수;벤치프레스,60,10")).containsExactly("60 KG DEFAULT");
        assertThat(weights("종목,무게(kg),횟수;벤치프레스,60,10")).containsExactly("60 KG EXPLICIT");
        assertThat(weights("종목,무게,횟수;벤치프레스,135,10;벤치프레스,145lb,8"))
                .containsExactly("135 LB GROUP", "145 LB EXPLICIT");
    }

    private List<String> weights(String memo) {
        return parse(memo, Map.of()).sessions().getFirst().exercises().getFirst().sets().stream()
                .map(set -> set.weight().value() + " " + set.weight().unit() + " " + set.resolvedBy()).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스 60kg 8-10회", "벤치프레스 60kg 8~10회 3세트", "벤치프레스 60kg 5+", "벤치프레스 60kg 5+회", "벤치프레스 60kg 5회+"})
    @DisplayName("횟수를 범위로 적으면 실제 횟수로 고치도록 알린다")
    void reportsRange(String memo) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().reason()).isEqualTo(ReasonCode.REPS_RANGE);
    }

    @Test
    @DisplayName("한 줄에 적은 종목 하나라도 확정하지 못하면 줄 전체를 기록하지 않는다")
    void doesNotKeepHalfOfLine() {
        ParsedMemo result = parse("벤치프레스 60kg 10회, 스쿼트 80 5 3", Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().verdict()).isNotIn(Verdict.READY, Verdict.EXCLUDED);
    }

    // ---- 표

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '!', textBlock = """
            | 종목 | 무게 | 횟수 | 세트 |;|---|---|---|---|;| 벤치프레스 | 60 | 10 | 3 |;| 스쿼트 | 80 | 5 | 1 |  ! 벤치프레스 10@60 10@60 10@60 | 스쿼트 5@80
            종목,무게,횟수,세트;벤치프레스,60,10,3                                     ! 벤치프레스 10@60 10@60 10@60
            종목,세트,무게,횟수;벤치프레스,1,60,10;벤치프레스,2,70,8;벤치프레스,3,80,5    ! 벤치프레스 10@60 8@70 5@80
            벤치프레스;세트,무게,횟수;1,60,10;2,70,8                                  ! 벤치프레스 10@60 8@70
            | 벤치프레스 | 60kg | 10회 | 3세트 |                                    ! 벤치프레스 10@60 10@60 10@60
            """)
    @DisplayName("머리글이 있는 표는 머리글의 뜻대로 읽는다")
    void readsTable(String memo, String expected) {
        ParsedMemo result = parse(memo, Map.of());

        assertThat(result.questions()).isEmpty();
        assertThat(NoSilentLossTest.describe(result)).isEqualTo(expected);
        assertThat(result.lines()).noneMatch(line -> line.verdict() == Verdict.UNPARSED);
    }

    @Test
    @DisplayName("날짜 열이 있는 표는 날짜마다 나눈다")
    void readsDateColumn() {
        ParsedMemo result = parser.parse(new Memo("memo-1", """
                날짜\t종목\t무게\t횟수\t세트
                2026-12-21\t벤치프레스\t60\t10\t3
                2026-12-21\t스쿼트\t80\t5\t2
                2026-12-22\t풀업\t\t8\t2"""), LocalDate.of(2026, 12, 29), Map.of());

        assertThat(NoSilentLossTest.describe(result)).isEqualTo("벤치프레스 10@60 10@60 10@60 | 스쿼트 5@80 5@80 | 풀업 8 8");
        assertThat(result.sessions()).hasSize(2);
    }

    @Test
    @DisplayName("머리글이 없는 표의 숫자는 뜻을 짐작하지 않고 묻는다")
    void asksTableWithoutHeader() {
        ParsedMemo result = parse("| 벤치프레스 | 60 | 10 | 3 |", Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.REVIEW);
    }

    private ParsedMemo parse(String memo, Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", "2026-12-21\n" + memo.replace(';', '\n')), LocalDate.of(2026, 12, 29), answers);
    }
}
