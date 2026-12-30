package com.fitbridge.parser;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 메모 변환 결과. 여러 메모를 함께 해석하면 한 결과에 모은다.
 *
 * @param sessions  확정된 운동 기록
 * @param lines     빈 줄을 제외한 원문의 모든 줄. 해석하지 못한 줄도 빠뜨리지 않는다
 * @param questions 확인이 필요하거나 이미 답한 질문
 */
public record ParsedMemo(List<WorkoutSession> sessions, List<MemoLine> lines, List<Question> questions) {

    public ParsedMemo {
        sessions = List.copyOf(sessions);
        lines = List.copyOf(lines);
        questions = List.copyOf(questions);
    }

    /**
     * 이 기록들의 내용이 답에 따라 달라질 수 있는 질문이 남아 있는지.
     *
     * <p>{@code 12/10}이 날짜인지 묻는 줄은 아직 날짜가 없지만 앞 날짜의 세트일 수 있으므로, 같은 메모의 기록을 모두 막는다.
     */
    public boolean hasOpenQuestion(Collection<WorkoutSession> targets) {
        Set<LocalDate> dates = new HashSet<>();
        Set<String> memoIds = new HashSet<>();
        for (WorkoutSession session : targets) {
            dates.add(session.date());
            session.exercises().forEach(exercise -> memoIds.add(exercise.memoId()));
        }
        return lines.stream()
                .filter(line -> line.verdict() == Verdict.REVIEW)
                .anyMatch(line -> line.date() != null
                        ? dates.contains(line.date())
                        : MemoReader.DATE_OR_VALUES.equals(line.questionKey()) && memoIds.contains(line.memoId()));
    }
}
