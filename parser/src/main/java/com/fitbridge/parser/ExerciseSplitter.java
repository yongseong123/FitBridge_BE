package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Entry.Link;
import com.fitbridge.parser.LineContent.Excluded;
import com.fitbridge.parser.LineContent.Several;
import com.fitbridge.parser.LineContent.Repeated;
import com.fitbridge.parser.LineContent.SideTitle;
import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import com.fitbridge.parser.Question.Choice;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 날짜 하나의 줄을 종목으로 묶는다.
 *
 * <p>다른 종목 아래에 처음 보는 이름이 나오면 새 종목인지, 앞 종목의 세트에 붙인 말인지 한 줄만 보고 알 수 없어 묻는다.
 * 답하기 전에는 그 줄과 아래에 이어지는 세트를 어느 종목에도 넣지 않는다.
 */
final class ExerciseSplitter {

    private enum Decision {
        NEW, PREVIOUS, WAITING, EXCLUDED
    }

    private final Section section;
    private final Questions questions;
    /** 사용자가 정했거나 같은 메모에서 이미 종목으로 읽은 이름. {@link ExerciseNames#normalize}한 값이다 */
    private final Set<String> names;

    private ExerciseGroup current;
    /** {@code 왼손}만 적은 줄 아래의 세트가 어느 쪽인지 */
    private Link side = Link.NONE;
    /** 그날이나 부위 제목의 첫 종목을 아직 읽지 않았는지. 첫 이름은 앞 종목에 붙인 말일 수 없다 */
    private boolean first = true;
    /** 이름을 확인해야 하거나 사용자가 뺀 줄. 아래에 이어지는 세트도 이 줄을 따른다. 없으면 {@code null} */
    private Line undecided;

    private ExerciseSplitter(Section section, Questions questions, Set<String> names) {
        this.section = section;
        this.questions = questions;
        this.names = names;
    }

    static void split(Section section, Questions questions, Set<String> names) {
        new ExerciseSplitter(section, questions, names).split();
    }

    private void split() {
        Set<Line> titles = findTitles();
        section.titlePart = section.header == null ? null : BodyPart.inTitle(section.header.text);
        for (Line line : section.lines) {
            switch (line.content) {
                case Text text -> addText(line, text, titles.contains(line));
                case SideTitle title -> {
                    line.exclude(LineKind.NOTE, ReasonCode.NOTE);
                    side = title.link();
                }
                case Total total -> {
                    line.exclude(LineKind.TOTAL, ReasonCode.TOTAL);
                    section.totals.add(new Section.WrittenTotal(line, total, current, section.groups.size()));
                }
                case Repeated repeated -> {
                    line.reject(LineKind.TOTAL, ReasonCode.UNKNOWN_NOTATION);
                    section.repeats.add(line);
                    end();
                }
                case Excluded excluded -> line.exclude(excluded.kind(), excluded.reason());
                case Unreadable unreadable -> line.reject(unreadable.kind(), unreadable.reason());
                case Entry entry -> addEntry(line, entry);
                case Several several -> throw new IllegalStateException("여러 종목을 적은 줄은 종목마다 나눠서 넣는다.");
                case DateHeading heading -> {
                    if (line.entry() != null) {
                        addEntry(line, line.entry());
                    }
                }
            }
            if (line.content.isEndOfExercise()) {
                end();
            }
        }
    }

