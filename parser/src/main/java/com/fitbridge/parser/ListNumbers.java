package com.fitbridge.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code 1. 60 10}, {@code 2. 70 8}처럼 줄마다 붙인 순번을 뗀다.
 *
 * <p>한 줄만 보면 {@code 1: 60 10}의 1이 값인지 순번인지 알 수 없어, 같은 모양으로 1부터 이어지는 줄만 순번으로 본다.
 */
final class ListNumbers {

    private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,2})(\\s?[.):]|\\s-|\\s?번\\s?[.):]?)\\s+(?=[\\d+x×맨(])(.*)$");

    private ListNumbers() {
    }

    /** @param lines 정리한 줄. 빈 줄은 빈 글이고, 읽지 않을 줄은 {@code null}이다 */
    static List<String> strip(List<String> lines) {
        List<String> result = new ArrayList<>(lines);
        List<Integer> run = new ArrayList<>();
        String mark = null;
        for (int i = 0; i <= lines.size(); i++) {
            String line = i < lines.size() ? lines.get(i) : "";
            Matcher matcher = NUMBERED.matcher(line == null ? "" : line);
            boolean numbered = matcher.matches();
            boolean continues = numbered && !run.isEmpty() && matcher.group(2).equals(mark)
                    && Integer.parseInt(matcher.group(1)) == run.size() + 1;
            if (continues) {
                run.add(i);
                continue;
            }
            stripRun(result, run);
            run.clear();
            if (numbered && matcher.group(1).equals("1")) {
                run.add(i);
                mark = matcher.group(2);
            }
        }
        return result;
    }

    private static void stripRun(List<String> lines, List<Integer> run) {
        if (run.size() > 1) {
            for (int index : run) {
                lines.set(index, NUMBERED.matcher(lines.get(index)).replaceFirst("$3"));
            }
        }
    }
}
