package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Excluded;
import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Sets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** 메모 한 개를 해석하는 동안의 상태. 줄을 날짜와 종목으로 묶고, 답하지 않은 질문이 있는 줄은 기록에서 뺀다. */
final class MemoReader {

    private static final int YEAR_CHOICES = 5;

    private final Memo memo;
    private final LocalDate referenceDate;
    private final Questions questions;
    private final List<Line> lines = new ArrayList<>();
    private final List<Section> sections = new ArrayList<>();

    MemoReader(Memo memo, LocalDate referenceDate, Map<String, String> answers) {
        this.memo = memo;
        this.referenceDate = referenceDate;
        this.questions = new Questions(answers);
    }

    ParsedMemo read() {
        readLines();
        splitByDate();
        for (Section section : sections) {
            splitByExercise(section);
            for (ExerciseGroup group : section.groups) {
                group.resolve(questions, memo.id());
            }
            section.checkTotals(questions, memo.id());
        }
        findSameDay();
        sections.forEach(section -> section.applyDate(questions));
        return new ParsedMemo(
                sessions(), lines.stream().map(Line::toMemoLine).toList(), questions.inLineOrder(lines));
    }

    private void readLines() {
        String[] texts = memo.content().split("\\R", -1);
        int sets = 0;
        for (int i = 0; i < texts.length; i++) {
            boolean tooLong = texts[i].length() > LineReader.MAX_LENGTH;
            String normalized = tooLong ? "" : LineReader.normalize(texts[i]);
            if (tooLong ? texts[i].isBlank() : normalized.isEmpty()) {
                continue;
            }
            LineContent content = tooLong
                    ? new Unreadable(LineKind.UNKNOWN, ReasonCode.LINE_TOO_LONG) : LineReader.read(normalized);
            Line line = new Line(i + 1, texts[i], content);
            lines.add(line);
            sets += line.entry() == null ? 0 : countSets(line.entry().reading());
            if (sets > WorkoutMemoParser.MAX_SETS) {
                throw new TooManySetsException();
            }
        }
    }

    private static int countSets(Reading reading) {
        return switch (reading) {
            case Sets sets -> sets.values().size();
            case Ambiguous ambiguous -> ambiguous.options().values().stream().mapToInt(MemoReader::countSets).max().orElse(0);
            default -> 0;
        };
    }

    // ---- 날짜로 나누기

