package com.fitbridge.api.common;

/** 접근 토큰으로 확인한 사용자. 사용자 데이터는 항상 이 번호를 조건으로 조회한다. */
public record LoginUser(long id) {
}
