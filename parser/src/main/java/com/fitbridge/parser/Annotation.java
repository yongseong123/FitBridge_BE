package com.fitbridge.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 세트의 값이 아닌 말을 줄에서 떼어 낸다. 뗀 말은 조용히 버리지 않고 모아 둔다. */
final class Annotation {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;

    private static final Pattern REST_AFTER_WORD = Pattern.compile(
            "(?:세트\\s*(?:간|사이)\\s*)?(?:휴식|쉬는|쉼|\\brest\\b)\\s*(?:시간)?\\s*[:은]?\\s*\\d+\\s*(?:초|분|sec|min|s(?![a-z]))(?:\\s*\\d+\\s*초)?(?:씩)?", FLAGS);
    private static final Pattern REST_BEFORE_WORD = Pattern.compile(
            "\\d+\\s*(?:초|분|sec|min)(?:\\s*\\d+\\s*초)?(?:씩)?\\s*(?:휴식|쉬고|쉬기|쉼|\\brest\\b)(?:\\s*후(?![가-힣]))?", FLAGS);

    private static final String TIME_OF_DAY = "(?:새벽|아침|오전|점심|오후|저녁|밤|\\bat\\b)";
    /** {@code 저녁 7시}, {@code 오후 7:30}, {@code 19:30~21:00}. {@code 플랭크 1:30}은 운동 시간이라 넣지 않는다 */
    private static final Pattern CLOCK = Pattern.compile(
            TIME_OF_DAY + "?\\s*\\d{1,2}\\s*시(?:\\s*\\d{1,2}\\s*분|\\s*반)?(?:\\s*(?:~|-|부터|에서)\\s*\\d{1,2}\\s*시(?:\\s*\\d{1,2}\\s*분|\\s*반)?)?(?:에|쯤|까지|경)?(?![가-힣])"
                    + "|" + TIME_OF_DAY + "\\s*\\d{1,2}:\\d{2}(?::\\d{2})?"
                    + "|(?<!\\d)\\d{1,2}:\\d{2}\\s*(?:[~-]\\s*\\d{1,2}:\\d{2}|[ap]\\.?m\\b\\.?)", FLAGS);
    private static final Pattern LEADING_CLOCK = Pattern.compile("^(?:[01]?\\d|2[0-3]):[0-5]\\d(?=\\s+[가-힣a-z]|$)", FLAGS);

    /** 운동의 양이 아닌 측정값 */
    private static final Pattern METRIC = Pattern.compile(
            "(?:시속|평속)\\s*\\d+(?:\\.\\d+)?\\s*(?:km/h|km|킬로|키로)?(?:\\s?(?:으로|로))?(?![가-힣\\d])"
                    + "|\\d+(?:[.,]\\d+)?\\s*km/h\\s*속도(?:로)?(?![가-힣])"
                    + "|(?:페이스|pace)\\s*:?\\s*\\d+\\s*(?:['′:분]\\s*\\d{1,2}\\s*(?:[\"″]|초)?)?(?:\\s*/\\s*km)?"
                    + "|(?:칼로리|심박수?|맥박|평균\\s*심박수?|속도|평속|경사도?|케이던스|레벨|강도|저항|난이도|\\blevel\\b|\\blv\\.?|\\bspeed\\b|\\bincline\\b)"
                    + "\\s*[:은는]?\\s*\\d+(?:\\.\\d+)?(?:\\s*(?:km/h|kph|kcal|bpm|rpm|%|도|단계|단))?(?![가-힣\\d])"
                    + "|\\d+(?:[.,]\\d+)?\\s*(?:kcal|칼로리|km/h|kph|bpm|rpm|watts?|와트|걸음)(?![a-z가-힣])"
                    + "|\\d+['′]\\d{2}[\"″]?\\s*/\\s*km", FLAGS);
    private static final Pattern EFFORT = Pattern.compile(
            "\\brpe\\s*[:=]?\\s*\\d+(?:\\.\\d+)?|\\brir\\s*[:=]?\\s*\\d+|\\d+\\s*rir\\b", FLAGS);
    /** {@code 60kg x 10 @8}. 중량과 횟수를 이미 적은 뒤의 1~10만 강도로 본다 */
    private static final Pattern EFFORT_MARK = Pattern.compile(
            "(?<=\\d)(?:\\s*(?:회|개|번|세트|셋|reps?|sets?))?\\s*(@\\s*(?:10|[1-9](?:\\.5)?))(?=\\s*(?:$|[,(]))", FLAGS);
    private static final Pattern TEMPO = Pattern.compile(
            "(?:템포|\\btempo\\b)\\s*:?\\s*\\d(?:\\s*[-/]?\\s*[\\dx]){1,3}"
                    + "|\\d+\\s*초\\s*(?:간\\s*)?(?:정지|멈춤|멈추고|퍼즈|\\bpause\\b)", FLAGS);
    private static final Pattern SEAT = Pattern.compile(
            "(?:좌석|시트|의자|안장|seat)\\s*(?:높이|번호)?\\s*:?\\s*\\d+\\s*(?:번|단|칸)?(?![가-힣\\d])", FLAGS);
    /** {@code 런닝머신 / 걷기 25분}의 걷기. 다른 종목이 아니라 기구에서 한 방법이다 */
    private static final Pattern TREADMILL_MANNER = Pattern.compile(
            "(?<=머신|트레드밀)\\s*(?:/\\s*)+(?:(?:빠르게|빨리|천천히)\\s*)?(?:걷기|달리기|뛰기|조깅)\\s*/?\\s*(?=\\d)");
    /** {@code 3칸 15회}, {@code 핀 5번 15회}. 기구마다 무게가 달라 중량으로 읽지 않는다 */
    private static final Pattern MACHINE_STEP = Pattern.compile(
            "(?<![\\d.])(?:\\d{1,2}\\s*(?:칸|핀|블[럭록])|(?<![가-힣])핀\\s*\\d{1,2}\\s*번?)\\s*[x×*/,]?\\s*(?=\\d)", FLAGS);
    private static final Pattern WEIGHT_UNIT = Pattern.compile("\\d\\s*(?:kg|lb|킬로|키로|파운드)", FLAGS);
    private static final Pattern EMPTY_BAR = Pattern.compile("(?<![가-힣])(?:빈\\s*(?:봉|바)|봉)(?![가-힣])");
    private static final Pattern EVERY_SIDE = Pattern.compile("(?<![가-힣])(?:한|양|각)\\s*(?:손|팔|쪽|다리|발)(?:\\s*당|에|씩)?(?![가-힣])");
    private static final Pattern BEST_EFFORT = Pattern.compile("\\b(?:amrap|max)\\b|맥스|최대(?![가-힣])", FLAGS);

