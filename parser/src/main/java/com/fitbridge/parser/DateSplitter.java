package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Section.State;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** 메모 한 개의 줄을 날짜로 나눈다. 연도 없는 날짜는 앞의 날짜를 따르고, 앞에 날짜가 없으면 연도를 묻는다. */
final class DateSplitter {

    private static final int YEAR_CHOICES = 5;

    private final String memoId;
    private final LocalDate referenceDate;
    private final Questions questions;
    private final List<Section> sections = new ArrayList<>();

    private Section current;
    /** 앞에서 정한 날짜. 없으면 {@code null} */
    private LocalDate previous;
    /** 지금의 연도를 정한 질문. 연도까지 적힌 날짜 뒤에서는 {@code null} */
    private String yearKey;

    DateSplitter(String memoId, LocalDate referenceDate, Questions questions) {
        this.memoId = memoId;
        this.referenceDate = referenceDate;
        this.questions = questions;
    }

    List<Section> split(List<Line> lines) {
        start(new Section(memoId, null, null, State.NO_DATE));
        for (Line line : lines) {
            if (line.content instanceof DateHeading heading) {
                addHeading(line, heading);
            } else {
                current.lines.add(line);
            }
        }
        return sections;
    }

    private void start(Section section) {
        current = section;
        sections.add(section);
    }

    private void addHeading(Line line, DateHeading heading) {
        if (heading.form() == Form.BARE_SLASH && current.header != null && current.hasExercise()) {
            String answer = questions.ask(line, MemoReader.DATE_OR_VALUES, QuestionType.SLASH_MEANING,
                    heading.month() + "/" + heading.day(), slashDateChoices());
            if (answer == null) {
                start(pending(line, State.PENDING, MemoReader.DATE_OR_VALUES));
                return;
            }
            if (!answer.equals("DATE")) {
                line.useSlashAnswer(answer, heading);
                current.lines.add(line);
                return;
            }
        }
        if (heading.form() == Form.DAY_LABEL && !current.hasExercise()) {
            line.exclude(LineKind.NOTE, ReasonCode.NOTE);
            current.lines.add(line);
            return;
        }
        start(switch (heading.form()) {
            case FULL -> {
                yearKey = null;
                yield dated(line, heading.date());
            }
            case WITHOUT_YEAR, BARE_SLASH -> withoutYear(line, heading);
            case UNSUPPORTED, DAY_LABEL -> unknown(line, ReasonCode.UNSUPPORTED_DATE);
            case INVALID -> unknown(line, ReasonCode.VALUE_OUT_OF_RANGE);
        });
        if (heading.entry() != null) {
            current.lines.add(line);
        }
    }

    private Section withoutYear(Line line, DateHeading heading) {
        LocalDate date;
        if (previous == null) {
            yearKey = QuestionType.MISSING_YEAR + ":" + memoId;
            String answer = questions.ask(line, yearKey, QuestionType.MISSING_YEAR,
                    heading.month() + "월 " + heading.day() + "일", yearChoices());
            if (answer == null) {
                return pending(line, State.PENDING, yearKey);
            }
            if (answer.equals(Question.EXCLUDE)) {
                return pending(line, State.EXCLUDED, yearKey);
            }
            date = DateReader.dateOrNull(Integer.parseInt(answer), heading.month(), heading.day());
        } else {
            date = nearest(previous, heading.month(), heading.day());
        }
        Section section = date == null ? unknown(line, ReasonCode.VALUE_OUT_OF_RANGE) : dated(line, date);
        if (yearKey != null) {
            section.dateKeys.add(yearKey);
        }
        return section;
    }

    private Section dated(Line line, LocalDate date) {
        previous = date;
        return new Section(memoId, line, date, State.DATED);
    }

    /** 질문의 답 때문에 날짜를 정하지 못한 줄 */
    private Section pending(Line line, State state, String key) {
        Section section = new Section(memoId, line, null, state);
        section.dateKeys.add(key);
        return section;
    }

    private Section unknown(Line line, ReasonCode reason) {
        line.reject(LineKind.DATE, reason);
        return new Section(memoId, line, null, State.NO_DATE);
    }

    private static List<Choice> slashDateChoices() {
        return List.of(
                new Choice("DATE", "날짜 (월/일)"),
                new Choice("REPS_PER_SET", "세트별 횟수"),
                new Choice("WEIGHT_PER_SET", "세트별 중량"));
    }

    private List<Choice> yearChoices() {
        return IntStream.range(0, YEAR_CHOICES)
                .mapToObj(i -> String.valueOf(referenceDate.getYear() - i))
                .map(year -> new Choice(year, year + "년"))
                .toList();
    }

    /** 앞 날짜와 가장 가까운 해. 12월 31일 다음의 1월 1일은 다음 해이고, 최근 날짜부터 적은 메모에서는 그 반대다. */
    private static LocalDate nearest(LocalDate previous, int month, int day) {
        LocalDate nearest = null;
        for (int year = previous.getYear() - 1; year <= previous.getYear() + 1; year++) {
            LocalDate candidate = DateReader.dateOrNull(year, month, day);
            if (candidate != null && (nearest == null || distance(previous, candidate) < distance(previous, nearest))) {
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static long distance(LocalDate a, LocalDate b) {
        return Math.abs(ChronoUnit.DAYS.between(a, b));
    }
}
