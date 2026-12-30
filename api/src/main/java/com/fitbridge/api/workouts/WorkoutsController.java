package com.fitbridge.api.workouts;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.common.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Transactional(readOnly = true)
@Tag(name = "workouts", description = "저장한 운동 기록")
class WorkoutsController {

    private static final String CSV = "text/csv;charset=UTF-8";

    private final SavedSessions sessions;

    WorkoutsController(SavedSessions sessions) {
        this.sessions = sessions;
    }

    @GetMapping(path = "/api/v1/workouts", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getWorkouts", summary = "기간 안의 기록을 종목과 세트까지 조회한다. 최대 366일이다.")
    WorkoutsResponse workouts(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user,
            @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return WorkoutsResponse.of(sessions.between(user.id(), new DateRange(from, to)));
    }

    @GetMapping(path = "/api/v1/workouts/export", produces = CSV)
    @Operation(operationId = "exportWorkouts", summary = "기간 안의 기록을 CSV로 받는다. 최대 366일이다.")
    @ApiResponse(responseCode = "200", description = "CSV 파일",
            content = @Content(mediaType = CSV, schema = @Schema(type = "string")))
    ResponseEntity<byte[]> export(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user,
            @RequestParam LocalDate from, @RequestParam LocalDate to) {
        String csv = WorkoutCsv.write(sessions.between(user.id(), new DateRange(from, to)));
        ContentDisposition file = ContentDisposition.attachment()
                .filename("fitbridge_" + from + "_" + to + ".csv").build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(CSV))
                .header(HttpHeaders.CONTENT_DISPOSITION, file.toString())
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
