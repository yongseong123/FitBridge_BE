package com.fitbridge.api.workouts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import jakarta.persistence.EntityManagerFactory;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** 저장한 기록의 조회와 CSV (B-17, B-18). */
@IntegrationTest
class WorkoutsTest extends ApiTest {

    @Autowired
    EntityManagerFactory entityManagers;

    @Test
    @DisplayName("기간의 첫날과 마지막 날을 포함해 날짜순으로 돌려준다")
    void findsPeriod() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-24\n풀업 4회\n2026-12-23\n풀업 3회\n2026-12-22\n풀업 2회\n2026-12-21\n풀업 1회");

        assertThat(read(call(userId, get("/api/v1/workouts?from=2026-12-22&to=2026-12-23"))).get("sessions"))
                .extracting(session -> session.get("date").asString()).containsExactly("2026-12-22", "2026-12-23");
    }

    @Test
    @DisplayName("기록이 많아도 쿼리 수가 늘지 않는다")
    void usesConstantQueries() throws Exception {
        long userId = newUser();
        StringBuilder memo = new StringBuilder();
        for (int day = 1; day <= 20; day++) {
            memo.append("2026-12-%02d\n벤치 60kg 10회\n스쿼트 80kg 5회\n풀업 7회\n".formatted(day));
        }
        save(userId, Map.of(), memo.toString());
        Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            assertThat(workouts(userId)).hasSize(20);
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"from=2026-01-01&to=2027-01-02", "from=2026-12-22&to=2026-12-21", "from=2026-12-21", "from=a&to=b"})
    @DisplayName("366일을 넘거나 거꾸로 된 기간은 400이다")
    void rejectsInvalidPeriod(String query) throws Exception {
        long userId = newUser();

        call(userId, get("/api/v1/workouts?" + query)).andExpect(status().isBadRequest());
        call(userId, get("/api/v1/workouts/export?" + query)).andExpect(status().isBadRequest());
        call(userId, get("/api/v1/workouts?from=2026-01-01&to=2027-01-01")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("CSV는 엑셀에서 한글이 깨지지 않고, 종목 이름이 수식으로 실행되지 않는다")
    void exports() throws Exception {
        long userId = newUser();
        save(userId, Map.of(), "2026-12-21\n벤치\n워밍업 45lb 10회\n62.5kg 1회 실패\n플랭크 60초\n러닝 5km 30분");
        // 메모에서는 나오기 어려운 이름도 막는지 확인한다.
        jdbc.sql("update exercise_entries set original_name = '=1+1,\"a\"' where original_name = '플랭크'").update();

        byte[] body = call(userId, get("/api/v1/workouts/export?from=2026-12-21&to=2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"fitbridge_2026-12-21_2026-12-21.csv\""))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(new String(body, StandardCharsets.UTF_8)).isEqualTo("\uFEFF" + String.join("\r\n",
                "날짜,회차,종목(원문),표준 종목,세트 순서,결과,횟수,시간(초),거리(m),중량,단위,워밍업",
                "2026-12-21,1,벤치,벤치프레스,1,성공,10,,,45,LB,예",
                "2026-12-21,1,벤치,벤치프레스,2,실패,1,,,62.5,KG,",
                "2026-12-21,1,\"'=1+1,\"\"a\"\"\",플랭크,1,성공,,60,,,,",
                "2026-12-21,1,러닝,러닝,1,성공,,1800,5000,,,",
                ""));
    }
}
