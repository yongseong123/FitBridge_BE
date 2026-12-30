package com.fitbridge.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

/** 확인한 기록의 저장, 중복 방지, 비교와 수정. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class CommitTest extends ApiTest {

    private static final String COMMIT = "/api/v1/imports/commit";
    private static final String CHEST = "2026-12-21\n벤치프레스\n60kg 10회\n60kg 8회\n스쿼트 80kg 5회";
    private static final List<Object> CREATE_CHEST = List.of(create("memo-1:1", List.of()));

    // ---- 저장

    @Test
    @DisplayName("기준 예제를 저장하고 다시 읽으면 순서, 횟수, 결과, 중량, 단위가 같다")
    void savesBaseline() throws Exception {
        long userId = newUser();

        JsonNode saved = save(userId, BASELINE_ANSWERS, BASELINE);

        assertThat(saved.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(saved.get("changes")).extracting(change -> change.get("changeType").asString())
                .containsExactly("CREATED", "CREATED");
        assertThat(describe(workouts(userId))).containsExactly(
                "2026-12-21#1 벤치프레스 40KG×10 60KG×8 60KG×8 70KG×1실패",
                "2026-12-23#1 랫풀다운 45KG×12 45KG×10 45KG×8 / 풀업 ×7 ×6 ×5");
    }

    @Test
    @DisplayName("lb, 소수 중량, 시간, 워밍업을 적힌 대로 저장한다")
    void keepsDetails() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n벤치\n워밍업 45lb 10회\n62.5kg 8회\n플랭크 60초");

        assertThat(describe(workouts(userId))).containsExactly("2026-12-21#1 벤치 45LB×10워밍업 62.5KG×8 / 플랭크 60초");
        assertThat(workouts(userId).get(0).get("exercises").get(0).get("standardName").asString()).isEqualTo("벤치프레스");
    }

    @Test
    @DisplayName("고르지 않은 날짜는 저장하지 않는다")
    void savesChosenOnly() throws Exception {
        long userId = newUser();

        commit(userId, BASELINE_ANSWERS, CREATE_CHEST, BASELINE).andExpect(status().isCreated());

        assertThat(workouts(userId)).hasSize(1);
    }

    @Test
    @DisplayName("메모 원문은 DB 어디에도 저장하지 않고, 이력에는 고른 답만 남긴다")
    void doesNotStoreMemo() throws Exception {
        save(newUser(), BASELINE_ANSWERS, BASELINE);

        JsonNode rules = json.readTree(
                jdbc.sql("select applied_rules from import_batches").query(String.class).single());
        assertThat(rules).singleElement().satisfies(rule -> {
            assertThat(rule.get("questionKey").asString()).isEqualTo(SLASH);
            assertThat(rule.get("choice").asString()).isEqualTo("REPS_PER_SET");
        });
    }

    @Test
    @DisplayName("여러 날짜를 한 번에 저장하고, 고치고, 취소해도 DB에 보내는 명령 수가 날짜 수만큼 늘지 않는다")
    void writesManyDaysTogether() throws Exception {
        long userId = newUser();
        int days = 100;

        long before = writes();
        JsonNode created = save(userId, Map.of(), manyDays(days, 60));
        assertThat(writes() - before).as("저장").isLessThan(days / 2);
        assertThat(created.get("changes")).hasSize(days);
        assertThat(count("workout_sets")).isEqualTo(days * 3);

        before = writes();
        JsonNode updated = save(userId, Map.of(), manyDays(days, 62));
        assertThat(writes() - before).as("수정").isLessThan(days / 2);
        assertThat(updated.get("changes")).hasSize(days)
                .allSatisfy(change -> assertThat(change.get("changeType").asString()).isEqualTo("UPDATED"));
        assertThat(count("workout_sets")).isEqualTo(days * 3);
        assertThat(weights()).containsExactly(62);

        before = writes();
        undo(userId, updated);
        assertThat(weights()).containsExactly(60);
        undo(userId, created);
        assertThat(writes() - before).as("취소").isLessThan(days / 2);
        assertThat(count("workout_sessions")).isZero();
    }

    private static String manyDays(int days, int weight) {
        LocalDate first = LocalDate.of(2026, 1, 1);
        return IntStream.range(0, days)
                .mapToObj(day -> first.plusDays(day) + "\n벤치프레스 " + weight + "kg 10회 2세트\n풀업 8회")
                .collect(Collectors.joining("\n"));
    }

    private void undo(long userId, JsonNode saved) throws Exception {
        call(userId, delete("/api/v1/imports/" + saved.get("importId"))).andExpect(status().isNoContent());
    }

    private List<Integer> weights() {
        return jdbc.sql("select distinct weight_value from workout_sets where weight_value is not null")
                .query(Integer.class).list();
    }

    /** 지금까지 DB가 받은 넣기, 고치기, 지우기 명령의 수. 여러 줄을 한 명령으로 넣으면 한 번으로 센다. */
    private long writes() {
        return jdbc.sql("show global status where Variable_name in ('Com_insert', 'Com_update', 'Com_delete')")
                .query((row, number) -> row.getLong("Value")).list().stream().mapToLong(Long::longValue).sum();
    }

    // ---- 재전송 (B-08)

    @Test
    @DisplayName("TC-15 같은 요청을 다시 보내면 200과 같은 결과이고 기록이 늘지 않는다")
    void replays() throws Exception {
        long userId = newUser();
        Map<String, Object> request = commitRequest(UUID.randomUUID(), Map.of(), CREATE_CHEST, CHEST);

        JsonNode first = read(send(userId, post(COMMIT), request).andExpect(status().isCreated()));
        JsonNode second = read(send(userId, post(COMMIT), request).andExpect(status().isOk()));

        assertThat(second).isEqualTo(first);
        assertThat(count("workout_sessions")).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-16 같은 요청 구분값으로 다른 내용을 보내면 409다. 다른 사용자와는 겹쳐도 된다")
    void rejectsReusedRequestId() throws Exception {
        UUID requestId = UUID.randomUUID();
        long userId = newUser();
        send(userId, post(COMMIT), commitRequest(requestId, Map.of(), CREATE_CHEST, CHEST));

        send(userId, post(COMMIT), commitRequest(requestId, Map.of(), CREATE_CHEST, CHEST + "\n풀업 5회"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REQUEST_ID_REUSED"));
        send(newUser(), post(COMMIT), commitRequest(requestId, Map.of(), CREATE_CHEST, CHEST))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("TC-17 같은 요청이 동시에 와도 한 번만 저장하고 같은 결과를 준다")
    void savesOnceForSimultaneousRequests() throws Exception {
        long userId = newUser();
        Map<String, Object> request = commitRequest(UUID.randomUUID(), Map.of(), CREATE_CHEST, CHEST);

        List<MockHttpServletResponse> responses = together(
                () -> send(userId, post(COMMIT), request).andReturn().getResponse(),
                () -> send(userId, post(COMMIT), request).andReturn().getResponse());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 201);
        assertThat(responses.get(0).getContentAsString()).isEqualTo(responses.get(1).getContentAsString());
        assertThat(count("workout_sessions")).isEqualTo(1);
    }

    @Test
    @DisplayName("서로 다른 요청이 같은 날짜를 동시에 새로 만들면 하나만 저장한다")
    void rejectsSimultaneousCreates() throws Exception {
        long userId = newUser();

        List<MockHttpServletResponse> responses = together(
                () -> commit(userId, Map.of(), CREATE_CHEST, CHEST).andReturn().getResponse(),
                () -> commit(userId, Map.of(), CREATE_CHEST, CHEST).andReturn().getResponse());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 409);
        assertThat(count("workout_sessions")).isEqualTo(1);
    }

    // ---- 비교 (B-09)

    @Test
    @DisplayName("TC-18 같은 메모를 다시 보내면 모두 SAME이고, 새로 저장하려 하면 막는다")
    void findsSame() throws Exception {
        long userId = newUser();
        save(userId, BASELINE_ANSWERS, BASELINE);

        JsonNode changes = preview(userId, BASELINE_ANSWERS, BASELINE).get("changes");
        assertThat(changes).hasSize(2)
                .allSatisfy(change -> {
                    assertThat(change.get("status").asString()).isEqualTo("SAME");
                    assertThat(change.get("candidates").get(0).get("differences")).isEmpty();
                });
        commit(userId, Map.of(), CREATE_CHEST, BASELINE)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIEW_OUTDATED"));
        List<Object> again = List.of(create("memo-1:1", changes.get(0).get("existingSessionIds")));
        commit(userId, Map.of(), again, BASELINE)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_SAVED"));
        assertThat(count("workout_sessions")).isEqualTo(2);
    }

    @Test
    @DisplayName("따로 했다고 답한 운동은 내용이 같아도 둘 다 저장한다")
    void savesIdenticalSessionsOfOneDay() throws Exception {
        long userId = newUser();
        String memo = "2026-12-21\n풀업 10회\n2026-12-21\n풀업 10회";
        Map<String, String> answers = Map.of("SAME_DAY_SESSION:memo-1:2026-12-21", "SEPARATE");
        commit(userId, answers, CREATE_CHEST, memo).andExpect(status().isCreated());

        JsonNode second = preview(userId, answers, memo).get("changes").get(1);
        assertThat(second.get("status").asString()).isEqualTo("NEW");
        commit(userId, answers, List.of(create("memo-1:3", second.get("existingSessionIds"))), memo)
                .andExpect(status().isCreated());

        assertThat(workouts(userId)).hasSize(2);
        assertThat(statuses(preview(userId, answers, memo))).containsExactly("SAME", "SAME");
    }

    @Test
    @DisplayName("TC-19 메모에서 중량을 고치면 바뀐 내용을 보여주고, 승인하기 전에는 저장된 값을 바꾸지 않는다")
    void findsChanged() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), CHEST);
        JsonNode before = workouts(userId);

        JsonNode change = preview(userId, Map.of(), CHEST.replace("60kg 8회", "62.5kg 8회")).get("changes").get(0);

        assertThat(change.get("status").asString()).isEqualTo("CHANGED");
        assertThat(change.get("matchedSessionId")).isEqualTo(before.get(0).get("sessionId"));
        assertThat(change.get("candidates").get(0).get("differences")).singleElement().satisfies(difference -> {
            assertThat(difference.get("exercise").asString()).isEqualTo("벤치프레스");
            assertThat(difference.get("type").asString()).isEqualTo("SET_CHANGED");
            assertThat(difference.get("position").asInt()).isEqualTo(2);
            assertThat(difference.get("before").asString()).isEqualTo("60kg 8회");
            assertThat(difference.get("after").asString()).isEqualTo("62.5kg 8회");
        });
        assertThat(workouts(userId)).isEqualTo(before);
    }

    @Test
    @DisplayName("종목 이름을 다르게 적었어도 표준 이름이 같으면 같은 기록이다")
    void comparesByStandardName() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), CHEST);

        assertThat(statuses(preview(userId, Map.of(), CHEST.replace("벤치프레스", "벤치")))).containsExactly("SAME");
        assertThat(statuses(preview(userId, Map.of(), CHEST.replace("벤치프레스", "벤치 프레스")))).containsExactly("SAME");
    }

    @Test
    @DisplayName("같은 날짜에 겹치는 종목이 없으면 CONFLICT이고, 따로 저장하면 2회차가 된다")
    void keepsSeparateSession() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), CHEST);
        String evening = "2026-12-21\n풀업 10회";

        JsonNode change = preview(userId, Map.of(), evening).get("changes").get(0);
        assertThat(change.get("status").asString()).isEqualTo("CONFLICT");
        assertThat(change.get("matchedSessionId").isNull()).isTrue();
        assertThat(change.get("candidates")).hasSize(1);
        commit(userId, Map.of(), List.of(create("memo-1:1", change.get("existingSessionIds"))), evening)
                .andExpect(status().isCreated());

        assertThat(describe(workouts(userId))).hasSize(2).last().isEqualTo("2026-12-21#2 풀업 ×10");
        assertThat(statuses(preview(userId, Map.of(), evening))).containsExactly("SAME");
        assertThat(statuses(preview(userId, Map.of(), "2026-12-21\n풀업 9회"))).containsExactly("CONFLICT");
    }

    @Test
    @DisplayName("같은 날 두 번 한 운동을 한 번에 저장하고, 다시 보내면 둘 다 SAME이다")
    void savesTwoSessionsOfOneDay() throws Exception {
        long userId = newUser();
        String memo = CHEST + "\n2026-12-21\n풀업 10회";
        Map<String, String> answers = Map.of("SAME_DAY_SESSION:memo-1:2026-12-21", "SEPARATE");

        save(userId, answers, memo);

        assertThat(workouts(userId)).extracting(session -> session.get("sequence").asInt()).containsExactly(1, 2);
        assertThat(statuses(preview(userId, answers, memo))).containsExactly("SAME", "SAME");
    }

    @Test
    @DisplayName("여러 메모의 기록을 한 번에 저장한다")
    void savesMultipleMemos() throws Exception {
        long userId = newUser();

        save(userId, BASELINE_ANSWERS, "2026-12-21\n풀업 7/6/5", "2026-12-22\n딥스 10/8");

        assertThat(describe(workouts(userId))).containsExactly("2026-12-21#1 풀업 ×7 ×6 ×5", "2026-12-22#1 딥스 ×10 ×8");
    }

    // ---- 수정 (B-10)

    @Test
    @DisplayName("승인하면 메모에 있는 종목만 바꾸고, 메모에서 사라진 종목은 남긴다")
    void updates() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), CHEST);
        String changed = "2026-12-21\n벤치프레스\n62.5kg 10회\n딥스 12회";

        JsonNode saved = save(userId, Map.of(), changed);

        assertThat(saved.get("changes").get(0).get("changeType").asString()).isEqualTo("UPDATED");
        assertThat(describe(workouts(userId))).containsExactly("2026-12-21#1 벤치프레스 62.5KG×10 / 딥스 ×12 / 스쿼트 80KG×5");
        assertThat(workouts(userId).get(0).get("version").asInt()).isPositive();
        assertThat(preview(userId, Map.of(), changed).get("changes").get(0).get("candidates").get(0).get("differences"))
                .extracting(difference -> difference.get("type").asString()).containsExactly("EXERCISE_MISSING");
    }

    @Test
    @DisplayName("TC-20 미리보기 뒤에 기록이 바뀌었으면 409이고 덮어쓰지 않는다")
    void rejectsOutdatedVersion() throws Exception {
        long userId = newUser();
        long target = save(userId, Map.of(), CHEST).get("changes").get(0).get("sessionId").asLong();
        List<Object> seen = List.of(update("memo-1:1", target, 0));
        commit(userId, Map.of(), seen, CHEST.replace("60kg 8회", "60kg 9회")).andExpect(status().isCreated());
        JsonNode before = workouts(userId);

        commit(userId, Map.of(), seen, CHEST.replace("60kg 8회", "60kg 7회"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIEW_OUTDATED"));

        assertThat(workouts(userId)).isEqualTo(before);
    }

    @Test
    @DisplayName("같은 기록을 동시에 고치면 하나만 저장한다")
    void rejectsSimultaneousUpdates() throws Exception {
        long userId = newUser();
        long target = save(userId, Map.of(), CHEST).get("changes").get(0).get("sessionId").asLong();
        List<Object> decisions = List.of(update("memo-1:1", target, 0));

        List<MockHttpServletResponse> responses = together(
                () -> commit(userId, Map.of(), decisions, CHEST.replace("60kg 8회", "60kg 9회")).andReturn().getResponse(),
                () -> commit(userId, Map.of(), decisions, CHEST.replace("60kg 8회", "60kg 7회")).andReturn().getResponse());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 409);
    }

    // ---- 거절

    static Stream<Arguments> invalidDecisions() {
        return Stream.of(
                Arguments.of("없음", List.of(), 400, "VALIDATION_FAILED"),
                Arguments.of("같은 기록 두 번", List.of(create("memo-1:1", List.of()), create("memo-1:1", List.of())),
                        400, "VALIDATION_FAILED"),
                Arguments.of("새 기록인데 본 기록이 없음", List.of(Map.of("sessionKey", "memo-1:1", "action", "CREATE")),
                        400, "VALIDATION_FAILED"),
                Arguments.of("수정인데 대상이 없음", List.of(Map.of("sessionKey", "memo-1:1", "action", "UPDATE")),
                        400, "VALIDATION_FAILED"),
                Arguments.of("모르는 동작", List.of(Map.of("sessionKey", "memo-1:1", "action", "DELETE")),
                        400, "MALFORMED_REQUEST"),
                Arguments.of("메모에 없는 기록", List.of(create("memo-1:9", List.of())), 409, "PREVIEW_OUTDATED"),
                Arguments.of("본 적 없는 기록", List.of(create("memo-1:1", List.of(1))), 409, "PREVIEW_OUTDATED"),
                Arguments.of("없는 대상", List.of(update("memo-1:1", Long.MAX_VALUE, 0)), 404, "NOT_FOUND"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidDecisions")
    @DisplayName("맞지 않는 저장 방법은 거절하고 아무것도 저장하지 않는다")
    void rejectsInvalidDecisions(String name, List<?> decisions, int status, String code) throws Exception {
        commit(newUser(), Map.of(), decisions, CHEST)
                .andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));

        assertThat(count("import_batches") + count("workout_sessions")).isZero();
    }

    @Test
    @DisplayName("고친 기록이 5,000세트를 넘으면 422이고 저장된 기록은 그대로다")
    void limitsMergedSets() throws Exception {
        long userId = newUser();
        long target = save(userId, Map.of(), "2026-12-21\n" + "벤치 60kg 10회 50세트\n".repeat(51))
                .get("changes").get(0).get("sessionId").asLong();

        commit(userId, Map.of(), List.of(update("memo-1:1", target, 0)),
                "2026-12-21\n" + "스쿼트 60kg 10회 50세트\n".repeat(51))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("TOO_MANY_SETS"));

        assertThat(count("workout_sets")).isEqualTo(2550);
        assertThat(count("import_batches")).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 날짜의 기록은 고칠 수 없다")
    void rejectsOtherDate() throws Exception {
        long userId = newUser();
        long target = save(userId, Map.of(), CHEST).get("changes").get(0).get("sessionId").asLong();

        commit(userId, Map.of(), List.of(update("memo-1:1", target, 0)), CHEST.replace("12-21", "12-22"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("저장하려는 날짜에 답하지 않은 질문이 있으면 422다. 다른 날짜의 질문이나 해석하지 못한 줄은 막지 않는다")
    void rejectsUnresolvedQuestions() throws Exception {
        String unresolved = CHEST + "\n풀업 7/6/5";
        commit(newUser(), Map.of(), CREATE_CHEST, unresolved)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("UNRESOLVED_QUESTIONS"));
        commit(newUser(), Map.of(), CREATE_CHEST, CHEST + "\n12/10\n8회")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("UNRESOLVED_QUESTIONS"));

        commit(newUser(), Map.of(), CREATE_CHEST, BASELINE).andExpect(status().isCreated());
        commit(newUser(), Map.of(), CREATE_CHEST, CHEST + "\n벤치 60kg").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("TC-21 저장 중간에 오류가 나면 기록과 이력이 하나도 남지 않고, 로그에 메모가 없다")
    void rollsBack(CapturedOutput output) throws Exception {
        long userId = newUser();
        // 두 번째 날짜의 이력을 넣을 때만 실패하게 만든다.
        jdbc.sql("alter table import_changes add constraint fail_second_ck check (source_key <> 'memo-1:7')").update();
        try {
            commit(userId, BASELINE_ANSWERS,
                    List.of(create("memo-1:1", List.of()), create("memo-1:8", List.of())), BASELINE)
                    .andExpect(status().isCreated());
            jdbc.sql("delete from import_batches").update();
            jdbc.sql("delete from workout_sessions").update();
            String shifted = BASELINE.replace("다음주 72.5kg 도전\n", "");
            commit(userId, BASELINE_ANSWERS,
                    List.of(create("memo-1:1", List.of()), create("memo-1:7", List.of())), shifted)
                    .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        } finally {
            jdbc.sql("alter table import_changes drop check fail_second_ck").update();
        }

        for (String table : List.of(
                "import_batches", "import_changes", "workout_sessions", "exercise_entries", "workout_sets")) {
            assertThat(count(table)).as(table).isZero();
        }
        assertThat(output.getAll()).doesNotContain("랫풀다운");
    }

    @SafeVarargs
    private static <T> List<T> together(Callable<T>... tasks) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(tasks.length);
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.length)) {
            var futures = Stream.of(tasks).map(task -> executor.submit(() -> {
                barrier.await();
                return task.call();
            })).toList();
            List<T> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private static List<String> statuses(JsonNode preview) {
        return preview.get("changes").valueStream().map(change -> change.get("status").asString()).toList();
    }

    /** 비교하기 쉽게 한 기록을 한 줄로 쓴다. */
    private static List<String> describe(JsonNode sessions) {
        return sessions.valueStream().map(session -> session.get("date").asString() + "#" + session.get("sequence") + " "
                + String.join(" / ", session.get("exercises").valueStream().map(exercise ->
                        exercise.get("name").asString() + " " + String.join(" ", exercise.get("sets").valueStream()
                                .map(CommitTest::describeSet).toList())).toList())).toList();
    }

    private static String describeSet(JsonNode set) {
        JsonNode weight = set.get("weight");
        return (weight.isNull() ? "" : weight.get("value") + weight.get("unit").asString())
                + (set.get("reps").isNull() ? set.get("durationSeconds") + "초" : "×" + set.get("reps"))
                + (set.get("outcome").asString().equals("FAILURE") ? "실패" : "")
                + (set.get("warmup").asBoolean() ? "워밍업" : "");
    }
}
