package com.fitbridge.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** 저장한 기록을 화면에서 직접 고치고 지우기. */
@IntegrationTest
class EditTest extends ApiTest {

    private static final String MEMO = "2026-12-21\n벤치\n60kg 10회\n60kg 8회\n플랭크 60초";
    private static final Map<String, String> SEPARATE = Map.of("SAME_DAY_SESSION:memo-1:2026-12-21", "SEPARATE");
    private static final String FIXED_MEMO = "2026-12-21\n벤치\n70kg 5회\n플랭크 60초";

    // ---- 고치기

    @Test
    @DisplayName("세트를 고치고 더하고 지우며, 종목 이름은 저장된 것을 그대로 쓴다")
    void editsSets() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode before = workouts(userId).get(0);

        edit(userId, before, List.of(exercise(1,
                set("SUCCESS", 8, 65, "KG"), set("FAILURE", 0, 145.5, "LB"), set("SUCCESS", 12, null, null))))
                .andExpect(status().isNoContent());

        JsonNode after = workouts(userId).get(0);
        assertThat(after.get("sessionId")).isEqualTo(before.get("sessionId"));
        assertThat(after.get("version").asInt()).isEqualTo(before.get("version").asInt() + 1);
        assertThat(after.get("exercises")).singleElement().satisfies(exercise -> {
            assertThat(exercise.get("name").asString()).isEqualTo("벤치");
            assertThat(exercise.get("standardName").asString()).isEqualTo("벤치프레스");
            assertThat(exercise.get("sets")).extracting(EditTest::describe)
                    .containsExactly("65KG×8", "145.5LB×0 FAILURE", "맨몸×12");
        });
    }

    @Test
    @DisplayName("시간, 거리, 워밍업도 고치고 통계와 CSV에 함께 반영한다")
    void changesReports() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        Map<String, Object> run = set("SUCCESS", null, null, null);
        run.put("durationSeconds", 1800);
        run.put("distanceMeters", 5000);
        Map<String, Object> warmup = set("SUCCESS", 10, 20, "KG");
        warmup.put("warmup", true);

        edit(userId, workouts(userId).get(0), List.of(exercise(1, warmup), exercise(2, run)))
                .andExpect(status().isNoContent());

        JsonNode totals = read(call(userId, get("/api/v1/reports/weekly?start=2026-12-21"))).get("totals");
        assertThat(totals.get("volumeKg").asDouble()).isEqualTo(200);
        assertThat(totals.get("warmupSets").asInt()).isEqualTo(1);
        assertThat(new String(call(userId, get("/api/v1/workouts/export?from=2026-12-21&to=2026-12-21"))
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("벤치프레스,1,성공,10,,,20,KG,예").contains("플랭크,1,성공,,1800,5000,,,");
    }

    @Test
    @DisplayName("고치기 전에 합계가 어떻게 달라지는지 알려주고 아무것도 저장하지 않는다")
    void previewsTotals() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode before = workouts(userId);

        send(userId, post("/api/v1/workouts/" + id(before.get(0)) + "/preview"),
                request(version(before.get(0)), List.of(exercise(1, set("SUCCESS", 10, 65, "KG")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.before.volumeKg").value(1080.0))
                .andExpect(jsonPath("$.before.successfulSets").value(3))
                .andExpect(jsonPath("$.after.volumeKg").value(650.0))
                .andExpect(jsonPath("$.after.successfulSets").value(1));

        assertThat(workouts(userId)).isEqualTo(before);
        assertThat(imports(userId)).hasSize(1);
    }

    @Test
    @DisplayName("달라진 것이 없으면 버전과 이력을 바꾸지 않는다")
    void ignoresSameContent() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n벤치\n60kg 10회");
        JsonNode before = workouts(userId);

        edit(userId, before.get(0), List.of(exercise(1, set("SUCCESS", 10, 60.0, "KG")))).andExpect(status().isNoContent());

        assertThat(workouts(userId)).isEqualTo(before);
        assertThat(imports(userId)).hasSize(1);
    }

    @Test
    @DisplayName("본 뒤에 기록이 바뀌었으면 고치기, 확인, 지우기 모두 409이고 덮어쓰지 않는다")
    void rejectsOldVersion() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode seen = workouts(userId).get(0);
        save(userId, Map.of(), FIXED_MEMO);
        JsonNode now = workouts(userId);
        List<?> exercises = List.of(exercise(1, set("SUCCESS", 1, 1, "KG")));

        edit(userId, seen, exercises).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WORKOUT_CHANGED"));
        send(userId, post("/api/v1/workouts/" + id(seen) + "/preview"), request(version(seen), exercises))
                .andExpect(status().isConflict());
        remove(userId, seen).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WORKOUT_CHANGED"));

        assertThat(workouts(userId)).isEqualTo(now);
        assertThat(imports(userId)).hasSize(2);
    }

    static Stream<List<?>> invalidExercises() {
        Map<String, Object> seconds = set("SUCCESS", null, null, null);
        seconds.put("durationSeconds", 86_401);
        Map<String, Object> meters = set("SUCCESS", null, null, null);
        meters.put("distanceMeters", 0);
        Map<String, Object> withoutUnit = set("SUCCESS", 10, null, null);
        withoutUnit.put("weight", Map.of("value", 60));
        Map<String, Object> withoutOutcome = set("SUCCESS", 10, null, null);
        withoutOutcome.put("outcome", null);
        return Stream.of(
                List.of(),
                List.of(Map.of("position", 1, "sets", List.of())),
                List.of(exercise(3, set("SUCCESS", 10, 60, "KG"))),
                List.of(exercise(0, set("SUCCESS", 10, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", 10, 60, "KG")), exercise(1, set("SUCCESS", 10, 60, "KG"))),
                List.of(exercise(2, set("SUCCESS", 10, 60, "KG")), exercise(1, set("SUCCESS", 10, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", null, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", 0, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", 1001, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", 10.5, 60, "KG"))),
                List.of(exercise(1, set("SUCCESS", 10, 1000.5, "KG"))),
                List.of(exercise(1, set("SUCCESS", 10, -1, "KG"))),
                List.of(exercise(1, set("SUCCESS", 10, 60.1234, "KG"))),
                List.of(exercise(1, seconds)),
                List.of(exercise(1, meters)),
                List.of(exercise(1, withoutUnit)),
                List.of(exercise(1, withoutOutcome)));
    }

    @ParameterizedTest
    @MethodSource("invalidExercises")
    @DisplayName("저장할 수 없는 값이면 400이고 기록이 바뀌지 않는다")
    void rejectsInvalid(List<?> exercises) throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode before = workouts(userId);

        edit(userId, before.get(0), exercises).andExpect(status().isBadRequest());

        assertThat(workouts(userId)).isEqualTo(before);
    }

    @Test
    @DisplayName("한 기록의 세트는 5,000개까지다")
    void limitsSets() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        Object[] sets = Collections.nCopies(5001, set("SUCCESS", 1, null, null)).toArray();

        edit(userId, workouts(userId).get(0), List.of(exercise(1, sets)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("TOO_MANY_SETS"));
    }

    // ---- 지우기

    @Test
    @DisplayName("기록을 지우면 통계에서도 빠지고, 이력에서 되돌리면 같은 번호와 내용으로 돌아온다")
    void deletesAndRestores() throws Exception {
        long userId = newUser();
        long first = importId(save(userId, Map.of(), MEMO));
        JsonNode before = workouts(userId).get(0);

        remove(userId, before).andExpect(status().isNoContent());

        assertThat(workouts(userId)).isEmpty();
        assertThat(read(call(userId, get("/api/v1/reports/weekly?start=2026-12-21"))).get("days")).isEmpty();
        JsonNode item = imports(userId).get(0);
        assertThat(item.get("kind").asString()).isEqualTo("DELETE");
        JsonNode detail = detail(userId, importId(item));
        assertThat(detail.get("kind").asString()).isEqualTo("DELETE");
        assertThat(detail.get("undoable").asBoolean()).isTrue();
        assertThat(detail.get("changes").get(0).get("changeType").asString()).isEqualTo("DELETED");
        assertThat(detail.get("changes").get(0).get("sessionId").isNull()).isTrue();
        assertThat(detail(userId, first).get("undoable").asBoolean()).isFalse();
        undo(userId, first).andExpect(status().isConflict());

        undo(userId, importId(item)).andExpect(status().isNoContent());

        JsonNode after = workouts(userId).get(0);
        assertThat(after.get("sessionId")).isEqualTo(before.get("sessionId"));
        assertThat(after.get("exercises")).isEqualTo(before.get("exercises"));
        assertThat(after.get("sequence")).isEqualTo(before.get("sequence"));
        assertThat(version(after)).isGreaterThan(version(before));
        undo(userId, first).andExpect(status().isNoContent());
        assertThat(workouts(userId)).isEmpty();
    }

    @Test
    @DisplayName("지운 자리에 다른 기록이 생겼으면 되돌릴 때 다음 회차로 돌아온다")
    void restoresToNextSequence() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode before = workouts(userId).get(0);
        remove(userId, before);
        long deletion = importId(imports(userId).get(0));
        save(userId, Map.of(), "2026-12-21\n스쿼트 100kg 5회");

        undo(userId, deletion).andExpect(status().isNoContent());

        assertThat(workouts(userId)).extracting(session -> session.get("sequence").asInt()).containsExactly(1, 2);
        assertThat(workouts(userId).get(1).get("exercises")).isEqualTo(before.get("exercises"));
    }

    @Test
    @DisplayName("지운 뒤 같은 기록을 다시 저장했으면 되돌리지 않아 두 번 세지 않는다")
    void doesNotRestoreTwice() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        remove(userId, workouts(userId).get(0));
        long deletion = importId(imports(userId).get(0));
        long again = importId(save(userId, Map.of(), MEMO));

        undo(userId, deletion).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_SAVED"));

        assertThat(workouts(userId)).hasSize(1);
        undo(userId, again).andExpect(status().isNoContent());
        undo(userId, deletion).andExpect(status().isNoContent());
        assertThat(workouts(userId)).hasSize(1);
    }

    @Test
    @DisplayName("같은 날 똑같은 기록 두 개 중 하나를 지워도 되돌릴 수 있다")
    void restoresOneOfTwins() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n풀업 10회");
        long only = id(workouts(userId).get(0));
        jdbc.sql("insert into workout_sessions (user_id, workout_date, sequence_no) values (?, '2026-12-21', 2)")
                .param(userId).update();
        long twin = jdbc.sql("select max(id) from workout_sessions").query(Long.class).single();
        jdbc.sql("insert into exercise_entries (session_id, position, original_name) values (?, 1, '풀업')").param(twin).update();
        jdbc.sql("""
                insert into workout_sets (exercise_entry_id, position, outcome, reps)
                select max(id), 1, 'SUCCESS', 10 from exercise_entries""").update();
        remove(userId, workouts(userId).get(0)).andExpect(status().isNoContent());

        undo(userId, importId(imports(userId).get(0))).andExpect(status().isNoContent());

        assertThat(workouts(userId)).extracting(EditTest::id).containsExactly(only, twin);
    }

    // ---- 이력

    @Test
    @DisplayName("직접 고친 것도 이력에 남아 되돌릴 수 있고, 그보다 앞선 가져오기는 나중 것부터 취소해야 한다")
    void undoesEdit() throws Exception {
        long userId = newUser();
        long first = importId(save(userId, Map.of(), MEMO));
        JsonNode before = workouts(userId).get(0);
        edit(userId, before, List.of(exercise(1, set("SUCCESS", 1, 100, "KG"))));

        assertThat(imports(userId)).extracting(item -> item.get("kind").asString()).containsExactly("EDIT", "IMPORT");
        undo(userId, first).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IMPORT_CHANGED_LATER"));

        undo(userId, importId(imports(userId).get(0))).andExpect(status().isNoContent());

        assertThat(workouts(userId).get(0).get("exercises")).isEqualTo(before.get("exercises"));
        undo(userId, first).andExpect(status().isNoContent());
        assertThat(workouts(userId)).isEmpty();
    }

    @Test
    @DisplayName("같은 요청을 다시 보내면 한 번만 처리하고, 같은 구분값으로 다른 내용을 보내면 409다")
    void replays() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode session = workouts(userId).get(0);
        String path = "/api/v1/workouts/" + id(session) + "?requestId=" + UUID.randomUUID();
        Object request = request(version(session), List.of(exercise(1, set("SUCCESS", 1, 100, "KG"))));

        send(userId, put(path), request).andExpect(status().isNoContent());
        send(userId, put(path), request).andExpect(status().isNoContent());
        assertThat(imports(userId)).hasSize(2);
        send(userId, put(path), request(version(session), List.of(exercise(1, set("SUCCESS", 2, 100, "KG")))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REQUEST_ID_REUSED"));
        call(userId, delete(path + "&expectedVersion=" + version(session)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REQUEST_ID_REUSED"));

        String deletion = "/api/v1/workouts/" + id(session) + "?expectedVersion=" + version(workouts(userId).get(0))
                + "&requestId=" + UUID.randomUUID();
        call(userId, delete(deletion)).andExpect(status().isNoContent());
        call(userId, delete(deletion)).andExpect(status().isNoContent());
        assertThat(imports(userId)).hasSize(3);
    }

    @Test
    @DisplayName("두 기기에서 동시에 고치면 하나만 저장한다")
    void editsOneAtATime() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        JsonNode session = workouts(userId).get(0);
        List<Callable<Integer>> edits = Stream.of(1, 2, 3, 4).<Callable<Integer>>map(reps -> () ->
                edit(userId, session, List.of(exercise(1, set("SUCCESS", reps, 100, "KG"))))
                        .andReturn().getResponse().getStatus()).toList();

        List<Integer> statuses = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(4)) {
            for (var result : executor.invokeAll(edits)) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(204, 409, 409, 409);
    }

    /** 번호가 이웃한 기록을 바꿀 때 서로의 자리를 잠가, 한쪽이 교착 상태로 취소되고 500을 받은 적이 있다. */
    @Test
    @DisplayName("서로 다른 사용자가 동시에 저장하고, 고치고, 되돌리고, 지워도 서로 막지 않는다")
    void usersDoNotBlockEachOther() throws Exception {
        List<Callable<List<Integer>>> users = Stream.generate(this::newUser).limit(8).<Callable<List<Integer>>>map(userId -> () -> {
            List<Integer> statuses = new ArrayList<>();
            save(userId, Map.of(), MEMO);
            for (int i = 1; i <= 15; i++) {
                statuses.add(edit(userId, workouts(userId).get(0), List.of(exercise(1, set("SUCCESS", i, 100, "KG"))))
                        .andReturn().getResponse().getStatus());
                statuses.add(undo(userId, importId(imports(userId).get(0))).andReturn().getResponse().getStatus());
            }
            statuses.add(remove(userId, workouts(userId).get(0)).andReturn().getResponse().getStatus());
            statuses.add(undo(userId, importId(imports(userId).get(0))).andReturn().getResponse().getStatus());
            return statuses;
        }).toList();

        List<Integer> statuses = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(users.size())) {
            for (var result : executor.invokeAll(users)) {
                statuses.addAll(result.get());
            }
        }

        assertThat(statuses).hasSize(8 * 32).containsOnly(204);
    }

    // ---- 메모를 다시 가져올 때

    @Test
    @DisplayName("직접 고친 기록이면 알리고, 그 뒤에 메모로 고치거나 되돌리면 알리지 않는다")
    void marksEdited() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        assertThat(edited(userId)).isFalse();

        edit(userId, workouts(userId).get(0), List.of(exercise(1, set("SUCCESS", 1, 100, "KG"))));
        assertThat(edited(userId)).isTrue();

        undo(userId, importId(imports(userId).get(0)));
        assertThat(edited(userId)).isFalse();

        edit(userId, workouts(userId).get(0), List.of(exercise(1, set("SUCCESS", 1, 100, "KG"))));
        save(userId, Map.of(), FIXED_MEMO);
        assertThat(edited(userId)).isFalse();
    }

    @Test
    @DisplayName("지운 날짜의 기록이 다시 들어오면 알리고, 되돌리거나 다른 날짜면 알리지 않는다")
    void marksDeleted() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        remove(userId, workouts(userId).get(0));

        JsonNode changes = preview(userId, Map.of(), MEMO + "\n2026-12-22\n풀업 10회").get("changes");
        assertThat(changes).extracting(change -> change.get("status").asString()).containsExactly("NEW", "NEW");
        assertThat(changes).extracting(change -> change.get("deletedBefore").asBoolean()).containsExactly(true, false);
        assertThat(preview(newUser(), Map.of(), MEMO).get("changes").get(0).get("deletedBefore").asBoolean()).isFalse();

        undo(userId, importId(imports(userId).get(0)));
        assertThat(preview(userId, Map.of(), MEMO).get("changes").get(0).get("deletedBefore").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("지운 기록을 고친 메모로 다시 저장했으면 같은 종목의 다른 기록을 지운 기록으로 알리지 않는다")
    void forgetsDeletionAfterSavingAgain() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);
        remove(userId, workouts(userId).get(0)).andExpect(status().isNoContent());
        save(userId, Map.of(), FIXED_MEMO);

        JsonNode changes = preview(userId, SEPARATE, FIXED_MEMO + "\n2026-12-21\n벤치\n40kg 20회").get("changes");

        assertThat(changes).extracting(change -> change.get("status").asString()).containsExactly("SAME", "NEW");
        assertThat(changes.get(1).get("deletedBefore").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("지운 뒤 같은 날 다른 운동을 저장해도 지운 기록은 계속 알리고, 지운 적 없는 운동은 알리지 않는다")
    void keepsDeletionAfterSavingAnother() throws Exception {
        long userId = newUser();
        String squat = "2026-12-21\n스쿼트 100kg 5회";
        save(userId, Map.of(), MEMO);
        remove(userId, workouts(userId).get(0)).andExpect(status().isNoContent());
        assertThat(preview(userId, Map.of(), squat).get("changes").get(0).get("deletedBefore").asBoolean()).isFalse();
        save(userId, Map.of(), squat);

        JsonNode changes = preview(userId, SEPARATE, MEMO + "\n" + squat).get("changes");

        assertThat(changes).extracting(change -> change.get("status").asString()).containsExactly("NEW", "SAME");
        assertThat(changes).extracting(change -> change.get("deletedBefore").asBoolean()).containsExactly(true, false);
    }

    @Test
    @DisplayName("같은 날 다른 기록이 남아 있어도 지운 적이 있다고 알린다")
    void marksDeletedBesideAnother() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n스쿼트 100kg 5회");
        JsonNode squat = workouts(userId).get(0);
        commit(userId, Map.of(), List.of(create("memo-1:1", List.of(id(squat)))), MEMO).andExpect(status().isCreated());
        remove(userId, workouts(userId).get(1)).andExpect(status().isNoContent());

        JsonNode change = preview(userId, Map.of(), MEMO).get("changes").get(0);

        assertThat(change.get("status").asString()).isEqualTo("CONFLICT");
        assertThat(change.get("deletedBefore").asBoolean()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?requestId=a&expectedVersion=0", "?requestId=8f7c2c0e-6a55-4e0f-9f0e-2d5b3c1d7a11"})
    @DisplayName("요청 구분값이나 버전이 없으면 지우지 않는다")
    void needsVersionToDelete(String query) throws Exception {
        long userId = newUser();
        save(userId, Map.of(), MEMO);

        call(userId, delete("/api/v1/workouts/" + id(workouts(userId).get(0)) + query)).andExpect(status().isBadRequest());

        assertThat(workouts(userId)).hasSize(1);
    }

    // ---- 도구

    private boolean edited(long userId) throws Exception {
        return preview(userId, Map.of(), "2026-12-21\n벤치\n80kg 3회").get("changes").get(0)
                .get("candidates").get(0).get("edited").asBoolean();
    }

    private ResultActions edit(long userId, JsonNode session, List<?> exercises) throws Exception {
        return send(userId, put("/api/v1/workouts/" + id(session) + "?requestId=" + UUID.randomUUID()),
                request(version(session), exercises));
    }

    private ResultActions remove(long userId, JsonNode session) throws Exception {
        return call(userId, delete("/api/v1/workouts/" + id(session) + "?expectedVersion=" + version(session)
                + "&requestId=" + UUID.randomUUID()));
    }

    private ResultActions undo(long userId, long importId) throws Exception {
        return call(userId, delete("/api/v1/imports/" + importId));
    }

    private JsonNode imports(long userId) throws Exception {
        return read(call(userId, get("/api/v1/imports"))).get("imports");
    }

    private JsonNode detail(long userId, long importId) throws Exception {
        return read(call(userId, get("/api/v1/imports/" + importId)));
    }

    private static Map<String, Object> request(int version, List<?> exercises) {
        return Map.of("expectedVersion", version, "exercises", exercises);
    }

    private static Map<String, Object> exercise(int position, Object... sets) {
        return Map.of("position", position, "sets", List.of(sets));
    }

    private static Map<String, Object> set(String outcome, Number reps, Number weight, String unit) {
        Map<String, Object> set = new HashMap<>();
        set.put("outcome", outcome);
        set.put("reps", reps);
        set.put("durationSeconds", null);
        set.put("distanceMeters", null);
        set.put("weight", weight == null ? null : Map.of("value", weight, "unit", unit));
        set.put("warmup", false);
        return set;
    }

    private static String describe(JsonNode set) {
        JsonNode weight = set.get("weight");
        String outcome = set.get("outcome").asString();
        return (weight.isNull() ? "맨몸" : weight.get("value").decimalValue().toPlainString() + weight.get("unit").asString())
                + "×" + set.get("reps").asInt() + (outcome.equals("SUCCESS") ? "" : " " + outcome);
    }

    private static long id(JsonNode session) {
        return session.get("sessionId").asLong();
    }

    private static int version(JsonNode session) {
        return session.get("version").asInt();
    }

    private static long importId(JsonNode item) {
        return item.get("importId").asLong();
    }
}
