package com.fitbridge.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** 가져오기 이력과 취소 (B-11). */
@IntegrationTest
class UndoTest extends ApiTest {

    private static final String FIRST = "2026-12-21\n벤치프레스\n60kg 10회\n62.5lb 8회\n플랭크 60초";
    private static final String SECOND = "2026-12-21\n벤치프레스\n65kg 10회\n2026-12-22\n풀업 10회";

    @Test
    @DisplayName("새로 만든 기록을 취소하면 지우고, 다시 취소해도 204다")
    void undoesCreated() throws Exception {
        long userId = newUser();
        long importId = importId(save(userId, Map.of(), FIRST));

        undo(userId, importId).andExpect(status().isNoContent());
        undo(userId, importId).andExpect(status().isNoContent());

        assertThat(workouts(userId)).isEmpty();
        JsonNode detail = detail(userId, importId);
        assertThat(detail.get("status").asString()).isEqualTo("UNDONE");
        assertThat(detail.get("undoable").asBoolean()).isFalse();
        assertThat(detail.get("changes").get(0).get("sessionId").isNull()).isTrue();
        assertThat(detail.get("changes").get(0).get("date").asString()).isEqualTo("2026-12-21");
    }

    @Test
    @DisplayName("고친 기록을 취소하면 이전 내용으로 되돌리고 버전을 올린다")
    void restoresUpdated() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), FIRST);
        JsonNode before = workouts(userId).get(0);
        long importId = importId(save(userId, Map.of(), SECOND));
        int version = workouts(userId).get(0).get("version").asInt();

        undo(userId, importId).andExpect(status().isNoContent());

        assertThat(workouts(userId)).hasSize(1);
        JsonNode after = workouts(userId).get(0);
        assertThat(after.get("sessionId")).isEqualTo(before.get("sessionId"));
        assertThat(after.get("exercises")).isEqualTo(before.get("exercises"));
        assertThat(after.get("version").asInt()).isGreaterThan(version);
    }

    @Test
    @DisplayName("TC-23 나중 가져오기가 고친 기록이 있으면 409이고 아무것도 바꾸지 않는다. 나중 것부터 취소하면 풀린다")
    void undoesInOrder() throws Exception {
        long userId = newUser();
        long first = importId(save(userId, Map.of(), FIRST));
        long second = importId(save(userId, Map.of(), SECOND));
        JsonNode before = workouts(userId);

        undo(userId, first).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IMPORT_CHANGED_LATER"));

        assertThat(workouts(userId)).isEqualTo(before);
        assertThat(detail(userId, first).get("undoable").asBoolean()).isFalse();
        assertThat(detail(userId, first).get("changes").get(0).get("changedLater").asBoolean()).isTrue();
        assertThat(detail(userId, second).get("undoable").asBoolean()).isTrue();

        undo(userId, second).andExpect(status().isNoContent());
        assertThat(detail(userId, first).get("undoable").asBoolean()).isTrue();
        undo(userId, first).andExpect(status().isNoContent());
        assertThat(workouts(userId)).isEmpty();
    }

    @Test
    @DisplayName("취소한 요청을 다시 보내도 기록이 되살아나지 않는다")
    void doesNotReviveByReplay() throws Exception {
        long userId = newUser();
        Map<String, Object> request = commitRequest(
                UUID.randomUUID(), Map.of(), List.of(create("memo-1:1", List.of())), FIRST);
        undo(userId, importId(read(send(userId, post("/api/v1/imports/commit"), request))));

        send(userId, post("/api/v1/imports/commit"), request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDONE"))
                .andExpect(jsonPath("$.changes[0].sessionId").isEmpty());

        assertThat(workouts(userId)).isEmpty();
        save(userId, Map.of(), FIRST);
        assertThat(workouts(userId)).hasSize(1);
    }

    @Test
    @DisplayName("이력은 최신순으로 50건까지 보여준다")
    void listsLatest() throws Exception {
        long userId = newUser();
        long first = importId(save(userId, Map.of(), FIRST));
        long second = importId(save(userId, Map.of(), SECOND));

        JsonNode imports = read(call(userId, get("/api/v1/imports"))).get("imports");
        assertThat(imports).extracting(item -> item.get("importId").asLong()).containsExactly(second, first);
        assertThat(imports.get(0).get("changeCount").asInt()).isEqualTo(2);
        assertThat(imports.get(0).get("createdAt").asString()).endsWith("Z");

        for (int i = 0; i < 50; i++) {
            jdbc.sql("""
                    insert into import_batches (user_id, request_id, request_hash, parser_version)
                    values (:userId, uuid_to_bin(uuid()), repeat('a', 64), 'test')
                    """).param("userId", userId).update();
        }
        assertThat(read(call(userId, get("/api/v1/imports"))).get("imports")).hasSize(50);
    }

    private ResultActions undo(long userId, long importId) throws Exception {
        return call(userId, delete("/api/v1/imports/" + importId));
    }

    private JsonNode detail(long userId, long importId) throws Exception {
        return read(call(userId, get("/api/v1/imports/" + importId)));
    }

    private static long importId(JsonNode saved) {
        return saved.get("importId").asLong();
    }
}