    private void splitByDate() {
        Section current = new Section(null, null, Section.State.NO_DATE);
        sections.add(current);
        LocalDate previous = null;
        String yearKey = null;
        for (Line line : lines) {
            if (!(line.content instanceof DateHeading heading)) {
                current.lines.add(line);
                continue;
            }
            DateHeading.Form form = heading.form();
            if (form == DateHeading.Form.BARE_SLASH) {
                form = DateHeading.Form.WITHOUT_YEAR;
                if (current.header != null && current.hasExercise()) {
                    String key = "SLASH_MEANING:M/D";
                    String answer = questions.ask(line, key, QuestionType.SLASH_MEANING,
                            heading.month() + "/" + heading.day(), slashDateChoices());
                    if (answer == null) {
                        current = new Section(line, null, Section.State.PENDING);
                        current.dateKeys.add(key);
                        sections.add(current);
                        continue;
                    }
                    if (!answer.equals("DATE")) {
                        line.useSlashAnswer(answer, heading);
                        current.lines.add(line);
                        continue;
                    }
                }
            }
            if (form == DateHeading.Form.DAY_LABEL && !current.hasExercise()) {
                line.exclude(LineKind.NOTE, ReasonCode.NOTE);
                current.lines.add(line);
                continue;
            }

            LocalDate date = null;
            Section.State state = Section.State.NO_DATE;
            boolean dependsOnYear = false;
            if (form == DateHeading.Form.FULL) {
                date = heading.date();
                yearKey = null;
            } else if (form == DateHeading.Form.WITHOUT_YEAR) {
                if (previous == null) {
                    yearKey = "MISSING_YEAR:" + memo.id();
                    String answer = questions.ask(line, yearKey, QuestionType.MISSING_YEAR,
                            heading.month() + "월 " + heading.day() + "일", yearChoices());
                    if (Question.EXCLUDE.equals(answer)) {
                        state = Section.State.EXCLUDED;
                    } else if (answer == null) {
                        state = Section.State.PENDING;
                    } else {
                        date = dateOrNull(Integer.parseInt(answer), heading.month(), heading.day());
                    }
                } else {
                    date = nearest(previous, heading.month(), heading.day());
                }
                dependsOnYear = yearKey != null;
            }
            if (date != null) {
                state = Section.State.DATED;
                previous = date;
            }
            current = new Section(line, date, state);
            if (dependsOnYear) {
                current.dateKeys.add(yearKey);
            }
            if (state == Section.State.NO_DATE) {
                boolean unknownForm = form == DateHeading.Form.UNSUPPORTED || form == DateHeading.Form.DAY_LABEL;
                line.reject(LineKind.DATE, unknownForm ? ReasonCode.UNSUPPORTED_DATE : ReasonCode.VALUE_OUT_OF_RANGE);
            }
            if (heading.entry() != null) {
                current.lines.add(line);
            }
            sections.add(current);
        }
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
            LocalDate candidate = dateOrNull(year, month, day);
            if (candidate != null && (nearest == null || distance(previous, candidate) < distance(previous, nearest))) {
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static long distance(LocalDate a, LocalDate b) {
        return Math.abs(ChronoUnit.DAYS.between(a, b));
    }

    private static LocalDate dateOrNull(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private void findSameDay() {
        Map<LocalDate, Section> first = new HashMap<>();
        Map<LocalDate, Integer> count = new HashMap<>();
        for (Section section : sections) {
            if (section.state != Section.State.DATED || !section.hasRecord()) {
                continue;
            }
            Section earlier = first.putIfAbsent(section.date, section);
            if (earlier == null) {
                count.put(section.date, 1);
                continue;
            }
            String key = "SAME_DAY_SESSION:" + memo.id() + ":" + section.date;
            String answer = questions.ask(section.header, key, QuestionType.SAME_DAY_SESSION, section.date.toString(),
                    List.of(new Choice("SEPARATE", "따로 한 운동 2회"), new Choice("MERGE", "한 번의 운동으로 합치기")));
            section.dateKeys.add(key);
            if (answer == null) {
                section.state = Section.State.PENDING;
            } else if (answer.equals(Question.EXCLUDE)) {
                section.state = Section.State.EXCLUDED;
            } else if (answer.equals("MERGE")) {
                section.mergeInto = earlier;
            } else {
                section.sequence = count.merge(section.date, 1, Integer::sum);
            }
        }
    }

    // ---- 종목으로 나누기

    private void splitByExercise(Section section) {
        Set<Line> titles = findTitles(section);
        ExerciseGroup current = null;
        for (Line line : section.lines) {
            switch (line.content) {
                case Text text -> {
                    if (titles.contains(line)) {
                        current = section.startGroup(text.name());
                        current.title = line;
                        line.accept(LineKind.EXERCISE);
                    } else {
                        line.exclude(LineKind.NOTE, ReasonCode.NOTE);
                        if (text.role() == Role.BODY_PART) {
                            current = null;
                        }
                    }
                }
                case Total total -> {
                    line.exclude(LineKind.TOTAL, ReasonCode.TOTAL);
                    section.totals.add(new Section.WrittenTotal(line, total, current, section.groups.size()));
                }
                case Excluded excluded -> line.exclude(excluded.kind(), excluded.reason());
                case Unreadable unreadable -> {
                    line.reject(unreadable.kind(), unreadable.reason());
                    if (unreadable.reason() == ReasonCode.LINE_TOO_LONG) {
                        current = null;
                    }
                }
                case Entry entry -> current = addEntry(section, current, line, entry);
                case DateHeading heading -> {
                    if (line.entry() != null) {
                        current = addEntry(section, current, line, line.entry());
                    }
                }
            }
        }
    }

    private static ExerciseGroup addEntry(Section section, ExerciseGroup current, Line line, Entry entry) {
        ExerciseGroup group = current;
        if (entry.name() != null && (current == null || !current.name.equals(entry.name()))) {
            group = section.startGroup(entry.name());
        }
        if (group == null) {
            line.reject(LineKind.SET, ReasonCode.NO_EXERCISE);
            return null;
        }
        group.entries.add(line);
        return group;
    }

    /** 바로 뒤에 종목 이름 없는 세트가 이어지는 글을 종목 이름으로 본다. */
    private static Set<Line> findTitles(Section section) {
        Set<Line> titles = new HashSet<>();
        Line known = null;
        Line maybe = null;
        for (Line line : section.lines) {
            if (line.content instanceof Text text) {
                if (text.role() == Role.KNOWN_EXERCISE) {
                    known = line;
                } else if (text.role() == Role.MAYBE_EXERCISE) {
                    maybe = line;
                }
            } else if (line.entry() != null) {
                Line title = known != null ? known : maybe;
                if (line.entry().name() == null && title != null) {
                    titles.add(title);
                }
                known = null;
                maybe = null;
            }
        }
        return titles;
    }

    // ---- 결과

    private List<WorkoutSession> sessions() {
        Map<Section, List<Exercise>> exercises = new HashMap<>();
        for (Section section : sections) {
            if (section.state == Section.State.DATED) {
                exercises.computeIfAbsent(section.target(), target -> new ArrayList<>()).addAll(section.exercises());
            }
        }
        return sections.stream()
                .filter(section -> !exercises.getOrDefault(section, List.of()).isEmpty())
                .map(section -> new WorkoutSession(memo.id() + ":" + section.header.number, section.date,
                        section.sequence, exercises.get(section)))
                .toList();
    }
}
