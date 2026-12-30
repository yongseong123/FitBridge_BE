package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 종목 사전의 부위 */
class ExerciseNamesTest {

    @ParameterizedTest
    @CsvSource({"벤치프레스,CHEST", "벤 치,CHEST", "데드리프트,BACK", "루마니안 데드리프트,LEGS", "OHP,SHOULDERS",
            "바벨컬,ARMS", "플랭크,CORE", "러닝,CARDIO"})
    @DisplayName("표준 이름과 다른 이름 모두 주로 쓰는 부위를 찾는다")
    void findsBodyPart(String name, BodyPart expected) {
        assertThat(ExerciseNames.bodyPart(name)).isEqualTo(expected);
    }

    @Test
    @DisplayName("사전에 없는 종목은 부위를 짐작하지 않는다")
    void doesNotGuess() {
        assertThat(ExerciseNames.bodyPart("힙 어덕션")).isNull();
        assertThat(ExerciseNames.bodyPart("컬")).isNull();
    }
}
