package com.fitbridge.api.imports;

import java.util.HashMap;
import java.util.Map;

import com.fitbridge.api.common.ApiException;
import com.fitbridge.parser.Memo;
import com.fitbridge.parser.TooManySetsException;
import com.fitbridge.parser.WorkoutMemoParser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "imports", description = "메모 가져오기")
class PreviewController {

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    @PostMapping(path = "/api/v1/imports/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "previewImport", summary = "메모를 해석해 결과와 질문을 돌려준다. 아무것도 저장하지 않는다.")
    PreviewResponse preview(@Valid @RequestBody PreviewRequest request) {
        Map<String, String> answers = new HashMap<>();
        request.answers().forEach(answer -> answers.put(answer.questionKey(), answer.choice()));
        PreviewRequest.Document document = request.documents().getFirst();
        try {
            return PreviewResponse.of(document.documentId(), parser.parse(
                    new Memo(document.documentId(), document.content()), request.referenceDate(), answers));
        } catch (TooManySetsException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_SETS", e.getMessage());
        }
    }
}
