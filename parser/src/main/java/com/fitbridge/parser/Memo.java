package com.fitbridge.parser;

/**
 * 해석할 메모 한 개.
 *
 * @param id      질문과 기록의 키를 만드는 구분값
 * @param content 메모 원문
 */
public record Memo(String id, String content) {

    /** 로그나 예외 메시지에 메모가 남지 않도록 원문을 뺀다. */
    @Override
    public String toString() {
        return "Memo[id=" + id + ", content=(생략)]";
    }
}
