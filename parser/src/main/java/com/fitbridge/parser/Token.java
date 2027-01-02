package com.fitbridge.parser;

import com.fitbridge.parser.Weight.Unit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 세트를 적은 부분을 나눈 조각. */
record Token(Type type, Label label, BigDecimal number, String text) {

    enum Type {
        NUMBER,
        TIMES,
        COMMA,
        SLASH,
        EQUALS,
        /** {@code →}, {@code >}처럼 다음 세트로 넘어가는 기호 */
        ARROW,
        PLUS,
        /** {@code 8-10회}의 범위일 수도, {@code 10-10-8}의 나열일 수도 있는 기호 */
        DASH,
        /** {@code 각 2회}, {@code 각 12kg} */
        EACH,
        /** {@code 10회씩} */
        PER,
        FAIL,
        SUCCESS,
        BODYWEIGHT,
        OPEN,
        CLOSE,
        UNKNOWN
    }

    /** 숫자의 역할. */
    enum Label {
        NONE,
        KG,
        LB,
        /** 단위는 없지만 중량인 숫자 */
        WEIGHT,
        REPS,
        SETS,
        SECONDS,
        /** 미터로 바꾼 거리 */
        DISTANCE;

        boolean isWeight() {
            return this == KG || this == LB || this == WEIGHT;
        }

        boolean isEffort() {
            return this == REPS || this == SECONDS || this == DISTANCE;
        }

        Unit unit() {
            return this == KG ? Unit.KG : this == LB ? Unit.LB : null;
        }
    }

    /** 바로 뒤의 숫자가 중량이라는 표시. 원문에는 없고 {@link Notation}이 넣는다 */
    static final char WEIGHT_MARK = '\uE014';

    /** 단위 뒤에 다른 글자가 붙으면(10회차, 2개월) 단위로 보지 않는다. */
    private static final Pattern PATTERN = Pattern.compile(
            "(?<number>\\d+(?:\\.\\d+)?)"
                    + "(?:\\s*(?<unit>kg|킬로그램|킬로미터|킬로|키로|km|미터|m|lbs?|파운드|회|개|번|reps?|세트|셋트|셋|sets?|라운드|rounds?|초|sec|분|min|시간)"
                    + "(?=$|[^a-z가-힣]|씩|실패|성공|각|x\\s*\\d))?"
                    + "|(?<fail>실패(?:함|했음|했다)?(?![가-힣]))"
                    + "|(?<success>(?:성공|완료)(?:함|했음|했다)?(?![가-힣]))"
                    + "|(?<each>각각?(?![가-힣]))"
                    + "|(?<per>씩)"
                    + "|(?<body>맨몸(?![가-힣]))"
                    + "|(?<times>[×✕✖*]|x(?![a-z가-힣]))"
                    + "|(?<angle>[\\uE000-\\uE009]+\\s*(?:도|°))"
                    + "|(?<word>[a-z가-힣]+|\\S)",
            Pattern.CASE_INSENSITIVE);

    static List<Token> split(String text) {
        List<Token> tokens = new ArrayList<>();
        String previousUnit = null;
        boolean addToPrevious = false;
        boolean weightNext = false;
        Matcher matcher = PATTERN.matcher(text);
        while (matcher.find()) {
            if (matcher.group("angle") != null) {
                continue;
            }
            if (matcher.group("number") == null) {
                addToPrevious = false;
                Token token = symbol(matcher);
                if (token.text.charAt(0) == WEIGHT_MARK) {
                    weightNext = true;
                    continue;
                }
                if (token.text.equals("@")) {
                    // 3x10 @60kg의 60은 중량이다. 60kg @10처럼 중량이 이미 있으면 횟수를 잇는 기호다.
                    weightNext = tokens.stream().noneMatch(earlier -> earlier.label.isWeight());
                    continue;
                }
                // 60kg - 10회처럼 단위가 있는 값 뒤의 줄표와 쌍점은 띄어쓰기로 본다. 8-10회 같은 범위는 해석하지 않는다.
                boolean separator = token.text.equals("-") || token.text.equals(":");
                if (!separator || tokens.isEmpty() || !tokens.getLast().isLabelled()) {
                    tokens.add(token);
                }
                continue;
            }
            Token token = number(matcher.group("number"), matcher.group("unit"));
            if (weightNext && token.label == Label.NONE && token.isNumber()) {
                token = token.as(Label.WEIGHT);
            }
            weightNext = false;
            if (addToPrevious && token.label == Label.SECONDS && !matcher.group("unit").equals(previousUnit)) {
                Token previous = tokens.removeLast();
                token = new Token(Type.NUMBER, Label.SECONDS, previous.number.add(token.number), previous.text + token.text);
            }
            tokens.add(token);
            // 1분 30초는 한 값이고, 1분 1분은 두 값이다.
            previousUnit = matcher.group("unit");
            addToPrevious = "분".equals(matcher.group("unit")) || "시간".equals(matcher.group("unit"));
        }
        return readTimesAsSets(tokens);
    }

