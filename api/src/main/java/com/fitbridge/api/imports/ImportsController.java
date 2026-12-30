package com.fitbridge.api.imports;

import java.util.Optional;

import com.fitbridge.api.common.LoginUser;
import com.fitbridge.api.imports.ImportService.CommitResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "imports", description = "메모 가져오기")
class ImportsController {

    private final ImportService imports;

    ImportsController(ImportService imports) {
        this.imports = imports;
    }

    @PostMapping(path = "/api/v1/imports/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "previewImport",
            summary = "메모를 해석해 결과와 질문을 돌려준다. 로그인했으면 저장된 규칙을 적용하고 기록과 비교한다. 아무것도 저장하지 않는다.")
    PreviewResponse preview(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody PreviewRequest request) {
        return imports.preview(Optional.ofNullable(user).map(LoginUser::id), request);
    }

    @PostMapping(path = "/api/v1/imports/commit", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "commitImport", summary = "확인한 기록을 다시 해석하고 검증해 저장한다. 하나라도 실패하면 저장하지 않는다.")
    @ApiResponse(responseCode = "201", description = "저장함",
            content = @Content(schema = @Schema(implementation = CommitResponse.class)))
    @ApiResponse(responseCode = "200", description = "이미 처리한 요청이라 앞의 결과를 돌려줌",
            content = @Content(schema = @Schema(implementation = CommitResponse.class)))
    ResponseEntity<CommitResponse> commit(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody CommitRequest request) {
        CommitResult result = imports.commit(user.id(), request);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(result.response());
    }

    @GetMapping(path = "/api/v1/imports", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getImports", summary = "최근 가져오기 50건")
    ImportsResponse list(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user) {
        return imports.latest(user.id());
    }

    @GetMapping(path = "/api/v1/imports/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getImport", summary = "가져오기의 변경과 취소할 수 있는지")
    ImportResponse find(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @PathVariable long id) {
        return imports.find(user.id(), id);
    }

    @DeleteMapping("/api/v1/imports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "undoImport", summary = "가져오기를 취소해 기록을 이전으로 되돌린다.")
    void undo(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @PathVariable long id) {
        imports.undo(user.id(), id);
    }
}
