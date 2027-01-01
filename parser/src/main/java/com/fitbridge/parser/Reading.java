package com.fitbridge.parser;

import com.fitbridge.parser.Weight.Unit;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 한 줄에서 세트를 적은 부분을 읽은 결과. 앞뒤 줄을 보기 전이라 중량이 비어 있을 수 있다. */
sealed interface Reading {

    record Sets(List<SetValue> values) implements Reading {
    }

    /** 횟수 없이 중량이나 세트 수만 적은 줄. 다음 줄들의 제목일 수 있다. */
    record Heading(WrittenWeight weight, Integer declaredSets) implements Reading {
    }

    /**
     * 확인이 필요한 표기.
     *
     * @param sample  질문에 보여줄 표기
     * @param scope   답을 적용할 범위
     * @param shape   표기의 형태. 형태가 같으면 선택지도 같다. 줄마다 묻는 질문이면 {@code null}
     * @param options 선택지별 해석 결과
     */
    record Ambiguous(
            QuestionType type, String sample, Scope scope, String shape, Map<Question.Choice, Reading> options)
            implements Reading {

        enum Scope {
            LINE,
            /** 이어서 적은 같은 종목에서 형태가 같은 줄 */
            EXERCISE,
            /** 메모 전체에서 형태가 같은 줄 */
            SHAPE
        }
    }

    record Unreadable(ReasonCode reason) implements Reading {
    }

    /**
     * 세트 하나의 값.
     *
     * @param weight     이 세트에 쓸 중량. 줄에 없으면 {@code null}
     * @param inherited  같은 줄의 앞 세트에서 이어받은 중량인지
     * @param bodyweight 맨몸이라고 적혀 있어 앞의 중량을 이어받지 않음
     */
    record SetValue(
            WrittenWeight weight, boolean inherited, boolean bodyweight, Integer reps, Integer seconds, Integer meters,
            SetOutcome outcome) {

        /** 중량이 없으면 같은 줄의 앞 세트에서 이어받는다. */
        SetValue inheriting(WrittenWeight earlier) {
            return weight != null || bodyweight || earlier == null
                    ? this : new SetValue(earlier, true, false, reps, seconds, meters, outcome);
        }
    }

    /** 적힌 중량. 단위가 없으면 {@code unit}이 {@code null}이다. */
    record WrittenWeight(BigDecimal value, Unit unit) {
    }
}
