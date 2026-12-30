package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Excluded;
import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Weight.Unit;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 한 줄의 종류를 구분한다. */
final class LineReader {

    static final int MAX_LENGTH = 500;

    /** 운동 날짜로 받아들이는 연도. 잘못 적은 연도를 그대로 저장하지 않는다 */
    static final int MIN_YEAR = 1900;
    static final int MAX_YEAR = 2999;

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;

    /** Markdown 인용 기호 */
    private static final Pattern QUOTE_MARK = Pattern.compile("^(?:>\\s*)+");
    /** {@code **벤치**}, {@code *벤치*}처럼 글을 꾸미는 기호. {@code 60*10*3}의 곱셈은 건드리지 않는다 */
    private static final Pattern STRONG_MARK = Pattern.compile("\\*\\*|__|`");
    private static final Pattern EMPHASIS_MARK = Pattern.compile("(?<!\\S)([*_])(?![\\s\\d*_])([^*_]*[^\\s*_])\\1(?!\\S)");
    /** 줄을 그어 지웠거나, 체크하지 않은 칸인지 목록 기호인지 알 수 없는 □로 시작하는 줄 */
    private static final Pattern UNCERTAIN = Pattern.compile("~~[^~]+~~|^□");
    private static final Pattern UNCERTAIN_MARK = Pattern.compile("~~|^□+");
    /** 목록 기호와 Markdown 제목. {@code 1. 60kg}의 1은 목록 번호로 보고 {@code 12.5kg}은 건드리지 않는다. */
    private static final Pattern LIST_MARK = Pattern.compile(
            "^(?:[-*+•·▪◦‣○●■✓✔☑①-⑳]\\s*|#{1,6}\\s+|\\[x]\\s*|\\d{1,2}\\)\\s*"
                    + "|\\d{1,2}\\.\\s+(?=\\D|\\d+(?:\\.\\d+)?\\s*(?:kg|lb|회|개|세트|초|분)))+", FLAGS);
    private static final Pattern UNCHECKED = Pattern.compile("^(?:\\[\\s?]|☐)+");

    private static final Pattern FULL_DATE = Pattern.compile(
            "^[\\[(<]?(\\d{4})\\s*(?:[-./]|년)\\s*(\\d{1,2})\\s*(?:[-./]|월)\\s*(\\d{1,2})(?!\\d)\\s*일?[.\\])>]?(.*)$");
    private static final Pattern MONTH_DAY = Pattern.compile("^[\\[(<]?(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일(?!\\s*차)[\\])>]?(.*)$");
    private static final Pattern SLASH_DATE = Pattern.compile("^[\\[(<]?(\\d{1,2})/(\\d{1,2})(?![\\d/.])\\s*[\\])>]?(.*)$");
    private static final Pattern UNSUPPORTED_DATE = Pattern.compile(
            "^[\\[(<]?(?:(?:\\d{4}|\\d{2})\\s?[-./]\\s?)?(\\d{1,2})\\s?[-./]\\s?(\\d{1,2})(?![\\d/])\\.?[\\])>]?(.*)$");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(?:\\d{4}|\\d{2})(\\d{2})(\\d{2})(?!\\d)(.*)$");
    private static final Pattern DAY_LABEL = Pattern.compile("^[\\[(<]?(?:[월화수목금토일]요일|day\\s*\\d+|\\d+\\s*일\\s*차)(?![가-힣])\\D*$", FLAGS);
    /** {@code 25일(금) 하체}처럼 월이 없는 날짜 */
    private static final Pattern DAY_ONLY = Pattern.compile("^[\\[(<]?\\d{1,2}\\s*일(?!\\s*차)[\\])>]?(\\D*)$");
    /** {@code Dec 25}. {@code Decline 60}은 종목이다 */
    private static final Pattern ENGLISH_DATE = Pattern.compile(
            "^(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?"
                    + "|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.?\\s*\\d{1,2}(?:st|nd|rd|th)?(?![a-z가-힣\\d])\\D*$", FLAGS);
    private static final Pattern WEEKDAY = Pattern.compile("^\\s*[(\\[]?[월화수목금토일](?:요일)?[)\\]]?(?=$|[\\s,:·-])");
    /** {@code 1/2 스쿼트}는 1월 2일일 수도, 절반만 앉는 스쿼트일 수도 있다 */
    private static final Pattern FRACTION = Pattern.compile("^(?:1/2|1/4|3/4)\\s");
    /** 날짜가 아니라 {@code 12/10회}, {@code 12.5 x 10}처럼 값이 이어지는 경우 */
    private static final Pattern VALUE_CONTINUES = Pattern.compile("^\\s*(?:kg|lb|킬로|키로|파운드|회|개|번|세트|셋|set|rep|초|분|시간|[x×*=,~+]|-\\s*\\d)", FLAGS);

