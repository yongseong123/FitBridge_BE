package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 객체를 로그나 예외 메시지에 그대로 넘겨도 메모 원문이 남지 않아야 한다. */
@DisplayName("메모 줄의 원문 보호")
class MemoLineTest {

    private static final String TEXT = "어깨가 조금 뻐근함";

    private final MemoLine line = new MemoLine(
            "memo-1",
            3, TEXT, LineKind.NOTE, Verdict.EXCLUDED, ReasonCode.NOTE, null, null, List.of());

    @Test
    @DisplayName("문자열로 바꾸면 원문을 빼고 줄 번호, 판정, 이유만 보여준다")
    void toStringHidesOriginalText() {
        assertThat(line.toString())
                .doesNotContain(TEXT)
                .contains("3", "EXCLUDED", "NOTE");
    }

    @Test
    @DisplayName("변환 결과 전체를 문자열로 바꿔도 줄의 원문이 나오지 않는다")
    void parsedMemoToStringHidesOriginalText() {
        assertThat(new ParsedMemo(List.of(), List.of(line), List.of()).toString()).doesNotContain(TEXT);
    }

    @Test
    @DisplayName("원문은 접근자로 그대로 읽을 수 있다")
    void keepsOriginalText() {
        assertThat(line.text()).isEqualTo(TEXT);
    }

    @Test
    @DisplayName("해석한 결과를 문자열로 바꿔도 종목 이름과 질문에 담긴 표기가 나오지 않는다")
    void resultToStringHidesMemo() {
        Memo memo = new Memo("memo-1", "2026-12-23\n비밀운동 60 10 3\n비밀운동 60kg 10회");
        ParsedMemo result = new WorkoutMemoParser().parse(memo, LocalDate.of(2026, 12, 29), Map.of());

        assertThat(result.questions()).isNotEmpty();
        assertThat(result.sessions()).isNotEmpty();
        assertThat(memo + result.toString()).doesNotContain("비밀운동", "60 10 3");
    }
}
