package com.fitbridge.api.rules;

import java.util.List;

import com.fitbridge.api.common.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "rules", description = "개인 규칙과 종목 별칭")
class RulesController {

    private final Rules rules;

    RulesController(Rules rules) {
        this.rules = rules;
    }

    @GetMapping(path = "/api/v1/rules", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getRules", summary = "개인 규칙 목록")
    RulesResponse list(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user) {
        return new RulesResponse(rules.load(user.id()).rules());
    }

    @PostMapping(path = "/api/v1/rules", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "addRule", summary = "개인 규칙을 추가한다. 다음 미리보기부터 적용한다.")
    Rule add(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @Valid @RequestBody RuleRequest request) {
        return rules.add(user.id(), request.ruleType(), request.scopeKey(), request.choice());
    }

    @PutMapping(path = "/api/v1/rules/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateRule", summary = "규칙의 선택을 바꾼다. 이미 저장한 기록은 바뀌지 않는다.")
    Rule update(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @PathVariable long id,
            @Valid @RequestBody RuleUpdateRequest request) {
        return rules.update(user.id(), id, request.choice(), request.version());
    }

    @DeleteMapping("/api/v1/rules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteRule", summary = "규칙을 지운다.")
    void delete(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user, @PathVariable long id) {
        rules.delete(user.id(), id);
    }

    record RulesResponse(List<Rule> rules) {
    }

    record RuleRequest(
            @NotNull(message = "규칙의 종류가 필요합니다.") RuleType ruleType,
            @NotNull(message = "적용할 표기가 필요합니다.") String scopeKey,
            @NotNull(message = "선택지 값이 필요합니다.") String choice) {
    }

    record RuleUpdateRequest(
            @NotNull(message = "선택지 값이 필요합니다.") String choice,
            @NotNull(message = "불러온 규칙의 버전이 필요합니다.") Integer version) {
    }
}