    private static final Pattern PLAN = Pattern.compile(
            "다음\\s*주|다음\\s*번|다음에|담주|내일|목표|예정|계획|하기로|도전(?!\\s*(?:성공|실패|완료))");
    private static final Pattern CHALLENGED = Pattern.compile("도전\\s*(?=성공|실패|완료)");
    private static final Pattern REST_TIME = Pattern.compile(
            "(?:세트\\s*(?:간|사이)\\s*)?(?:휴식|쉬는|쉼|\\brest\\b)\\s*(?:시간)?\\s*[:은]?\\s*\\d+\\s*(?:초|분|sec|min)(?:\\s*\\d+\\s*초)?(?:씩)?"
                    + "|\\d+\\s*(?:초|분|sec|min)(?:\\s*\\d+\\s*초)?(?:씩)?\\s*(?:휴식|쉬고|쉬기|쉼|\\brest\\b)(?:\\s*후(?![가-힣]))?", FLAGS);
    private static final Pattern REST_WORD = Pattern.compile("휴식|쉬는|쉬고|쉬기|\\brest\\b", FLAGS);
    private static final Pattern TOTAL = Pattern.compile("^(?:총|합계|토탈|total|=)", FLAGS);
    private static final Pattern TOTAL_COUNT = Pattern.compile(
            "^(?:총|합계|총합|토탈|total)?\\s*[:=]?\\s*(\\d{1,6})\\s*(회|개|세트|셋트|셋|reps?|sets?)(?![가-힣a-z])\\s*$", FLAGS);
    /** 숫자가 있어도 운동 기록이 아닌 줄 */
    private static final Pattern PERSONAL_NOTE = Pattern.compile(
            "체중|몸무게|인바디|체지방|골격근|칼로리|kcal|심박|걸음|수면|기상|운동\\s*시간|소요|\\d\\s*시(?!간)|\\d:\\d{2}", FLAGS);
    private static final Pattern WARMUP = Pattern.compile("(?:워밍\\s*업|웜\\s*업|준비\\s*세트|warm\\s*-?\\s*up)(?:\\s*세트)?", FLAGS);

    /** 해석에서 빼는 각도와 좌석 번호 */
    private static final Pattern SEAT = Pattern.compile("(?:좌석|시트|의자|안장|seat)\\s*(?:높이|번호)?\\s*:?\\s*\\d+\\s*(?:번|단|칸)?(?![가-힣\\d])", FLAGS);
    private static final Pattern ANGLE = Pattern.compile("(?<!\\d)(\\d{1,3})(\\s*(?:도(?![가-힣])|°))");
    private static final Pattern VALUES_START = Pattern.compile("(?:각각?\\s*)?(?:맨몸\\s*)?(?:(?<![a-z])x\\s*|[×✕✖*]\\s*)?\\d|맨몸\\s*$", FLAGS);
    private static final char MASK = '\uE000';

