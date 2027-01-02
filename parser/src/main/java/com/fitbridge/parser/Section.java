package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 날짜 줄 하나와 그 아래의 줄. */
final class Section {

    enum State {
        DATED,
        /** 날짜를 정하는 질문에 답하지 않음 */
        PENDING,
        /** 날짜를 알 수 없음 */
        NO_DATE,
        /** 사용자가 이 날짜 전체를 뺌 */
        EXCLUDED
    }

    /** 합계 줄과 그 앞까지의 종목. */
    record WrittenTotal(Line line, Total total, ExerciseGroup group, int groupCount) {
    }

    final String memoId;
    /** 날짜 줄. 첫 날짜보다 앞이면 {@code null} */
    final Line header;
    final LocalDate date;
    final List<Line> lines = new ArrayList<>();
    final List<ExerciseGroup> groups = new ArrayList<>();
    final List<WrittenTotal> totals = new ArrayList<>();
    /** 위에 적은 종목들을 몇 번 돌았는지 적은 줄 */
    final List<Line> repeats = new ArrayList<>();
    /** 날짜를 정하는 데 쓴 질문 */
    final List<String> dateKeys = new ArrayList<>();

    State state;
    /** 지금 읽는 줄 위에 적힌 부위 제목 */
    BodyPart titlePart;
    int sequence = 1;
    Section mergeInto;

    Section(String memoId, Line header, LocalDate date, State state) {
        this.memoId = memoId;
        this.header = header;
        this.date = date;
        this.state = state;
    }

    ExerciseGroup startGroup(String name) {
        ExerciseGroup group = new ExerciseGroup(name, titlePart);
        groups.add(group);
        return group;
    }

    Section target() {
        return mergeInto == null ? this : mergeInto;
    }

    boolean hasExercise() {
        return lines.stream().anyMatch(line -> line.entry() != null
                || line.content instanceof Text text && text.role() != Role.BODY_PART);
    }

    /** 기록했거나 확인하면 기록이 될 세트가 있는지 */
    boolean hasRecord() {
        return lines.stream().anyMatch(line -> line.verdict() == Verdict.REVIEW)
                || groups.stream().flatMap(group -> group.entries.stream()).anyMatch(line -> !line.sets.isEmpty());
    }

    /** {@code 총 70회}를 바로 앞 종목이나 그날 전체의 기록과 비교한다. */
    void checkTotals(Questions questions) {
        for (WrittenTotal written : totals) {
            ExerciseGroup group = written.group;
            if (group == null || written.total.value() == null || !group.isSettled()) {
                continue;
            }
            List<ExerciseGroup> day = groups.subList(0, written.groupCount);
            if (!day.stream().allMatch(ExerciseGroup::isSettled)
                    || group.matches(written.total) || matches(day, written.total)) {
                continue;
            }
            List<Line> targets = new ArrayList<>(group.linesWithSets());
            targets.add(written.line);
            questions.askMismatch(targets, written.line);
        }
    }

    /** {@code 이렇게 묶어서 5세트} 위의 종목들을 한 번만 한 것으로 확정하지 않고, 몇 번 기록할지 묻는다. */
    void checkRepeats(Questions questions) {
        int from = 0;
        for (Line written : repeats) {
            List<Line> above = lines.subList(from, lines.indexOf(written));
            from = lines.indexOf(written) + 1;
            List<Line> targets = new ArrayList<>(above.stream().filter(line -> !line.sets.isEmpty()).toList());
            boolean onceEach = targets.stream().allMatch(line -> line.sets.size() == 1);
            boolean settled = above.stream().noneMatch(line -> line.verdict() == Verdict.REVIEW || line.verdict() == Verdict.UNPARSED);
            int times = ((LineContent.Repeated) written.content).times();
            if (!targets.isEmpty() && onceEach && settled && times > 0 && times <= SetReader.MAX_SETS_PER_LINE) {
                questions.askRepeated(targets, written, times);
            }
        }
    }

    private static boolean matches(List<ExerciseGroup> groups, Total total) {
        int all = groups.stream().mapToInt(group -> group.total(total.label(), true)).sum();
        int successes = groups.stream().mapToInt(group -> group.total(total.label(), false)).sum();
        return total.value().intValueExact() == all || total.value().intValueExact() == successes;
    }

    /** 날짜가 정해지지 않았으면 그 아래의 기록도 확정하지 않는다. */
    void applyDate(Questions questions) {
        List<Line> all = new ArrayList<>(lines);
        if (header != null && !all.contains(header)) {
            all.addFirst(header);
        }
        for (Line line : all) {
            line.date = date;
            boolean usable = line.verdict() == Verdict.READY || line.verdict() == Verdict.REVIEW;
            if (!usable) {
                continue;
            }
            switch (state) {
                case DATED -> line.questionKeys.addAll(dateKeys);
                case PENDING -> {
                    line.questionKeys.addAll(dateKeys);
                    if (line.verdict() == Verdict.READY) {
                        String key = dateKeys.getLast();
                        line.review(questions.type(key), key);
                    }
                }
                case NO_DATE -> {
                    line.questionKeys.clear();
                    line.reject(ReasonCode.NO_DATE);
                }
                case EXCLUDED -> {
                    line.questionKeys.clear();
                    line.questionKeys.addAll(dateKeys);
                    line.excludeByUser();
                }
            }
        }
    }

    /** @param aliases 정리한 종목 이름별 표준 이름 */
    List<Exercise> exercises(Map<String, String> aliases) {
        return groups.stream()
                .map(group -> new Exercise(memoId, group.name, ExerciseNames.standardName(group.name, aliases),
                        group.titlePart,
                        group.linesWithSets().stream().flatMap(line -> line.sets.stream()).toList()))
                .filter(exercise -> !exercise.sets().isEmpty())
                .toList();
    }
}