    private void addText(Line line, Text text, boolean title) {
        if (title && text.side() != Link.NONE && undecided == null && current != null && current.name.equals(text.name())) {
            line.accept(LineKind.EXERCISE);
            side = text.side();
            return;
        }
        if (title) {
            switch (decide(line, text.name(), isSetApart(line))) {
                case NEW -> {
                    start(text.name());
                    side = text.side();
                    current.title = line;
                    line.accept(LineKind.EXERCISE);
                }
                case PREVIOUS -> line.exclude(LineKind.NOTE, ReasonCode.NOTE);
                case WAITING, EXCLUDED -> undecided = line;
            }
            return;
        }
        if (text.role() == Role.KNOWN_EXERCISE) {
            line.reject(LineKind.EXERCISE, ReasonCode.SETS_MISSING);
        } else {
            line.exclude(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (text.role() == Role.BODY_PART) {
            end();
            first = true;
            section.titlePart = BodyPart.inTitle(text.name());
        }
    }

    private void addEntry(Line line, Entry entry) {
        if (entry.nameUnsure()) {
            line.reject(LineKind.SET, ReasonCode.UNKNOWN_NOTATION);
            end();
            return;
        }
        if (entry.name() != null && (current == null || undecided != null || !current.name.equals(entry.name()))) {
            switch (decide(line, entry.name(), false)) {
                case NEW -> start(entry.name());
                case PREVIOUS -> line.leaveOutName();
                case WAITING, EXCLUDED -> {
                    undecided = line;
                    return;
                }
            }
        } else if (undecided != null) {
            follow(line);
            return;
        }
        first = false;
        if (entry.link() == Link.NONE && side != Link.NONE) {
            line.linkTo(side);
        }
        if (current == null) {
            boolean unread = entry.reading() instanceof Reading.Unreadable;
            line.reject(LineKind.SET, unread ? ReasonCode.UNKNOWN_NOTATION : ReasonCode.NO_EXERCISE);
            return;
        }
        current.add(line);
    }

    /** 새 종목이라는 근거가 없으면 묻는다. */
    private Decision decide(Line line, String name, boolean setApart) {
        String normalized = ExerciseNames.normalize(name);
        if (first || setApart || line.inTable || names.contains(normalized) || LineReader.isExercise(name)
                || LineReader.isActivity(name)) {
            return Decision.NEW;
        }
        String key = QuestionType.NEW_EXERCISE + ":" + normalized;
        String answer = questions.ask(line, key, QuestionType.NEW_EXERCISE, name,
                List.of(new Choice("NEW", "새 종목"), new Choice("PREVIOUS", "앞 종목의 세트")));
        LineKind kind = line.entry() == null ? LineKind.EXERCISE : LineKind.SET;
        if (answer == null || answer.equals(Question.EXCLUDE)) {
            if (current != null) {
                current.complete = false;
            }
            if (answer == null) {
                line.review(kind, QuestionType.NEW_EXERCISE, key);
                return Decision.WAITING;
            }
            line.exclude(kind, ReasonCode.EXCLUDED_BY_USER);
            return Decision.EXCLUDED;
        }
        line.decidedBy(questions.evidence(key));
        undecided = null;
        return answer.equals("NEW") ? Decision.NEW : Decision.PREVIOUS;
    }

    /** 이름을 정하지 못한 줄 아래의 세트는 그 줄의 답을 따른다. */
    private void follow(Line line) {
        if (undecided.verdict() == Verdict.REVIEW) {
            line.waitFor(LineKind.SET, undecided);
        } else {
            line.questionKeys.addAll(undecided.questionKeys);
            line.exclude(LineKind.SET, ReasonCode.EXCLUDED_BY_USER);
        }
    }

    /** 빈 줄로 나눠 적은 제목인지. 줄마다 빈 줄을 넣은 메모에서는 빈 줄이 종목을 나누지 않는다. */
    private boolean isSetApart(Line line) {
        return line.afterBlank && (current == null || !current.spaced);
    }

    private void start(String name) {
        current = section.startGroup(name);
        side = Link.NONE;
        names.add(ExerciseNames.normalize(name));
        undecided = null;
        first = false;
    }

    private void end() {
        current = null;
        side = Link.NONE;
        undecided = null;
        first = false;
    }

    /** 바로 뒤에 종목 이름 없는 세트가 이어지는 글을 종목 이름으로 본다. */
    private Set<Line> findTitles() {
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
}
