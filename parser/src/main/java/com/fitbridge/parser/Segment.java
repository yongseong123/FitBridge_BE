package com.fitbridge.parser;

import com.fitbridge.parser.Reading.WrittenWeight;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Token.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 세트를 적은 부분을 쉼표로 나눈 한 조각.
 *
 * @param bodyweight       맨몸이라고 적혀 있는지
 * @param slashWithoutUnit {@code 7/6/5}처럼 단위 없는 숫자를 빗금으로 나열했는지
 */
record Segment(List<Number> numbers, boolean bodyweight, boolean slashWithoutUnit) {

    /** 아는 형태가 아니면 {@code null}. */
    static Segment of(List<Token> tokens) {
        List<Number> numbers = new ArrayList<>();
        boolean bodyweight = false;
        boolean slash = false;
        boolean afterTimes = false;
        for (int i = 0; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            Token next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;
            switch (token.type()) {
                case NUMBER -> numbers.add(new Number(token.label(), token.number(), token.text(), null, afterTimes));
                case FAIL, SUCCESS -> {
                    if (numbers.isEmpty() || numbers.getLast().mark != null) {
                        return null;
                    }
                    SetOutcome mark = token.type() == Type.FAIL ? SetOutcome.FAILURE : SetOutcome.SUCCESS;
                    int target = markTarget(numbers);
                    Number number = numbers.get(target);
                    numbers.set(target, new Number(number.label, number.value, number.text, mark, number.afterTimes));
                }
                case EACH -> {
                    // 각 12kg은 적힌 값을 그대로 쓴다. 다른 자리의 각은 뜻을 알 수 없다.
                    if (next == null || !next.label().isWeight()) {
                        return null;
                    }
                }
                case PER -> {
                    if (numbers.isEmpty()) {
                        return null;
                    }
                }
                case BODYWEIGHT -> bodyweight = true;
                case SLASH -> {
                    if (i == 0 || !tokens.get(i - 1).isNumber() || next == null || !next.isNumber()) {
                        return null;
                    }
                    slash = true;
                }
                case TIMES -> {
                    // 60kg 10회 x의 x는 실패 표시일 수 있고, 10**3은 잘못 적은 곱셈일 수 있다.
                    if (next == null || next.type() == Type.TIMES) {
                        return null;
                    }
                }
                default -> {
                    return null;
                }
            }
            afterTimes = token.type() == Type.TIMES;
        }
        if (numbers.isEmpty()) {
            return null;
        }
        Segment segment = new Segment(List.copyOf(numbers), bodyweight, false);
        return slash ? segment.withSlashes(tokens) : segment;
    }

    /** 60kg 10회 실패처럼 표시가 뒤에 몰려 있으면 횟수에 붙인다. */
    private static int markTarget(List<Number> numbers) {
        int last = numbers.size() - 1;
        if (numbers.get(last).label != Label.SETS) {
            return last;
        }
        for (int i = last; i >= 0; i--) {
            if (numbers.get(i).label.isEffort()) {
                return i;
            }
        }
        return last;
    }

    private Segment withSlashes(List<Token> tokens) {
        List<Token> joined = new ArrayList<>();
        int first = Token.indexOf(tokens, Type.SLASH);
        int end = first - 1;
        for (int i = first - 1; i < tokens.size() && (tokens.get(i).isNumber() || tokens.get(i).type() == Type.SLASH); i++) {
            boolean expectsNumber = (i - first + 1) % 2 == 0;
            if (expectsNumber != tokens.get(i).isNumber()) {
                break;
            }
            if (expectsNumber) {
                joined.add(tokens.get(i));
            }
            end = i;
        }
        if (tokens.subList(end + 1, tokens.size()).stream().anyMatch(token -> token.type() == Type.SLASH)) {
            return null;
        }
        Label label = joined.getLast().label();
        boolean sameLabel = joined.stream().allMatch(token -> token.label() == Label.NONE || token.label() == label);
        if (!sameLabel || label.isWeight() || label == Label.SETS) {
            return null;
        }
        int start = (int) tokens.subList(0, first - 1).stream().filter(Token::isNumber).count();
        List<Number> relabelled = new ArrayList<>(numbers);
        for (int i = start; i < start + joined.size(); i++) {
            relabelled.set(i, relabelled.get(i).as(label));
        }
        boolean othersLabelled = relabelled.stream().filter(number -> number.label == Label.NONE).count()
                == (label == Label.NONE ? joined.size() : 0);
        return othersLabelled ? new Segment(List.copyOf(relabelled), bodyweight, label == Label.NONE) : null;
    }

