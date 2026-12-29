package com.fitbridge.parser;

/** 펼친 세트가 {@link WorkoutMemoParser#MAX_SETS}개를 넘는 메모. */
public class TooManySetsException extends RuntimeException {

    public TooManySetsException() {
        super("세트가 " + WorkoutMemoParser.MAX_SETS + "개를 넘습니다.");
    }
}
