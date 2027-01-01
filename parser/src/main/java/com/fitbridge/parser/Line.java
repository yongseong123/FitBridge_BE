package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Entry.Link;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Token.Type;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 해석 중인 줄. 앞뒤 줄과 답을 보면서 판정을 바꿔 간다. */
final class Line {

    private static final Token COMMA = new Token(Type.COMMA, Label.NONE, null, ",");

    final String memoId;
    final int number;
    final String text;
    final LineContent content;
    /** 이 줄에 적용되는 질문. 이미 답한 질문도 포함한다 */
    final Set<String> questionKeys = new LinkedHashSet<>();

    /** 바로 위가 빈 줄인지 */
    boolean afterBlank;
    /** 머리글이 있는 표의 줄인지. 종목 열에 적은 이름은 확인하지 않아도 종목이다 */
    boolean inTable;

    LocalDate date;
    /** 해석을 정한 사용자의 답이나 규칙. 없으면 {@code null} */
    private ResolvedBy evidence;
    /** {@link Verdict#READY}일 때만 기록에 들어가는 세트 */
    List<WorkoutSet> sets = List.of();

    private Entry entry;
    private LineKind kind = LineKind.DATE;
    private Verdict verdict = Verdict.READY;
    private ReasonCode reason;
    private String pendingKey;

    Line(String memoId, int number, String text, LineContent content) {
        this.memoId = memoId;
        this.number = number;
        this.text = text;
        this.content = content;
        if (content instanceof Entry own) {
            entry = own;
        } else if (content instanceof DateHeading heading) {
            entry = heading.entry();
        }
    }

    /** 이 줄에 적힌 세트. 없으면 {@code null}. */
    Entry entry() {
        return entry;
    }

    Verdict verdict() {
        return verdict;
    }

    ResolvedBy evidence() {
        return evidence;
    }

    /** 이 줄의 해석을 정한 답을 남긴다. 여러 개면 가장 약한 근거를 남긴다. */
    void decidedBy(ResolvedBy used) {
        evidence = evidence == null ? used : evidence.weaker(used);
    }

    /** {@code 12/10}이 날짜가 아니라는 답에 따라 세트로 바꾼다. */
    void useSlashAnswer(String answer, DateHeading heading) {
        if (answer.equals(Question.EXCLUDE)) {
            exclude(LineKind.SET, ReasonCode.EXCLUDED_BY_USER);
            return;
        }
        decidedBy(ResolvedBy.ANSWER);
        List<Token> tokens = new ArrayList<>();
        if (heading.year() != 0) {
            tokens.add(reps(heading.year() % 100));
            tokens.add(COMMA);
        }
        tokens.addAll(List.of(reps(heading.month()), COMMA, reps(heading.day())));
        Reading reading = answer.equals("REPS_PER_SET")
                ? SetReader.read(tokens) : new Reading.Unreadable(ReasonCode.REPS_MISSING);
        entry = new Entry(null, false, reading, false, false, Set.of(), null, null, List.of(), Link.NONE);
    }

    private static Token reps(int value) {
        return new Token(Type.NUMBER, Label.REPS, BigDecimal.valueOf(value), String.valueOf(value));
    }

    void accept(LineKind newKind) {
        set(newKind, Verdict.READY, null, null);
    }

    void review(LineKind newKind, QuestionType type, String key) {
        set(newKind, Verdict.REVIEW, type.reason(), key);
    }

    /** 종류는 그대로 두고 질문만 연결한다. */
    void review(QuestionType type, String key) {
        review(kind, type, key);
    }

    /** 앞 줄의 질문에 답해야 정할 수 있는 줄 */
    void waitFor(Line earlier) {
        waitFor(kind, earlier);
    }

    void waitFor(LineKind newKind, Line earlier) {
        questionKeys.add(earlier.pendingKey);
        set(newKind, Verdict.REVIEW, earlier.reason, earlier.pendingKey);
    }

    /** 이름으로 읽은 말이 종목이 아니라는 답에 따라 앞 종목의 세트로 바꾼다. */
    void leaveOutName() {
        String name = entry.name();
        entry = entry.withoutName();
        leaveOut(name);
    }

    /** 기록하지 않는 말을 더한다. */
    void leaveOut(String text) {
        List<String> leftOut = new ArrayList<>(entry.leftOut());
        leftOut.add(text);
        entry = entry.leftOut(List.copyOf(leftOut));
    }

    void reject(LineKind newKind, ReasonCode newReason) {
        set(newKind, Verdict.UNPARSED, newReason, null);
    }

    void reject(ReasonCode newReason) {
        reject(kind, newReason);
    }

    void exclude(LineKind newKind, ReasonCode newReason) {
        set(newKind, Verdict.EXCLUDED, newReason, null);
    }

    void excludeByUser() {
        exclude(kind, ReasonCode.EXCLUDED_BY_USER);
    }

    void linkTo(LineContent.Entry.Link link) {
        entry = entry.link(link);
    }

    /** 줄 전체를 기록하지 않는 말로 바꾼다. */
    void leaveOutAll(String text) {
        entry = entry.leftOut(List.of(text));
    }

    private void set(LineKind newKind, Verdict newVerdict, ReasonCode newReason, String newKey) {
        kind = newKind;
        verdict = newVerdict;
        reason = newReason;
        pendingKey = newKey;
    }

    /** 한 줄에 적은 종목 하나라도 확정하지 못하면 나머지도 같은 판정으로 둔다. */
    void follow(Line other) {
        if (other.pendingKey != null) {
            questionKeys.add(other.pendingKey);
        }
        set(other.kind, other.verdict, other.reason, other.pendingKey);
    }

    MemoLine toMemoLine() {
        List<String> leftOut = entry == null || verdict == Verdict.EXCLUDED ? List.of() : entry.leftOut();
        return new MemoLine(memoId, number, text, kind, verdict, reason, pendingKey, date, leftOut);
    }
}
