package com.fitbridge.api.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLTransientConnectionException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;

class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    @DisplayName("DB에 연결하지 못하면 서버 오류가 아니라 잠시 뒤 다시 시도하라는 503으로 응답한다")
    void answersUnavailableWhenDatabaseIsDown() {
        SQLTransientConnectionException cause = new SQLTransientConnectionException("jdbc:mysql://secret-host");

        for (Exception ex : new Exception[] {
                new CannotCreateTransactionException("연결 실패", cause), new DataAccessResourceFailureException("연결 실패", cause),
                new RecoverableDataAccessException("연결 끊김", cause)}) {
            ResponseEntity<Object> response = handler.handleUnavailable(ex);
            assertThat(response.getStatusCode().value()).isEqualTo(503);
            assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("5");
            assertThat(((ProblemDetail) response.getBody()).getProperties()).containsEntry("code", "TEMPORARILY_UNAVAILABLE");
            assertThat(response.getBody().toString()).doesNotContain("secret-host");
        }
    }
}
