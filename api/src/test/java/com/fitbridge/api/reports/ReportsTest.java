package com.fitbridge.api.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
                          ],
                          "bodyParts": [
                            { "bodyPart": "CHEST", "successfulSets": 3, "successfulReps": 26, "volumeKg": 1360.0 },
                            { "bodyPart": "BACK", "successfulSets": 6, "successfulReps": 48, "volumeKg": 1350.0 }
                          ],
                          "exercises": [
                            { "name": "벤치프레스", "bodyPart": "CHEST", "successfulSets": 3, "successfulReps": 26, "volumeKg": 1360.0 },
                            { "name": "랫풀다운", "bodyPart": "BACK", "successfulSets": 3, "successfulReps": 30, "volumeKg": 1350.0 },
                            { "name": "풀업", "bodyPart": "BACK", "successfulSets": 3, "successfulReps": 18, "volumeKg": 0.0 }
                          ],
                          "reps": {
                            "ranges": [
                              { "minReps": 0, "maxReps": 5, "sets": 1 },
                              { "minReps": 6, "maxReps": 12, "sets": 8 },
                              { "minReps": 13, "maxReps": null, "sets": 0 }
                            ],
                            "setsWithoutReps": 0
                          },
                          "trend": [
                            { "start": "2026-11-02", "end": "2026-11-08", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-11-09", "end": "2026-11-15", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-11-16", "end": "2026-11-22", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-11-23", "end": "2026-11-29", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-11-30", "end": "2026-12-06", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-12-07", "end": "2026-12-13", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-12-14", "end": "2026-12-20", "successfulSets": 0, "successfulReps": 0, "volumeKg": 0.0 },
                            { "start": "2026-12-21", "end": "2026-12-27", "successfulSets": 9, "successfulReps": 74, "volumeKg": 2710.0 }
                          ],
                          "progress": null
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

    @Test
    @DisplayName("부위와 종목은 표준 이름으로 묶고, 모르는 종목도 빼지 않고 알린다")
    void groupsByBodyPartAndExercise() throws Exception {
        long userId = newUser();
        save(userId, Map.of("NEW_EXERCISE:특수기구", "NEW"), """
                2026-12-21
                벤치 60kg 10회 2세트
                특수 기구 40kg 15회
                2026-12-22
                벤치프레스 70kg 5회
                특수기구 40kg 10회
                플랭크 60초
                스쿼트 100kg 1회 실패
                """);

        JsonNode report = weekly(userId, "2026-12-21");
        assertThat(rows(report.get("bodyParts"), "bodyPart"))
                .containsExactly("CHEST 3 1550.0", "LEGS 0 0.0", "CORE 1 0.0", "null 2 1000.0");
        assertThat(rows(report.get("exercises"), "name"))
                .containsExactly("벤치프레스 3 1550.0", "특수 기구 2 1000.0", "플랭크 1 0.0", "스쿼트 0 0.0");
        assertThat(report.get("reps").get("setsWithoutReps").asInt()).isEqualTo(1);
        assertThat(report.get("reps").get("ranges").valueStream().map(range -> range.get("sets").asInt()))
                .containsExactly(1, 3, 1);
    }

    @Test
    @DisplayName("표준 이름 없이 저장한 예전 기록도 지금의 종목 사전으로 이름과 부위를 찾는다")
    void findsNameOfOldRecords() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n벤치 60kg 10회\n2026-12-22\n벤치프레스 60kg 10회");
        jdbc.sql("update exercise_entries set standard_name = null where original_name = '벤치'").update();

        JsonNode report = weekly(userId, "2026-12-21");
        assertThat(rows(report.get("exercises"), "name")).containsExactly("벤치프레스 2 1200.0");
        assertThat(rows(report.get("bodyParts"), "bodyPart")).containsExactly("CHEST 2 1200.0");
    }

    @Test
    @DisplayName("월간은 최근 6개월의 추이, 지난달과 견줄 누적 합계, 자주 한 종목의 최고 중량을 함께 준다")
    void reportsMonthlyProgress() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), """
                2026-06-30
                벤치프레스 200kg 1회
                2026-07-01
                벤치프레스 50kg 10회
                2026-11-10
                벤치프레스 60kg 10회
                스쿼트 100kg 5회
                2026-12-01
                벤치프레스 60kg 10회, 154.5lb 5회
                벤치프레스 90kg 1회 실패
                딥스 10회
                2026-12-31
                벤치프레스 65kg 10회
                데드리프트 120kg 5회
                """);

        JsonNode report = monthly(userId, "2026-12");
        assertThat(report.get("trend").valueStream().map(period ->
                period.get("start").asString() + "~" + period.get("end").asString() + " " + period.get("successfulSets")))
                .containsExactly("2026-07-01~2026-07-31 1", "2026-08-01~2026-08-31 0", "2026-09-01~2026-09-30 0",
                        "2026-10-01~2026-10-31 0", "2026-11-01~2026-11-30 2", "2026-12-01~2026-12-31 5");

        JsonNode progress = report.get("progress");
        JsonNode cumulative = progress.get("cumulative");
        assertThat(cumulative).hasSize(31);
        assertThat(cumulative.get(0).get("successfulSets").asInt()).isEqualTo(3);
        assertThat(cumulative.get(29).get("volumeKg")).isEqualTo(cumulative.get(0).get("volumeKg"));
        assertThat(cumulative.get(30).get("volumeKg")).isEqualTo(report.get("totals").get("volumeKg"));
        assertThat(progress.get("previousCumulative")).hasSize(30);
        assertThat(progress.get("previousCumulative").get(8).get("successfulSets").asInt()).isZero();
        assertThat(progress.get("previousCumulative").get(29).get("volumeKg").decimalValue()).isEqualByComparingTo("1100");

        assertThat(progress.get("topWeights")).as("한 번만 한 종목과 중량이 없는 종목은 변화를 보일 수 없다").hasSize(1);
        JsonNode bench = progress.get("topWeights").get(0);
        assertThat(bench.get("name").asString()).isEqualTo("벤치프레스");
        assertThat(bench.get("days").valueStream().map(day -> day.get("date").asString() + " "
                + day.get("weight").get("value").decimalValue().stripTrailingZeros().toPlainString()
                + day.get("weight").get("unit").asString() + " " + day.get("weightKg")))
                .containsExactly("2026-07-01 50KG 50.0", "2026-11-10 60KG 60.0", "2026-12-01 154.5LB 70.1",
                        "2026-12-31 65KG 65.0");
    }

    @Test
    @DisplayName("다룰 수 없는 날짜부터는 추이에 넣지 않는다")
    void limitsTrendToSupportedDates() throws Exception {
        assertThat(monthly(newUser(), "1900-01").get("trend")).hasSize(1);
        assertThat(monthly(newUser(), "1900-01").get("progress").get("previousCumulative")).isEmpty();
        assertThat(weekly(newUser(), "1900-01-15").get("trend")).hasSize(3);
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

    private static List<String> rows(JsonNode items, String name) {
        return items.valueStream()
                .map(item -> item.get(name).asString("null") + " " + item.get("successfulSets") + " " + item.get("volumeKg"))
                .toList();
    }
}
