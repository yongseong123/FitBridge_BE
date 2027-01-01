package com.fitbridge.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 적힌 숫자가 모두 쓰였거나 쓰지 않은 말에 들어 있는지 확인한다. 새 표기를 더하다가 값을 조용히 버리는 실수를 막는다. */
final class NumberCheck {

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private NumberCheck() {
    }

    /**
     * @param written 원래 글
     * @param used    종목 이름과 세트로 읽은 글
     * @param leftOut 기록하지 않고 떼어 낸 말
     */
    static boolean accountsForAll(String written, List<String> used, List<String> leftOut) {
        List<String> known = new ArrayList<>();
        used.forEach(text -> known.addAll(digits(text)));
        leftOut.forEach(text -> known.addAll(digits(text)));
        return digits(written).stream().allMatch(known::remove);
    }

    private static List<String> digits(String text) {
        List<String> result = new ArrayList<>();
        Matcher matcher = DIGITS.matcher(text);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }
}
