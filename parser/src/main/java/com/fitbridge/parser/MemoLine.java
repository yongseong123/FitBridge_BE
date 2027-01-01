package com.fitbridge.parser;

import java.time.LocalDate;
import java.util.List;

/**
 * 원문 한 줄과 그 판정.
 *
 * @param memoId      메모 구분값
 * @param number      원문 줄 번호 (1부터 시작)
 * @param text        수정하지 않은 원문
 * @param kind        줄의 종류
 * @param verdict     판정
 * @param reason      판정 이유. {@link Verdict#READY}이면 {@code null}
 * @param questionKey 답해야 할 질문. {@link Verdict#REVIEW}가 아니면 {@code null}
 * @param date        이 줄이 속한 날짜. 알 수 없으면 {@code null}
 * @param leftOut     기록하지 않고 떼어 낸 말. {@code RPE 8}, {@code (힘들었음)}
 */
public record MemoLine(
        String memoId,
        int number,
        String text,
        LineKind kind,
        Verdict verdict,
        ReasonCode reason,
        String questionKey,
        LocalDate date,
        List<String> leftOut) {

    public MemoLine {
        leftOut = List.copyOf(leftOut);
    }

    /** 로그나 예외 메시지에 메모가 남지 않도록 원문을 뺀다. */
    @Override
    public String toString() {
        return "MemoLine[memoId=" + memoId + ", number=" + number + ", text=(생략), kind=" + kind + ", verdict=" + verdict
                + ", reason=" + reason + "]";
    }
}
