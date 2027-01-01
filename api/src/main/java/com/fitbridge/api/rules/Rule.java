package com.fitbridge.api.rules;

import java.time.Instant;

/**
 * 저장한 규칙.
 *
 * @param scopeKey 질문 키에서 종류를 뺀 값. 별칭과 부위면 종목 이름
 * @param choice   고른 선택지. 별칭이면 표준 이름, 부위면 {@link com.fitbridge.parser.BodyPart}의 이름
 * @param version  수정할 때마다 오르는 번호
 */
public record Rule(long id, RuleType ruleType, String scopeKey, String choice, int version, Instant updatedAt) {

    /** 별칭은 메모에 적은 글이라 뺀다. */
    @Override
    public String toString() {
        return "Rule[id=" + id + ", ruleType=" + ruleType + ", version=" + version + "]";
    }

    String questionKey() {
        return ruleType + ":" + scopeKey;
    }
}
