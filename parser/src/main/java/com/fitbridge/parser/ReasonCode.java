package com.fitbridge.parser;

/** 줄이 {@link Verdict#READY}가 아닌 이유. 질문이 있는 줄은 질문 종류와 같은 이름을 쓴다. */
public enum ReasonCode {
    NUMBER_ORDER("숫자의 순서를 확인해야 합니다."),
    SLASH_MEANING("숫자가 세트별 횟수인지 확인해야 합니다."),
    TRAILING_WEIGHT("마지막 줄의 중량을 앞의 세트에 적용할지 확인해야 합니다."),
    REST_OUTCOME("실패 표시가 없는 시도의 결과를 확인해야 합니다."),
    COUNT_MISMATCH("적힌 합계와 실제 기록이 다릅니다."),
    MISSING_YEAR("날짜의 연도를 확인해야 합니다."),
    DATE_ORDER("날짜의 순서를 확인해야 합니다."),
    MISSING_MONTH("몇 월의 날짜인지 확인해야 합니다."),
    SET_NUMBER("몇 번째 세트인지, 세트 수인지 확인해야 합니다."),
    LAST_SET("앞에 적은 세트에 들어 있는지 확인해야 합니다."),
    NEW_EXERCISE("새 종목인지 확인해야 합니다."),
    TIME_FORMAT("시간을 읽는 방법을 확인해야 합니다."),
    SAME_DAY_SESSION("같은 날짜가 두 번 나옵니다."),

    PLAN("앞으로의 계획은 운동 기록에 넣지 않습니다."),
    TOTAL("합계는 기록을 검증하는 데만 씁니다."),
    REST("휴식 시간은 운동 기록에 넣지 않습니다."),
    NOTE("운동 기록이 아닌 문장입니다."),
    EXCLUDED_BY_USER("기록하지 않기로 선택했습니다."),

    UNKNOWN_NOTATION("아직 지원하지 않는 표기입니다."),
    UNSUPPORTED_DATE("지원하지 않는 날짜 표기입니다. 2026-12-21처럼 적어 주세요."),
    REPS_RANGE("실제로 한 횟수를 알 수 없습니다. 한 횟수로 고쳐 주세요."),
    SETS_MISSING("종목 이름만 있고 세트가 없습니다."),
    REPS_MISSING("중량이나 세트 수만 있고 횟수가 없습니다."),
    NO_DATE("어느 날짜의 기록인지 알 수 없습니다."),
    NO_EXERCISE("어느 종목의 기록인지 알 수 없습니다."),
    VALUE_OUT_OF_RANGE("값이 허용 범위를 벗어났습니다."),
    LINE_TOO_LONG("줄이 너무 깁니다.");

    private final String message;

    ReasonCode(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
