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
        saveSet(10, null, "72.5", "LB");

        assertThat(jdbc.sql("select weight_value from workout_sets").query(BigDecimal.class).single())
                .isEqualByComparingTo("72.5");
        assertThat(jdbc.sql("select weight_unit from workout_sets").query(String.class).single()).isEqualTo("LB");
    }

    @ParameterizedTest(name = "횟수 {0}, 시간 {1}, 중량 {2}, 단위 {3}")
    @CsvSource({
            "   ,    , 60, KG",
            " 10,    , 60,",
            " 10,    ,   , KG",
            " 10,    , 60, ST",
            " -1,    , 60, KG",
            "   ,   0,   ,",
    })
    @DisplayName("값이 빠졌거나 맞지 않는 세트는 저장하지 않는다")
    void rejectsInvalidSet(Integer reps, Integer seconds, String weight, String unit) {
        assertThatThrownBy(() -> saveSet(reps, seconds, weight, unit)).isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("횟수와 시간이 없어도 거리가 있으면 저장하고, 0미터는 저장하지 않는다")
    void savesDistance() {
        String insert = "insert into workout_sets (exercise_entry_id, position, outcome, distance_meters) values (?, ?, 'SUCCESS', ?)";
        jdbc.sql(insert).params(entryId, 1, 5000).update();

        assertThat(jdbc.sql("select distance_meters from workout_sets").query(Integer.class).single()).isEqualTo(5000);
        assertThatThrownBy(() -> jdbc.sql(insert).params(entryId, 2, 0).update()).isInstanceOf(DataAccessException.class);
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
        saveSet(10, null, "60", "KG");
        jdbc.sql("insert into refresh_tokens (user_id, token_hash, expires_at) values (?, repeat('a', 64), '2027-01-01')")
                .param(userId).update();

        jdbc.sql("delete from users where id = ?").param(userId).update();

        for (String table : List.of("refresh_tokens", "workout_sessions", "exercise_entries", "workout_sets")) {
            assertThat(jdbc.sql("select count(*) from " + table).query(Long.class).single()).as(table).isZero();
        }
    }

    @ParameterizedTest(name = "{0}, 이전 내용 {1}")
    @CsvSource({"CREATED, {}", "UPDATED,", "DELETED,", "MOVED, {}"})
    @DisplayName("되돌릴 수 없는 변경은 이력에 남기지 않는다")
    void rejectsInvalidChange(String type, String previous) {
        jdbc.sql("""
                insert into import_batches (user_id, request_id, request_hash, kind)
                values (?, uuid_to_bin(uuid()), repeat('a', 64), 'EDIT')""").param(userId).update();
        long batchId = lastId();

        assertThatThrownBy(() -> jdbc.sql("""
                insert into import_changes (import_batch_id, workout_date, change_type, source_key, previous_session)
                values (?, '2026-12-21', ?, 'session:1', ?)""").params(batchId, type, previous).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("메모를 가져왔으면 해석기 버전이 있어야 한다")
    void requiresParserVersionForImport() {
        assertThatThrownBy(() -> jdbc.sql("""
                insert into import_batches (user_id, request_id, request_hash)
                values (?, uuid_to_bin(uuid()), repeat('a', 64))""").param(userId).update())
                .isInstanceOf(DataAccessException.class);
    }

    private void saveSet(Integer reps, Integer seconds, String weight, String unit) {
        jdbc.sql("""
                insert into workout_sets
                    (exercise_entry_id, position, outcome, reps, duration_seconds, weight_value, weight_unit)
                values (?, 1, 'SUCCESS', ?, ?, ?, ?)
                """).params(entryId, reps, seconds, weight, unit).update();
    }

    private long lastId() {
        return jdbc.sql("select last_insert_id()").query(Long.class).single();
    }
}
