package com.fitbridge.parser;

import java.math.BigDecimal;

/** 메모에 적힌 중량. 환산하지 않고 원래 값과 단위를 그대로 보존한다. */
public record Weight(BigDecimal value, Unit unit) {

    public enum Unit {
        KG,
        LB
    }
}
