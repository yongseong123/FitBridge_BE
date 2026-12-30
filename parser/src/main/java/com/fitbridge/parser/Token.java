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
        SECONDS;

        boolean isWeight() {
            return this == KG || this == LB || this == WEIGHT;
        }

        boolean isEffort() {
            return this == REPS || this == SECONDS;
        }

        Unit unit() {
            return this == KG ? Unit.KG : this == LB ? Unit.LB : null;
        }
    }

    /** 단위 뒤에 다른 글자가 붙으면(10회차, 2개월) 단위로 보지 않는다. */
    private static final Pattern PATTERN = Pattern.compile(
            "(?<number>\\d+(?:\\.\\d+)?)"
                    + "(?:\\s*(?<unit>kg|킬로그램|킬로|키로|lbs?|파운드|회|개|번|reps?|세트|셋트|셋|sets?|초|sec|분|min|시간)"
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
        boolean addToPrevious = false;
        Matcher matcher = PATTERN.matcher(text);
        while (matcher.find()) {
            if (matcher.group("angle") != null) {
                continue;
            }
            if (matcher.group("number") == null) {
                addToPrevious = false;
                Token token = symbol(matcher);
                // 60kg - 10회처럼 단위가 있는 값 뒤의 줄표와 쌍점은 띄어쓰기로 본다. 8-10회 같은 범위는 해석하지 않는다.
                boolean separator = token.text.equals("-") || token.text.equals(":");
                if (!separator || tokens.isEmpty() || !tokens.getLast().isLabelled()) {
                    tokens.add(token);
                }
                continue;
            }
            Token token = number(matcher.group("number"), matcher.group("unit"));
            if (addToPrevious && token.label == Label.SECONDS) {
                Token previous = tokens.removeLast();
                token = new Token(Type.NUMBER, Label.SECONDS, previous.number.add(token.number), previous.text + token.text);
            }
            tokens.add(token);
            // 1분 30초는 한 값이다.
            addToPrevious = "분".equals(matcher.group("unit")) || "시간".equals(matcher.group("unit"));
        }
        return tokens;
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
            case "세트", "셋트", "셋", "set", "sets" -> new Token(Type.NUMBER, Label.SETS, value, text);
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
                case "(", "[" -> Type.OPEN;
                case ")", "]" -> Type.CLOSE;
                default -> Type.UNKNOWN;
            };
        }
        return new Token(type, Label.NONE, null, matcher.group());
    }
}
