package com.fitbridge.parser;

import java.math.BigDecimal;

/**
 * 메모에 적힌 중량. 환산하지 않고 원래 값과 단위를 그대로 보존한다.
 *
 * <p>한 손 중량({@code 각 12kg})도 적힌 값 그대로 다루고 두 배로 계산하지 않는다.
 */
public record Weight(BigDecimal value, Unit unit) {

    private static final BigDecimal KG_PER_LB = new BigDecimal("0.45359237");

    /** 합계를 내거나 단위가 다른 중량을 견줄 때만 쓰는 환산값. 반올림하지 않는다. */
    public BigDecimal inKg() {
        return unit == Unit.LB ? value.multiply(KG_PER_LB) : value;
    }

    public enum Unit {
        KG,
        LB
    }
}
