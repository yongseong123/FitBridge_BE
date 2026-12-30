package com.fitbridge.api.account;

import java.util.Optional;

import com.fitbridge.api.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 사용자. Google이 준 식별자와 표시 이름만 보관한다. */
@Component
public class Users {

    private static final int MAX_NAME_LENGTH = 100;

    private final JdbcClient jdbc;

    Users(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 처음 로그인하면 만들고, 다시 로그인하면 표시 이름을 맞춘다. */
    @Transactional
    long save(String googleSubject, String displayName) {
        String name = displayName == null || displayName.isBlank() ? "사용자" : displayName.strip();
        String shortened = name.codePointCount(0, name.length()) <= MAX_NAME_LENGTH
                ? name : name.substring(0, name.offsetByCodePoints(0, MAX_NAME_LENGTH));
        jdbc.sql("""
                insert into users (google_subject, display_name) values (:subject, :name)
                on duplicate key update display_name = :name
                """).param("subject", googleSubject).param("name", shortened).update();
        return jdbc.sql("select id from users where google_subject = :subject")
                .param("subject", googleSubject).query(Long.class).single();
    }

    Optional<String> displayName(long userId) {
        return jdbc.sql("select display_name from users where id = :id").param("id", userId)
                .query(String.class).optional();
    }

    boolean exists(long userId) {
        return displayName(userId).isPresent();
    }

    /** 기록, 규칙, 이력, 갱신 토큰은 외래 키로 함께 지워진다. */
    void delete(long userId) {
        jdbc.sql("delete from users where id = :id").param("id", userId).update();
    }

    /**
     * 한 사용자의 저장과 취소를 한 번에 하나씩 처리한다. 트랜잭션의 첫 쿼리로 불러야 앞 요청의 결과가 모두 보인다.
     *
     * @throws ApiException 그사이 계정을 지웠을 때
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long userId) {
        jdbc.sql("select id from users where id = :id for update").param("id", userId)
                .query(Long.class).optional().orElseThrow(ApiException::unauthenticated);
    }
}
