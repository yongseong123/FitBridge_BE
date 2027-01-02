package com.fitbridge.api.workouts;

import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운동 기록을 사용자별로 쓴다. 트랜잭션은 부르는 쪽에서 시작한다.
 *
 * <p>메모 하나에 수백 일이 들어 있을 수 있어, 날짜마다 명령을 보내지 않고 여러 줄을 한 명령으로 묶는다.
 * JPA는 번호를 DB가 정하는 테이블에 한 줄씩만 넣으므로 쓰기에는 쓰지 않는다.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class SessionWriter {

    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate batch;
    private final JdbcClient jdbc;

    SessionWriter(JdbcTemplate batch, JdbcClient jdbc) {
        this.batch = batch;
        this.jdbc = jdbc;
    }

    /** @param sequence 그 날짜의 회차. 날짜와 회차가 같은 기록은 하나만 있어야 한다 */
    public record NewSession(LocalDate date, int sequence, SessionContent content) {
    }

    /** @return 만든 기록의 번호. 받은 순서와 같다 */
    public List<Long> create(long userId, List<NewSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        batch.batchUpdate("insert into workout_sessions (user_id, workout_date, sequence_no) values (?, ?, ?)",
                sessions, BATCH_SIZE, (row, session) -> {
                    row.setLong(1, userId);
                    row.setObject(2, session.date());
                    row.setInt(3, session.sequence());
                });
        Map<Day, Long> ids = new HashMap<>();
        jdbc.sql("""
                select id, workout_date, sequence_no from workout_sessions
                where user_id = :userId and workout_date in (:dates)
                """).param("userId", userId).param("dates", sessions.stream().map(NewSession::date).distinct().toList())
                .query(row -> {
                    ids.put(new Day(row.getObject("workout_date", LocalDate.class), row.getInt("sequence_no")),
                            row.getLong("id"));
                });
        List<Long> created = new ArrayList<>();
        Map<Long, SessionContent> contents = new HashMap<>();
        for (NewSession session : sessions) {
            long id = ids.get(new Day(session.date(), session.sequence()));
            created.add(id);
            contents.put(id, session.content());
        }
        addExercises(contents);
        return created;
    }

    /**
     * 지운 기록을 앞선 변경의 이력과 이어지도록 같은 번호로 다시 만든다.
     *
     * @param version 지우기 전에 본 화면이 그대로 고치지 못하도록 지우기 전보다 큰 값을 넣는다
     */
    public void restore(long userId, long id, int version, NewSession session) {
        jdbc.sql("""
                insert into workout_sessions (id, user_id, workout_date, sequence_no, version)
                values (:id, :userId, :date, :sequence, :version)
                """).param("id", id).param("userId", userId).param("date", session.date())
                .param("sequence", session.sequence()).param("version", version).update();
        addExercises(Map.of(id, session.content()));
    }

    private record Day(LocalDate date, int sequence) {
    }

    /**
     * 종목과 세트를 모두 바꾸고 버전을 올린다.
     *
     * @param contents 기록 번호별 새 내용. 모두 이 사용자의 기록이어야 한다
     */
    public void replace(long userId, Map<Long, SessionContent> contents) {
        if (contents.isEmpty()) {
            return;
        }
        int updated = jdbc.sql("""
                update workout_sessions set version = version + 1, updated_at = utc_timestamp(6)
                where user_id = :userId and id in (:ids)
                """).param("userId", userId).param("ids", contents.keySet()).update();
        if (updated != contents.size()) {
            throw new IllegalStateException("고칠 기록이 없습니다.");
        }
        // 세트는 종목과 함께 지워진다.
        jdbc.sql("delete from exercise_entries where session_id in (:ids)").param("ids", contents.keySet()).update();
        addExercises(contents);
    }

    public void delete(long userId, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("delete from workout_sessions where user_id = :userId and id in (:ids)")
                    .param("userId", userId).param("ids", ids).update();
        }
    }

    /** 종목이 없는 기록에 종목과 세트를 넣는다. */
    private void addExercises(Map<Long, SessionContent> contents) {
        Map<Place, ExerciseContent> exercises = new LinkedHashMap<>();
        contents.forEach((sessionId, content) -> putInOrder(exercises, sessionId, content.exercises()));
        batch.batchUpdate("""
                insert into exercise_entries (session_id, position, original_name, standard_name)
                values (?, ?, ?, ?)""", exercises.entrySet(), BATCH_SIZE, (row, entry) -> {
            row.setLong(1, entry.getKey().parentId());
            row.setInt(2, entry.getKey().position());
            row.setString(3, entry.getValue().name());
            row.setString(4, entry.getValue().standardName());
        });

        Map<Place, SetContent> sets = new LinkedHashMap<>();
        jdbc.sql("select id, session_id, position from exercise_entries where session_id in (:ids)")
                .param("ids", contents.keySet()).query(row -> {
                    Place place = new Place(row.getLong("session_id"), row.getInt("position"));
                    putInOrder(sets, row.getLong("id"), exercises.get(place).sets());
                });
        batch.batchUpdate("""
                insert into workout_sets (exercise_entry_id, position, outcome, reps, duration_seconds,
                    distance_meters, weight_value, weight_unit, warmup)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)""", sets.entrySet(), BATCH_SIZE, (row, entry) -> {
            SetContent set = entry.getValue();
            row.setLong(1, entry.getKey().parentId());
            row.setInt(2, entry.getKey().position());
            row.setString(3, set.outcome().name());
            row.setObject(4, set.reps(), Types.INTEGER);
            row.setObject(5, set.durationSeconds(), Types.INTEGER);
            row.setObject(6, set.distanceMeters(), Types.INTEGER);
            row.setBigDecimal(7, set.weight());
            row.setString(8, set.unit() == null ? null : set.unit().name());
            row.setBoolean(9, set.warmup());
        });
    }

    /** 순서 번호는 1부터 매긴다. */
    private static <T> void putInOrder(Map<Place, T> places, long parentId, List<T> items) {
        for (int i = 0; i < items.size(); i++) {
            places.put(new Place(parentId, i + 1), items.get(i));
        }
    }

    /** 어느 기록의 몇 번째 종목인지, 또는 어느 종목의 몇 번째 세트인지 */
    private record Place(long parentId, int position) {
    }
}
