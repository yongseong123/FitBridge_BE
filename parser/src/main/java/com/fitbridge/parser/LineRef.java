package com.fitbridge.parser;

/**
 * 여러 메모 중 한 줄의 위치.
 *
 * @param memoId 메모 구분값
 * @param number 원문 줄 번호 (1부터 시작)
 */
public record LineRef(String memoId, int number) {
}
