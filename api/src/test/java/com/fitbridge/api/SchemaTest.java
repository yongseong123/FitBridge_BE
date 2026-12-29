package com.fitbridge.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Flyway로 만든 테이블이 잘못된 값을 막는지 확인한다. */
@IntegrationTest
@Transactional
class SchemaTest {

    @Autowired
    JdbcClient jdbc;

    private long userId;
    private long entryId;

    @BeforeEach
    void saveWorkout() {
        jdbc.sql("insert into users (google_subject, display_name) values ('subject-1', '사용자')").update();
        userId = lastId();
        jdbc.sql("insert into workout_sessions (user_id, workout_date) values (?, '2026-12-21')").param(userId).update();
        jdbc.sql("insert into exercise_entries (session_id, position, original_name) values (?, 1, '벤치프레스')")
                .param(lastId()).update();
        entryId = lastId();
    }

    @Test
    @DisplayName("적힌 중량과 단위를 그대로 저장한다")
    void keepsWeightAndUnit() {
        saveSet(10, null, "72.5", "LB", "TOTAL");

        assertThat(jdbc.sql("select weight_value from workout_sets").query(BigDecimal.class).single())
                .isEqualByComparingTo("72.5");
        assertThat(jdbc.sql("select weight_unit from workout_sets").query(String.class).single()).isEqualTo("LB");
    }

    @ParameterizedTest(name = "횟수 {0}, 시간 {1}, 중량 {2}, 단위 {3}, 기준 {4}")
    @CsvSource({
            "   ,    , 60, KG, TOTAL",
            " 10,    , 60,   , TOTAL",
            " 10,    , 60, KG,",
            " 10,    ,   , KG, TOTAL",
            " 10,    , 60, ST, TOTAL",
            " -1,    , 60, KG, TOTAL",
            "   ,   0,   ,   ,",
    })
    @DisplayName("값이 빠졌거나 맞지 않는 세트는 저장하지 않는다")
    void rejectsInvalidSet(Integer reps, Integer seconds, String weight, String unit, String basis) {
        assertThatThrownBy(() -> saveSet(reps, seconds, weight, unit, basis)).isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("같은 날 같은 회차의 운동은 한 번만 저장한다")
    void rejectsSameSession() {
        assertThatThrownBy(() -> jdbc
                .sql("insert into workout_sessions (user_id, workout_date) values (?, '2026-12-21')")
                .param(userId).update())
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("사용자를 지우면 그 사용자의 데이터가 모두 지워진다")
    void deletesEverythingOfUser() {
        saveSet(10, null, "60", "KG", "TOTAL");
        jdbc.sql("insert into refresh_tokens (user_id, token_hash, expires_at) values (?, repeat('a', 64), '2027-01-01')")
                .param(userId).update();

        jdbc.sql("delete from users where id = ?").param(userId).update();

        for (String table : List.of("refresh_tokens", "workout_sessions", "exercise_entries", "workout_sets")) {
            assertThat(jdbc.sql("select count(*) from " + table).query(Long.class).single()).as(table).isZero();
        }
    }

    private void saveSet(Integer reps, Integer seconds, String weight, String unit, String basis) {
        jdbc.sql("""
                insert into workout_sets
                    (exercise_entry_id, position, outcome, reps, duration_seconds, weight_value, weight_unit, weight_basis)
                values (?, 1, 'SUCCESS', ?, ?, ?, ?, ?)
                """).params(entryId, reps, seconds, weight, unit, basis).update();
    }

    private long lastId() {
        return jdbc.sql("select last_insert_id()").query(Long.class).single();
    }
}
