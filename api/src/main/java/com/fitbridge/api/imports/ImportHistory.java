package com.fitbridge.api.imports;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fitbridge.api.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 가져오기, 직접 고치기, 지우기와 그 변경의 이력. 메모 원문은 넣지 않는다. */
@Component
class ImportHistory {

    private static final int MAX_LISTED = 50;

    private static final int BATCH_SIZE = 1000;

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    ImportHistory(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    enum Kind {
        /** 메모를 가져와 저장 */
        IMPORT,
        /** 저장한 기록을 직접 고침 */
        EDIT,
        /** 저장한 기록을 직접 지움 */
        DELETE
    }

    enum Status {
        COMPLETED, UNDONE
    }

    enum ChangeType {
        CREATED, UPDATED, DELETED
    }

    record Batch(long id, Kind kind, UUID requestId, String requestHash, Status status, Instant createdAt) {

        void requireSameRequest(String hash) {
            if (!requestHash.equals(hash)) {
                throw ApiException.conflict("REQUEST_ID_REUSED", "같은 요청 구분값으로 다른 내용을 보냈습니다.");
            }
        }
    }

    /**
     * @param sessionId       바꾼 기록. 지금은 지워져 없을 수 있다. 번호를 비우던 때에 취소한 것은 {@code null}
     * @param exists          그 기록이 지금 있는지
     * @param previousSession 바꾸기 전 내용(JSON). 고쳤으면 {@code SessionContent}, 지웠으면 {@link DeletedSession},
     *                        새로 만들었으면 {@code null}
     * @param changedLater    취소하지 않은 나중 변경이 같은 기록을 고치거나 지웠는지
     */
    record Change(Long sessionId, boolean exists, LocalDate date, ChangeType type, String sessionKey,
            String previousSession, boolean changedLater) {

        /** 화면에 알려줄 번호. 지금 없는 기록이면 {@code null} */
        Long currentSessionId() {
            return exists ? sessionId : null;
        }
    }

    /** @param previousSession {@link Change}와 같다 */
    record NewChange(long sessionId, LocalDate date, ChangeType type, String sessionKey, String previousSession) {
    }

    record ImportItem(long importId, Kind kind, Status status, Instant createdAt, int changeCount) {
    }

    Optional<Batch> findByRequest(long userId, UUID requestId) {
        return jdbc.sql("select * from import_batches where user_id = :userId and request_id = :requestId")
                .param("userId", userId).param("requestId", bytes(requestId)).query(ImportHistory::toBatch).optional();
    }

    Optional<Batch> find(long userId, long importId) {
        return jdbc.sql("select * from import_batches where id = :id and user_id = :userId")
                .param("id", importId).param("userId", userId).query(ImportHistory::toBatch).optional();
    }

    List<ImportItem> latest(long userId) {
        return jdbc.sql("""
                select b.*, (select count(*) from import_changes c where c.import_batch_id = b.id) as change_count
                from import_batches b where b.user_id = :userId
                order by b.created_at desc, b.id desc limit :max
                """).param("userId", userId).param("max", MAX_LISTED)
                .query((row, number) -> {
                    Batch batch = toBatch(row, number);
                    return new ImportItem(batch.id, batch.kind, batch.status, batch.createdAt, row.getInt("change_count"));
                }).list();
    }

    long add(long userId, UUID requestId, String requestHash, String parserVersion, String appliedRules) {
        jdbc.sql("""
                insert into import_batches (user_id, request_id, request_hash, parser_version, applied_rules)
                values (:userId, :requestId, :hash, :version, :rules)
                """).param("userId", userId).param("requestId", bytes(requestId)).param("hash", requestHash)
                .param("version", parserVersion).param("rules", appliedRules).update();
        return jdbc.sql("select last_insert_id()").query(Long.class).single();
    }

    /** @param kind 메모를 거치지 않은 변경의 종류 */
    long addDirect(long userId, UUID requestId, String requestHash, Kind kind) {
        jdbc.sql("""
                insert into import_batches (user_id, kind, request_id, request_hash)
                values (:userId, :kind, :requestId, :hash)
                """).param("userId", userId).param("kind", kind.name()).param("requestId", bytes(requestId))
                .param("hash", requestHash).update();
        return jdbc.sql("select last_insert_id()").query(Long.class).single();
    }

    void addChanges(long importId, List<NewChange> changes) {
        batch.batchUpdate("""
                insert into import_changes
                    (import_batch_id, session_id, workout_date, change_type, source_key, previous_session)
                values (?, ?, ?, ?, ?, ?)""", changes, BATCH_SIZE, (row, change) -> {
            row.setLong(1, importId);
            row.setLong(2, change.sessionId);
            row.setObject(3, change.date);
            row.setString(4, change.type.name());
            row.setString(5, change.sessionKey);
            row.setString(6, change.previousSession);
        });
    }

    /** 부르기 전에 가져오기가 이 사용자의 것인지 확인한다. */
    List<Change> changes(long userId, long importId) {
        return jdbc.sql("""
                select c.*, s.id is not null as session_exists, exists (
                    select 1 from import_changes later join import_batches b on b.id = later.import_batch_id
                    where later.session_id = c.session_id and later.import_batch_id > c.import_batch_id
                      and b.status = 'COMPLETED') as changed_later
                from import_changes c join import_batches own on own.id = c.import_batch_id
                left join workout_sessions s on s.id = c.session_id and s.user_id = own.user_id
                where c.import_batch_id = :importId and own.user_id = :userId order by c.id
                """).param("importId", importId).param("userId", userId)
                .query((row, number) -> new Change(
                        row.getObject("session_id", Long.class), row.getBoolean("session_exists"),
                        row.getObject("workout_date", LocalDate.class),
                        ChangeType.valueOf(row.getString("change_type")), row.getString("source_key"),
                        row.getString("previous_session"), row.getBoolean("changed_later")))
                .list();
    }

    /** 그 날짜의 기록 가운데 마지막으로 바꾼 방법이 직접 고치기인 것 */
    Set<Long> edited(long userId, Collection<LocalDate> dates) {
        return dates.isEmpty() ? Set.of() : jdbc.sql("""
                select c.session_id from import_changes c join import_batches b on b.id = c.import_batch_id
                where b.user_id = :userId and b.kind = 'EDIT' and b.status = 'COMPLETED' and c.workout_date in (:dates)
                  and not exists (
                    select 1 from import_changes later join import_batches lb on lb.id = later.import_batch_id
                    where later.session_id = c.session_id and later.import_batch_id > c.import_batch_id
                      and lb.status = 'COMPLETED')
                """).param("userId", userId).param("dates", dates).query(Long.class).set();
    }

    /** @param session 지우기 전 내용(JSON). {@link DeletedSession} */
    record Deletion(long importId, LocalDate date, String session) {
    }

    /** 그 날짜의 기록을 직접 지우고 되돌리지 않은 것 */
    List<Deletion> deletions(long userId, Collection<LocalDate> dates) {
        return dates.isEmpty() ? List.of() : jdbc.sql("""
                select b.id, c.workout_date, c.previous_session
                from import_changes c join import_batches b on b.id = c.import_batch_id
                where b.user_id = :userId and b.kind = 'DELETE' and b.status = 'COMPLETED' and c.workout_date in (:dates)
                """).param("userId", userId).param("dates", dates)
                .query((row, number) -> new Deletion(row.getLong("id"), row.getObject("workout_date", LocalDate.class),
                        row.getString("previous_session")))
                .list();
    }

    /** 이 변경 뒤에 가져와서 새로 만든 그 날짜의 기록 */
    Set<Long> createdAfter(long userId, long importId, LocalDate date) {
        return jdbc.sql("""
                select c.session_id from import_changes c join import_batches b on b.id = c.import_batch_id
                where b.user_id = :userId and b.id > :importId and b.status = 'COMPLETED'
                  and c.change_type = 'CREATED' and c.workout_date = :date
                """).param("userId", userId).param("importId", importId).param("date", date).query(Long.class).set();
    }

    void markUndone(long userId, long importId) {
        jdbc.sql("""
                update import_batches set status = 'UNDONE', undone_at = utc_timestamp(6)
                where id = :id and user_id = :userId
                """).param("id", importId).param("userId", userId).update();
    }

    private static Batch toBatch(ResultSet row, int number) throws SQLException {
        ByteBuffer requestId = ByteBuffer.wrap(row.getBytes("request_id"));
        return new Batch(row.getLong("id"), Kind.valueOf(row.getString("kind")),
                new UUID(requestId.getLong(), requestId.getLong()),
                row.getString("request_hash"), Status.valueOf(row.getString("status")),
                row.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC));
    }

    private static byte[] bytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }
}
