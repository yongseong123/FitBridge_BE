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

/** 사람들이 적는 여러 날짜 표기. 입력은 모두 합성 메모다. */
class DateFormatTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 21);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @ParameterizedTest
    @ValueSource(strings = {
            "20261221", "2026 12 21", "2026_12_21", "2026. 12. 21. (월)", "26년 12월 21일", "<2026.12.21>", "월요일 2026.12.21",
            "운동일지 2026.12.21", "날짜: 2026.12.21", "📅 2026.12.21", "=== 2026-12-21 ===", "--- 2026.12.21 ---", "2026-12-21 19:30",
            "⛔ 2026-12-21", "2026-12-21 ❌", "2026년 12월 21일 오후 7:30", "Dec 21, 2026", "21 Dec 2026", "Monday, December 21, 2026 at 7:30 PM"})
    @DisplayName("연도가 있는 날짜는 묻지 않고 읽는다")
    void readsFullDate(String heading) {
        ParsedMemo result = parse(heading + "\n벤치 60kg 10회", Map.of());

        assertThat(result.questions()).isEmpty();
        assertThat(dates(result)).containsExactly(DAY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12.21", "12-21", "12.21 (월)", "12-21 가슴", "Dec 21", "21 Dec", "12월 21 월 가슴"})
    @DisplayName("연도가 없으면 연도를 묻고, 답하면 그 날짜로 읽는다")
    void asksYear(String heading) {
        String memo = heading + "\n벤치 60kg 10회";
        Question question = onlyQuestion(parse(memo, Map.of()));

        assertThat(question.type()).isEqualTo(QuestionType.MISSING_YEAR);
        assertThat(parse(memo, Map.of()).sessions()).isEmpty();
        assertThat(dates(parse(memo, Map.of(question.key(), "2026")))).containsExactly(DAY);
    }

    @ParameterizedTest(name = "{0}, 오늘 {1} → {2}")
    @CsvSource(delimiter = '|', textBlock = """
            12월 21일        | 2027-01-02 | 2026년, 2025년, 2024년, 2023년, 2027년 (아직 오지 않은 날)
            12월 21일 (월)    | 2027-01-02 | 2026년, 2025년 (일요일), 2024년 (토요일), 2023년 (목요일), 2027년 (아직 오지 않은 날)
            12/21 Sun       | 2027-01-02 | 2025년, 2026년 (월요일), 2024년 (토요일), 2023년 (목요일), 2027년 (아직 오지 않은 날)
            일요일 12/21      | 2027-01-02 | 2025년, 2026년 (월요일), 2024년 (토요일), 2023년 (목요일), 2027년 (아직 오지 않은 날)
            운동일 12/21      | 2027-01-02 | 2026년, 2025년, 2024년, 2023년, 2027년 (아직 오지 않은 날)
            2월 29일         | 2027-01-02 | 2024년, 2027년 (없는 날짜), 2026년 (없는 날짜), 2025년 (없는 날짜), 2023년 (없는 날짜)
            12월 21일        | 2026-12-21 | 2026년, 2025년, 2024년, 2023년, 2022년
            """)
    @DisplayName("연도를 물을 때 요일이 맞는 해를 먼저, 아직 오지 않은 날을 나중에 보여준다")
    void ordersYears(String heading, LocalDate today, String expected) {
        ParsedMemo result = parser.parse(new Memo("memo-1", heading + "\n벤치 60kg 10회"), today, Map.of());

        assertThat(onlyQuestion(result).choices()).extracting(Question.Choice::label)
                .containsExactly((expected + ", 기록하지 않음").split(", "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"26.12.21", "26/12/21", "26-12-21", "261221", "'26.12.21", "26.12.21(월) 가슴", "26. 12. 21."})
    @DisplayName("연도를 두 자리로 적으면 순서를 묻고, 답하면 그 날짜로 읽는다")
    void asksOrderOfShortYear(String heading) {
        String memo = heading + "\n벤치 60kg 10회";
        Question question = onlyQuestion(parse(memo, Map.of()));

        assertThat(question.key()).isEqualTo("DATE_ORDER:memo-1");
        assertThat(parse(memo, Map.of()).sessions()).isEmpty();
        assertThat(dates(parse(memo, Map.of(question.key(), "YEAR_MONTH_DAY")))).containsExactly(DAY);
        assertThat(parse(memo, Map.of(question.key(), Question.EXCLUDE)).sessions()).isEmpty();
    }

    @Test
    @DisplayName("두 자리 연도는 메모마다 한 번만 묻는다")
    void asksOrderOnce() {
        String memo = "26.12.21\n벤치 60kg 10회\n26.12.23\n벤치 60kg 8회";
        Question question = onlyQuestion(parse(memo, Map.of()));

        assertThat(dates(parse(memo, Map.of(question.key(), "YEAR_MONTH_DAY")))).containsExactly(DAY, DAY.plusDays(2));
    }

    @Test
    @DisplayName("종목 아래의 26/12/21은 날짜인지 횟수인지 묻는다")
    void asksWhetherValuesOrDate() {
        String memo = "2026-12-20\n푸시업\n26/12/21\n벤치 60kg 10회";
        Question question = parse(memo, Map.of()).questions().getFirst();

        assertThat(question.key()).isEqualTo("SLASH_MEANING:Y/M/D");
        assertThat(parse(memo, Map.of()).sessions()).isEmpty();

        ParsedMemo reps = parse(memo, Map.of(question.key(), "REPS_PER_SET"));
        assertThat(NoSilentLossTest.describe(reps)).isEqualTo("푸시업 26 12 21 | 벤치 10@60");
    }

    @Test
    @DisplayName("종목 아래의 12-10도 날짜인지 횟수인지 묻는다")
    void asksWhetherDashIsDate() {
        String memo = "2026-12-20\n푸시업\n12-10";
        Question question = onlyQuestion(parse(memo, Map.of()));

        assertThat(question.key()).isEqualTo("SLASH_MEANING:M-D");
        assertThat(NoSilentLossTest.describe(parse(memo, Map.of(question.key(), "REPS_PER_SET")))).isEqualTo("푸시업 12 10");
    }

    @Test
    @DisplayName("종목 아래의 12.5는 날짜로 읽지 않는다")
    void doesNotReadWeightAsDate() {
        ParsedMemo result = parse("2026-12-20\n덤벨컬\n12.5\n10회", Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().get(2).verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @Test
    @DisplayName("월이 없는 날짜는 요일까지 앞 날짜와 이어질 때만 그 날짜인지 묻는다")
    void asksMonth() {
        String memo = "2026-12-21\n벤치 60kg 10회\n25일(금) 하체\n스쿼트 80kg 5회";
        Question question = onlyQuestion(parse(memo, Map.of()));

        assertThat(question.key()).isEqualTo("MISSING_MONTH:memo-1");
        assertThat(dates(parse(memo, Map.of()))).containsExactly(DAY);
        assertThat(dates(parse(memo, Map.of(question.key(), "NEAREST")))).containsExactly(DAY, LocalDate.of(2026, 12, 25));
    }

    @Test
    @DisplayName("날짜와 기록을 한 줄에 적어도 읽는다")
    void readsRecordAfterDate() {
        ParsedMemo result = parse("2026.12.21 벤치프레스 60kg 10회 2세트", Map.of());

        assertThat(NoSilentLossTest.describe(result)).isEqualTo("벤치프레스 10@60 10@60");
    }

    private ParsedMemo parse(String memo, Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", memo), TODAY, answers);
    }

    private static List<LocalDate> dates(ParsedMemo result) {
        return result.sessions().stream().map(WorkoutSession::date).toList();
    }

    private static Question onlyQuestion(ParsedMemo result) {
        assertThat(result.questions()).hasSize(1);
        return result.questions().getFirst();
    }
}
