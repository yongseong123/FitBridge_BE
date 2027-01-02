package com.fitbridge.api.imports;

import java.util.UUID;

import com.fitbridge.api.common.CurrentUser;
import com.fitbridge.api.common.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 저장한 기록을 바꾸는 주소. 되돌릴 수 있도록 가져오기 이력에 남기므로 이 패키지에 둔다. */
@RestController
@Tag(name = "workouts")
class SessionEditController {

    private final SessionEditor editor;

    SessionEditController(SessionEditor editor) {
        this.editor = editor;
    }

    @PostMapping(path = "/api/v1/workouts/{id}/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "previewWorkoutEdit", summary = "기록을 고치면 합계가 어떻게 달라지는지 알려준다. 아무것도 저장하지 않는다.")
    EditPreview preview(@CurrentUser LoginUser user, @PathVariable long id, @Valid @RequestBody EditRequest request) {
        return editor.preview(user.id(), id, request);
    }

    @PutMapping("/api/v1/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "updateWorkout", summary = "기록의 세트를 직접 고친다. 보내지 않은 종목은 지운다.")
    void update(@CurrentUser LoginUser user, @PathVariable long id, @RequestParam UUID requestId,
            @Valid @RequestBody EditRequest request) {
        editor.edit(user.id(), id, requestId, request);
    }

    @DeleteMapping("/api/v1/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteWorkout", summary = "기록을 지운다. 이력에서 되돌릴 수 있다.")
    void delete(@CurrentUser LoginUser user, @PathVariable long id, @RequestParam UUID requestId,
            @RequestParam int expectedVersion) {
        editor.delete(user.id(), id, requestId, expectedVersion);
    }
}
