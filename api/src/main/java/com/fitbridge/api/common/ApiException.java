package com.fitbridge.api.common;

import org.springframework.http.HttpStatus;

/** 정해진 코드로 응답할 오류. 사용자가 보낸 값을 메시지에 넣지 않는다. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    HttpStatus status() {
        return status;
    }

    String code() {
        return code;
    }
}
