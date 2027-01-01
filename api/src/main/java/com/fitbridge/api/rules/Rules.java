package com.fitbridge.api.rules;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import com.fitbridge.api.account.Users;
import com.fitbridge.api.common.ApiException;
import com.fitbridge.parser.BodyPart;
import com.fitbridge.parser.ExerciseNames;
import com.fitbridge.parser.NotationRules;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 개인 규칙과 종목 별칭. 바꿔도 이미 저장한 기록은 바뀌지 않는다. */
@Component
public class Rules {

    private static final int MAX_LENGTH = 255;

    private final JdbcClient jdbc;
    private final Users users;

    Rules(JdbcClient jdbc, Users users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public RuleSet load(long userId) {
        return new RuleSet(jdbc.sql("select * from user_rules where user_id = :userId order by id")
                .param("userId", userId).query(Rules::toRule).list());
    }

    @Transactional
    Rule add(long userId, RuleType type, String scopeKey, String choice) {
        String scope = clean(scopeKey);
        String value = clean(choice);
        validate(type, scope, value);
        users.lock(userId);
        boolean exists = load(userId).rules().stream()
                .anyMatch(rule -> rule.ruleType() == type && isSameScope(type, rule.scopeKey(), scope));
        if (exists) {
            throw alreadyExists();
        }
        try {
            jdbc.sql("insert into user_rules (user_id, rule_type, scope_key, choice) values (:userId, :type, :scope, :choice)")
                    .param("userId", userId).param("type", type.name()).param("scope", scope).param("choice", value).update();
        } catch (DuplicateKeyException e) {
            // DB가 같다고 보는 글자는 위의 비교보다 넓을 수 있다.
            throw alreadyExists();
        }
        long id = jdbc.sql("select last_insert_id()").query(Long.class).single();
        return find(userId, id);
    }

    @Transactional
    Rule update(long userId, long id, String choice, int version) {
        String value = clean(choice);
        users.lock(userId);
        Rule before = find(userId, id);
        validate(before.ruleType(), before.scopeKey(), value);
        if (before.version() != version) {
            throw ApiException.conflict("RULE_OUTDATED", "다른 곳에서 먼저 바꿨습니다. 다시 불러와 주세요.");
        }
        jdbc.sql("""
                update user_rules set choice = :choice, version = version + 1, updated_at = utc_timestamp(6)
                where id = :id and user_id = :userId
                """).param("choice", value).param("id", id).param("userId", userId).update();
        return find(userId, id);
    }

    void delete(long userId, long id) {
        int deleted = jdbc.sql("delete from user_rules where id = :id and user_id = :userId")
                .param("id", id).param("userId", userId).update();
        if (deleted == 0) {
            throw ApiException.notFound();
        }
    }

    private Rule find(long userId, long id) {
        return jdbc.sql("select * from user_rules where id = :id and user_id = :userId")
                .param("id", id).param("userId", userId).query(Rules::toRule).optional()
                .orElseThrow(ApiException::notFound);
    }

    private static ApiException alreadyExists() {
        return ApiException.conflict("RULE_ALREADY_EXISTS", "같은 규칙이 이미 있습니다.");
    }

    private static boolean isSameScope(RuleType type, String a, String b) {
        return type.isForExercise()
                ? ExerciseNames.normalize(a).equals(ExerciseNames.normalize(b)) : a.equals(b);
    }

    private static void validate(RuleType type, String scope, String choice) {
        if (scope.length() > MAX_LENGTH || choice.length() > MAX_LENGTH) {
            throw ApiException.invalid("규칙은 " + MAX_LENGTH + "자까지 쓸 수 있습니다.");
        }
        boolean valid = switch (type) {
            case EXERCISE_ALIAS -> !ExerciseNames.normalize(scope).isEmpty() && !choice.isEmpty();
            case EXERCISE_BODY_PART -> !ExerciseNames.normalize(scope).isEmpty()
                    && Arrays.stream(BodyPart.values()).anyMatch(part -> part.name().equals(choice));
            case SLASH_MEANING, NUMBER_ORDER, NEW_EXERCISE -> NotationRules.isSavable(type + ":" + scope, choice);
        };
        if (!valid) {
            throw ApiException.invalid("저장할 수 없는 규칙입니다.");
        }
    }

    /** 메모에서는 보이지 않는 글자를 빼고 읽으므로 규칙에서도 뺀다. */
    private static String clean(String text) {
        return text.replaceAll("\\p{Cf}|\\uFE0F", "").strip().replaceAll("\\s+", " ");
    }

    private static Rule toRule(ResultSet row, int number) throws SQLException {
        return new Rule(row.getLong("id"), RuleType.valueOf(row.getString("rule_type")), row.getString("scope_key"),
                row.getString("choice"), row.getInt("version"),
                row.getObject("updated_at", LocalDateTime.class).toInstant(ZoneOffset.UTC));
    }
}
