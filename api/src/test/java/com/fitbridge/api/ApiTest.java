package com.fitbridge.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 로그인한 사용자로 API를 부르는 테스트의 공통 부분.
 *
 * <p>동시에 온 요청도 확인하므로 트랜잭션으로 되돌리지 않고, 끝날 때마다 사용자를 지워 정리한다.
 */
public abstract class ApiTest {

    protected static final String SLASH = "SLASH_MEANING:N(/N)+";

    /** README의 기준 예제 */
    protected static final String BASELINE = """
            2026-12-21 가슴
            벤치프레스
            40kg × 10회
            60kg × 8회 × 2세트
            70kg 1회 실패
            다음주 72.5kg 도전

            2026-12-23 등
            랫풀다운 45kg 12회, 10회, 8회
            풀업 7/6/5
            휴식 90초
            """;
    protected static final Map<String, String> BASELINE_ANSWERS = Map.of(SLASH, "REPS_PER_SET");

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected JwtEncoder jwtEncoder;

    @AfterEach
    void deleteUsers() {
        jdbc.sql("delete from users").update();
    }

    protected long newUser() {
        String subject = UUID.randomUUID().toString();
        jdbc.sql("insert into users (google_subject, display_name) values (:subject, '사용자')")
                .param("subject", subject).update();
        return jdbc.sql("select id from users where google_subject = :subject")
                .param("subject", subject).query(Long.class).single();
    }

    protected String token(Object subject, Instant issuedAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(subject.toString()).issuedAt(issuedAt).expiresAt(issuedAt.plusSeconds(900)).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    protected ResultActions call(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token(userId, Instant.now())));
    }

    protected ResultActions send(long userId, MockHttpServletRequestBuilder request, Object body) throws Exception {
        return call(userId, request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    protected JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    protected static Map<String, Object> memoRequest(Map<String, String> answers, String... memos) {
        List<Map<String, String>> documents = new ArrayList<>();
        for (String memo : memos) {
            documents.add(Map.of("documentId", "memo-" + (documents.size() + 1), "content", memo));
        }
        List<Map<String, String>> items = answers.entrySet().stream()
                .map(answer -> Map.of("questionKey", answer.getKey(), "choice", answer.getValue())).toList();
        return Map.of("referenceDate", "2026-12-29", "documents", documents, "answers", items);
    }

    protected JsonNode preview(long userId, Map<String, String> answers, String... memos) throws Exception {
        return read(send(userId, post("/api/v1/imports/preview"), memoRequest(answers, memos)));
    }

    protected static Map<String, Object> commitRequest(
            UUID requestId, Map<String, String> answers, List<?> decisions, String... memos) {
        Map<String, Object> request = new HashMap<>(memoRequest(answers, memos));
        request.put("requestId", requestId.toString());
        request.put("decisions", decisions);
        return request;
    }

    protected static Map<String, Object> create(String sessionKey, Object expectedSessionIds) {
        return Map.of("sessionKey", sessionKey, "action", "CREATE", "expectedSessionIds", expectedSessionIds);
    }

    protected static Map<String, Object> update(String sessionKey, long target, int version) {
        return Map.of("sessionKey", sessionKey, "action", "UPDATE", "targetSessionId", target, "expectedVersion", version);
    }

    protected ResultActions commit(long userId, Map<String, String> answers, List<?> decisions, String... memos)
            throws Exception {
        return send(userId, post("/api/v1/imports/commit"),
                commitRequest(UUID.randomUUID(), answers, decisions, memos));
    }

    /** 화면이 하는 대로 미리보기에서 고른 답과 기본 동작을 따라 저장한다. 같은 기록은 보내지 않는다. */
    protected JsonNode save(long userId, Map<String, String> answers, String... memos) throws Exception {
        List<Object> decisions = new ArrayList<>();
        JsonNode preview = preview(userId, answers, memos);
        Map<String, String> selected = new HashMap<>();
        for (JsonNode question : preview.get("questions")) {
            if (!question.get("selected").isNull()) {
                selected.put(question.get("questionKey").asString(), question.get("selected").asString());
            }
        }
        for (JsonNode change : preview.get("changes")) {
            String key = change.get("sessionKey").asString();
            switch (change.get("status").asString()) {
                case "NEW" -> decisions.add(create(key, change.get("existingSessionIds")));
                case "CHANGED" -> decisions.add(update(key, change.get("matchedSessionId").asLong(),
                        change.get("candidates").get(0).get("version").asInt()));
                default -> { }
            }
        }
        ResultActions result = commit(userId, selected, decisions, memos);
        assertThat(result.andReturn().getResponse().getStatus()).isEqualTo(201);
        return read(result);
    }

    /** @return 2026년 12월의 저장된 기록 */
    protected JsonNode workouts(long userId) throws Exception {
        return read(call(userId, get("/api/v1/workouts?from=2026-12-01&to=2026-12-31"))).get("sessions");
    }

    protected int count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Integer.class).single();
    }
}
