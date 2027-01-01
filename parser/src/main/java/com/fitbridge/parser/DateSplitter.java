package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Section.State;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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
    /** {@code 21일 월요일}의 월을 정할 때 견줄 앞 날짜. 답을 기다리는 날짜도 포함한다 */
    private LocalDate lastDay;
    private boolean usesDots;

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
        boolean afterExercise = current.header != null && current.hasExercise();
        String shape = afterExercise ? shapeLikeValues(heading.form()) : null;
        if (shape != null) {
            String key = QuestionType.SLASH_MEANING + ":" + shape;
            String separator = heading.form() == Form.BARE_DASH ? "-" : "/";
            String sample = (heading.year() == 0 ? "" : heading.year() % 100 + separator) + heading.month() + separator + heading.day();
            String answer = questions.ask(line, key, QuestionType.SLASH_MEANING, sample, slashDateChoices(heading.year() != 0));
            if (answer == null) {
                start(pending(line, State.PENDING, key));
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
            case WITHOUT_YEAR, BARE_SLASH, BARE_DASH -> withoutYear(line, heading);
            case BARE_DOT -> {
                // 종목 아래의 12.5는 중량일 수 있다. 앞에서 12.4처럼 적은 날짜가 있었으면 날짜로 본다.
                boolean maybeWeight = afterExercise && !usesDots && (heading.day() < 10 || heading.day() == 25);
                usesDots |= !maybeWeight;
                yield maybeWeight ? unknown(line, ReasonCode.UNSUPPORTED_DATE) : withoutYear(line, heading);
            }
            case SHORT_YEAR, BARE_SHORT_YEAR -> shortYear(line, heading);
            case DAY_OF_MONTH -> dayOfMonth(line, heading);
            case UNSUPPORTED, DAY_LABEL -> unknown(line, ReasonCode.UNSUPPORTED_DATE);
            case INVALID -> unknown(line, ReasonCode.VALUE_OUT_OF_RANGE);
        });
        if (heading.entry() != null) {
            current.lines.add(line);
        }
    }

    /** 날짜가 아니라 횟수를 나열한 것일 수도 있는 표기의 형태. 아니면 {@code null} */
    private static String shapeLikeValues(Form form) {
        return switch (form) {
            case BARE_SLASH -> "M/D";
            case BARE_DASH -> "M-D";
            case BARE_SHORT_YEAR -> "Y/M/D";
            default -> null;
        };
    }

    /** {@code 26.12.21}이 연, 월, 일의 순서인지 메모마다 한 번 확인한다. */
    private Section shortYear(Line line, DateHeading heading) {
        String key = QuestionType.DATE_ORDER + ":" + memoId;
        LocalDate date = DateReader.dateOrNull(heading.year(), heading.month(), heading.day());
        String sample = "%02d.%02d.%02d".formatted(heading.year() % 100, heading.month(), heading.day());
        String answer = questions.ask(line, key, QuestionType.DATE_ORDER, sample, List.of(new Choice("YEAR_MONTH_DAY",
                "연, 월, 일 순서 (%d년 %d월 %d일)".formatted(heading.year(), heading.month(), heading.day()))));
        if (answer == null || answer.equals(Question.EXCLUDE)) {
            return pending(line, answer == null ? State.PENDING : State.EXCLUDED, key);
        }
        yearKey = key;
        Section section = date == null ? unknown(line, ReasonCode.VALUE_OUT_OF_RANGE) : dated(line, date);
        section.dateKeys.add(key);
        return section;
    }

    /** {@code 21일 월요일}은 앞 날짜와 가깝고 요일까지 맞는 날이 있을 때만 그 날짜인지 메모마다 한 번 묻는다. */
    private Section dayOfMonth(Line line, DateHeading heading) {
        LocalDate date = lastDay == null ? null : IntStream.rangeClosed(1, 31).boxed()
                .flatMap(days -> Stream.of(lastDay.plusDays(days), lastDay.minusDays(days)))
                .filter(day -> day.getDayOfMonth() == heading.day() && day.getDayOfWeek() == heading.weekday())
                .findFirst().orElse(null);
        if (date == null) {
            return unknown(line, ReasonCode.UNSUPPORTED_DATE);
        }
        lastDay = date;
        String key = QuestionType.MISSING_MONTH + ":" + memoId;
        String answer = questions.ask(line, key, QuestionType.MISSING_MONTH, heading.day() + "일", List.of(new Choice("NEAREST",
                "앞 날짜와 가까운 날 (%d년 %d월 %d일)".formatted(date.getYear(), date.getMonthValue(), date.getDayOfMonth()))));
        if (answer == null || answer.equals(Question.EXCLUDE)) {
            return pending(line, answer == null ? State.PENDING : State.EXCLUDED, key);
        }
        Section section = dated(line, date);
        if (yearKey != null) {
            section.dateKeys.add(yearKey);
        }
        section.dateKeys.add(key);
        return section;
    }

    private Section withoutYear(Line line, DateHeading heading) {
        LocalDate date;
        if (previous == null) {
            yearKey = QuestionType.MISSING_YEAR + ":" + memoId;
            String answer = questions.ask(line, yearKey, QuestionType.MISSING_YEAR,
                    heading.month() + "월 " + heading.day() + "일", yearChoices(heading));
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
        lastDay = date;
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

    private static List<Choice> slashDateChoices(boolean year) {
        return List.of(
                new Choice("DATE", year ? "날짜 (연/월/일)" : "날짜 (월/일)"),
                new Choice("REPS_PER_SET", "세트별 횟수"),
                new Choice("WEIGHT_PER_SET", "세트별 중량"));
    }

    /** 적힌 요일과 맞는 해를 먼저, 아직 오지 않은 날을 나중에 보여준다. 고를 수 있는 해는 언제나 같다. */
    private List<Choice> yearChoices(DateHeading heading) {
        return IntStream.range(0, YEAR_CHOICES).mapToObj(i -> referenceDate.getYear() - i)
                .sorted(Comparator.comparingInt(year -> doubt(DateReader.dateOrNull(year, heading.month(), heading.day()), heading)))
                .map(year -> new Choice(String.valueOf(year), year + "년"
                        + note(DateReader.dateOrNull(year, heading.month(), heading.day()), heading)))
                .toList();
    }

    private int doubt(LocalDate date, DateHeading heading) {
        return date == null ? 3 : date.isAfter(referenceDate) ? 2 : isOtherWeekday(date, heading) ? 1 : 0;
    }

    private String note(LocalDate date, DateHeading heading) {
        return switch (doubt(date, heading)) {
            case 3 -> " (없는 날짜)";
            case 2 -> " (아직 오지 않은 날)";
            case 1 -> " (" + date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN) + ")";
            default -> "";
        };
    }

    private static boolean isOtherWeekday(LocalDate date, DateHeading heading) {
        return heading.weekday() != null && date.getDayOfWeek() != heading.weekday();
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
