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

/**
 * 메모 한 개를 해석하는 동안의 상태. 줄을 날짜와 종목으로 묶고, 답하지 않은 질문이 있는 줄은 기록에서 뺀다.
 *
 * <p>여러 메모를 함께 해석할 때는 질문을 같이 쓰고, 같은 날짜가 두 번 나오는지도 모든 메모를 통틀어 본다.
 */
final class MemoReader {

    private static final int YEAR_CHOICES = 5;

    /** {@code 12/10}이 날짜인지 세트인지 묻는 질문 */
    static final String DATE_OR_VALUES = "SLASH_MEANING:M/D";

    private final Memo memo;
    private final LocalDate referenceDate;
    private final Questions questions;
    private final List<Line> lines = new ArrayList<>();
    private final List<Section> sections = new ArrayList<>();

    private MemoReader(Memo memo, LocalDate referenceDate, Questions questions) {
        this.memo = memo;
        this.referenceDate = referenceDate;
        this.questions = questions;
    }

    static ParsedMemo read(List<Memo> memos, LocalDate referenceDate, Map<String, String> answers, UserRules rules) {
        Questions questions = new Questions(answers, rules.choices());
        List<Line> lines = new ArrayList<>();
        List<Section> sections = new ArrayList<>();
        int sets = 0;
        for (Memo memo : memos) {
            MemoReader reader = new MemoReader(memo, referenceDate, questions);
            sets = reader.readLines(sets);
            reader.resolve();
            lines.addAll(reader.lines);
            sections.addAll(reader.sections);
        }
        findSameDay(sections, questions);
        sections.forEach(section -> section.applyDate(questions));
        return new ParsedMemo(
                sessions(sections, rules), lines.stream().map(Line::toMemoLine).toList(), questions.inLineOrder(lines));
    }

    private void resolve() {
        splitByDate();
        for (Section section : sections) {
            splitByExercise(section);
            for (ExerciseGroup group : section.groups) {
                group.resolve(questions, memo.id());
            }
            section.checkTotals(questions);
        }
    }

    /**
     * @param before 앞의 메모에서 펼친 세트 수
     * @return 이 메모까지 펼친 세트 수
     */
    private int readLines(int before) {
        String[] texts = memo.content().split("\\R", -1);
        int sets = before;
        for (int i = 0; i < texts.length; i++) {
            boolean tooLong = texts[i].length() > LineReader.MAX_LENGTH;
            String normalized = tooLong ? "" : LineReader.normalize(texts[i]);
            // 합쳐진 글자를 풀면 길어질 수 있어, 저장할 이름의 길이를 넘지 않도록 한 번 더 확인한다.
            tooLong |= normalized.length() > LineReader.MAX_LENGTH;
            if (tooLong ? texts[i].isBlank() : normalized.isEmpty()) {
                continue;
            }
            LineContent content = tooLong
                    ? new Unreadable(LineKind.UNKNOWN, ReasonCode.LINE_TOO_LONG, true) : LineReader.read(normalized);
            Line line = new Line(memo.id(), i + 1, texts[i], content);
            lines.add(line);
            sets += line.entry() == null ? 0 : countSets(line.entry().reading());
            if (sets > WorkoutMemoParser.MAX_SETS) {
                throw new TooManySetsException();
            }
        }
        return sets;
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
        Section current = new Section(memo.id(), null, null, Section.State.NO_DATE);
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
                    String answer = questions.ask(line, DATE_OR_VALUES, QuestionType.SLASH_MEANING,
                            heading.month() + "/" + heading.day(), slashDateChoices());
                    if (answer == null) {
                        current = new Section(memo.id(), line, null, Section.State.PENDING);
                        current.dateKeys.add(DATE_OR_VALUES);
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
            current = new Section(memo.id(), line, date, state);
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
        if (year < LineReader.MIN_YEAR || year > LineReader.MAX_YEAR) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static void findSameDay(List<Section> sections, Questions questions) {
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
            String key = "SAME_DAY_SESSION:" + section.memoId + ":" + section.date;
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
                case Unreadable unreadable -> line.reject(unreadable.kind(), unreadable.reason());
                case Entry entry -> current = addEntry(section, current, line, entry);
                case DateHeading heading -> {
                    if (line.entry() != null) {
                        current = addEntry(section, current, line, line.entry());
                    }
                }
            }
            if (line.content.isEndOfExercise()) {
                current = null;
            }
        }
    }

    private static ExerciseGroup addEntry(Section section, ExerciseGroup current, Line line, Entry entry) {
        if (entry.nameUnsure()) {
            line.reject(LineKind.SET, ReasonCode.UNKNOWN_NOTATION);
            return null;
        }
        ExerciseGroup group = current;
        if (entry.name() != null && (current == null || !current.name.equals(entry.name()))) {
            group = section.startGroup(entry.name());
        }
        if (group == null) {
            boolean unread = entry.reading() instanceof Reading.Unreadable;
            line.reject(LineKind.SET, unread ? ReasonCode.UNKNOWN_NOTATION : ReasonCode.NO_EXERCISE);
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
            } else if (line.content.isEndOfExercise()) {
                known = null;
                maybe = null;
            }
        }
        return titles;
    }

    // ---- 결과

    private static List<WorkoutSession> sessions(List<Section> sections, UserRules rules) {
        Map<String, String> aliases = new HashMap<>();
        rules.aliases().forEach((name, standard) -> aliases.put(ExerciseNames.normalize(name), standard));
        Map<Section, List<Exercise>> exercises = new HashMap<>();
        for (Section section : sections) {
            if (section.state == Section.State.DATED) {
                exercises.computeIfAbsent(section.target(), target -> new ArrayList<>()).addAll(section.exercises(aliases));
            }
        }
        return sections.stream()
                .filter(section -> !exercises.getOrDefault(section, List.of()).isEmpty())
                .map(section -> new WorkoutSession(section.memoId + ":" + section.header.number, section.date,
                        section.sequence, exercises.get(section)))
                .toList();
    }
}
