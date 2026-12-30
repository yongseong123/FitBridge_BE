package com.fitbridge.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class PreviewTest {

    private static final String PATH = "/api/v1/imports/preview";
    private static final String SECRET = "비밀메모";

    /** API 명세서의 요청 예시 */
    private static final String EXAMPLE = "2026-12-23 등\n랫풀다운 45kg 12회, 10회, 8회\n풀업 7/6/5\n휴식 90초";

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    @Test
    @DisplayName("명세의 예시를 로그인 없이 보내면 명세와 같은 응답이 온다")
    void previewsExample() throws Exception {
        preview(EXAMPLE, Map.of())
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "parserVersion": "0.2.0",
                          "documents": [{ "documentId": "memo-1", "lines": [
                            { "number": 1, "text": "2026-12-23 등", "kind": "DATE", "verdict": "READY", "reason": null, "questionKey": null },
                            { "number": 2, "text": "랫풀다운 45kg 12회, 10회, 8회", "kind": "SET", "verdict": "READY", "reason": null, "questionKey": null },
                            { "number": 3, "text": "풀업 7/6/5", "kind": "SET", "verdict": "REVIEW",
                              "reason": { "code": "SLASH_MEANING", "message": "숫자가 세트별 횟수인지 확인해야 합니다." },
                              "questionKey": "SLASH_MEANING:N(/N)+" },
                            { "number": 4, "text": "휴식 90초", "kind": "REST", "verdict": "EXCLUDED",
                              "reason": { "code": "REST", "message": "휴식 시간은 운동 기록에 넣지 않습니다." }, "questionKey": null }
                          ]}],
                          "sessions": [{ "sessionKey": "memo-1:1", "date": "2026-12-23", "sequence": 1, "exercises": [
                            { "documentId": "memo-1", "name": "랫풀다운", "standardName": "랫풀다운", "sets": [
                              { "lineNumber": 2, "outcome": "SUCCESS", "reps": 12, "durationSeconds": null, "weight": { "value": 45, "unit": "KG" }, "warmup": false, "resolvedBy": "EXPLICIT" },
                              { "lineNumber": 2, "outcome": "SUCCESS", "reps": 10, "durationSeconds": null, "weight": { "value": 45, "unit": "KG" }, "warmup": false, "resolvedBy": "GROUP" },
                              { "lineNumber": 2, "outcome": "SUCCESS", "reps": 8, "durationSeconds": null, "weight": { "value": 45, "unit": "KG" }, "warmup": false, "resolvedBy": "GROUP" }
                            ]}
                          ]}],
                          "questions": [{
                            "questionKey": "SLASH_MEANING:N(/N)+", "type": "SLASH_MEANING", "message": "'7/6/5'의 숫자는 무엇을 뜻하나요?",
                            "lines": [{ "documentId": "memo-1", "number": 3 }],
                            "choices": [
                              { "value": "REPS_PER_SET", "label": "세트별 횟수" },
                              { "value": "WEIGHT_PER_SET", "label": "세트별 중량" },
                              { "value": "EXCLUDE", "label": "기록하지 않음" }
                            ],
                            "selected": null,
                            "selectedByRule": false,
                            "rule": { "ruleType": "SLASH_MEANING", "scopeKey": "N(/N)+" }
                          }],
                          "weeks": [{
                            "start": "2026-12-21", "end": "2026-12-27",
                            "totals": { "workoutDays": 1, "successfulSets": 3, "successfulReps": 30, "failedAttempts": 0, "volumeKg": 1350.0, "warmupSets": 0 },
                            "exclusions": { "setsWithoutVolume": 0, "unknownOutcomeSets": 0, "unresolvedLines": 1 }
                          }],
                          "changes": [],
                          "unassignedLineCount": 0
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("답을 보내면 합계에 반영하고, 고른 답을 함께 돌려준다")
    void appliesAnswers() throws Exception {
        preview(EXAMPLE, Map.of("SLASH_MEANING:N(/N)+", "REPS_PER_SET", "MISSING_YEAR:memo-1", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()").value(1))
                .andExpect(jsonPath("$.questions[0].selected").value("REPS_PER_SET"))
                .andExpect(jsonPath("$.weeks[0].totals.successfulSets").value(6))
                .andExpect(jsonPath("$.weeks[0].totals.successfulReps").value(48))
                .andExpect(jsonPath("$.weeks[0].exclusions.setsWithoutVolume").value(3))
                .andExpect(jsonPath("$.weeks[0].exclusions.unresolvedLines").value(0));
    }

    @Test
    @DisplayName("날짜를 모르는 줄은 주간 합계 대신 따로 센다")
    void countsUnassignedLines() throws Exception {
        preview("벤치 60kg 10회\n12/21\n스쿼트 80kg 5회", Map.of())
                .andExpect(jsonPath("$.weeks.length()").value(0))
                .andExpect(jsonPath("$.unassignedLineCount").value(3));
    }

    static Stream<Arguments> invalidRequests() {
        String memo = "{ \"documentId\": \"memo-1\", \"content\": \"" + SECRET + "\" }";
        return Stream.of(
                Arguments.of("JSON이 아님", SECRET, 400, "MALFORMED_REQUEST", null),
                Arguments.of("본문 없음", "", 400, "MALFORMED_REQUEST", null),
                Arguments.of("날짜 형식 오류", request("\"" + SECRET + "\"", memo, ""), 400, "MALFORMED_REQUEST", null),
                Arguments.of("필수값 누락", "{}", 400, "VALIDATION_FAILED", null),
                Arguments.of("같은 구분값", request("\"2026-12-29\"", memo + "," + memo, ""), 400, "VALIDATION_FAILED", "documents"),
                Arguments.of("메모 11개", request("\"2026-12-29\"", String.join(",", IntStream.range(0, 11)
                                .mapToObj(i -> memo.replace("memo-1", "memo-" + i)).toList()), ""),
                        400, "VALIDATION_FAILED", "documents"),
                Arguments.of("합쳐서 긴 메모", request("\"2026-12-29\"", memo.replace(SECRET, SECRET.repeat(25_001)) + ","
                                + memo.replace("memo-1", "memo-2").replace(SECRET, SECRET.repeat(25_001)), ""),
                        400, "VALIDATION_FAILED", "documents"),
                Arguments.of("지원하지 않는 연도", request("\"0001-01-01\"", memo, ""), 400, "VALIDATION_FAILED", null),
                Arguments.of("비어 있는 메모", request("\"2026-12-29\"", "{ \"documentId\": \"memo-1\", \"content\": \" \" }", ""),
                        400, "VALIDATION_FAILED", "documents[0].content"),
                Arguments.of("null 메모", request("\"2026-12-29\"", "null", ""), 400, "VALIDATION_FAILED", "documents[0]"),
                Arguments.of("구분값 형식 오류", request("\"2026-12-29\"", memo.replace("memo-1", "메모 1"), ""),
                        400, "VALIDATION_FAILED", "documents[0].documentId"),
                Arguments.of("긴 메모", request("\"2026-12-29\"", memo.replace(SECRET, SECRET.repeat(50_001)), ""),
                        400, "VALIDATION_FAILED", "documents[0].content"),
                Arguments.of("선택지 누락", request("\"2026-12-29\"", memo, "{ \"questionKey\": \"" + SECRET + "\" }"),
                        400, "VALIDATION_FAILED", "answers[0].choice"),
                Arguments.of("1MB 초과", request("\"2026-12-29\"", memo.replace(SECRET, SECRET.repeat(100_000)), ""),
                        413, "REQUEST_TOO_LARGE", null),
                Arguments.of("세트 초과", request("\"2026-12-29\"",
                                memo.replace(SECRET, "2026-12-21\\n" + (SECRET + " 60kg 10회 50세트\\n").repeat(101)), ""),
                        422, "TOO_MANY_SETS", null));
    }

    private static String request(String date, String documents, String answers) {
        return "{ \"referenceDate\": " + date + ", \"documents\": [" + documents + "], \"answers\": [" + answers + "] }";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    @DisplayName("TC-24 잘못된 요청은 정해진 코드로 응답하고, 응답과 DEBUG 로그에 원문을 남기지 않는다")
    void hidesMemoOnError(String name, String body, int status, String code, String field, CapturedOutput output)
            throws Exception {
        withDebugLogs(() -> {
            ResultActions result = mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().is(status))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(status))
                    .andExpect(jsonPath("$.code").value(code))
                    .andExpect(jsonPath("$.title").isNotEmpty())
                    .andExpect(content().string(not(containsString(SECRET))));
            if (field != null) {
                result.andExpect(jsonPath("$.errors[0].field").value(field))
                        .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
            }
        });
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("성공한 요청의 메모도 DEBUG 로그에 남기지 않는다")
    void hidesMemoOnSuccess(CapturedOutput output) throws Exception {
        withDebugLogs(() -> preview("2026-12-21\n" + SECRET + " 60kg 10회\n" + SECRET + " 60 10 3", Map.of())
                .andExpect(status().isOk()));

        assertThat(output.getAll()).contains("DEBUG").doesNotContain(SECRET);
    }

    @Test
    @DisplayName("메모를 여러 개 보내면 형태가 같은 질문을 한 번만 하고, 메모별로 줄을 나눠 돌려준다")
    void previewsMultipleMemos() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                        { "referenceDate": "2026-12-29", "answers": [], "documents": [
                          { "documentId": "a", "content": "2026-12-21\\n풀업 7/6/5" },
                          { "documentId": "b", "content": "2026-12-22\\n딥스 10/8" } ] }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[1].documentId").value("b"))
                .andExpect(jsonPath("$.documents[1].lines[1].text").value("딥스 10/8"))
                .andExpect(jsonPath("$.questions.length()").value(1))
                .andExpect(jsonPath("$.questions[0].lines[1].documentId").value("b"));
    }

    @Test
    @DisplayName("이모지가 반쪽만 남은 메모도 오류 없이 해석한다")
    void acceptsBrokenEmoji() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                        { "referenceDate": "2026-12-29", "answers": [],
                          "documents": [{ "documentId": "memo-1", "content": "2026-12-21\\n벤치 60kg 10회 \\ud83d" }] }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].lines.length()").value(2));
    }

    @Test
    @DisplayName("지원하지 않는 형식과 요청 방법도 같은 오류 형식으로 응답한다")
    void rejectsUnsupportedMediaType() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(SECRET))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    @DisplayName("API 문서에서 모든 응답 필드가 필수이고, 비어 있을 수 있는 값은 null을 허용한다")
    void documentsNullableFields() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['" + PATH + "'].post.operationId").value("previewImport"))
                .andExpect(jsonPath("$.components.schemas.SetItem.required.length()").value(7))
                .andExpect(jsonPath("$.components.schemas.SetItem.properties.reps.type")
                        .value(containsInAnyOrder("integer", "null")))
                .andExpect(jsonPath("$.components.schemas.SetItem.properties.weight.anyOf.length()").value(2))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/workouts/export'].get.responses.200.content['text/csv;charset=UTF-8'].schema.format").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/export'].get.responses.200.content['text/csv;charset=UTF-8'].schema.type").value("string"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/logout'].post.responses.204").exists())
                .andExpect(jsonPath("$.paths['/api/v1/me'].delete.responses.200").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.LoginUser").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.ParsedDocument.properties.lines").exists());
    }

    private ResultActions preview(String memo, Map<String, String> answers) throws Exception {
        List<Map<String, String>> items = answers.entrySet().stream()
                .map(answer -> Map.of("questionKey", answer.getKey(), "choice", answer.getValue()))
                .toList();
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                "referenceDate", "2026-12-29",
                "documents", List.of(Map.of("documentId", "memo-1", "title", "운동 일지", "content", memo)),
                "answers", items))));
    }

    private static void withDebugLogs(ThrowingRunnable action) throws Exception {
        LoggingSystem logging = LoggingSystem.get(PreviewTest.class.getClassLoader());
        logging.setLogLevel("ROOT", LogLevel.DEBUG);
        try {
            action.run();
        } finally {
            logging.setLogLevel("ROOT", LogLevel.INFO);
        }
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
