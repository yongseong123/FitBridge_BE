package com.fitbridge.api.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.json.JsonCompareMode;
import tools.jackson.databind.JsonNode;

/** 저장한 기록의 통계 (B-15, B-16). */
@IntegrationTest
class ReportsTest extends ApiTest {

    @Test
    @DisplayName("기준 예제를 저장하면 명세와 같은 주간 통계가 나오고, 미리보기의 합계와도 같다")
    void reportsBaseline() throws Exception {
        long userId = newUser();
        save(userId, BASELINE_ANSWERS, BASELINE);

        call(userId, get("/api/v1/reports/weekly?start=2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "start": "2026-12-21",
                          "end": "2026-12-27",
                          "totals": { "workoutDays": 2, "successfulSets": 9, "successfulReps": 74, "failedAttempts": 1, "volumeKg": 2710.0, "warmupSets": 0 },
                          "exclusions": { "setsWithoutVolume": 3, "unknownOutcomeSets": 0 },
                          "days": [
                            { "date": "2026-12-21", "successfulSets": 3, "successfulReps": 26, "volumeKg": 1360.0 },
                            { "date": "2026-12-23", "successfulSets": 6, "successfulReps": 48, "volumeKg": 1350.0 }
                          ]
                        }
                        """, JsonCompareMode.STRICT));
        assertThat(weekly(userId, "2026-12-21").get("totals"))
                .isEqualTo(preview(userId, BASELINE_ANSWERS, BASELINE).get("weeks").get(0).get("totals"));
    }

    @Test
    @DisplayName("lb, 워밍업, 소수 중량, 하루 두 번의 운동도 미리보기와 같은 규칙으로 더한다")
    void usesSameRulesAsPreview() throws Exception {
        long userId = newUser();
        String memo = """
                2026-12-22
                벤치
                워밍업 45lb 10회
                62.5kg 8회
                135.5lb 5회
                덤벨컬 각 12kg 10회
                플랭크 60초
                2026-12-22
                스쿼트 100kg 3회
                """;
        Map<String, String> answers = Map.of("SAME_DAY_SESSION:memo-1:2026-12-22", "SEPARATE");
        save(userId, answers, memo);

        JsonNode report = weekly(userId, "2026-12-21");
        JsonNode week = preview(userId, answers, memo).get("weeks").get(0);
        assertThat(report.get("totals")).isEqualTo(week.get("totals"));
        assertThat(report.get("totals").get("workoutDays").asInt()).isEqualTo(1);
        assertThat(report.get("exclusions").get("setsWithoutVolume"))
                .isEqualTo(week.get("exclusions").get("setsWithoutVolume"));
        assertThat(report.get("days")).hasSize(1);
    }

    @Test
    @DisplayName("해가 바뀌는 주를 한 주로, 월간은 그달의 1일부터 말일까지만 더한다")
    void splitsPeriods() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-11-30\n풀업 1회\n2026-12-01\n풀업 2회\n2026-12-31\n풀업 3회\n2027-01-01\n풀업 4회\n2027-01-04\n풀업 5회");

        assertThat(reps(weekly(userId, "2026-12-28"))).isEqualTo(7);
        assertThat(reps(monthly(userId, "2026-12"))).isEqualTo(5);
        assertThat(monthly(userId, "2026-12").get("end").asString()).isEqualTo("2026-12-31");
        assertThat(reps(monthly(userId, "2027-01"))).isEqualTo(9);
        assertThat(monthly(userId, "2024-02").get("end").asString()).isEqualTo("2024-02-29");
    }

    @Test
    @DisplayName("기록이 없는 기간은 0과 빈 배열이다")
    void reportsEmptyPeriod() throws Exception {
        JsonNode report = weekly(newUser(), "2026-12-21");

        assertThat(reps(report)).isZero();
        assertThat(report.get("totals").get("volumeKg").decimalValue()).isZero();
        assertThat(report.get("days")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"weekly", "weekly?start=", "weekly?start=2026-02-30", "weekly?start=0001-01-01",
            "weekly?start=2999-12-31", "monthly", "monthly?month=2026-13", "monthly?month=9999-12"})
    @DisplayName("잘못된 기간은 400이다")
    void rejectsInvalidPeriod(String path) throws Exception {
        call(newUser(), get("/api/v1/reports/" + path)).andExpect(status().isBadRequest());
    }

    private JsonNode weekly(long userId, String start) throws Exception {
        return read(call(userId, get("/api/v1/reports/weekly?start=" + start)));
    }

    private JsonNode monthly(long userId, String month) throws Exception {
        return read(call(userId, get("/api/v1/reports/monthly?month=" + month)));
    }

    private static int reps(JsonNode report) {
        return report.get("totals").get("successfulReps").asInt();
    }
}
