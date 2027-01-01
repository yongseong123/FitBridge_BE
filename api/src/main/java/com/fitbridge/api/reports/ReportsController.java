package com.fitbridge.api.reports;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import com.fitbridge.api.common.CurrentUser;
import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.common.LoginUser;
import com.fitbridge.api.rules.Rules;
import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.SavedSessions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Transactional(readOnly = true)
@Tag(name = "reports", description = "통계")
class ReportsController {

    private static final int TREND_WEEKS = 8;
    private static final int TREND_MONTHS = 6;

    private final SavedSessions sessions;
    private final Rules rules;

    ReportsController(SavedSessions sessions, Rules rules) {
        this.sessions = sessions;
        this.rules = rules;
    }

    @GetMapping(path = "/api/v1/reports/weekly", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getWeeklyReport", summary = "시작일부터 7일간의 통계와 최근 8주의 추이. 기록이 없으면 0이다.")
    ReportResponse weekly(@CurrentUser LoginUser user, @RequestParam LocalDate start) {
        DateRange week = new DateRange(DateRange.requireSupported(start), start.plusDays(6));
        return report(user, trend(week, TREND_WEEKS, start::minusWeeks), false);
    }

    @GetMapping(path = "/api/v1/reports/monthly", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getMonthlyReport", summary = "그달 1일부터 말일까지의 통계와 최근 6개월의 추이. 기록이 없으면 0이다.")
    ReportResponse monthly(@CurrentUser LoginUser user,
            @Parameter(schema = @Schema(type = "string", example = "2026-12")) @RequestParam YearMonth month) {
        DateRange days = new DateRange(month.atDay(1), month.atEndOfMonth());
        return report(user, trend(days, TREND_MONTHS, days.start()::minusMonths), true);
    }

    /**
     * 통계를 낼 기간과 견줄 앞의 기간들. 다룰 수 없는 날짜부터는 넣지 않는다.
     *
     * @param before 몇 번째 앞의 기간인지 받아 그 기간의 첫날을 돌려준다. 기간은 빈틈없이 이어져야 한다
     */
    private static List<DateRange> trend(DateRange current, int count, IntFunction<LocalDate> before) {
        List<DateRange> periods = new ArrayList<>(List.of(current));
        for (int i = 1; i < count && DateRange.isSupported(before.apply(i)); i++) {
            periods.addFirst(new DateRange(before.apply(i), periods.getFirst().start().minusDays(1)));
        }
        return periods;
    }

    private ReportResponse report(LoginUser user, List<DateRange> periods, boolean monthly) {
        DateRange all = new DateRange(periods.getFirst().start(), periods.getLast().end());
        return ReportResponse.of(periods,
                sessions.between(user.id(), all).stream().map(SavedSession::toWorkoutSession).toList(),
                rules.load(user.id()), monthly);
    }
}