    /** 완료했다는 말과 함께 적어도 세트의 결과가 아니라 평가인 말 */
    private static final Pattern ACHIEVED = Pattern.compile("(?:목표\\s*달성|계획대로|예정대로)(?:\\s*(?:완료|성공))?(?:함|했음|했다)?(?![가-힣])");

    private static final Pattern EMPTY_BRACKETS = Pattern.compile("\\(\\s*[,:]?\\s*\\)|\\[\\s*]");
    private static final Pattern NOTE_IN_BRACKETS = Pattern.compile("\\(([^()\\d]{1,100})\\)|\\[([^\\[\\]\\d]{1,100})]");
    /** 값을 적은 부분이 끝나는 곳 */
    private static final Pattern VALUE = Pattern.compile(
            "\\d(?:\\s*(?:kg|킬로그램|킬로미터|킬로|키로|km|미터|m|lbs?|파운드|회|개|번|reps?|세트|셋트|셋|sets?|라운드|rounds?|초|sec|분|min|시간)"
                    + "(?![a-z가-힣]))?|(?:실패|성공|완료)(?:함|했음|했다)?(?![가-힣])|씩(?![가-힣])|맨몸|[)\\]]", FLAGS);
    /** 기록의 뜻을 바꿀 수 있어 떼어 내면 안 되는 말 */
    private static final Pattern MATTERS = Pattern.compile(
            "못|안\\s*[되됨함하했]|않|실패|성공|완료|취소|빼|뺐|제외|보조|도움|도와|어시|스팟|남|부족|미만|이하|이상|넘|정도|쯤|약간만|까지|포함|추가|더|덜|대신|씩|마다"
                    + "|하프|절반|좌|우측|왼|오른|번갈|목표(?!\\s*달성)|계획(?!대로)|예정(?!보다|대로)|도전|중단|포기|스킵|패스|예상|가능|할\\s*것|하자|원판|빈\\s*봉|빈\\s*바|맨몸|각|휴식|쉬"
                    + "|正|\\bx\\b|[xo○●×✓✔✅☑/|]\\s*$|[❌👎🚫⛔🙅❎✕✖]", FLAGS);
    /** 세트 뒤에 기호 없이 이어 적어도 느낌이나 평가로 볼 수 있는 말 */
    private static final Pattern FEELING = Pattern.compile(
            "힘들|힘듦|힘듬|쉬웠|쉬움|쉽|가벼|가볍|무거|무겁|좋|최고|최악|굿|\\bgood\\b|\\bnice\\b|\\beasy\\b|\\bhard\\b|\\bheavy\\b|\\blight\\b|자극|느낌|컨디션"
                    + "|펌핑|만족|아쉽|뿌듯|피곤|뻐근|아프|아픔|아팠|통증|집중|안정|흔들|자세|폼|그립|벨트|스트랩|천천히|빠르게|\\bp\\.?[rb]\\b|신기록|기록|갱신"
                    + "|^했|^함$|^끝|빡세|빡셌|빡셈|버거|무난|여유|털렸|목표\\s*달성|계획대로|예정", FLAGS);

    private final List<String> leftOut = new ArrayList<>();

    /** 떼어 낸 말을 적힌 순서와 상관없이 모은 것 */
    List<String> leftOut() {
        return List.copyOf(leftOut);
    }

