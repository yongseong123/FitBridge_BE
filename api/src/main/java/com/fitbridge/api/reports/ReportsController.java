package com.fitbridge.api.reports;

import java.time.LocalDate;
import java.time.YearMonth;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.common.LoginUser;
import com.fitbridge.api.workouts.SavedSessions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Transactional(readOnly = true)
@Tag(name = "reports", description = "통계")
class ReportsController {

    private final SavedSessions sessions;

    ReportsController(SavedSessions sessions) {
        this.sessions = sessions;
    }

    @GetMapping(path = "/api/v1/reports/weekly", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getWeeklyReport", summary = "시작일부터 7일간의 통계. 기록이 없으면 0이다.")
    ReportResponse weekly(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @RequestParam LocalDate start) {
        return report(user, new DateRange(DateRange.requireSupported(start), start.plusDays(6)));
    }

    @GetMapping(path = "/api/v1/reports/monthly", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getMonthlyReport", summary = "그달 1일부터 말일까지의 통계. 기록이 없으면 0이다.")
    ReportResponse monthly(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user,
            @Parameter(schema = @Schema(type = "string", example = "2026-12")) @RequestParam YearMonth month) {
        return report(user, new DateRange(month.atDay(1), month.atEndOfMonth()));
    }

    private ReportResponse report(LoginUser user, DateRange range) {
        return ReportResponse.of(range, sessions.between(user.id(), range));
    }
}
