package com.fitbridge.parser;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 운동 메모를 운동 기록으로 변환한다. */
public final class WorkoutMemoParser {

    /** 해석 규칙의 버전. 같은 메모의 결과가 달라지는 변경이면 올린다. */
    public static final String VERSION = "0.3.0";

    /** 한 번에 해석하는 메모 전체에서 펼칠 수 있는 세트 수 */
    public static final int MAX_SETS = 5000;

    /**
     * 모호한 표기는 확정하지 않고 질문으로 돌려준다. 같은 입력과 같은 답이면 결과도 같다.
     *
     * @param memos         해석할 메모. 구분값이 서로 달라야 한다
     * @param referenceDate 사용자의 오늘 날짜. 연도의 선택지를 만드는 데만 쓴다
     * @param answers       질문 키별로 고른 선택지. 이 메모에 해당하지 않는 답은 무시한다
     * @param rules         사용자가 저장한 규칙
     * @throws TooManySetsException 펼친 세트가 {@link #MAX_SETS}개를 넘을 때
     */
    public ParsedMemo parse(
            List<Memo> memos, LocalDate referenceDate, Map<String, String> answers, UserRules rules) {
        return MemoReader.read(memos, referenceDate, answers, rules);
    }

    /** 저장한 규칙 없이 메모 하나를 해석한다. */
    public ParsedMemo parse(Memo memo, LocalDate referenceDate, Map<String, String> answers) {
        return parse(List.of(memo), referenceDate, answers, UserRules.NONE);
    }
}