    /** {@code 10회 3번}의 번은 세트 수다. {@code 10번 8번}처럼 번만 있으면 횟수다. */
    private static List<Token> readTimesAsSets(List<Token> tokens) {
        boolean hasReps = tokens.stream().anyMatch(token -> token.label == Label.REPS && !token.text.endsWith("번"));
        if (hasReps) {
            tokens.replaceAll(token -> token.label == Label.REPS && token.text.endsWith("번") ? token.as(Label.SETS) : token);
        }
        return tokens;
    }

    Token as(Label newLabel) {
        return new Token(type, newLabel, number, text);
    }

    /** @return 그 종류의 조각이 처음 나오는 위치. 없으면 -1 */
    static int indexOf(List<Token> tokens, Type type) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).type == type) {
                return i;
            }
        }
        return -1;
    }

    boolean isNumber() {
        return type == Type.NUMBER;
    }

    boolean isLabelled() {
        return isNumber() && label != Label.NONE;
    }

    private static Token number(String digits, String unit) {
        if (digits.length() > 1 && digits.startsWith("0") && !digits.startsWith("0.")) {
            return new Token(Type.UNKNOWN, Label.NONE, null, digits);
        }
        BigDecimal value = new BigDecimal(digits);
        if (unit == null) {
            return new Token(Type.NUMBER, Label.NONE, value, digits);
        }
        String text = digits + unit;
        return switch (unit.toLowerCase(Locale.ROOT)) {
            case "kg", "킬로그램", "킬로", "키로" -> new Token(Type.NUMBER, Label.KG, value, text);
            case "lb", "lbs", "파운드" -> new Token(Type.NUMBER, Label.LB, value, text);
            case "km", "킬로미터" -> new Token(Type.NUMBER, Label.DISTANCE, value.multiply(BigDecimal.valueOf(1000)), text);
            case "m", "미터" -> new Token(Type.NUMBER, Label.DISTANCE, value, text);
            case "세트", "셋트", "셋", "set", "sets", "라운드", "round", "rounds" -> new Token(Type.NUMBER, Label.SETS, value, text);
            case "초", "sec" -> new Token(Type.NUMBER, Label.SECONDS, value, text);
            case "분", "min" -> new Token(Type.NUMBER, Label.SECONDS, value.multiply(BigDecimal.valueOf(60)), text);
            case "시간" -> new Token(Type.NUMBER, Label.SECONDS, value.multiply(BigDecimal.valueOf(3600)), text);
            default -> new Token(Type.NUMBER, Label.REPS, value, text);
        };
    }

    private static Token symbol(Matcher matcher) {
        Type type;
        if (matcher.group("fail") != null) {
            type = Type.FAIL;
        } else if (matcher.group("success") != null) {
            type = Type.SUCCESS;
        } else if (matcher.group("each") != null) {
            type = Type.EACH;
        } else if (matcher.group("per") != null) {
            type = Type.PER;
        } else if (matcher.group("body") != null) {
            type = Type.BODYWEIGHT;
        } else if (matcher.group("times") != null) {
            type = Type.TIMES;
        } else {
            type = switch (matcher.group("word")) {
                case ",", "、" -> Type.COMMA;
                case "/" -> Type.SLASH;
                case "=" -> Type.EQUALS;
                case "→" -> Type.ARROW;
                case "+" -> Type.PLUS;
                case "-", "~" -> Type.DASH;
                case "(", "[" -> Type.OPEN;
                case ")", "]" -> Type.CLOSE;
                default -> Type.UNKNOWN;
            };
        }
        return new Token(type, Label.NONE, null, matcher.group());
    }
}
