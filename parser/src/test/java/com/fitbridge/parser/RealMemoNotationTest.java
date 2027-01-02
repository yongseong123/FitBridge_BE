package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 공개된 운동 기록으로 정확도를 재면서 읽지 못한 표기. 입력은 표기만 본떠 직접 만든 합성 메모다. */
class RealMemoNotationTest {

    private static final String DAY = "2026-12-21\n";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    /** 세트는 "횟수@중량"으로 적는다. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            벤치 60kg 12=3set                       | 12@60kg 12@60kg 12@60kg
            벤치 60kg X 12 =3SET                    | 12@60kg 12@60kg 12@60kg
            벤치 60kg 12회=3세트                    | 12@60kg 12@60kg 12@60kg
            벤치 60kg=12 3set                       | 12@60kg 12@60kg 12@60kg
            벤치 60kg 12-3set                       | 12@60kg 12@60kg 12@60kg
            숄더프레스-20kg 12-3세트                | 12@20kg 12@20kg 12@20kg
            스쿼트 80kg 5 by 5                      | 5@80kg 5@80kg 5@80kg 5@80kg 5@80kg
            스쿼트 80 x 5회 3세트 총 15개           | 5@80kg 5@80kg 5@80kg
            로우 5k*20개 2set 15개                  | 20@5kg 20@5kg 15@5kg
            로우 20k*14개 2set 12개 2set            | 14@20kg 14@20kg 12@20kg 12@20kg
            케이블 플라이 5킬로로 놓고 15개 2세트   | 15@5kg 15@5kg
            체스트프레스 30lbs놓고 12개 2세트       | 12@30lb 12@30lb
            딥스 10kg 메달고 8회 2세트              | 8@10kg 8@10kg
            런닝 시속 6.5km로 20분                  | 1200s
            트레드밀 6km/h속도로 10분               | 600s
            런닝머신 / 속도 4.0 / 걷기 25분         | 1500s
            런닝머신 / 속도 5 / 빠르게 걷기 / 10분  | 600s
            (버피 15회 + 크런치 20회) X 2세트       | 15 15 20 20
            """)
    @DisplayName("뜻이 분명한 표기는 묻지 않고 확정한다")
    void readsClearNotation(String line, String expected) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.questions()).isEmpty();
        assertThat(sets(result)).isEqualTo(expected);
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.READY);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "벤치 60kg 10, 8, 6 = 5세트",
            "벤치 60kg 3-5세트",
            "벤치 60kg 10회 3-5세트",
            "스쿼트 80 x 5회 3세트 총 20개",
    })
    @DisplayName("모양이 비슷해도 세트 수의 범위이거나 적힌 합계가 다르면 그대로 확정하지 않는다")
    void doesNotGuessLookalikes(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().verdict()).isNotEqualTo(Verdict.READY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"랫풀다운 3칸*15개 2set", "랫풀다운 3칸 15개 2세트", "레그프레스 핀 5번 15회 2세트"})
    @DisplayName("머신의 칸과 핀 번호는 중량으로 읽지 않고, 앞 세트의 중량도 잇지 않으며 뺀 말을 알려준다")
    void leavesOutMachineStep(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(sets(result)).isEqualTo("15 15");
        assertThat(result.lines().getLast().leftOut()).isNotEmpty();
    }

    @Test
    @DisplayName("칸으로 적은 세트에 앞에 적은 kg을 잇지 않는다")
    void doesNotInheritWeightForMachineStep() {
        ParsedMemo result = parse(DAY + "랫풀다운\n40kg 12회\n3칸 15회");

        assertThat(sets(result)).isEqualTo("12@40kg 15");
    }

    @Test
    @DisplayName("60-15*3은 중량과 횟수, 세트의 순서를 확인받는다")
    void asksWeightDashRepsTimesSets() {
        String memo = DAY + "벤치 : 40kg-15*1, 60-12*2,";
        ParsedMemo before = parse(memo);

        assertThat(before.sessions()).isEmpty();
        Question question = onlyQuestion(before);
        assertThat(question.type()).isEqualTo(QuestionType.NUMBER_ORDER);
        assertThat(sets(parse(memo, question.key(), "WEIGHT_REPS_SETS"))).isEqualTo("15@40kg 12@60kg 12@60kg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"풀업 30", "맨몸 스쿼트 : 30", "푸쉬업: 30"})
    @DisplayName("맨몸 종목에 숫자 하나만 있으면 횟수인지 확인받는다")
    void asksBareNumberOfBodyweightExercise(String line) {
        ParsedMemo before = parse(DAY + line);

        assertThat(before.sessions()).isEmpty();
        Question question = onlyQuestion(before);
        assertThat(sets(parse(DAY + line, question.key(), "REPS"))).isEqualTo("30");
        ParsedMemo weight = parse(DAY + line, question.key(), "WEIGHT");
        assertThat(weight.sessions()).isEmpty();
        assertThat(weight.lines().getLast().reason()).isEqualTo(ReasonCode.REPS_MISSING);
    }

    @Test
    @DisplayName("맨몸 종목 여러 개를 같은 방법으로 적었으면 한 번만 묻는다")
    void asksBareNumbersOnce() {
        String memo = DAY + "풀업 30\n딥스 50\n맨몸 스쿼트 200";
        Question question = onlyQuestion(parse(memo));

        assertThat(sets(parse(memo, question.key(), "REPS"))).isEqualTo("30 50 200");
    }

    @ParameterizedTest
    @ValueSource(strings = {"턱걸이 10 3set", "맨몸 스쿼트 10X3 세트"})
    @DisplayName("맨몸 종목의 단위 없는 숫자와 세트 수는 횟수인지 확인받는다")
    void asksBareNumberWithSets(String line) {
        ParsedMemo before = parse(DAY + line);

        assertThat(before.sessions()).isEmpty();
        Question question = onlyQuestion(before);
        assertThat(sets(parse(DAY + line, question.key(), "REPS"))).isEqualTo("10 10 10");
        assertThat(parse(DAY + line, question.key(), "WEIGHT").sessions()).isEmpty();
    }

    @Test
    @DisplayName("15개 12개 3세트는 세트 수가 어디까지인지 확인받는다")
    void asksWhichRepsAreRepeated() {
        String memo = DAY + "숄더프레스 4kg 15개 12개 3세트";
        ParsedMemo before = parse(memo);

        assertThat(before.sessions()).isEmpty();
        Question question = onlyQuestion(before);
        assertThat(sets(parse(memo, question.key(), "LAST_REPS"))).isEqualTo("15@4kg 12@4kg 12@4kg 12@4kg");
        assertThat(sets(parse(memo, question.key(), "ALL_REPS")))
                .isEqualTo("15@4kg 12@4kg 15@4kg 12@4kg 15@4kg 12@4kg");
    }

    @Test
    @DisplayName("이렇게 묶어서 3세트는 위의 세트를 한 번만 기록하지 않고, 몇 번 기록할지 확인받는다")
    void asksRepeatedCircuit() {
        String memo = DAY + "푸쉬업 10회\n플랭크 30초\n이렇게 묶어서 3세트\n런닝 20분";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(sets(before)).isEqualTo("1200s");
        assertThat(question.lines()).extracting(LineRef::number).containsExactly(2, 3, 4);
        assertThat(sets(parse(memo, question.key(), "REPEAT"))).isEqualTo("10 10 10 30s 30s 30s 1200s");
        assertThat(sets(parse(memo, question.key(), "USE_BODY"))).isEqualTo("10 30s 1200s");
        assertThat(sets(parse(memo, question.key(), Question.EXCLUDE))).isEqualTo("1200s");
    }

    @Test
    @DisplayName("줄여 쓴 종목 이름을 표준 이름으로 연결한다")
    void knowsShortNames() {
        assertThat(ExerciseNames.standardName("벤레레")).isEqualTo("벤트오버 레터럴 레이즈");
        assertThat(ExerciseNames.standardName("스퀏")).isEqualTo("스쿼트");
        assertThat(ExerciseNames.bodyPart("클벤")).isEqualTo(BodyPart.ARMS);
    }

    private ParsedMemo parse(String memo) {
        return parser.parse(new Memo("memo-1", memo), TODAY, Map.of());
    }

    private ParsedMemo parse(String memo, String key, String choice) {
        return parser.parse(new Memo("memo-1", memo), TODAY, Map.of(key, choice));
    }

    private static Question onlyQuestion(ParsedMemo result) {
        assertThat(result.questions()).hasSize(1);
        return result.questions().getFirst();
    }

    private static String sets(ParsedMemo result) {
        List<WorkoutSet> sets = result.sessions().stream().flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream()).toList();
        return sets.stream().map(RealMemoNotationTest::describe).collect(Collectors.joining(" "));
    }

    private static String describe(WorkoutSet set) {
        String amount = set.reps() != null ? set.reps().toString() : set.durationSeconds() + "s";
        return amount + (set.weight() == null ? ""
                : "@" + set.weight().value().toPlainString() + set.weight().unit().name().toLowerCase());
    }
}
