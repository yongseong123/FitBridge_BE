package com.fitbridge.parser;

/**
 * 원문 한 줄과 그 판정.
 *
 * @param number  원문 줄 번호 (1부터 시작)
 * @param text    수정하지 않은 원문
 * @param verdict 판정
 * @param reason  판정 이유. {@link Verdict#READY}이면 빈 문자열일 수 있다. 원문을 옮겨 적지 않는다
 */
public record MemoLine(int number, String text, Verdict verdict, String reason) {

    /** 로그나 예외 메시지에 메모가 남지 않도록 원문을 뺀다. */
    @Override
    public String toString() {
        return "MemoLine[number=" + number + ", text=(생략), verdict=" + verdict + ", reason=" + reason + "]";
    }
}