    /** 종목 이름이 아니라 세트를 꾸미는 말 */
    private static final Pattern SET_PREFIX = Pattern.compile("^(?:본|탑|백\\s*오프|드[랍롭]|마지막|추가|메인|첫|그\\s*다음)\\s*(?:세트)?$");
    private static final Pattern BODY_PART = Pattern.compile(
            "^(?:(?:가슴|등|하체|상체|전신|어깨|이두|삼두|팔|복근|복부|코어|엉덩이|다리|유산소)(?:\\s*운동)?[\\s,/+&·]*)+$");
    private static final Pattern KNOWN_EXERCISE = Pattern.compile(
            "프레스|스쿼트|데드|로우|풀\\s*다운|풀\\s*업|턱걸이|친업|딥스|컬|레이즈|플라이|익스텐션|런지|푸[시쉬]\\s*업|팔굽혀펴기"
                    + "|크런치|플랭크|싯업|윗몸|벤치|킥백|슈러그|쓰러스트|버피|런닝|러닝|사이클|풀오버|케이블|머신|레그", FLAGS);
    private static final Pattern SENTENCE = Pattern.compile(
            "^(?:오늘|어제|컨디션|느낌|참고|메모)|(?:다|요|네|듯|까|죠|뻐근|별로|ㅠ|ㅜ|ㅋ|ㅎ|[.!?~])$|^\\(.*\\)$");
    /** 운동한 시간을 적은 줄의 앞부분 */
    private static final Pattern WHOLE_WORKOUT = Pattern.compile(
            "^(?:오늘|총|전체|가슴|등|하체|상체|전신|어깨|이두|삼두|팔|다리)?\\s*운동$");
    /** 종목 이름 뒤에 붙는, 이름이 아닌 말 */
    private static final Pattern NAME_SUFFIX = Pattern.compile("\\s+(?:총|맨몸)$");
    /** 음수로 적은 중량은 도와준 무게일 때가 많다 */
    private static final Pattern NEGATIVE = Pattern.compile("(?:^|\\s)-\\d+(?:\\.\\d+)?\\s*(?:kg|lb)", FLAGS);
    private static final Pattern TRAILING_NOISE = Pattern.compile("[\\s.!~ㅋㅎㅠㅜ]{1,500}$");
    private static final Pattern NAME_EDGE = Pattern.compile("^[\\s,:;=/·+\\-\\[(]+|[\\s,:;=/·+\\-\\[(]+$");
    private static final Pattern EMPTY_BRACKETS = Pattern.compile("\\(\\s*\\)|\\[\\s*]");

    private LineReader() {
    }

