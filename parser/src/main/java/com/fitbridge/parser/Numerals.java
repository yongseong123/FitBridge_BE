package com.fitbridge.parser;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** {@code 열 번}, {@code 세 세트}, {@code 육십키로}처럼 한글로 적은 숫자를 아라비아 숫자로 바꾼다. */
final class Numerals {

    private static final Map<String, Integer> TENS = Map.of(
            "열", 10, "스물", 20, "스무", 20, "서른", 30, "마흔", 40, "쉰", 50, "예순", 60);
    private static final Map<String, Integer> ONES = Map.ofEntries(
            Map.entry("하나", 1), Map.entry("한", 1), Map.entry("둘", 2), Map.entry("두", 2), Map.entry("셋", 3), Map.entry("세", 3),
            Map.entry("넷", 4), Map.entry("네", 4), Map.entry("다섯", 5), Map.entry("여섯", 6), Map.entry("일곱", 7),
            Map.entry("여덟", 8), Map.entry("아홉", 9));
    private static final String DIGITS = "일이삼사오육칠팔구";

    private static final Pattern NATIVE = Pattern.compile(
            "(?<![가-힣])(열|스물|스무|서른|마흔|쉰|예순)?(하나|한|두|세|네|다섯|여섯|일곱|여덟|아홉)?\\s*(개|회|번|세트|셋트)(?![가-힣&&[^씩]])");
    /** 한 글자는 {@code 이 세트}처럼 숫자가 아닐 때가 많아 두 글자부터 읽는다 */
    private static final Pattern SINO = Pattern.compile("(?<![가-힣])([일이삼사오육칠팔구십백]{2,5})\\s*(킬로그램|킬로|키로|kg)(?![가-힣])");

    private Numerals() {
    }

    static String toDigits(String text) {
        if (text.chars().noneMatch(c -> c >= '가' && c <= '힣')) {
            return text;
        }
        String result = NATIVE.matcher(text).replaceAll(match -> match.group(1) == null && match.group(2) == null
                ? Matcher.quoteReplacement(match.group())
                : TENS.getOrDefault(String.valueOf(match.group(1)), 0) + ONES.getOrDefault(String.valueOf(match.group(2)), 0) + match.group(3));
        return SINO.matcher(result).replaceAll(match -> {
            int value = sino(match.group(1));
            return value == 0 ? Matcher.quoteReplacement(match.group()) : value + match.group(2);
        });
    }

    /** @return 자릿수가 맞지 않으면 0 */
    private static int sino(String text) {
        int total = 0;
        int digit = 0;
        int lastPlace = Integer.MAX_VALUE;
        for (char c : text.toCharArray()) {
            int place = c == '백' ? 100 : c == '십' ? 10 : 0;
            if (place == 0) {
                if (digit != 0) {
                    return 0;
                }
                digit = DIGITS.indexOf(c) + 1;
            } else {
                if (place >= lastPlace) {
                    return 0;
                }
                total += Math.max(digit, 1) * place;
                digit = 0;
                lastPlace = place;
            }
        }
        return total + digit;
    }
}
