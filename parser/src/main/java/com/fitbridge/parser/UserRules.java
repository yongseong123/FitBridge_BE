package com.fitbridge.parser;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 사용자가 저장해 둔 규칙. 적힌 값이나 이번에 고른 답보다 나중에 적용한다.
 *
 * @param choices   질문 키별로 저장한 선택지. {@link NotationRules}가 허용하는 것만 넣는다
 * @param aliases   메모에 적은 종목 이름별 표준 이름. 띄어쓰기와 대소문자는 구분하지 않는다
 * @param exercises 부위를 정하는 등 사용자가 종목으로 다룬 이름
 */
public record UserRules(Map<String, String> choices, Map<String, String> aliases, Set<String> exercises) {

    public static final UserRules NONE = new UserRules(Map.of(), Map.of());

    public UserRules {
        choices = Map.copyOf(choices);
        aliases = Map.copyOf(aliases);
        exercises = Set.copyOf(exercises);
    }

    public UserRules(Map<String, String> choices, Map<String, String> aliases) {
        this(choices, aliases, Set.of());
    }

    /** 사용자가 종목이라고 정해 둔 모든 이름 */
    Set<String> exerciseNames() {
        Set<String> names = new HashSet<>(exercises);
        names.addAll(aliases.keySet());
        return names;
    }

    /** 별칭은 메모에 적은 글이라 뺀다. */
    @Override
    public String toString() {
        return "UserRules[choices=" + choices.size() + "개, aliases=" + aliases.size() + "개]";
    }
}