    /** 단위 없는 숫자의 역할을 위치로 정한다. 정할 수 없으면 {@code null}. */
    Segment withRoles() {
        List<Number> loose = withLabel(Label.NONE);
        boolean weight = weight() != null;
        boolean effort = !efforts().isEmpty();
        boolean sets = sets() != null;
        boolean marked = numbers.stream().anyMatch(number -> number.mark != null);
        if (count(Label.SETS) > 1 || numbers.stream().filter(number -> number.label.isWeight()).count() > 1) {
            return null;
        }
        if (loose.isEmpty()) {
            return this;
        }
        boolean listed = loose.size() > 2 && numbers.stream().noneMatch(Number::afterTimes);
        if (weight && !effort && (loose.size() == 1 || (marked || listed) && !sets)) {
            // 60kg × 10, 90kg 1(실패) 1, 60kg 10 10 8 6
            return labelled(Label.REPS);
        }
        if (effort) {
            int firstEffort = firstEffortIndex();
            List<Label> labels = new ArrayList<>();
            for (Number number : loose) {
                boolean before = numbers.indexOf(number) < firstEffort;
                Label label = before ? Label.WEIGHT : Label.SETS;
                boolean taken = before ? weight : sets || !number.afterTimes;
                if (taken || labels.contains(label)) {
                    return null;
                }
                labels.add(label);
            }
            return labelled(labels);
        }
        if (!weight && sets && loose.size() == 2) {
            return labelled(List.of(Label.WEIGHT, Label.REPS));
        }
        return null;
    }

    private int firstEffortIndex() {
        for (int i = 0; i < numbers.size(); i++) {
            if (numbers.get(i).label.isEffort()) {
                return i;
            }
        }
        return numbers.size();
    }

    boolean isOnly(Label label) {
        return numbers.size() == 1 && numbers.getFirst().label == label && !bodyweight;
    }

    List<Number> withLabel(Label label) {
        return numbers.stream().filter(number -> number.label == label).toList();
    }

    private long count(Label label) {
        return withLabel(label).size();
    }

    /** 단위 없는 숫자에 모두 같은 역할을 준다. */
    Segment labelled(Label label) {
        return labelled(Collections.nCopies(withLabel(Label.NONE).size(), label));
    }

    /** 단위 없는 숫자에 앞에서부터 차례로 역할을 준다. */
    Segment labelled(List<Label> labels) {
        List<Number> result = new ArrayList<>();
        int next = 0;
        for (Number number : numbers) {
            result.add(number.label == Label.NONE ? number.as(labels.get(next++)) : number);
        }
        return new Segment(List.copyOf(result), bodyweight, false);
    }

    WrittenWeight weight() {
        return numbers.stream()
                .filter(number -> number.label.isWeight())
                .findFirst()
                .map(number -> new WrittenWeight(number.value, number.label.unit()))
                .orElse(null);
    }

    List<Number> efforts() {
        return numbers.stream().filter(number -> number.label.isEffort()).toList();
    }

    BigDecimal sets() {
        return numbers.stream()
                .filter(number -> number.label == Label.SETS)
                .findFirst()
                .map(Number::value)
                .orElse(null);
    }

    /** 모든 숫자에 쓸 곳이 하나씩 있는지. 없으면 적힌 값이 조용히 버려진다. */
    boolean usesEveryNumber() {
        long weights = numbers.stream().filter(number -> number.label.isWeight()).count();
        return weights <= 1 && count(Label.SETS) <= 1 && count(Label.NONE) == 0;
    }

    String sample() {
        return numbers.stream().map(number -> number.text).collect(Collectors.joining(" "));
    }

    /**
     * @param mark       {@code 실패}, {@code 성공} 표시. 없으면 {@code null}
     * @param afterTimes 곱셈 기호 바로 뒤에 적은 숫자인지
     */
    record Number(Label label, BigDecimal value, String text, SetOutcome mark, boolean afterTimes) {

        Number as(Label newLabel) {
            return new Number(newLabel, value, text, mark, afterTimes);
        }
    }
}
