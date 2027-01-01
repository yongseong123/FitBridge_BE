package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Excluded;
import com.fitbridge.parser.LineContent.Several;
import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Sets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 메모 한 개를 해석하는 동안의 상태. 줄을 날짜와 종목으로 묶고, 답하지 않은 질문이 있는 줄은 기록에서 뺀다.
 *
 * <p>여러 메모를 함께 해석할 때는 질문을 같이 쓰고, 같은 날짜가 두 번 나오는지도 모든 메모를 통틀어 본다.
 */
final class MemoReader {

    /** {@code 12/10}이 날짜인지 세트인지 묻는 질문 */
    static final String DATE_OR_VALUES = "SLASH_MEANING:M/D";

    private final Memo memo;
    private final Questions questions;
    private final List<Line> lines = new ArrayList<>();

    private MemoReader(Memo memo, Questions questions) {
        this.memo = memo;
        this.questions = questions;
    }

    static ParsedMemo read(List<Memo> memos, LocalDate referenceDate, Map<String, String> answers, UserRules rules) {
        Questions questions = new Questions(answers, rules.choices());
        List<Line> lines = new ArrayList<>();
        List<Section> sections = new ArrayList<>();
        int sets = 0;
        for (Memo memo : memos) {
            MemoReader reader = new MemoReader(memo, questions);
            sets = reader.readLines(sets, referenceDate.getYear());
            lines.addAll(reader.lines);
            sections.addAll(reader.resolve(referenceDate));
        }
        findSameDay(sections, questions);
        sections.forEach(section -> section.applyDate(questions));
        return new ParsedMemo(
                sessions(sections, rules), toMemoLines(lines), questions.inLineOrder(lines));
    }

    private List<Section> resolve(LocalDate referenceDate) {
        List<Section> sections = new DateSplitter(memo.id(), referenceDate, questions).split(lines);
        for (Section section : sections) {
            splitByExercise(section);
            for (ExerciseGroup group : section.groups) {
                group.resolve(questions, memo.id());
            }
            settleSharedLines();
            section.checkTotals(questions);
            settleSharedLines();
        }
        return sections;
    }

    /**
     * @param before 앞의 메모에서 펼친 세트 수
     * @return 이 메모까지 펼친 세트 수
     */
    private int readLines(int before, int referenceYear) {
        String[] texts = memo.content().split("\\R", -1);
        List<String> normalized = Arrays.stream(texts).map(MemoReader::normalize).toList();
        List<String> rewritten = ListNumbers.strip(TableReader.toLines(normalized));
        int sets = before;
        for (int i = 0; i < texts.length; i++) {
            String text = rewritten.get(i);
            if (text != null && text.isEmpty() || texts[i].isBlank()) {
                continue;
            }
            LineContent content = text == null ? new Unreadable(LineKind.UNKNOWN, ReasonCode.LINE_TOO_LONG, true)
                    : text.equals(TableReader.HEADER) || text.equals(TableReader.NAMED_HEADER)
                            ? new Excluded(LineKind.NOTE, ReasonCode.NOTE, text.equals(TableReader.NAMED_HEADER))
                    : LineReader.read(text, referenceYear);
            List<? extends LineContent> parts = content instanceof Several several ? several.entries() : List.of(content);
            for (LineContent part : parts) {
                Line line = new Line(memo.id(), i + 1, texts[i], part);
                lines.add(line);
                sets += line.entry() == null ? 0 : countSets(line.entry().reading());
            }
            if (sets > WorkoutMemoParser.MAX_SETS) {
                throw new TooManySetsException();
            }
        }
        return sets;
    }

    /** 한 줄에 적은 여러 종목은 함께 확정하거나 함께 뺀다. 줄의 판정은 하나이기 때문이다. */
    private void settleSharedLines() {
        for (int start = 0; start < lines.size(); start++) {
            int number = lines.get(start).number;
            int end = start + 1;
            while (end < lines.size() && lines.get(end).number == number) {
                end++;
            }
            List<Line> parts = lines.subList(start, end);
            if (parts.size() > 1) {
                parts.stream().filter(line -> line.verdict() != Verdict.READY)
                        .max(Comparator.comparing(line -> line.verdict() == Verdict.REVIEW))
                        .ifPresent(unsettled -> parts.forEach(line -> line.follow(unsettled)));
            }
            start = end - 1;
        }
    }

    private static List<MemoLine> toMemoLines(List<Line> lines) {
        List<MemoLine> result = new ArrayList<>();
        for (Line line : lines) {
            MemoLine next = line.toMemoLine();
            MemoLine last = result.isEmpty() ? null : result.getLast();
            if (last == null || last.number() != next.number() || !last.memoId().equals(next.memoId())) {
                result.add(next);
            }
        }
        return result;
    }

    /** @return 너무 길어 읽지 않을 줄이면 {@code null}. 저장할 종목 이름의 길이를 넘지 않게 한다 */
    private static String normalize(String text) {
        if (text.length() > LineReader.MAX_LENGTH) {
            return null;
        }
        String normalized = LineReader.normalize(text);
        return normalized.length() > LineReader.MAX_LENGTH ? null : normalized;
    }

    private static int countSets(Reading reading) {
        return switch (reading) {
            case Sets sets -> sets.values().size();
            case Ambiguous ambiguous -> ambiguous.options().values().stream().mapToInt(MemoReader::countSets).max().orElse(0);
            default -> 0;
        };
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
        section.titlePart = section.header == null ? null : BodyPart.inTitle(section.header.text);
        ExerciseGroup current = null;
        for (Line line : section.lines) {
            switch (line.content) {
                case Text text -> {
                    if (titles.contains(line)) {
                        current = section.startGroup(text.name());
                        current.title = line;
                        line.accept(LineKind.EXERCISE);
                    } else {
                        if (text.role() == Role.KNOWN_EXERCISE) {
                            line.reject(LineKind.EXERCISE, ReasonCode.SETS_MISSING);
                        } else {
                            line.exclude(LineKind.NOTE, ReasonCode.NOTE);
                        }
                        if (text.role() == Role.BODY_PART) {
                            current = null;
                            section.titlePart = BodyPart.inTitle(text.name());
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
                case Several several -> throw new IllegalStateException("여러 종목을 적은 줄은 종목마다 나눠서 넣는다.");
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
