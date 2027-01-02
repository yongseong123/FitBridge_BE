package com.fitbridge.parser;

import java.util.regex.Pattern;

/** 뜻이 같은 여러 표기를 한 가지로 바꾼다. 숫자는 바꾸지 않는다. */
final class Notation {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;

    /** {@code 60kg로 10회}, {@code 60kg에서} */
    private static final Pattern PARTICLE_AFTER_UNIT = Pattern.compile(
            "(\\d\\s*(?:kg|lbs?|킬로그램|킬로|키로|파운드))\\s?(?:으로|로|에서|에|짜리)(?![가-힣])", FLAGS);
    /** {@code 30lbs 놓고 12개}, {@code 10kg 메달고} */
    private static final Pattern VERB_AFTER_UNIT = Pattern.compile("(\\d\\s*(?:kg|lbs?|킬로그램|킬로|키로|파운드))\\s?(?:으로|로|를|을)?\\s*(?:놓고|들고|걸고|달고|[메매]달고|메고|끼고|끼우고)(?![가-힣])", FLAGS);
    /** {@code 60에 10개} */
    private static final Pattern PARTICLE_AFTER_NUMBER = Pattern.compile("(\\d)(?:으로|로|에서|에)\\s*(?=\\d+\\s*(?:회|개|번))");
    private static final Pattern SETS_OF = Pattern.compile("(\\d\\s*sets?)\\s+of\\s+(\\d+)(?!\\d)(?:\\s*reps?)?", FLAGS);
    private static final Pattern SHORT_KG = Pattern.compile("(\\d)\\s?k(?![a-z가-힣])", FLAGS);
    private static final Pattern SHORT_KM = Pattern.compile("(\\d)\\s?(?:k|킬로|키로)(?![a-z가-힣])", FLAGS);
    private static final Pattern SHORT_REPS_SETS = Pattern.compile("(\\d)\\s?r\\s*[,/x×*]?\\s*(\\d+)\\s?s(?![a-z가-힣])", FLAGS);
    private static final Pattern SHORT_REPS = Pattern.compile("(\\d)(?:r|\\sr(?!\\d))(?![a-z가-힣])", FLAGS);
    private static final Pattern SHORT_SECONDS = Pattern.compile("(\\d{2})s(?![a-z가-힣])", FLAGS);
    /** {@code 62,5kg}. {@code 60,5kg}은 중량 두 개일 수 있어 원판으로 만들 수 있는 2.5와 7.5만 소수로 읽는다 */
    private static final Pattern DECIMAL_COMMA = Pattern.compile("(?<![\\d,.])(\\d{0,2}[27]),5(?=\\s?(?:kg|lbs?|킬로|키로)(?![a-z가-힣]))", FLAGS);
    /** {@code 5+회}는 {@code 5회+}와 같은 뜻이다 */
    private static final Pattern OPEN_ENDED = Pattern.compile("(\\d)\\s*\\+\\s*(회|개|번|reps?)(?![a-z가-힣])", FLAGS);
    private static final Pattern POUND_MARK = Pattern.compile("(\\d)\\s?#(?!\\d)");
    private static final Pattern SHORT_FAIL = Pattern.compile("(\\d+)\\s?f(?![a-z가-힣])", FLAGS);
    /** {@code 1'30"} */
    private static final Pattern QUOTED_TIME = Pattern.compile("(\\d{1,3})\\s?['′]\\s?(\\d{1,2})\\s?(?:[\"″]|'')?(?!\\d)");
    /** {@code 60kg 10.10.8} */
    private static final Pattern DOTTED_LIST = Pattern.compile("(?<![\\d.])(\\d{1,3})((?:\\.\\d{1,3}){2,})(?![\\d.])");
    private static final Pattern BODYWEIGHT = Pattern.compile("(?<![a-z가-힣])(?:bw|bodyweight|자중)(?![a-z가-힣])", FLAGS);
    /** {@code 맨몸 x 10}의 10은 횟수다 */
    private static final Pattern BODYWEIGHT_REPS = Pattern.compile("^(\\D*맨몸)\\s*[x×*]\\s*(\\d+)(?![\\d.]|\\s*[가-힣a-wyz]|.*\\d\\s*(?:회|개|번|reps?))", FLAGS);
    /** {@code 맨몸: 10회}, {@code 맨몸 - 10회} */
    private static final Pattern BODYWEIGHT_SEPARATOR = Pattern.compile("맨몸\\s*[:/,-]\\s*(?=[\\dx×*])", FLAGS);
    private static final Pattern ARROW = Pattern.compile("[-=]+>|(?<=[^<])>+");
    /** 띄어쓰기 대신 쓴 기호 */
    private static final Pattern LOOSE_SEPARATOR = Pattern.compile("(?<=[\\d가-힣a-z)])\\s*[;·&|]\\s*(?=[\\d(])", FLAGS);
    /** {@code 60kg*12개*x3}처럼 겹쳐 적은 곱셈 기호. {@code 10**3}은 강조 기호가 깨진 것일 수 있어 그대로 둔다 */
    private static final Pattern REPEATED_TIMES = Pattern.compile("(?:\\*\\s*[x×]|[x×]\\s*[x×*])(?=\\s*\\d)", FLAGS);
    private static final String WEIGHT_UNIT = "(?:kg|lbs?|킬로|키로)";
    private static final String SET_UNIT = "\\s*(?:세트|셋트|셋|sets?)";
    /** {@code 5 by 5} */
    private static final Pattern BY = Pattern.compile("(\\d)\\s+by\\s+(?=\\d)", FLAGS);
    /** {@code 60kg 12=3set}. 중량과 횟수를 하나씩만 적었으면 등호 뒤는 합계가 아니라 세트 수다 */
    private static final Pattern EQUALS_SETS = Pattern.compile(
            "(\\d\\s*" + WEIGHT_UNIT + "\\s*[x×*]?\\s*\\d+\\s*(?:회|개|번|reps?)?)\\s*=\\s*(?=\\d+" + SET_UNIT + "\\s*$)", FLAGS);
    /** {@code 60kg=12 3set} */
    private static final Pattern WEIGHT_EQUALS = Pattern.compile(
            "(\\d\\s*" + WEIGHT_UNIT + ")\\s*=\\s*(?=\\d+\\s*(?:회|개|번|reps?)?\\s*[x×*]?\\s*\\d+" + SET_UNIT + "\\s*$)", FLAGS);
    /** {@code 60kg 12-3set}. {@code 3-5세트}처럼 뒤가 크면 세트 수의 범위일 수 있다 */
    private static final Pattern REPS_DASH_SETS = Pattern.compile(
            "(\\d\\s*" + WEIGHT_UNIT + "[\\s:x×*-]*)(\\d{1,3})\\s*-\\s*(\\d{1,2})(?=" + SET_UNIT + "\\s*$)", FLAGS);
    /** {@code 60kg 5회 3세트 총 15개} */
    private static final Pattern TOTAL_TAIL = Pattern.compile("(\\d" + SET_UNIT + ")\\s*,?\\s*총\\s*(?=\\d+\\s*(?:회|개|번|reps?)\\s*$)", FLAGS);
    /** {@code 60-15*3}의 60은 중량이다. 15와 3의 순서는 묻는다 */
    private static final Pattern WEIGHT_DASH = Pattern.compile("(?<![\\d.-])(\\d{1,3}(?:\\.\\d+)?)-(?=\\d{1,3}\\s*[x×*]\\s*\\d)", FLAGS);
    private static final Pattern UNDERSCORE = Pattern.compile("_(?=\\d)");

