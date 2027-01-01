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

/** 메모 해석 규칙 명세의 표기. 질문이 있는 표기는 확인 전과 확인 후를 따로 본다. 입력은 모두 합성 메모다. */
class NotationTest {

    private static final String DAY = "2026-12-21\n";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    // ---- 한 줄 표기

    /** 세트는 "횟수@중량"으로 적는다. 실패는 F, 결과를 모르면 ?, 워밍업은 W를 붙인다. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            벤치 60kg 10회 3세트                        | 10@60kg 10@60kg 10@60kg
            벤치 60kg×10회×2세트                        | 10@60kg 10@60kg
            벤치 60KG x 10회 x 2set                     | 10@60kg 10@60kg
            벤치 ６０㎏ １０회                            | 10@60kg
            벤치 60kg/10회/2세트                        | 10@60kg 10@60kg
            벤치 60kg, 10회, 2세트                      | 10@60kg 10@60kg
            벤치 10회 2세트 60kg                        | 10@60kg 10@60kg
            벤치 2세트 60kg 10회                        | 10@60kg 10@60kg
            벤치 60kg - 10회 - 2세트                    | 10@60kg 10@60kg
            벤치: 60kg 10회                             | 10@60kg
            - 벤치 60kg 10회                            | 10@60kg
            1. 벤치 60kg 10회                           | 10@60kg
            벤치 60kg 10회 (휴식 90초)                  | 10@60kg
            벤치 60kg 10회 3세트, 세트간 휴식 2분        | 10@60kg 10@60kg 10@60kg
            벤치 72.5kg 10회!!                          | 10@72.5kg
            케이블 40kg × 15회, 50kg × 13회, × 12회     | 15@40kg 13@50kg 12@50kg
            랫풀다운 45kg 12회 10회 8회                 | 12@45kg 10@45kg 8@45kg
            랫풀다운 45kg 12, 10, 8                     | 12@45kg 10@45kg 8@45kg
            랫풀다운 45kg 12/10/8                       | 12@45kg 10@45kg 8@45kg
            풀업 12, 10, 8회                            | 12 10 8
            풀업 7/6/5회                                | 7 6 5
            풀업 맨몸 10회 2세트                        | 10 10
            풀업 10회 × 3                               | 10 10 10
            스쿼트 50, 60, 70kg 각 2회                  | 2@50kg 2@60kg 2@70kg
            스쿼트 50/60kg 2회씩 2세트                  | 2@50kg 2@50kg 2@60kg 2@60kg
            풀업 10회 × 7세트 = 70                      | 10 10 10 10 10 10 10
            벤치 60kg 10회 3세트 = 1800kg               | 10@60kg 10@60kg 10@60kg
            데드리프트 70kg 1회 실패                    | F1@70kg
            데드리프트 90kg 1회 도전 실패               | F1@90kg
            데드리프트 90kg 1(실패) 1(성공)             | F1@90kg 1@90kg
            체스트프레스 70lb 10회                      | 10@70lb
            벤치 5x5 100kg                              | 5@100kg 5@100kg 5@100kg 5@100kg 5@100kg
            벤치 워밍업 20kg 15회                       | W15@20kg
            벤치 20kg 15회 (워밍업)                     | W15@20kg
            웜업 벤치 20kg 15회                         | W15@20kg
            플랭크 60초 3세트                           | 60s 60s 60s
            플랭크 1분 30초                             | 90s
            러닝 1시간                                  | 3600s
            """)
    @DisplayName("뜻이 분명한 표기는 묻지 않고 확정한다")
    void readsClearNotation(String line, String expected) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.questions()).isEmpty();
        assertThat(sets(result)).isEqualTo(expected);
        assertThat(lastLine(result).verdict()).isEqualTo(Verdict.READY);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "벤치 60kg 10회차",
            "벤치 60kg 10회 못함",
            "벤치 60kg 10회 3세트 실패",
            "벤치 60kg 10회 3세트 5세트",
            "벤치 60kg 70kg 10회",
            "벤치 50, 60, 70kg 2회",
            "벤치 20kg+20kg 10회",
            "벤치 10회 30초",
            "벤치 60 3세트",
            "벤치 1,000kg 1회",
            "벤치 60",
            "어제보다 5kg 더 10회 했음",
            "벤치 -20kg 10회",
            "풀업 (보조 20kg) 8회",
            "어시스트 풀업 20kg 8회",
    })
    @DisplayName("뜻을 정할 수 없는 표기는 이유와 함께 해석하지 못했다고 알린다")
    void keepsUnclearNotationUnparsed(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(lastLine(result).verdict()).isEqualTo(Verdict.UNPARSED);
        assertThat(lastLine(result).reason()).isEqualTo(ReasonCode.UNKNOWN_NOTATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"컬 8/10/12kg", "벤치 60kg", "벤치 60kg 3세트", "벤치 5세트", "데드리프트 100kg 실패"})
    @DisplayName("TC-07 중량이나 세트 수만 있으면 횟수를 만들지 않는다")
    void doesNotInventReps(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(lastLine(result).reason()).isEqualTo(ReasonCode.REPS_MISSING);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "벤치 1001kg 10회", "벤치 60kg 1001회", "벤치 60kg 10회 51세트", "벤치 60kg 7.5회", "벤치 60kg 0회",
            "벤치 60.1234kg 10회", "러닝 25시간", "벤치 99999999999999999999kg 99999999999999999999회"})
    @DisplayName("허용 범위를 벗어난 값은 기록하지 않는다")
    void rejectsOutOfRange(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(lastLine(result).reason()).isEqualTo(ReasonCode.VALUE_OUT_OF_RANGE);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "다음주 72.5kg 도전, PLAN",
            "목표 80kg 5회, PLAN",
            "내일은 하체, PLAN",
            "[ ] 스쿼트 80kg 5회, PLAN",
            "휴식 90초, REST",
            "세트 사이 휴식 2분, REST",
            "2분 휴식, REST",
            "총 볼륨 3000kg, TOTAL",
            "총 운동시간 60분, TOTAL",
            "어깨가 조금 뻐근함, NOTE",
            "체중 72.5kg, NOTE",
            "저녁 7시 운동, NOTE",
            "운동 2시간, NOTE",
            "가슴 운동 1시간, NOTE",
            "컨디션 80% 정도였음, NOTE",
            "(그립 좁게), NOTE",
    })
    @DisplayName("실적이 아닌 줄은 이유와 함께 제외한다")
    void excludesNonRecords(String line, ReasonCode reason) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(lastLine(result).verdict()).isEqualTo(Verdict.EXCLUDED);
        assertThat(lastLine(result).reason()).isEqualTo(reason);
    }

    // ---- 단위와 중량

    @Test
    @DisplayName("단위가 어디에도 없으면 kg으로 보고, 기본 단위를 썼다고 남긴다")
    void defaultsToKg() {
        ParsedMemo result = parse(DAY + "벤치 60 × 10회");

        assertThat(sets(result)).isEqualTo("10@60kg");
        assertThat(allSets(result)).extracting(WorkoutSet::resolvedBy).containsExactly(ResolvedBy.DEFAULT);
        assertThat(result.questions()).isEmpty();
    }

    @Test
    @DisplayName("TC-02 같은 종목에 적힌 단위가 있으면 그 단위를 따른다")
    void followsUnitOfSameExercise() {
        ParsedMemo result = parse(DAY + "벤치\n135lb 10회\n155 × 8회\n스쿼트\n100 × 5회");

        assertThat(sets(result)).isEqualTo("10@135lb 8@155lb 5@100kg");
        assertThat(allSets(result)).extracting(WorkoutSet::resolvedBy)
                .containsExactly(ResolvedBy.EXPLICIT, ResolvedBy.GROUP, ResolvedBy.DEFAULT);
    }

    @Test
    @DisplayName("lb는 원래 값과 단위를 보존하고 볼륨만 kg으로 환산한다")
    void convertsPoundsOnlyForVolume() {
        ParsedMemo result = parse(DAY + "체스트프레스 70lb 10회, 8회");

        assertThat(sets(result)).isEqualTo("10@70lb 8@70lb");
        assertThat(WorkoutSummary.of(result.sessions()).volumeKg()).isEqualByComparingTo("571.5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"덤벨프레스 12kg 8회", "덤벨프레스 각 12kg 8회", "30도 덤벨프레스, 좌석 4, 각 12kg 8회"})
    @DisplayName("TC-10 한 손 중량은 묻지 않고 적힌 값 그대로 계산한다. 각도와 좌석 번호는 중량이 아니다")
    void keepsPerHandWeightAsWritten(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.questions()).isEmpty();
        assertThat(sets(result)).isEqualTo("8@12kg");
        assertThat(WorkoutSummary.of(result.sessions()).volumeKg()).isEqualByComparingTo("96");
    }

    @Test
    @DisplayName("벤치 각도는 종목 이름에 남기고 좌석 번호는 뺀다")
    void keepsAngleInName() {
        assertThat(parse(DAY + "30도 덤벨프레스, 좌석 4, 각 12kg 8회").sessions().getFirst().exercises().getFirst().name())
                .isEqualTo("30도 덤벨프레스");
    }

    @Test
    @DisplayName("TC-03 종목이나 날짜가 바뀌면 중량을 이어받지 않는다")
    void resetsWeightAcrossExercisesAndDates() {
        ParsedMemo result = parse(DAY + "케이블 40kg 15회\n12회\n풀업 10회\n2026-12-22\n케이블 9회");

        assertThat(sets(result)).isEqualTo("15@40kg 12@40kg 10 9");
    }

    @Test
    @DisplayName("앞 줄의 중량을 해석하지 못했으면 중량 없는 세트로 조용히 확정하지 않는다")
    void doesNotLoseWeightAfterUnparsedLine() {
        ParsedMemo result = parse(DAY + "벤치\n60kg 8-10회\n8회");

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines()).extracting(MemoLine::verdict)
                .containsExactly(Verdict.READY, Verdict.READY, Verdict.UNPARSED, Verdict.UNPARSED);
    }

    // ---- 종목으로 묶기

    @Test
    @DisplayName("부위, 종목, 메모가 섞여 있으면 종목 이름만 종목으로 읽는다")
    void separatesTitles() {
        ParsedMemo result = parse(DAY + """
                가슴
                벤치프레스
                그립 좁게
                60kg 10회
                어깨가 조금 뻐근함
                60kg 8회
                등
                40kg 10회""");

        assertThat(result.sessions().getFirst().exercises()).extracting(Exercise::name).containsExactly("벤치프레스");
        assertThat(sets(result)).isEqualTo("10@60kg 8@60kg");
        assertThat(lastLine(result).reason()).isEqualTo(ReasonCode.NO_EXERCISE);
    }

    @Test
    @DisplayName("모르는 종목은 원문 이름으로 남긴다")
    void keepsUnknownExerciseName() {
        assertThat(parse(DAY + "우리체육관 특수기구\n30kg 10회").sessions().getFirst().exercises())
                .extracting(Exercise::name).containsExactly("우리체육관 특수기구");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "벤치프레스 총 3세트 60kg 10회, 벤치프레스",
            "풀업 +10kg 8회, 풀업",
            "풀업 맨몸+10kg 8회, 풀업",
            "5분 휴식 후 벤치 60kg 10회, 벤치",
            "유산소 30분, 유산소",
            "우리체육관 머신 (그립 좁게) 60kg 10회, 우리체육관 머신 (그립 좁게)",
    })
    @DisplayName("종목 이름에 세트를 꾸미는 말을 섞지 않는다")
    void cleansName(String line, String name) {
        assertThat(parse(DAY + line).sessions().getFirst().exercises())
                .extracting(Exercise::name).containsExactly(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "런지", "워킹 런지", "스플릿 스쿼트", "핵스쿼트", "레그 익스텐션", "레그컬", "힙쓰러스트", "글루트햄", "백익스텐션",
            "바벨로우", "T바로우", "티바로우", "펜들레이로우", "랫풀다운", "암풀다운", "스트레이트 암", "턱걸이", "친업", "풀오버",
            "벤치프레스", "펙덱플라이", "체스트프레스", "푸쉬업", "딥스", "크로스오버", "OHP", "밀리터리프레스", "사레레",
            "사이드 레터럴 레이즈", "페이스풀", "리어델트", "슈러그", "이두컬", "해머컬", "킥백", "스컬크러셔", "삼두 푸시다운",
            "플랭크", "행잉 레그레이즈", "버피", "케틀벨 스윙", "클린", "파워클린", "스내치", "저크", "굿모닝", "카프레이즈",
            "이너타이", "아웃타이", "어덕션", "로잉머신", "천국의 계단", "Pull-up", "Bench Press", "Romanian deadlift"})
    @DisplayName("흔한 종목 이름을 제목으로도, 세트 앞에서도 읽는다")
    void readsCommonNames(String name) {
        for (String memo : List.of(name + "\n60kg 10회", name + " 60kg 10회", "- " + name + ": 60kg 10회")) {
            ParsedMemo result = parse(DAY + memo);
            assertThat(sets(result)).isEqualTo("10@60kg");
            assertThat(result.sessions().getFirst().exercises()).extracting(Exercise::name).containsExactly(name);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"어깨 아픔", "허리가 뻐근", "컨디션 별로", "오늘은 여기까지"})
    @DisplayName("세트 사이의 문장이 아래 세트의 종목 이름이 되지 않는다")
    void doesNotUseSentenceAsName(String note) {
        assertThat(parse(DAY + "벤치프레스\n60kg 10회\n" + note + "\n60kg 8회").sessions().getFirst().exercises())
                .extracting(Exercise::name).containsExactly("벤치프레스");
    }

    @Test
    @DisplayName("종목 이름 옆의 중량은 아래 세트에 적용한다")
    void appliesHeadingWeight() {
        ParsedMemo result = parse(DAY + "벤치프레스 60kg\n10회\n8회");

        assertThat(sets(result)).isEqualTo("10@60kg 8@60kg");
        assertThat(result.lines()).allMatch(line -> line.verdict() == Verdict.READY);
    }

    @Test
    @DisplayName("순번인지 세트 수인지 알 수 없는 2세트는 두 세트로 펼치지 않고 묻는다")
    void doesNotExpandSetNumbers() {
        String memo = DAY + "벤치\n1세트 60kg 10회\n2세트 60kg 8회";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(before.sessions()).isEmpty();
        assertReviewed(before, question, 3, 4);

        assertThat(sets(parse(memo, question.key(), "ORDER"))).isEqualTo("10@60kg 8@60kg");
        assertThat(sets(parse(memo, question.key(), "COUNT"))).isEqualTo("10@60kg 8@60kg 8@60kg");
    }

    @Test
    @DisplayName("횟수로 하는 종목 아래에 시간만 있으면 운동 시간으로 확정하지 않는다")
    void doesNotReadBareTimeAsSet() {
        ParsedMemo result = parse(DAY + "벤치\n60kg 10회\n90초");

        assertThat(sets(result)).isEqualTo("10@60kg");
        assertThat(lastLine(result).verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @Test
    @DisplayName("워밍업 세트도 합계에 포함하고 개수를 따로 센다")
    void countsWarmupInTotals() {
        WorkoutSummary summary = WorkoutSummary.of(parse(DAY + "벤치\n워밍업 20kg 10회\n60kg 10회").sessions());

        assertThat(summary.successfulSets()).isEqualTo(2);
        assertThat(summary.volumeKg()).isEqualByComparingTo("800");
        assertThat(summary.warmupSets()).isEqualTo(1);
    }

    // ---- 질문

    @Test
    @DisplayName("TC-01 숫자만 나열하면 순서를 묻고, 같은 형태의 줄에 한 번에 적용한다")
    void asksNumberOrder() {
        String memo = DAY + "벤치 60 10 3\n스쿼트 80 5 2";
        ParsedMemo before = parse(memo);

        assertThat(before.sessions()).isEmpty();
        Question question = onlyQuestion(before);
        assertThat(question.key()).isEqualTo("NUMBER_ORDER:N N N");
        assertThat(question.lines()).extracting(LineRef::number).containsExactly(2, 3);
        assertThat(question.selected()).isNull();
        assertReviewed(before, question, 2, 3);

        assertThat(sets(parse(memo, question.key(), "WEIGHT_REPS_SETS")))
                .isEqualTo("10@60kg 10@60kg 10@60kg 5@80kg 5@80kg");
        assertThat(sets(parse(memo, question.key(), "WEIGHT_SETS_REPS")))
                .isEqualTo("3@60kg ".repeat(10) + "2@80kg 2@80kg 2@80kg 2@80kg 2@80kg");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            딥스 10 10 8      | NUMBER_ORDER:N~N~N         | 10 10 8
            딥스 10 10 10     | NUMBER_ORDER:N~N~N         | 10 10 10
            딥스 15 3 3       | NUMBER_ORDER:N N N         | 15 3 3
            벤치 60kg 10 8    | NUMBER_ORDER:W N~N         | 10@60kg 8@60kg
            벤치 60kg 10 10   | NUMBER_ORDER:W N~N         | 10@60kg 10@60kg
            풀업 10 8         | NUMBER_ORDER:memo-1:2:N N  | 10 8
            """)
    @DisplayName("띄어 쓴 숫자는 세트별 횟수일 수도 있어, 같은 숫자가 이어져도 묻는다")
    void asksWhetherNumbersAreReps(String line, String key, String expected) {
        ParsedMemo before = parse(DAY + line);

        assertThat(onlyQuestion(before).key()).isEqualTo(key);
        assertThat(before.sessions()).isEmpty();
        assertThat(sets(parse(DAY + line, key, "REPS_PER_SET"))).isEqualTo(expected);
    }

    @Test
    @DisplayName("크기가 비슷한 숫자의 나열은 중량이 있는 줄과 따로 묻는다")
    void asksRepsListSeparately() {
        String memo = DAY + "딥스 10 10 8\n푸시다운 25 15 4\n스쿼트 100x5x3";

        assertThat(parse(memo).questions()).extracting(Question::key)
                .containsExactly("NUMBER_ORDER:N~N~N", "NUMBER_ORDER:N N N", "NUMBER_ORDER:N×N×N");
    }

    @Test
    @DisplayName("숫자가 두 개면 종목마다 따로 묻는다")
    void asksTwoNumbersPerExercise() {
        String memo = DAY + "벤치 60x10\n풀업 10x3";
        ParsedMemo before = parse(memo);

        assertThat(before.questions()).extracting(Question::key)
                .containsExactly("NUMBER_ORDER:memo-1:2:N×N", "NUMBER_ORDER:memo-1:3:N×N");
        assertThat(sets(parse(memo, Map.of(
                "NUMBER_ORDER:memo-1:2:N×N", "WEIGHT_REPS", "NUMBER_ORDER:memo-1:3:N×N", "REPS_SETS"))))
                .isEqualTo("10@60kg 10 10 10");
    }

    @Test
    @DisplayName("답하지 않은 줄의 중량을 이어받는 세트도 같은 질문에 연결한다")
    void linksDependentLineToSameQuestion() {
        String memo = DAY + "벤치\n60 10 3\n8회";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertReviewed(before, question, 3, 4);
        assertThat(sets(parse(memo, question.key(), "WEIGHT_REPS_SETS"))).isEqualTo("10@60kg 10@60kg 10@60kg 8@60kg");
    }

    @Test
    @DisplayName("TC-04 마지막 줄에만 중량이 있으면 앞의 세트에 적용할지 묻는다")
    void asksTrailingWeight() {
        String memo = DAY + "체스트프레스\n10회\n8회\n70lb";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(before.sessions()).isEmpty();
        assertReviewed(before, question, 3, 4, 5);

        ParsedMemo applied = parse(memo, question.key(), "APPLY_TO_PREVIOUS");
        assertThat(sets(applied)).isEqualTo("10@70lb 8@70lb");
        assertThat(WorkoutSummary.of(applied.sessions()).volumeKg()).isEqualByComparingTo("571.5");
        assertThat(sets(parse(memo, question.key(), "KEEP_WITHOUT_WEIGHT"))).isEqualTo("10 8");
    }

    @Test
    @DisplayName("중량이 앞뒤 어느 세트의 것인지 알 수 없으면 확정하지 않는다")
    void rejectsWeightBetweenSets() {
        ParsedMemo result = parse(DAY + "벤치\n10회\n60kg\n8회\n70kg");

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().subList(2, 6)).allMatch(line -> line.verdict() == Verdict.UNPARSED);
    }

    @Test
    @DisplayName("TC-06 단위 없는 슬래시는 묻고, 횟수라고 답하면 앞에 적힌 중량을 이어받는다")
    void asksSlash() {
        String memo = DAY + "딥스 8/10/12\n벤치 60kg\n10/8/6";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(question.lines()).extracting(LineRef::number).containsExactly(2, 4);
        assertThat(before.sessions()).isEmpty();
        ParsedMemo after = parse(memo, question.key(), "REPS_PER_SET");
        assertThat(sets(after)).isEqualTo("8 10 12 10@60kg 8@60kg 6@60kg");
        assertThat(WorkoutSummary.of(after.sessions()).setsWithoutVolume()).isEqualTo(3);

        ParsedMemo asWeight = parse("2026-12-21\n딥스 8/10/12", question.key(), "WEIGHT_PER_SET");
        assertThat(lastLine(asWeight).reason()).isEqualTo(ReasonCode.REPS_MISSING);
    }

    @Test
    @DisplayName("TC-08 일부 시도만 실패로 적으면 나머지의 결과를 묻는다")
    void asksRestOutcome() {
        String memo = DAY + "데드리프트 90kg 1(실패) 1";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(before.sessions()).isEmpty();
        assertThat(sets(parse(memo, question.key(), "SUCCESS"))).isEqualTo("F1@90kg 1@90kg");

        ParsedMemo unknown = parse(memo, question.key(), "UNKNOWN");
        assertThat(sets(unknown)).isEqualTo("F1@90kg ?1@90kg");
        assertThat(WorkoutSummary.of(unknown.sessions()).unknownOutcomeSets()).isEqualTo(1);
        assertThat(WorkoutSummary.of(unknown.sessions()).successfulSets()).isZero();
    }

    @Test
    @DisplayName("TC-13 제목과 본문의 세트 수가 다르면 세트를 만들지 않고 묻는다")
    void asksCountMismatch() {
        String memo = DAY + "스쿼트 5세트\n100kg 5회\n100kg 5회\n100kg 5회\n100kg 5회";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(before.sessions()).isEmpty();
        assertReviewed(before, question, 2, 3, 4, 5, 6);

        WorkoutSummary after = WorkoutSummary.of(parse(memo, question.key(), "USE_BODY").sessions());
        assertThat(after.successfulSets()).isEqualTo(4);
        assertThat(after.successfulReps()).isEqualTo(20);
        assertThat(after.volumeKg()).isEqualByComparingTo("2000");
        assertThat(parse(memo + "\n100kg 5회").questions()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            풀업 10회 × 7세트 = 80
            풀업 10회 7세트;총 80회
            풀업 10회 7세트;총 8세트
            """)
    @DisplayName("TC-09 적힌 합계가 기록과 다르면 묻는다")
    void asksTotalMismatch(String lines) {
        String memo = DAY + lines.replace(';', '\n');
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(question.type()).isEqualTo(QuestionType.COUNT_MISMATCH);
        assertThat(before.sessions()).isEmpty();
        assertThat(sets(parse(memo, question.key(), "USE_BODY"))).isEqualTo("10 10 10 10 10 10 10");
    }

    @Test
    @DisplayName("종목이나 하루 전체의 합계와 맞으면 묻지 않는다")
    void acceptsMatchingTotals() {
        ParsedMemo result = parse(DAY + "풀업 10회 3세트\n총 30회\n딥스 10회 2세트\n총 5세트");

        assertThat(result.questions()).isEmpty();
        assertThat(allSets(result)).hasSize(5);
    }

    @Test
    @DisplayName("기록하지 않음을 고르면 그 줄을 빼고, 답을 빼면 원래 결과로 돌아온다")
    void excludesAndRestores() {
        String memo = DAY + "벤치 60 10 3\n풀업 10회";
        ParsedMemo before = parse(memo);
        ParsedMemo excluded = parse(memo, "NUMBER_ORDER:N N N", Question.EXCLUDE);

        assertThat(sets(excluded)).isEqualTo("10");
        assertThat(excluded.lines().get(1).reason()).isEqualTo(ReasonCode.EXCLUDED_BY_USER);
        assertThat(onlyQuestion(excluded).selected()).isEqualTo(Question.EXCLUDE);
        assertThat(parse(memo)).isEqualTo(before);
    }

    @Test
    @DisplayName("메모에 없는 질문의 답과 선택지에 없는 답은 무시한다")
    void ignoresIrrelevantAnswers() {
        String memo = DAY + "벤치 60 10 3";

        assertThat(parse(memo, Map.of("NUMBER_ORDER:N N N", "NO_SUCH_CHOICE", "SLASH_MEANING:N(/N)+", "REPS_PER_SET")))
                .isEqualTo(parse(memo));
    }

    // ---- 날짜

    @ParameterizedTest
    @ValueSource(strings = {
            "2026-12-21", "2026.12.21", "2026/12/21", "2026년 12월 21일", "2026. 12. 21.", "2026-12-21 (월) 가슴",
            "# 2026-12-21", "[2026-12-21] 가슴 60분", "2026-12-21 월요일 19:30"})
    @DisplayName("연도가 있는 날짜를 읽는다")
    void readsFullDate(String heading) {
        ParsedMemo result = parse(heading + "\n벤치 60kg 10회");

        assertThat(result.sessions()).extracting(WorkoutSession::date).containsExactly(LocalDate.of(2026, 12, 21));
        assertThat(allSets(result)).hasSize(1);
        assertThat(result.lines()).allMatch(line -> LocalDate.of(2026, 12, 21).equals(line.date()));
    }

    @Test
    @DisplayName("날짜와 같은 줄에 적힌 세트를 빠뜨리지 않는다")
    void readsSetsOnDateLine() {
        assertThat(sets(parse("2026-12-21 벤치 60kg 10회\n8회"))).isEqualTo("10@60kg 8@60kg");
    }

    @Test
    @DisplayName("TC-12 연도가 없으면 첫 날짜의 연도만 묻고, 해가 바뀌면 다음 해로 잇는다")
    void asksYearOnce() {
        String memo = "12/31 하체\n스쿼트 80kg 5회\n1/1 가슴\n벤치 60kg 10회\n휴식 90초";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(before.sessions()).isEmpty();
        assertThat(question.choices()).extracting(Question.Choice::value)
                .containsExactly("2026", "2025", "2024", "2023", "2022", "EXCLUDE");
        assertReviewed(before, question, 1, 2, 3, 4);

        assertThat(parse(memo, question.key(), "2026").sessions()).extracting(WorkoutSession::date)
                .containsExactly(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1));
        assertThat(parse(memo, question.key(), "EXCLUDE").sessions()).isEmpty();
    }

    @Test
    @DisplayName("최근 날짜부터 적은 메모에서는 1월 다음의 12월을 지난해로 본다")
    void followsReverseOrder() {
        assertThat(parse("2026-01-02\n벤치 60kg 10회\n12/31 등\n벤치 60kg 8회").sessions())
                .extracting(WorkoutSession::date)
                .containsExactly(LocalDate.of(2026, 1, 2), LocalDate.of(2025, 12, 31));
    }

    @Test
    @DisplayName("종목 아래의 12/10은 날짜인지 횟수인지 묻고, 답하기 전에는 아래 기록도 확정하지 않는다")
    void asksWhetherSlashIsDate() {
        String memo = DAY + "풀업\n12/22\n벤치 60kg 10회";
        ParsedMemo before = parse(memo);

        Question question = before.questions().getFirst();
        assertThat(question.key()).isEqualTo("SLASH_MEANING:M/D");
        assertThat(before.sessions()).isEmpty();
        assertReviewed(before, question, 3, 4);

        assertThat(parse(memo, question.key(), "DATE").sessions()).extracting(WorkoutSession::date)
                .containsExactly(LocalDate.of(2026, 12, 22));
        assertThat(sets(parse(memo, question.key(), "REPS_PER_SET"))).isEqualTo("12 22 10@60kg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13-45", "화요일", "2일차", "1/2 스쿼트",
            "25일", "25일 하체", "26일(금) 하체", "0026-12-22", "3026-12-22"})
    @DisplayName("날짜로 보이지만 읽지 못한 줄 아래의 기록을 앞 날짜에 붙이지 않는다")
    void doesNotAttachToPreviousDate(String heading) {
        ParsedMemo result = parse(DAY + "벤치 60kg 10회\n" + heading + "\n스쿼트 80kg 5회");

        assertThat(sets(result)).isEqualTo("10@60kg");
        assertThat(result.lines().get(2).verdict()).isEqualTo(Verdict.UNPARSED);
        assertThat(lastLine(result).reason()).isEqualTo(ReasonCode.NO_DATE);
        assertThat(lastLine(result).date()).isNull();
    }

    @Test
    @DisplayName("날짜보다 먼저 나온 기록은 확정하지 않는다")
    void rejectsRecordBeforeDate() {
        ParsedMemo result = parse("운동 일지\n벤치 60kg 10회\n2026-12-21\n스쿼트 80kg 5회");

        assertThat(sets(result)).isEqualTo("5@80kg");
        assertThat(result.lines().get(1).reason()).isEqualTo(ReasonCode.NO_DATE);
    }

    @Test
    @DisplayName("TC-14 같은 날짜가 두 번 나오면 따로 한 운동인지 묻는다")
    void asksSameDay() {
        String memo = DAY + "벤치 60kg 10회\n2026-12-21 저녁\n러닝 30분";
        ParsedMemo before = parse(memo);

        Question question = onlyQuestion(before);
        assertThat(sets(before)).isEqualTo("10@60kg");
        assertReviewed(before, question, 3, 4);

        ParsedMemo separate = parse(memo, question.key(), "SEPARATE");
        assertThat(separate.sessions()).extracting(WorkoutSession::sequence).containsExactly(1, 2);
        assertThat(separate.sessions()).extracting(WorkoutSession::key).containsExactly("memo-1:1", "memo-1:3");
        assertThat(WorkoutSummary.of(separate.sessions()).workoutDays()).isEqualTo(1);

        ParsedMemo merged = parse(memo, question.key(), "MERGE");
        assertThat(merged.sessions()).hasSize(1);
        assertThat(sets(merged)).isEqualTo("10@60kg 1800s");
    }

    // ---- 합계

    @Test
    @DisplayName("TC-11 시간으로 하는 운동은 초로 남기고 휴식은 뺀다")
    void readsDuration() {
        ParsedMemo result = parse(DAY + "플랭크 60초 3세트\n휴식 30초");

        assertThat(allSets(result).stream().mapToInt(WorkoutSet::durationSeconds).sum()).isEqualTo(180);
        assertThat(WorkoutSummary.of(result.sessions()).setsWithoutVolume()).isEqualTo(3);
    }

    @Test
    @DisplayName("월요일부터 일요일까지를 한 주로 묶고 확인할 줄 수를 함께 센다")
    void groupsByWeek() {
        ParsedMemo result = parse("""
                2026-12-27
                벤치 60kg 10회
                벤치 60kg 8-10회
                2026-12-28
                벤치 60 10 3
                2027-01-03
                스쿼트 80kg 5회""");

        assertThat(WeeklySummary.of(result))
                .extracting(week -> week.start() + "~" + week.end() + " " + week.summary().successfulSets()
                        + " " + week.unresolvedLines())
                .containsExactly("2026-12-21~2026-12-27 1 1", "2026-12-28~2027-01-03 1 1");
    }

    private ParsedMemo parse(String memo) {
        return parse(memo, Map.of());
    }

    private ParsedMemo parse(String memo, String key, String choice) {
        return parse(memo, Map.of(key, choice));
    }

    private ParsedMemo parse(String memo, Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", memo), TODAY, answers);
    }

    private static Question onlyQuestion(ParsedMemo result) {
        assertThat(result.questions()).hasSize(1);
        return result.questions().getFirst();
    }

    private static void assertReviewed(ParsedMemo result, Question question, Integer... lineNumbers) {
        assertThat(result.lines().stream().filter(line -> question.key().equals(line.questionKey())).map(MemoLine::number))
                .containsExactly(lineNumbers);
        assertThat(question.lines()).extracting(LineRef::number).containsExactly(lineNumbers);
    }

    private static MemoLine lastLine(ParsedMemo result) {
        return result.lines().getLast();
    }

    private static List<WorkoutSet> allSets(ParsedMemo result) {
        return result.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream())
                .toList();
    }

    private static String sets(ParsedMemo result) {
        return allSets(result).stream().map(NotationTest::describe).collect(Collectors.joining(" "));
    }

    private static String describe(WorkoutSet set) {
        String mark = switch (set.outcome()) {
            case SUCCESS -> "";
            case FAILURE -> "F";
            case UNKNOWN -> "?";
        };
        String amount = set.reps() != null ? set.reps().toString() : set.durationSeconds() + "s";
        String weight = set.weight() == null ? ""
                : "@" + set.weight().value().toPlainString() + set.weight().unit().name().toLowerCase();
        return (set.warmup() ? "W" : "") + mark + amount + weight;
    }
}
