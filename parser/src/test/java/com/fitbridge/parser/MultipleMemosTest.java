package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 여러 메모와 Markdown 메모. 입력은 모두 합성 메모다. */
class MultipleMemosTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @Test
    @DisplayName("형태가 같은 질문은 메모가 달라도 한 번만 묻는다")
    void sharesQuestions() {
        List<Memo> memos = memos("2026-12-21\n풀업 7/6/5", "2026-12-22\n딥스 10/8");

        ParsedMemo before = parse(memos, Map.of());
        assertThat(before.questions()).singleElement().satisfies(question ->
                assertThat(question.lines()).containsExactly(new LineRef("memo-1", 2), new LineRef("memo-2", 2)));

        ParsedMemo after = parse(memos, Map.of("SLASH_MEANING:N(/N)+", "REPS_PER_SET"));
        assertThat(after.sessions()).extracting(WorkoutSession::key).containsExactly("memo-1:1", "memo-2:1");
        assertThat(WorkoutSummary.of(after.sessions()).successfulReps()).isEqualTo(36);
    }

    @Test
    @DisplayName("날짜, 종목, 중량은 다음 메모로 이어지지 않는다")
    void doesNotCarryOver() {
        ParsedMemo result = parse(memos("2026-12-21\n벤치 60kg 10회", "8회\n2026-12-22\n8회"), Map.of());

        assertThat(result.sessions()).hasSize(1);
        assertThat(result.lines()).filteredOn(line -> line.memoId().equals("memo-2")).extracting(MemoLine::reason)
                .containsExactly(ReasonCode.NO_EXERCISE, null, ReasonCode.NO_EXERCISE);
    }

    @Test
    @DisplayName("두 메모에 같은 날짜가 있으면 따로 한 운동인지 묻고, 답하기 전에는 앞의 기록만 확정한다")
    void asksSameDayAcrossMemos() {
        List<Memo> memos = memos("2026-12-21\n벤치 60kg 10회", "2026-12-21\n스쿼트 80kg 5회");
        String key = "SAME_DAY_SESSION:memo-2:2026-12-21";

        ParsedMemo before = parse(memos, Map.of());
        assertThat(before.sessions()).extracting(WorkoutSession::key).containsExactly("memo-1:1");
        assertThat(before.questions()).extracting(Question::key).containsExactly(key);

        assertThat(parse(memos, Map.of(key, "SEPARATE")).sessions())
                .extracting(WorkoutSession::key, WorkoutSession::sequence)
                .containsExactly(tuple("memo-1:1", 1), tuple("memo-2:1", 2));

        ParsedMemo merged = parse(memos, Map.of(key, "MERGE"));
        assertThat(merged.sessions()).singleElement().satisfies(session ->
                assertThat(session.exercises()).extracting(Exercise::memoId).containsExactly("memo-1", "memo-2"));

        assertThat(parse(memos, Map.of(key, "EXCLUDE")).sessions()).hasSize(1);
    }

    @Test
    @DisplayName("세트 수의 상한은 모든 메모를 합쳐서 센다")
    void countsSetsOfAllMemos() {
        String half = "2026-12-21\n" + "벤치 60kg 10회 50세트\n".repeat(51);

        assertThat(parse(memos(half), Map.of()).sessions()).hasSize(1);
        assertThatThrownBy(() -> parse(memos(half, half), Map.of())).isInstanceOf(TooManySetsException.class);
    }

    // ---- Markdown

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            * 벤치 60kg 10회              | 10@60
            - 벤치 60kg * 10회 * 2세트     | 10@60 10@60
            + 벤치 60kg 10회              | 10@60
            1. 벤치 60kg 10회             | 10@60
            12) 벤치 60kg 10회            | 10@60
            1. 벤치 3세트 60kg 10회        | 10@60 10@60 10@60
            > 벤치 60kg 10회              | 10@60
            > - 벤치 60kg 10회            | 10@60
            - [x] 벤치 60kg 10회          | 10@60
            **벤치** 60kg 10회            | 10@60
            __벤치__ 60kg 10회            | 10@60
            *벤치* 60kg 10회              | 10@60
            - *벤치* 60kg 10회            | 10@60
            `벤치` 60kg 10회              | 10@60
            ### 벤치 60kg 10회            | 10@60
            """)
    @DisplayName("Markdown 기호를 숫자나 곱셈으로 읽지 않는다")
    void ignoresMarks(String line, String expected) {
        ParsedMemo result = parse(memos("# 2026-12-21\n" + line), Map.of());

        assertThat(result.questions()).isEmpty();
        assertThat(sets(result)).isEqualTo(expected);
        assertThat(result.sessions().getFirst().exercises()).extracting(Exercise::name).containsExactly("벤치");
    }

    @ParameterizedTest
    @ValueSource(strings = {"**벤치프레스**", "*벤치프레스*", "_벤치프레스_", "### **벤치프레스**", "- *벤치프레스*", "> 벤치프레스"})
    @DisplayName("꾸민 제목에서 종목 이름만 읽는다")
    void readsDecoratedTitle(String title) {
        ParsedMemo result = parse(memos("**2026-12-21**\n" + title + "\n- 60kg*10회*2세트"), Map.of());

        assertThat(sets(result)).isEqualTo("10@60 10@60");
        assertThat(result.sessions().getFirst().exercises()).extracting(Exercise::name).containsExactly("벤치프레스");
    }

    @ParameterizedTest
    @ValueSource(strings = {"~~벤치 60kg 10회~~", "| 벤치 | 60kg | 10회 |", "| 벤치 | 60 | 10 | 3 |"})
    @DisplayName("줄을 그어 지운 기록과 표는 확정하지 않는다")
    void doesNotConfirmUnsupportedMarkdown(String line) {
        ParsedMemo result = parse(memos("2026-12-21\n" + line), Map.of());

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @Test
    @DisplayName("목록과 제목으로 적은 하루 기록을 읽는다")
    void readsMarkdownDay() {
        ParsedMemo result = parse(memos("""
                # 운동 일지

                ## 2026-12-21 (월)

                ---

                ### 벤치프레스
                1. 60kg 10회
                2. 60kg 8회
                3. 10회

                ***

                ### 풀업
                1. 10회
                2. 8회
                - [ ] 다음에 할 것 20kg 10회
                """), Map.of());

        assertThat(result.questions()).isEmpty();
        assertThat(sets(result)).isEqualTo("10@60 8@60 10@60 10 8");
    }

    @Test
    @DisplayName("목록 번호인지 값인지 알 수 없으면 숫자를 세트로 확정하지 않는다")
    void doesNotReadListNumberAsValue() {
        for (String line : List.of("1. 10 10 8", "2. 60 10 3", "3. 7/6/5")) {
            ParsedMemo result = parse(memos("2026-12-21\n벤치\n" + line), Map.of());

            assertThat(result.sessions()).as(line).isEmpty();
            assertThat(result.questions()).as(line).allMatch(question -> !question.message().contains("'" + line.charAt(0)));
        }
    }

    private ParsedMemo parse(List<Memo> memos, Map<String, String> answers) {
        return parser.parse(memos, TODAY, answers, UserRules.NONE);
    }

    private static List<Memo> memos(String... contents) {
        List<Memo> memos = new ArrayList<>();
        for (String content : contents) {
            memos.add(new Memo("memo-" + (memos.size() + 1), content));
        }
        return memos;
    }

    private static String sets(ParsedMemo result) {
        List<String> sets = new ArrayList<>();
        for (WorkoutSession session : result.sessions()) {
            for (Exercise exercise : session.exercises()) {
                for (WorkoutSet set : exercise.sets()) {
                    sets.add(set.reps() + (set.weight() == null ? "" : "@" + set.weight().value().toPlainString()));
                }
            }
        }
        return String.join(" ", sets);
    }
}
