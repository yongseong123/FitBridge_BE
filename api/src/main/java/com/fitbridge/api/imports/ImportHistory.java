package com.fitbridge.api.imports;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 가져오기와 그 변경의 이력. 메모 원문은 넣지 않는다. */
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

    enum Status {
        COMPLETED, UNDONE
    }

    enum ChangeType {
        CREATED, UPDATED
    }

    record Batch(long id, UUID requestId, String requestHash, Status status, Instant createdAt) {
    }

    /**
     * @param sessionId       새로 만든 기록을 취소했으면 {@code null}
     * @param previousSession 고치기 전 내용(JSON). 새로 만들었으면 {@code null}
     * @param changedLater    취소하지 않은 나중 가져오기가 같은 기록을 고쳤는지
     */
    record Change(Long sessionId, LocalDate date, ChangeType type, String sessionKey, String previousSession,
            boolean changedLater) {
    }

    /** @param previousSession 고치기 전 내용(JSON). 새로 만들었으면 {@code null} */
    record NewChange(long sessionId, LocalDate date, ChangeType type, String sessionKey, String previousSession) {
    }

    record ImportItem(long importId, Status status, Instant createdAt, int changeCount) {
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
                    return new ImportItem(batch.id, batch.status, batch.createdAt, row.getInt("change_count"));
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
                select c.*, exists (
                    select 1 from import_changes later join import_batches b on b.id = later.import_batch_id
                    where later.session_id = c.session_id and later.import_batch_id > c.import_batch_id
                      and b.status = 'COMPLETED') as changed_later
                from import_changes c join import_batches own on own.id = c.import_batch_id
                where c.import_batch_id = :importId and own.user_id = :userId order by c.id
                """).param("importId", importId).param("userId", userId)
                .query((row, number) -> new Change(
                        row.getObject("session_id", Long.class), row.getObject("workout_date", LocalDate.class),
                        ChangeType.valueOf(row.getString("change_type")), row.getString("source_key"),
                        row.getString("previous_session"), row.getBoolean("changed_later")))
                .list();
    }

    void markUndone(long userId, long importId) {
        jdbc.sql("""
                update import_batches set status = 'UNDONE', undone_at = utc_timestamp(6)
                where id = :id and user_id = :userId
                """).param("id", importId).param("userId", userId).update();
    }

    private static Batch toBatch(ResultSet row, int number) throws SQLException {
        ByteBuffer requestId = ByteBuffer.wrap(row.getBytes("request_id"));
        return new Batch(row.getLong("id"), new UUID(requestId.getLong(), requestId.getLong()),
                row.getString("request_hash"), Status.valueOf(row.getString("status")),
                row.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC));
    }

    private static byte[] bytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }
}
