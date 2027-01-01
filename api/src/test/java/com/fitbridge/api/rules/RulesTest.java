package com.fitbridge.api.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** 개인 규칙과 종목 별칭 (B-12~14). */
@IntegrationTest
class RulesTest extends ApiTest {

    private static final String MEMO = "2026-12-21\n풀업 7/6/5";

    @Test
    @DisplayName("규칙을 저장하면 다음 미리보기부터 묻지 않고 적용하고, 지우면 다시 묻는다")
    void appliesRule() throws Exception {
        long userId = newUser();
        JsonNode question = preview(userId, Map.of(), MEMO).get("questions").get(0);
        JsonNode rule = question.get("rule");
        long id = read(add(userId, rule.get("ruleType").asString(), rule.get("scopeKey").asString(), "REPS_PER_SET")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(0))).get("id").asLong();

        JsonNode after = preview(userId, Map.of(), MEMO);
        assertThat(after.get("questions").get(0).get("selected").asString()).isEqualTo("REPS_PER_SET");
        assertThat(after.get("questions").get(0).get("selectedByRule").asBoolean()).isTrue();
        assertThat(after.get("sessions").get(0).get("exercises").get(0).get("sets")).hasSize(3)
                .allMatch(set -> set.get("resolvedBy").asString().equals("USER_RULE"));

        call(userId, delete("/api/v1/rules/" + id)).andExpect(status().isNoContent());
        assertThat(preview(userId, Map.of(), MEMO).get("sessions")).isEmpty();
        call(userId, delete("/api/v1/rules/" + id)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("저장할 때 어떤 규칙의 몇 번째 버전을 썼는지 남기고, 규칙을 바꿔도 저장한 기록은 그대로다")
    void recordsRuleVersion() throws Exception {
        long userId = newUser();
        long id = read(add(userId, "SLASH_MEANING", "N(/N)+", "REPS_PER_SET")).get("id").asLong();
        long alias = read(add(userId, "EXERCISE_ALIAS", "풀업", "중량 풀업")).get("id").asLong();
        save(userId, Map.of(), MEMO);
        JsonNode before = workouts(userId);

        update(userId, id, "WEIGHT_PER_SET", 0).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        assertThat(workouts(userId)).isEqualTo(before);
        JsonNode applied = json.readTree(
                jdbc.sql("select applied_rules from import_batches").query(String.class).single());
        assertThat(applied).extracting(rule -> rule.get("ruleId").asLong()).containsExactly(id, alias);
        assertThat(applied).extracting(rule -> rule.get("ruleVersion").asInt()).containsOnly(0);
        assertThat(applied.toString()).doesNotContain("풀업");
    }

    @Test
    @DisplayName("미리보기 뒤에 바꾼 규칙으로 해석을 바꿔 저장하지 않고, 화면에서 본 답이 없으면 422다")
    void doesNotApplyUnseenRule() throws Exception {
        long userId = newUser();
        String memo = "2026-12-21\n벤치 60kg 10 3\n스쿼트 80kg 5회";
        String key = "NUMBER_ORDER:" + preview(userId, Map.of(), memo)
                .get("questions").get(0).get("rule").get("scopeKey").asString();
        add(userId, "NUMBER_ORDER", key.substring("NUMBER_ORDER:".length()), "WEIGHT_SETS_REPS").andExpect(status().isCreated());
        List<Object> decisions = List.of(create("memo-1:1", List.of()));

        commit(userId, Map.of(), decisions, memo)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("UNRESOLVED_QUESTIONS"));
        commit(userId, Map.of(), decisions, MEMO)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("UNRESOLVED_QUESTIONS"));
        assertThat(count("import_batches")).isZero();

