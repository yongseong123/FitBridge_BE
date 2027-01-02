package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 이상한 입력과 큰 입력. 입력은 모두 합성 메모다. */
class UnusualInputTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    /** 무작위로 섞을 줄 */
    private static final List<String> LINES = List.of(
            "", "2026-12-21", "2026-12-21", "2026-12-28 하체", "12/22", "12/23 등", "1/1", "12.24", "화요일", "2026-02-30", "0001-01-01",
            "벤치프레스", "특수기구", "가슴", "스쿼트 5세트", "벤치 60kg", "풀업", "벤치 60kg 10회 3세트", "스쿼트 60 10 3",
            "60 10", "60x10", "10 10 8", "60x10x3", "60kg 10 3", "60kg 10 10", "60kgx10x3", "7/6/5", "10/8", "12회", "8회 2세트", "70lb", "80kg", "60kg 1(실패) 1", "풀업 10회 7세트 = 80",
            "총 30회", "총 5세트", "총 볼륨 1000kg", "플랭크 60초", "90초", "휴식 90초", "다음주 80kg", "조금 힘들었음",
            "워밍업 20kg 10회", "벤치 60kg 8-10회", "1세트 60kg 10회", "2세트 60kg 8회", "맨몸 10회", "💪", "실패", "= 70", "///");

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @Test
    @DisplayName("어떤 줄이 섞여도 모든 줄에 판정이 있고, 확인할 줄은 답할 수 있는 질문과 이어진다")
    void keepsInvariants() {
        Random random = new Random(20261229);
        for (int round = 0; round < 20_000; round++) {
            List<String> lines = random.ints(1 + random.nextInt(12), 0, LINES.size()).mapToObj(LINES::get).toList();
            String memo = String.join("\n", lines);
            Map<String, String> answers = new HashMap<>();
            ParsedMemo result = parse(memo, answers);
            assertInvariants(lines, result);

            for (int step = 0; hasOpenQuestion(result); step++) {
                assertThat(step).as("질문이 끝나야 한다: %s", lines).isLessThan(50);
                Question open = result.questions().stream().filter(q -> q.selected() == null).findFirst().orElseThrow();
                answers.put(open.key(), open.choices().get(random.nextInt(open.choices().size())).value());
                result = parse(memo, answers);
                assertInvariants(lines, result);
            }
            assertThat(result.lines()).as("모두 답하면 확인할 줄이 남지 않는다: %s, %s", lines, answers)
                    .noneMatch(line -> line.verdict() == Verdict.REVIEW);
        }
    }

    private static boolean hasOpenQuestion(ParsedMemo result) {
        return result.questions().stream().anyMatch(question -> question.selected() == null);
    }

    private static void assertInvariants(List<String> input, ParsedMemo result) {
        List<Integer> expected = IntStream.range(0, input.size())
                .filter(i -> !input.get(i).isBlank()).mapToObj(i -> i + 1).toList();
        assertThat(result.lines()).extracting(MemoLine::number).as("%s", input).isEqualTo(expected);

        Map<String, Question> questions = result.questions().stream()
                .collect(Collectors.toMap(Question::key, question -> question));
        Set<Integer> ready = new HashSet<>();
        for (MemoLine line : result.lines()) {
            assertThat(line.text()).isEqualTo(input.get(line.number() - 1));
            assertThat(line.reason() == null).as("%s: %s", input, line).isEqualTo(line.verdict() == Verdict.READY);
            assertThat(line.questionKey() != null).as("%s: %s", input, line).isEqualTo(line.verdict() == Verdict.REVIEW);
            if (line.verdict() == Verdict.REVIEW) {
                Question question = questions.get(line.questionKey());
                assertThat(question).as("%s: %s", input, line).isNotNull();
                assertThat(question.selected()).as("%s: %s", input, line).isNull();
                assertThat(question.lines()).contains(new LineRef(line.memoId(), line.number()));
            } else if (line.verdict() == Verdict.READY) {
                ready.add(line.number());
            }
        }
        for (WorkoutSession session : result.sessions()) {
            assertThat(session.exercises()).isNotEmpty();
            for (Exercise exercise : session.exercises()) {
                assertThat(exercise.sets()).isNotEmpty().allMatch(set -> ready.contains(set.lineNumber()));
                assertThat(exercise.sets()).allMatch(set -> set.reps() != null ^ set.durationSeconds() != null);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n\n\r\n", "\u3000\u200B"})
    @DisplayName("빈 메모는 빈 결과를 돌려준다")
    void acceptsBlankMemo(String memo) {
        assertThat(parse(memo, Map.of())).isEqualTo(new ParsedMemo(List.of(), List.of(), List.of()));
    }

    @Test
    @DisplayName("줄바꿈 종류가 섞여도 줄 번호가 같다")
    void acceptsMixedLineBreaks() {
        assertThat(parse("2026-12-21\r\n\r\n벤치 60kg 10회\r스쿼트 80kg 5회", Map.of()).lines())
                .extracting(MemoLine::number).containsExactly(1, 3, 4);
    }

    @Test
    @DisplayName("너무 긴 줄은 해석하지 않고, 그 아래 세트를 앞 종목에 붙이지 않는다")
    void rejectsLongLine() {
        ParsedMemo result = parse("2026-12-21\n벤치\n60kg 10회\n" + "가".repeat(501) + "\n8회", Map.of());

        assertThat(result.lines().get(3).reason()).isEqualTo(ReasonCode.LINE_TOO_LONG);
        assertThat(result.lines().get(4).reason()).isEqualTo(ReasonCode.NO_EXERCISE);
    }

    @Test
    @DisplayName("세트가 5,000개를 넘으면 메모 내용 없이 알린다")
    void rejectsTooManySets() {
        String line = "비밀운동 60kg 10회 50세트\n";

        assertThat(parse("2026-12-21\n" + line.repeat(100), Map.of()).sessions()).hasSize(1);
        assertThatThrownBy(() -> parse("2026-12-21\n" + line.repeat(101), Map.of()))
                .isInstanceOf(TooManySetsException.class)
                .hasMessageNotContaining("비밀운동");
    }

    @ParameterizedTest
    @ValueSource(strings = {"휴식 ", "1", "9 ", "1,", "1/", "(", "가슴 ", ".", "- ", "각 ", "60kg ", "\uE000도", "운동 시간",
            "> ", "*가", " *가", "~~가", "_"})
    @DisplayName("같은 글자가 길게 반복돼도 빨리 끝난다")
    void handlesRepeatedText(String part) {
        String line = part.repeat(500 / part.length());
        String memo = "2026-12-21\n" + (line + "\n").repeat(200_000 / (line.length() + 1));

        assertThat(elapsed(memo)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("1,000줄 메모를 500ms 안에 해석한다")
    void parsesLargeMemoQuickly() {
        String day = "%s 가슴\n벤치프레스\n워밍업 20kg 15회\n60kg 10회 3세트\n휴식 90초\n풀업 7/6/5\n스쿼트 60 10 3\n"
                + "다음주 72.5kg 도전\n조금 힘들었음\n데드리프트 90kg 5회\n";
        String memo = IntStream.range(0, 100)
                .mapToObj(i -> day.formatted(LocalDate.of(2026, 1, 1).plusDays(i))).collect(Collectors.joining());
        assertThat(memo.lines()).hasSize(1000);
        elapsed(memo);

        Duration elapsed = elapsed(memo);
        System.out.println("1,000줄 메모 해석: " + elapsed.toMillis() + "ms");
        assertThat(elapsed).isLessThan(Duration.ofMillis(500));
    }

    /** 해석에 쓴 CPU 시간. CI에서는 DB 테스트가 함께 돌아, 지나간 시간으로 재면 기다린 시간까지 들어간다. */
    private Duration elapsed(String memo) {
        ThreadMXBean thread = ManagementFactory.getThreadMXBean();
        long start = thread.getCurrentThreadCpuTime();
        parse(memo, Map.of());
        return Duration.ofNanos(thread.getCurrentThreadCpuTime() - start);
    }

    private ParsedMemo parse(String memo, Map<String, String> answers) {
        return parser.parse(new Memo("memo-1", memo), TODAY, answers);
    }
}