    private Notation() {
    }

    /** @param distance 거리로 기록하는 유산소 종목의 줄인지. {@code 10k}와 {@code 5키로}가 중량이 아니라 거리다 */
    static String unify(String text, boolean distance) {
        String result = UNDERSCORE.matcher(text).find() ? text.replace('_', ' ') : text;
        result = REPEATED_TIMES.matcher(result).replaceAll("x");
        result = (distance ? SHORT_KM : SHORT_KG).matcher(result).replaceAll(distance ? "$1km" : "$1kg");
        result = DECIMAL_COMMA.matcher(result).replaceAll("$1.5");
        result = OPEN_ENDED.matcher(result).replaceAll("$1$2+");
        result = SHORT_REPS_SETS.matcher(result).replaceAll("$1rep $2set");
        result = SHORT_REPS.matcher(result).replaceAll("$1rep");
        result = SHORT_SECONDS.matcher(result).replaceAll("$1초");
        result = POUND_MARK.matcher(result).replaceAll("$1lb");
        result = SHORT_FAIL.matcher(result).replaceAll("$1회 실패");
        result = QUOTED_TIME.matcher(result).replaceAll("$1분 $2초");
        // 긴 줄에서는 규칙 하나를 찾아보는 데도 시간이 걸린다. 꼭 있어야 하는 글자가 없으면 찾지 않는다.
        if (result.indexOf('고') >= 0) {
            result = VERB_AFTER_UNIT.matcher(result).replaceAll("$1 ");
        }
        result = BY.matcher(result).replaceAll("$1x");
        if (result.indexOf('=') >= 0) {
            result = EQUALS_SETS.matcher(result).replaceAll("$1 ");
            result = WEIGHT_EQUALS.matcher(result).replaceAll("$1 ");
        }
        if (result.indexOf('-') >= 0) {
            result = REPS_DASH_SETS.matcher(result).replaceAll(match ->
                    Integer.parseInt(match.group(2)) > Integer.parseInt(match.group(3)) ? "$1$2회 $3" : "$0");
        }
        if (result.indexOf('총') >= 0) {
            result = TOTAL_TAIL.matcher(result).replaceAll("$1 = ");
        }
        if (result.indexOf('-') >= 0) {
            result = WEIGHT_DASH.matcher(result).replaceAll(Token.WEIGHT_MARK + "$1 ");
        }
        result = PARTICLE_AFTER_UNIT.matcher(result).replaceAll("$1 ");
        result = PARTICLE_AFTER_NUMBER.matcher(result).replaceAll("$1 ");
        result = SETS_OF.matcher(result).replaceAll("$1 $2회");
        result = BODYWEIGHT.matcher(result).replaceAll("맨몸");
        result = BODYWEIGHT_SEPARATOR.matcher(result).replaceAll("맨몸 ");
        result = BODYWEIGHT_REPS.matcher(result).replaceAll("$1 $2회");
        result = DOTTED_LIST.matcher(result).replaceAll(match -> match.group().replace('.', '/'));
        result = ARROW.matcher(result).replaceAll(" → ");
        return LOOSE_SEPARATOR.matcher(result).replaceAll(", ");
    }
}
