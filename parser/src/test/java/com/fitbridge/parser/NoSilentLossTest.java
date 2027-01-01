package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 적은 기록이 조용히 빠지거나 다른 값으로 바뀌지 않는지 확인한다. */
class NoSilentLossTest {

    private static final String DAY = "2026-12-21\n";
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            플랭크 30초 휴식 90초 3세트       | 플랭크 30s 30s 30s
            플랭크 3세트 30초 휴식 90초       | 플랭크 30s 30s 30s
            플랭크 60초 rest 30초           | 플랭크 60s
            레그프레스;100kg 10회 x3 시트 4    | 레그프레스 10@100 10@100 10@100
            푸시업 20개씩 5번                | 푸시업 20 20 20 20 20
            벤치프레스 60kg 10회 3번          | 벤치프레스 10@60 10@60 10@60
            벤치프레스;ㄴ 60kg 10회;ㄴ 70kg 8회 | 벤치프레스 10@60 8@70
            벤치프레스;└ 60kg 10회           | 벤치프레스 10@60
            벤치프레스;W 20kg 10회;60kg 10회   | 벤치프레스 W10@20 10@60
            벤치프레스 (휴식 90초);60kg 10회    | 벤치프레스 10@60
            스쿼트 빈바 20회                 | 스쿼트 20
            """)
    @DisplayName("기록의 값과 종목 이름을 다른 것으로 바꾸지 않는다")
    void keepsValues(String memo, String expected) {
        ParsedMemo result = parse(DAY + memo.replace(';', '\n'));

        assertThat(result.questions()).isEmpty();
        assertThat(describe(result)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "벤치프레스 60kg*10**3", "플랭크 1분 쉬고 1분", "벤치프레스 빈봉+20kg 10회", "가슴 60kg 10회", "벤치프레스 60kg 10회 ///",
            "벤치프레스 60kg 10회, x", "벤치프레스 60kg 10회 正", "벤치프레스 100kg 1회 도전", "총 60kg 10회 3세트", "스쿼트 1RM 140kg",
            "케이블 로우 5단 10회 3세트", "벤치프레스 60kg 10회 못함", "벤치프레스 60kg 10회 (보조 2회)", "파머스워크 40걸음 30kg 2세트", "타바타 20초/10초 8라운드", "벤치프레스 60kg 5(5) 3", "벤치프레스 62.5kg, 10 2번",
            "벤치프레스 60kg/12개/3", "벤치프레스 60, 10회", "벤치프레스 60/10회/3", "벤치프레스 60/10/3회", "벤치프레스 맨몸 10 2번",
            "벤치프레스 맨몸 / 8번 / x3 2번", "벤치프레스 2세트 8번, x3", "벤치프레스 10회 / 8회 / 60kg 6회",
            "벤치프레스 60kg 10회 👎", "벤치프레스 60kg 10회 3세트 ❌", "❌ 벤치프레스 60kg 10회", "벤치프레스 ❌ 60kg 10회", "벤치프레스 60kg 실패 10회",
            "벤치프레스 ❌", "벤치프레스 60kg 10회 3세트 마지막 세트만 어깨 아픔 8회", "벤치프레스 60,70,80kg 10회 3세트"})
    @DisplayName("확정할 수 없는 기록은 지어내지도, 조용히 빼지도 않고 알린다")
    void reportsUnsureRecord(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(result.sessions()).isEmpty();
        assertThat(result.lines().getLast().verdict()).isEqualTo(Verdict.UNPARSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "벤치프레스 60kg 10회 3세트 목표 달성", "벤치프레스 60kg 10회 3세트 (목표 12회)", "벤치프레스 60kg 10회 3세트 다음엔 65kg",
            "벤치프레스 60kg 10회 3세트 다음에 증량", "벤치프레스 60kg 10회 3세트, 다음주 65", "벤치프레스 60kg 10회 3세트 계획대로 완료",
            "벤치프레스 60kg 10회 3세트 예정보다 일찍 끝", "총 3세트 벤치프레스 60kg 10회", "19:30 벤치프레스 60kg 10회 3세트",
            "저녁 7시 벤치프레스 60kg 10회 3세트", "오늘 벤치프레스 60kg 10회 3세트", "메모: 벤치프레스 60kg 10회 3세트",
            "= 벤치프레스 60kg 10회 3세트", "벤치프레스 60kg 10회 3세트 (힘들었음)", "벤치프레스 60kg 10회 3세트 힘들다",
            "벤치프레스!! 60kg 10회 3세트",
            "벤치프레스 60kg 10회 3세트 - 자극 좋음", "벤치프레스 60kg 10회 3세트 RPE 8", "벤치프레스 60kg 10회 3세트 @8",
            "벤치프레스 60kg 10회 3세트 심박 150", "벤치프레스 60kg 10회 휴식 60초 3세트", "벤치프레스 60kg 10회 3세트 30도"})
    @DisplayName("기록에 다른 말이 붙어 있어도 기록을 빼지 않고, 저장하지 않는 말은 따로 알린다")
    void keepsRecordWithNotes(String line) {
        ParsedMemo result = parse(DAY + line);

        assertThat(describe(result)).isEqualTo("벤치프레스 10@60 10@60 10@60");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10/3 휴식 90초", "10/3 시트 4", "10/3 30도", "10/3!!", "10/3 (워밍업)", "2. 10 완료"})
    @DisplayName("종목 아래의 값에 말이 붙어도 날짜로 확정하지 않는다")
    void doesNotReadValuesAsDate(String line) {
        ParsedMemo result = parse(DAY + "벤치프레스 60kg 10회\n" + line + "\n8회");

        assertThat(result.lines().get(2).verdict()).isNotIn(Verdict.READY, Verdict.EXCLUDED);
    }

    @Test
    @DisplayName("저장하지 않는 말을 줄마다 돌려준다")
    void tellsWhatIsLeftOut() {
        ParsedMemo result = parse(DAY + "벤치프레스 60kg 10회 3세트 RPE 8 (힘들었음)\n벤치프레스 60kg 8회");

        assertThat(result.lines()).extracting(MemoLine::leftOut)
                .containsExactly(List.of(), List.of("RPE 8", "(힘들었음)"), List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "마운틴 60 10 3 했다", "스쿼트 100 5 5 했음", "스쿼트 100 5 5 힘들다", "스쿼트 100 5 5!", "벤치프레스 60kg 열 번",
            "벤치프레스 열개씩 세 세트", "스텝밀 20분 200kcal", "스텝밀 20분 (200kcal)", "천국의계단 20분 심박 150", "걷기 30분 5000걸음",
            "할로우 1:00", "홀드 1:30 3세트", "로잉 2:05", "=60kg 10회", "벤치프레스 많이 했음", "벤치프레스 완료", "푸시업 많이", "맨몸/10!!"})
    @DisplayName("기록이 들어 있을 수 있는 문장을 메모로 여겨 조용히 빼지 않는다")
    void doesNotExcludeRecord(String line) {
        assertThat(parse(DAY + line).lines().getLast().verdict()).isNotEqualTo(Verdict.EXCLUDED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1221", "월", "어제", "2026-13-45", "화요일", "2일차", "25일", "25일 하체", "1/2 스쿼트", "0026-12-22", "3026-12-22", "=== 화요일 ==="})
    @DisplayName("읽지 못한 날짜 아래의 기록을 앞 날짜에 붙이지 않는다")
    void doesNotAttachToPreviousDate(String heading) {
        ParsedMemo result = parse(DAY + "벤치 60kg 10회\n" + heading + "\n스쿼트 80kg 5회");

        assertThat(describe(result)).isEqualTo("벤치 10@60");
        assertThat(result.lines().getLast().reason()).isEqualTo(ReasonCode.NO_DATE);
    }

    @Test
    @DisplayName("종목 이름만 적고 세트가 없는 줄을 메모로 여겨 넘기지 않는다")
    void reportsExerciseWithoutSets() {
        ParsedMemo result = parse(DAY + "벤치프레스\n스쿼트\n80kg 5회");

        assertThat(describe(result)).isEqualTo("스쿼트 5@80");
        assertThat(result.lines().get(1).verdict()).isEqualTo(Verdict.UNPARSED);
        assertThat(result.lines().get(1).reason()).isEqualTo(ReasonCode.SETS_MISSING);
    }

    @Test
    @DisplayName("확정한 줄의 숫자는 세트에 쓰였거나, 저장하지 않는 말에 들어 있다")
    void accountsForEveryNumber() {
        List<String> parts = List.of("60kg", "70kg", "135lb", "10회", "8회", "12개", "3세트", "2set", "30초", "1분", "3번", "60", "10", "5",
                "x", "*", "/", ",", "-", "+", "→", "@", "(", ")", "씩", "각", "맨몸", "실패", "성공", "휴식", "rest", "시트 4", "30도",
                "RPE 8", "(목표 12회)", "템포 3-1-1", "심박 150", "힘들었음", "좌", "우", "5km", "400m", "1:30", "7시", "총", "=", "드롭", "**");
        Random random = new Random(20270101);
        int confirmed = 0;
        for (int round = 0; round < 60_000; round++) {
            List<String> words = new ArrayList<>(List.of("스쿼트"));
            for (int i = 1 + random.nextInt(6); i > 0; i--) {
                words.add(parts.get(random.nextInt(parts.size())));
            }
            String line = String.join(random.nextInt(4) == 0 ? "" : " ", words);
            ParsedMemo result = parse(DAY + line);
            if (result.sessions().isEmpty()) {
                continue;
            }
            confirmed++;
            List<WorkoutSet> sets = result.sessions().getFirst().exercises().getFirst().sets();
            List<String> explained = new ArrayList<>();
            result.lines().getLast().leftOut().forEach(text -> explained.addAll(digits(text)));
            explained.addAll(digits(result.sessions().getFirst().exercises().getFirst().name()));
            List<Integer> unused = new ArrayList<>();
            for (String number : digits(line)) {
                if (!explained.remove(number)) {
                    unused.add(Integer.valueOf(number));
                }
            }
            for (int number : unused) {
                assertThat(isUsed(number, sets) || isSetCount(number, line, sets)).as("'%s'의 %d → %s", line, number, sets).isTrue();
            }
        }
        assertThat(confirmed).isGreaterThan(3_000);
    }

    private static boolean isUsed(int number, List<WorkoutSet> sets) {
        int reps = sets.stream().mapToInt(set -> set.reps() == null ? 0 : set.reps()).sum();
        return number == sets.size() || number == reps || sets.size() % Math.max(number, 1) == 0 || sets.stream().anyMatch(set ->
                set.reps() != null && set.reps() == number
                        || set.weight() != null && set.weight().value().intValue() == number
                        || set.durationSeconds() != null && (set.durationSeconds() == number || set.durationSeconds() % 60 == number || set.durationSeconds() / 60 == number)
                        || set.distanceMeters() != null && (set.distanceMeters() == number || set.distanceMeters() == number * 1000))
                || sets.stream().anyMatch(set -> Collections.frequency(sets, set) == number);
    }

    /** 같은 값의 세트를 두 번 나눠 적으면 {@code 30초, 2세트 30초}의 2가 전체 세트 수와 다르다. */
    private static boolean isSetCount(int number, String line, List<WorkoutSet> sets) {
        return line.matches(".*(?<!\\d)" + number + "\\s*(?:세트|set|번).*")
                && sets.stream().anyMatch(set -> Collections.frequency(sets, set) >= number);
    }

    private static List<String> digits(String text) {
        List<String> result = new ArrayList<>();
        Matcher matcher = DIGITS.matcher(text);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }

    private ParsedMemo parse(String memo) {
        return parser.parse(new Memo("memo-1", memo), LocalDate.of(2026, 12, 29), Map.of());
    }

    static String describe(ParsedMemo result) {
        List<String> exercises = new ArrayList<>();
        for (WorkoutSession session : result.sessions()) {
            for (Exercise exercise : session.exercises()) {
                StringBuilder text = new StringBuilder(exercise.name());
                for (WorkoutSet set : exercise.sets()) {
                    text.append(' ').append(set.warmup() ? "W" : "").append(set.outcome() == SetOutcome.FAILURE ? "F" : "")
                            .append(set.distanceMeters() == null ? "" : set.distanceMeters() + "m")
                            .append(set.reps() != null ? set.reps() : set.durationSeconds() == null ? "" : set.durationSeconds() + "s")
                            .append(set.weight() == null ? "" : "@" + set.weight().value().toPlainString());
                }
                exercises.add(text.toString());
            }
        }
        return String.join(" | ", exercises);
    }
}