        commit(userId, Map.of(key, "WEIGHT_REPS_SETS"), decisions, memo).andExpect(status().isCreated());
        assertThat(workouts(userId).get(0).get("exercises").get(0).get("sets")).hasSize(3)
                .allMatch(set -> set.get("reps").asInt() == 10);
    }

    @Test
    @DisplayName("보이지 않는 글자만 다른 별칭은 같은 이름이고, 메모에도 적용된다")
    void ignoresInvisibleCharacters() throws Exception {
        long userId = newUser();
        add(userId, "EXERCISE_ALIAS", "특수\u200B기구", "체스트프레스").andExpect(status().isCreated())
                .andExpect(jsonPath("$.scopeKey").value("특수기구"));

        for (String same : List.of("특수기구", "특수\u2060기구", "특수\u00AD기구\uFEFF")) {
            expectConflict(add(userId, "EXERCISE_ALIAS", same, "벤치프레스"), "RULE_ALREADY_EXISTS");
        }
        // 이름을 비교하는 방법이 DB와 달라도 500이 되지 않는다.
        assertThat(add(userId, "EXERCISE_ALIAS", "특수기구\u0001", "벤치프레스").andReturn().getResponse().getStatus())
                .isIn(201, 409);
        assertThat(preview(userId, Map.of(), "2026-12-21\n특수기구 60kg 10회").get("sessions").get(0)
                .get("exercises").get(0).get("standardName").asString()).isEqualTo("체스트프레스");
    }

    @Test
    @DisplayName("같은 규칙은 한 번만 저장한다. 별칭은 띄어쓰기와 대소문자가 달라도 같은 이름이다")
    void rejectsDuplicate() throws Exception {
        long userId = newUser();
        add(userId, "SLASH_MEANING", "N(/N)+", "REPS_PER_SET");
        add(userId, "EXERCISE_ALIAS", "Smith Bench", "스미스 벤치프레스").andExpect(status().isCreated());

        expectConflict(add(userId, "SLASH_MEANING", "N(/N)+", "WEIGHT_PER_SET"), "RULE_ALREADY_EXISTS");
        expectConflict(add(userId, "EXERCISE_ALIAS", " smithbench ", "벤치프레스"), "RULE_ALREADY_EXISTS");
        add(newUser(), "SLASH_MEANING", "N(/N)+", "WEIGHT_PER_SET").andExpect(status().isCreated());
        assertThat(read(call(userId, get("/api/v1/rules"))).get("rules")).hasSize(2);
    }

    @Test
    @DisplayName("다른 곳에서 먼저 바꾼 규칙은 409이고 덮어쓰지 않는다")
    void rejectsOutdated() throws Exception {
        long userId = newUser();
        long id = read(add(userId, "SLASH_MEANING", "N(/N)+", "REPS_PER_SET")).get("id").asLong();
        update(userId, id, "WEIGHT_PER_SET", 0);

        expectConflict(update(userId, id, "REPS_PER_SET", 0), "RULE_OUTDATED");

        assertThat(read(call(userId, get("/api/v1/rules"))).get("rules").get(0).get("choice").asString())
                .isEqualTo("WEIGHT_PER_SET");
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
            "SLASH_MEANING, M/D, DATE",
            "SLASH_MEANING, N(/N)+, EXCLUDE",
            "NUMBER_ORDER, memo-1:2:N N, WEIGHT_REPS",
            "NUMBER_ORDER, N N N, REPS",
            "MISSING_YEAR, memo-1, 2026",
            "NEW_EXERCISE, 막판스퍼트, EXCLUDE",
            "NEW_EXERCISE, 막판 스퍼트, NEW",
            "EXERCISE_ALIAS, \" \", 벤치프레스",
            "EXERCISE_ALIAS, 벤치, \" \"",
            "EXERCISE_BODY_PART, 특수기구, 가슴",
            "EXERCISE_BODY_PART, \" \", CHEST",
    })
    @DisplayName("한 메모에만 해당하는 질문이나 모르는 선택지는 규칙으로 저장할 수 없다")
    void rejectsUnsavable(String type, String scope, String choice) throws Exception {
        add(newUser(), type, scope, choice).andExpect(status().isBadRequest());

        assertThat(count("user_rules")).isZero();
    }

    @Test
    @DisplayName("종목의 부위를 정하면 이미 저장한 기록의 통계에도 쓰고, 다른 사용자에게는 쓰지 않는다")
    void appliesBodyPart() throws Exception {
        long userId = newUser();
        long other = newUser();
        String memo = "2026-12-21\n특수기구 60kg 10회\n벤치프레스 60kg 10회";
        save(userId, Map.of(), memo);
        save(other, Map.of(), memo);

        long id = read(add(userId, "EXERCISE_BODY_PART", "특수기구", "BACK").andExpect(status().isCreated())).get("id").asLong();

        assertThat(bodyParts(userId)).containsExactly("CHEST", "BACK");
        assertThat(bodyParts(other)).containsExactly("CHEST", "null");
        assertThat(preview(userId, Map.of(), memo).get("sessions").get(0).get("exercises").get(0).get("bodyPart").asString())
                .isEqualTo("BACK");
        update(userId, id, "LEGS", 0).andExpect(status().isOk());
        assertThat(bodyParts(userId)).containsExactly("CHEST", "LEGS");
        expectConflict(add(userId, "EXERCISE_BODY_PART", "특수 기구", "CHEST"), "RULE_ALREADY_EXISTS");

        // 사전에 있는 종목도 사용자가 정한 부위를 먼저 쓴다. 별칭 규칙과는 따로 저장한다.
        add(userId, "EXERCISE_ALIAS", "특수기구", "벤치프레스").andExpect(status().isCreated());
        add(userId, "EXERCISE_BODY_PART", "벤치프레스", "ARMS").andExpect(status().isCreated());
        assertThat(bodyParts(userId)).containsExactly("LEGS", "ARMS");
    }

    @Test
    @DisplayName("처음 보는 이름의 답을 기억하고, 저장 이력에는 그 이름을 남기지 않는다")
    void remembersNewExercise() throws Exception {
        long userId = newUser();
        String memo = "2026-12-21\n벤치프레스 60kg 10회\n막판 스퍼트 60kg 8회";
        JsonNode rule = preview(userId, Map.of(), memo).get("questions").get(0).get("rule");
        assertThat(rule.get("ruleType").asString()).isEqualTo("NEW_EXERCISE");
        add(userId, "NEW_EXERCISE", rule.get("scopeKey").asString(), "PREVIOUS").andExpect(status().isCreated());

        assertThat(preview(userId, Map.of(), memo).get("sessions").get(0).get("exercises").get(0).get("sets")).hasSize(2);
        save(userId, Map.of("NEW_EXERCISE:막판스퍼트", "PREVIOUS"), memo);

        assertThat(workouts(userId).get(0).get("exercises").get(0).get("sets")).hasSize(2);
        assertThat(jdbc.sql("select applied_rules from import_batches").query(String.class).single())
                .contains("NEW_EXERCISE", "PREVIOUS").doesNotContain("막판");
    }

    @Test
    @DisplayName("부위를 정해 둔 이름은 미리보기와 저장에서 모두 종목으로 읽고 묻지 않는다")
    void knowsNameWithBodyPart() throws Exception {
        long userId = newUser();
        String memo = "2026-12-21\n벤치프레스 60kg 10회\n특수기구 60kg 8회";
        assertThat(preview(userId, Map.of(), memo).get("questions")).hasSize(1);
        add(userId, "EXERCISE_BODY_PART", "특수기구", "BACK").andExpect(status().isCreated());

        assertThat(preview(userId, Map.of(), memo).get("questions")).isEmpty();
        save(userId, Map.of(), memo);

        assertThat(workouts(userId).get(0).get("exercises")).hasSize(2);
    }

    private List<String> bodyParts(long userId) throws Exception {
        return read(call(userId, get("/api/v1/reports/weekly?start=2026-12-21"))).get("bodyParts").valueStream()
                .map(part -> part.get("bodyPart").asString("null")).toList();
    }

    @Test
    @DisplayName("긴 규칙과 맞지 않는 수정은 400이다")
    void rejectsInvalidValues() throws Exception {
        long userId = newUser();
        add(userId, "EXERCISE_ALIAS", "가".repeat(256), "벤치프레스").andExpect(status().isBadRequest());
        long id = read(add(userId, "SLASH_MEANING", "N(/N)+", "REPS_PER_SET")).get("id").asLong();

        update(userId, id, "EXCLUDE", 0).andExpect(status().isBadRequest());
        call(userId, delete("/api/v1/rules/abc")).andExpect(status().isBadRequest());
    }

    private ResultActions add(long userId, String type, String scope, String choice) throws Exception {
        return send(userId, post("/api/v1/rules"), Map.of("ruleType", type, "scopeKey", scope, "choice", choice));
    }

    private ResultActions update(long userId, long id, String choice, int version) throws Exception {
        return send(userId, put("/api/v1/rules/" + id), Map.of("choice", choice, "version", version));
    }

    private static void expectConflict(ResultActions result, String code) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(code));
    }
}
