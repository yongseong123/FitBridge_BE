package com.fitbridge.api.common;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** 모든 오류를 RFC 9457 형식과 {@code code}로 응답한다. 거절된 입력값은 응답과 로그에 넣지 않는다. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    ResponseEntity<Object> handle(ApiException ex) {
        return ResponseEntity.status(ex.status()).body(problem(ex.status(), ex.code(), ex.getMessage()));
    }

    /** DB가 꺼졌거나 다시 켜지는 동안이다. 켜지면 저절로 이어지므로 서버 오류와 구분해 알린다. */
    @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class,
            RecoverableDataAccessException.class})
    ResponseEntity<Object> handleUnavailable(Exception ex) {
        log.warn("DB에 연결하지 못했습니다: {}", ex.getClass().getSimpleName());
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).header(HttpHeaders.RETRY_AFTER, "5")
                .body(problem(status, "TEMPORARILY_UNAVAILABLE", "잠시 연결이 원활하지 않습니다. 조금 뒤 다시 시도해 주세요."));
    }

    @ExceptionHandler
    ResponseEntity<Object> handle(Exception ex) {
        log.error("처리하지 못한 오류", withoutMessage(ex));
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(problem(status, "INTERNAL_ERROR", "잠시 후 다시 시도해 주세요."));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = problem(status, "VALIDATION_FAILED", "입력값을 확인해 주세요.");
        List<FieldMessage> errors = ex.getFieldErrors().stream()
                .map(error -> new FieldMessage(error.getField(), error.getDefaultMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return new ResponseEntity<>(problem, headers, status);
    }

    /** Spring이 만든 오류. 설명에 입력값이 들어갈 수 있어 그대로 쓰지 않는다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = switch (status.value()) {
            case 400 -> problem(status, "MALFORMED_REQUEST", "요청 형식이 올바르지 않습니다.");
            case 404 -> problem(status, "NOT_FOUND", "찾을 수 없습니다.");
            default -> problem(status, HttpStatus.valueOf(status.value()).name(), "처리할 수 없는 요청입니다.");
        };
        return new ResponseEntity<>(problem, headers, status);
    }

    private static ProblemDetail problem(HttpStatusCode status, String code, String title) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return problem;
    }

    /** 예외 메시지에는 해석하던 값이 들어 있을 수 있어 종류와 위치만 남긴다. */
    private static Throwable withoutMessage(Throwable ex) {
        Throwable cause = ex.getCause() == null ? null : withoutMessage(ex.getCause());
        Throwable safe = new Throwable(ex.getClass().getName(), cause);
        safe.setStackTrace(ex.getStackTrace());
        return safe;
    }

    private record FieldMessage(String field, String message) {
    }
}