    void leaveOut(String text) {
        String piece = text.replaceAll("[\uE011\uE012]", "").strip().replaceAll("^[,·:;/\\-~]+\\s*|\\s*[,·:;/\\-~]+$", "");
        if (!piece.isEmpty()) {
            leftOut.add(piece);
        }
    }

    String remove(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            leaveOut(matcher.group());
            matcher.appendReplacement(result, " ");
        }
        return EMPTY_BRACKETS.matcher(matcher.appendTail(result)).replaceAll(" ").strip();
    }

    /**
     * 휴식 시간을 뗀다. {@code 30초 휴식 90초}의 30초는 운동한 시간이므로 {@code 휴식 90초}를 먼저 찾는다.
     */
    String removeRest(String text) {
        return remove(REST_BEFORE_WORD, remove(REST_AFTER_WORD, text));
    }

    /** 시각과 칼로리, 강도, 템포처럼 기록하지 않는 숫자를 뗀다. */
    String removeMeasurements(String text) {
        String result = remove(CLOCK, remove(LEADING_CLOCK, text));
        if (!hasLetter(result)) {
            return result;
        }
        for (Pattern pattern : List.of(METRIC, EFFORT, TEMPO, SEAT)) {
            result = remove(pattern, result);
        }
        return result.indexOf('/') < 0 ? result : remove(TREADMILL_MANNER, result);
    }

    /** 세트를 적은 부분에서 값이 아닌 말을 뗀다. 기록의 뜻을 바꿀 수 있는 말은 남겨서 읽지 못한 줄이 되게 한다. */
    String removeNotes(String values) {
        String text = remove(ACHIEVED, remove(BEST_EFFORT, remove(EVERY_SIDE, values)));
        text = removeEffortMark(text);
        Matcher brackets = NOTE_IN_BRACKETS.matcher(text);
        StringBuilder result = new StringBuilder();
        while (brackets.find()) {
            String note = brackets.group(1) != null ? brackets.group(1) : brackets.group(2);
            boolean removable = hasLetter(note) && !MATTERS.matcher(note).find();
            if (removable) {
                leaveOut(brackets.group());
            }
            brackets.appendReplacement(result, Matcher.quoteReplacement(removable ? " " : brackets.group()));
        }
        return removeTail(brackets.appendTail(result).toString());
    }

    private String removeEffortMark(String text) {
        Matcher mark = EFFORT_MARK.matcher(text);
        boolean hasWeight = text.toLowerCase().matches(".*\\d\\s*(?:kg|lb|킬로|키로|파운드).*");
        boolean hasReps = text.replaceAll("@.*", "").replaceAll("\\D+", " ").strip().contains(" ");
        if (!hasWeight || !hasReps || !mark.find()) {
            return text;
        }
        leaveOut(mark.group(1));
        return (text.substring(0, mark.start(1)) + " " + text.substring(mark.end(1))).strip();
    }

    private String removeTail(String text) {
        int end = 0;
        Matcher value = VALUE.matcher(text);
        while (value.find()) {
            end = value.end();
        }
        String tail = text.substring(end);
        String words = tail.replaceAll("^[\\s,·:;./~|\\-]+", "").strip();
        boolean separated = tail.matches("(?s)\\s*[,·:;.~\\-].*");
        boolean hasLetter = hasLetter(words);
        if (end == 0 || !hasLetter || MATTERS.matcher(words).find() || !separated && !FEELING.matcher(words).find()) {
            return text;
        }
        leaveOut(words);
        return text.substring(0, end);
    }

    /** 빈 봉의 무게는 짐작하지 않는다. {@code 빈봉 20kg}처럼 무게를 함께 적었을 때만 그 무게를 쓴다. */
    String removeEmptyBar(String text) {
        return remove(EMPTY_BAR, text);
    }

    /** 기구의 칸 수를 뗀다. 앞 세트에 적은 중량을 잇지 않도록 중량이 없는 세트라고 적어 둔다. */
    String removeMachineStep(String text) {
        if (text.indexOf('칸') < 0 && text.indexOf('핀') < 0 && text.indexOf('블') < 0) {
            return text;
        }
        Matcher step = MACHINE_STEP.matcher(text);
        if (WEIGHT_UNIT.matcher(text).find() || !step.find()) {
            return text;
        }
        leaveOut(step.group().replaceAll("[x×*]\\s*$", ""));
        return text.substring(0, step.start()) + "맨몸 " + text.substring(step.end());
    }

    static boolean hasLetter(String text) {
        return text.codePoints().anyMatch(Character::isLetter);
    }

    static boolean hasEmptyBar(String text) {
        return EMPTY_BAR.matcher(text).find();
    }

    /** 종목 이름 뒤에 붙은 {@code 한손}을 뗀다. 한 손 중량은 적힌 값 그대로 쓴다. */
    String removeSide(String name) {
        Matcher side = EVERY_SIDE.matcher(name);
        int start = -1;
        while (side.find()) {
            start = side.end() == name.length() && side.start() > 0 ? side.start() : -1;
        }
        if (start < 0) {
            return name;
        }
        leaveOut(name.substring(start));
        return name.substring(0, start).strip();
    }
}