    /** 해석용 사본의 표기를 통일한다. 원문은 바꾸지 않는다. */
    static String normalize(String text) {
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        StringBuilder result = new StringBuilder(composed.length());
        for (int i = 0; i < composed.length(); i++) {
            char c = composed.charAt(i);
            if (c >= '！' && c <= '～') {
                result.append((char) (c - 0xFEE0));
            } else if (c == '㎏') {
                result.append("kg");
            } else if (c == '–' || c == '—' || c == '−') {
                result.append('-');
            } else if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\uFEFF' || c == '\uFE0F') {
                continue;
            } else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                result.append(' ');
            } else if (c >= MASK && c <= MASK + 9) {
                // 각도를 가리는 데 쓰는 문자라서 원문에 있던 것은 모르는 글자로 바꾼다.
                result.append('?');
            } else {
                result.append(c);
            }
        }
        return result.toString().strip();
    }

    /** @param text {@link #normalize}한 줄. 비어 있지 않다 */
    static LineContent read(String text) {
        String plain = STRONG_MARK.matcher(QUOTE_MARK.matcher(text).replaceFirst("")).replaceAll("");
        plain = EMPHASIS_MARK.matcher(plain).replaceAll("$2").strip();
        String line = LIST_MARK.matcher(plain).replaceFirst("").strip();
        if (UNCHECKED.matcher(line).find()) {
            return withhold(read(UNCHECKED.matcher(line).replaceFirst("").strip()), true);
        }
        if (UNCERTAIN.matcher(line).find()) {
            return withhold(read(UNCERTAIN_MARK.matcher(line).replaceAll("").strip()), false);
        }
        if (line.isEmpty()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        DateHeading date = readDate(line);
        return date != null ? date : readRecord(line);
    }

    /**
     * 하지 않았거나 지운 줄. 기록하지 않지만, 날짜나 종목이었다면 다음 줄이 그 앞의 날짜나 종목으로 읽히지 않게 한다.
     *
     * @param content 표시를 떼고 읽은 내용
     * @param planned 체크하지 않은 항목인지. 아니면 지웠는지 기록인지 알 수 없는 줄이다
     */
    private static LineContent withhold(LineContent content, boolean planned) {
        if (content instanceof DateHeading) {
            return new DateHeading(Form.UNSUPPORTED, null, 0, 0, null);
        }
        if (!planned && content instanceof Entry entry && entry.name() == null) {
            return unreadableSet(entry.hasWeight());
        }
        boolean endsExercise = content instanceof Text || content instanceof Entry entry && entry.name() != null
                || content.isEndOfExercise();
        return planned
                ? new Excluded(LineKind.PLAN, ReasonCode.PLAN, endsExercise)
                : new Unreadable(LineKind.UNKNOWN, ReasonCode.UNKNOWN_NOTATION, endsExercise);
    }

    /** 앞 종목의 세트로 보이지만 값을 읽지 못한 줄 */
    private static Entry unreadableSet(boolean hasWeight) {
        return new Entry(null, false, new Reading.Unreadable(ReasonCode.UNKNOWN_NOTATION), false, hasWeight, Set.of(), null);
    }

    private static DateHeading readDate(String line) {
        Matcher full = FULL_DATE.matcher(line);
        if (full.matches()) {
            LocalDate date = date(full.group(1), full.group(2), full.group(3));
            return new DateHeading(date == null ? Form.INVALID : Form.FULL, date, 0, 0, entryAfterDate(full.group(4)));
        }
        Matcher korean = MONTH_DAY.matcher(line);
        if (korean.matches()) {
            return withoutYear(korean, Form.WITHOUT_YEAR, Form.INVALID);
        }
        if (DAY_LABEL.matcher(line).matches()) {
            return new DateHeading(Form.DAY_LABEL, null, 0, 0, null);
        }
        if (ENGLISH_DATE.matcher(line).matches()) {
            return new DateHeading(Form.UNSUPPORTED, null, 0, 0, null);
        }
        Matcher dayOnly = DAY_ONLY.matcher(line);
        if (dayOnly.matches()) {
            String label = WEEKDAY.matcher(dayOnly.group(1)).replaceFirst("").strip();
            if (label.isEmpty() || BODY_PART.matcher(label).matches()) {
                return new DateHeading(Form.UNSUPPORTED, null, 0, 0, null);
            }
        }
        Matcher slash = SLASH_DATE.matcher(line);
        if (slash.matches() && isDateLabel(slash.group(3)) && isMonthDay(slash)) {
            if (FRACTION.matcher(line).find() && KNOWN_EXERCISE.matcher(line).find()) {
                return new DateHeading(Form.UNSUPPORTED, null, 0, 0, null);
            }
            boolean bare = slash.group(3).isBlank();
            return withoutYear(slash, bare ? Form.BARE_SLASH : Form.WITHOUT_YEAR, null);
        }
        for (Pattern pattern : List.of(UNSUPPORTED_DATE, COMPACT_DATE)) {
            Matcher other = pattern.matcher(line);
            if (other.matches() && isMonthDay(other) && isDateLabel(other.group(3))
                    && !isSlashListOnly(line, other.group(3))) {
                return new DateHeading(Form.UNSUPPORTED, null, 0, 0, null);
            }
        }
        return null;
    }

    /** {@code 20/12/10}만 있는 줄은 횟수 나열로 보고 날짜로 단정하지 않는다. */
    private static boolean isSlashListOnly(String line, String rest) {
        return rest.isBlank() && line.indexOf('/') >= 0;
    }

    /** 날짜 뒤에 올 수 있는 글인지. 값이 이어지면 날짜가 아니라 세트를 적은 줄이다. */
    private static boolean isDateLabel(String rest) {
        if (rest.isBlank()) {
            return true;
        }
        if (VALUE_CONTINUES.matcher(rest).find()) {
            return false;
        }
        String label = WEEKDAY.matcher(rest).replaceFirst("");
        if (label.chars().noneMatch(Character::isDigit)) {
            return true;
        }
        return readRecord(label.strip()) instanceof Entry entry && entry.name() != null;
    }

    private static DateHeading withoutYear(Matcher matcher, Form form, Form invalid) {
        if (!isMonthDay(matcher)) {
            return new DateHeading(invalid, null, 0, 0, null);
        }
        return new DateHeading(form, null, Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                entryAfterDate(matcher.group(3)));
    }

    /** 날짜와 같은 줄에 적힌 운동 기록. {@code 가슴 1시간}처럼 부위와 시간만 있으면 제목으로 본다. */
    private static Entry entryAfterDate(String rest) {
        String text = WEEKDAY.matcher(rest).replaceFirst("").strip();
        if (text.isEmpty()) {
            return null;
        }
        LineContent content = readRecord(text);
        if (content instanceof Unreadable unreadable && unreadable.kind() == LineKind.SET) {
            return unreadableSet(true);
        }
        if (!(content instanceof Entry entry)) {
            return null;
        }
        boolean label = entry.name() == null || BODY_PART.matcher(entry.name()).matches();
        boolean measured = text.matches("(?i).*\\d\\s*(?:kg|lbs?|회|개|세트|셋|sets?|reps?).*") || !label;
        return measured ? entry : null;
    }

    private static LineContent readRecord(String original) {
        if (PLAN.matcher(original).find()) {
            boolean title = KNOWN_EXERCISE.matcher(original).find() && original.chars().noneMatch(Character::isDigit);
            return new Excluded(LineKind.PLAN, ReasonCode.PLAN, title);
        }
        String line = CHALLENGED.matcher(original).replaceAll("");
        if (REST_WORD.matcher(line).find()) {
            line = EMPTY_BRACKETS.matcher(REST_TIME.matcher(line).replaceAll(" ")).replaceAll(" ").strip();
            boolean onlyRest = line.chars().noneMatch(Character::isDigit);
            if (onlyRest) {
                return new Excluded(LineKind.REST, ReasonCode.REST);
            }
            if (REST_WORD.matcher(line).find()) {
                return readEntry(line, false);
            }
            line = NAME_EDGE.matcher(line).replaceAll("").strip();
        }
        if (TOTAL.matcher(line).find()) {
            return readTotal(line);
        }
        if (PERSONAL_NOTE.matcher(line).find() && !KNOWN_EXERCISE.matcher(line).find()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        return line.chars().anyMatch(Character::isDigit) ? readEntry(line, true) : readText(line);
    }

    private static Total readTotal(String line) {
        Matcher count = TOTAL_COUNT.matcher(line);
        if (!count.matches()) {
            return new Total(null, Label.NONE);
        }
        boolean sets = count.group(2).matches("(?i)세트|셋트|셋|sets?");
        return new Total(new BigDecimal(count.group(1)), sets ? Label.SETS : Label.REPS);
    }

    private static LineContent readText(String line) {
        String text = WARMUP.matcher(line).replaceAll("").strip();
        if (text.isEmpty() || SET_PREFIX.matcher(text).matches()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (line.contains("실패")) {
            // 어느 세트가 실패했는지 알 수 없지만 기록을 바꾸는 말이라 일반 문장으로 넘기지 않는다.
            return new Unreadable(LineKind.NOTE, ReasonCode.UNKNOWN_NOTATION, KNOWN_EXERCISE.matcher(line).find());
        }
        String name = text.replaceAll("^[\\[<]|[\\]>:]$", "").strip();
        if (BODY_PART.matcher(name).matches()) {
            return new Text(name, Role.BODY_PART);
        }
        boolean known = KNOWN_EXERCISE.matcher(name).find();
        if (SENTENCE.matcher(text).find() || !known && endsWithNoun(text) || name.codePoints().noneMatch(Character::isLetter)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        return new Text(name, known ? Role.KNOWN_EXERCISE : Role.MAYBE_EXERCISE);
    }

    /** {@code 아픔}, {@code 힘들었음}처럼 받침 ㅁ으로 끝나는 문장인지. 햄과 암은 종목 이름에 쓴다. */
    private static boolean endsWithNoun(String text) {
        char last = text.charAt(text.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 16 && last != '햄' && last != '암';
    }

    /** @param readable 세트의 값으로 확정해도 되는 줄인지. 아니면 어느 종목의 줄인지만 본다 */
    private static LineContent readEntry(String line, boolean readable) {
        boolean warmup = WARMUP.matcher(line).find();
        String text = warmup ? WARMUP.matcher(line).replaceAll(" ") : line;
        text = SEAT.matcher(text).replaceAll(" ");
        text = ANGLE.matcher(text).replaceAll(match -> mask(match.group(1)) + match.group(2));
        text = TRAILING_NOISE.matcher(text).replaceFirst("");

        Matcher start = VALUES_START.matcher(text);
        if (!start.find()) {
            // 각도나 좌석 번호만 있는 줄은 종목 이름으로 볼 수 있다.
            String name = cleanName(text);
            return name.isEmpty() ? new Excluded(LineKind.NOTE, ReasonCode.NOTE) : readText(name);
        }
        String prefix = text.substring(0, start.start());
        String name = NAME_SUFFIX.matcher(cleanName(prefix)).replaceFirst("");
        List<Token> tokens = Token.split(text.substring(start.start()));
        int bracket = openBracket(prefix, text);
        if (!readable || bracket >= 0 || NEGATIVE.matcher(line).find()) {
            return unreadable(bracket >= 0 ? cleanName(prefix.substring(0, bracket)) : name, tokens);
        }
        Reading reading = SetReader.read(tokens);

        boolean measured = tokens.stream().anyMatch(Token::isLabelled);
        if (!measured && reading instanceof Reading.Unreadable && SENTENCE.matcher(line).find()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (SET_PREFIX.matcher(name).matches()) {
            name = "";
        }
        if (name.isEmpty() && warmup && tokens.stream().allMatch(token -> token.label() == Label.SECONDS)) {
            name = "워밍업";
        }
        if (WHOLE_WORKOUT.matcher(name).matches() && tokens.stream().allMatch(token -> token.label() == Label.SECONDS)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        boolean unmatched = name.chars().filter(c -> c == '(').count() != name.chars().filter(c -> c == ')').count();
        if (unmatched || SENTENCE.matcher(name).find()) {
            return unreadable(name, tokens);
        }

        Set<Unit> units = EnumSet.noneOf(Unit.class);
        tokens.stream().map(token -> token.label().unit()).filter(unit -> unit != null).forEach(units::add);
        boolean hasWeight = !units.isEmpty() || reading instanceof Reading.Ambiguous ambiguous
                && ambiguous.type() == QuestionType.NUMBER_ORDER || hasWrittenWeight(reading);
        Integer setNumber = tokens.size() > 1 && tokens.getFirst().label() == Label.SETS
                && tokens.getFirst().number().compareTo(BigDecimal.valueOf(SetReader.MAX_SETS_PER_LINE)) <= 0
                ? tokens.getFirst().number().intValue() : null;
        boolean nameUnsure = !name.isEmpty() && !measured && reading instanceof Reading.Unreadable
                && !KNOWN_EXERCISE.matcher(name).find();
        return new Entry(name.isEmpty() ? null : name, nameUnsure, reading, warmup, hasWeight, units, setNumber);
    }

    /**
     * {@code 풀업 (보조 20kg) 8회}처럼 숫자가 괄호 안의 글에 이어지면 세트의 값이 아닐 수 있다.
     *
     * @return 그런 괄호의 위치. 줄 전체를 묶은 괄호이거나 {@code (60kg)}처럼 숫자만 묶었으면 -1
     */
    private static int openBracket(String prefix, String text) {
        int open = prefix.lastIndexOf('(');
        boolean closed = open < prefix.lastIndexOf(')');
        boolean wholeLine = open == 0 && text.endsWith(")");
        boolean hasWord = open >= 0 && prefix.substring(open).chars().anyMatch(Character::isLetter);
        return closed || wholeLine || !hasWord ? -1 : open;
    }

    /** 값을 읽지 못한 세트. 다른 종목의 이름이 있으면 그 종목이 시작된 것으로 본다. */
    private static LineContent unreadable(String name, List<Token> tokens) {
        boolean exercise = KNOWN_EXERCISE.matcher(name).find()
                || !name.isEmpty() && !SENTENCE.matcher(name).find() && !REST_WORD.matcher(name).find();
        if (exercise) {
            return new Unreadable(LineKind.SET, ReasonCode.UNKNOWN_NOTATION, true);
        }
        return unreadableSet(tokens.stream().anyMatch(token ->
                token.number() != null && (token.label() == Label.NONE || token.label().unit() != null)));
    }

    private static boolean hasWrittenWeight(Reading reading) {
        return reading instanceof Reading.Sets sets && sets.values().stream().anyMatch(value -> value.weight() != null);
    }

    private static String cleanName(String text) {
        String name = EMPTY_BRACKETS.matcher(text).replaceAll(" ");
        name = NAME_EDGE.matcher(name).replaceAll("").replaceAll("\\s+", " ");
        return unmask(name);
    }

    /** 각도의 숫자를 다른 문자로 바꿔 세트의 값으로 읽히지 않게 한다. */
    private static String mask(String digits) {
        return shift(digits, MASK - '0');
    }

    private static String unmask(String text) {
        StringBuilder result = new StringBuilder(text.length());
        text.chars().forEach(c -> result.append((char) (c >= MASK && c <= MASK + 9 ? c - MASK + '0' : c)));
        return result.toString();
    }

    private static String shift(String digits, int offset) {
        StringBuilder result = new StringBuilder(digits.length());
        digits.chars().forEach(c -> result.append((char) (c + offset)));
        return result.toString();
    }

    private static boolean isMonthDay(Matcher matcher) {
        int month = Integer.parseInt(matcher.group(1));
        int day = Integer.parseInt(matcher.group(2));
        try {
            MonthDay.of(month, day);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    private static LocalDate date(String year, String month, String day) {
        int yearNumber = Integer.parseInt(year);
        if (yearNumber < MIN_YEAR || yearNumber > MAX_YEAR) {
            return null;
        }
        try {
            return LocalDate.of(yearNumber, Integer.parseInt(month), Integer.parseInt(day));
        } catch (DateTimeException e) {
            return null;
        }
    }
}
