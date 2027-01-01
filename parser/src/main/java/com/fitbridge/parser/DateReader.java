package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Several;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 날짜로 시작하는 줄을 읽는다. 날짜인지 세트인지 확실하지 않으면 날짜로 단정하지 않는다. */
final class DateReader {

    /** 운동 날짜로 받아들이는 연도. 잘못 적은 연도를 그대로 저장하지 않는다 */
    private static final int MIN_YEAR = 1900;
    private static final int MAX_YEAR = 2999;
    private static final int CENTURY = 2000;
    /** 두 자리 숫자를 연도로 볼 범위. 횟수를 나열한 {@code 20/12/10}과 헷갈리지 않게 한다 */
    private static final int RECENT_YEARS = 5;

    private static final Pattern FULL_DATE = Pattern.compile(
            "^[\\[(<]?(\\d{4})\\s*(?:[-./]|년)\\s*(\\d{1,2})\\s*(?:[-./]|월)\\s*(\\d{1,2})(?!\\d)\\s*일?[.\\])>]?(.*)$");
    /** {@code 2026 12 21}, {@code 2026_12_21}, {@code 20261221} */
    private static final Pattern LOOSE_FULL_DATE = Pattern.compile("^(20[0-4]\\d)[\\s_]?(\\d{2})[\\s_]?(\\d{2})(?!\\d)(.*)$");
    private static final Pattern SHORT_KOREAN_DATE = Pattern.compile("^['\\[(<]?(\\d{2})\\s*년\\s*(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일?[\\])>]?(.*)$");
    private static final Pattern MONTH_DAY = Pattern.compile("^[\\[(<]?(\\d{1,2})\\s*월\\s*(\\d{1,2})(?:\\s*일(?!\\s*차)|(?=$|[\\s(\\[,]))[\\])>]?(.*)$");
    private static final Pattern SLASH_DATE = Pattern.compile("^[\\[(<]?(\\d{1,2})/(\\d{1,2})(?![\\d/.])\\s*[\\])>]?(.*)$");
    private static final Pattern SHORT_YEAR_DATE = Pattern.compile(
            "^['\\[(<]?(\\d{2})\\s?([-./]?)\\s?(\\d{1,2})\\s?\\2\\s?(\\d{1,2})(?![\\d/])\\.?[\\])>]?(.*)$");
    private static final Pattern DOT_OR_DASH_DATE = Pattern.compile(
            "^[\\[(<]?(\\d{1,2})(\\s?[-.]\\s?)(\\d{1,2})(?![\\d/.])\\.?[\\])>]?(.*)$");
    private static final Pattern UNSUPPORTED_DATE = Pattern.compile(
            "^[\\[(<]?(?:(?:\\d{4}|\\d{2})\\s?[-./]\\s?)?(\\d{1,2})\\s?[-./]\\s?(\\d{1,2})(?![\\d/])\\.?[\\])>]?(.*)$");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(?:\\d{4}|\\d{2})(\\d{2})(\\d{2})(?!\\d)(.*)$");
    private static final Pattern FOUR_DIGITS = Pattern.compile("^(0[1-9]|1[0-2])(\\d{2})()$");

    private static final String ENGLISH_WEEKDAY = "(?:mon|tue|wed|thu|fri|sat|sun)(?:day|s?day|nesday|rsday|urday)?";
    private static final Pattern DAY_LABEL = Pattern.compile(
            "^[\\[(<]?(?:[월화수목금토일]요일|day\\s*\\d+|\\d+\\s*일\\s*차)(?![가-힣])\\D*$"
                    + "|^[\\[(<]?(?:[월화수목금토일]|" + ENGLISH_WEEKDAY + "|어제|그제|그저께|엊그제)[\\])>]?$", Pattern.CASE_INSENSITIVE);
    /** {@code 25일(금) 하체}처럼 월이 없는 날짜 */
    private static final Pattern DAY_ONLY = Pattern.compile("^[\\[(<]?(\\d{1,2})\\s*일(?!\\s*차)[\\])>]?(\\D*)$");

    private static final List<String> MONTHS = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
    private static final String ENGLISH_MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?"
            + "|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.?";
    /** {@code Dec 25, 2026}. {@code Decline 60}은 종목이다 */
    private static final Pattern MONTH_FIRST = Pattern.compile("^" + ENGLISH_MONTH
            + "\\s*(\\d{1,2})(?:st|nd|rd|th)?(?:\\s*,?\\s*(\\d{4}))?(?![a-z가-힣\\d])(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DAY_FIRST = Pattern.compile("^(\\d{1,2})(?:st|nd|rd|th)?\\s+" + ENGLISH_MONTH
            + "(?:\\s*,?\\s*(\\d{4}))?(?![a-z가-힣\\d])(.*)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern WEEKDAY = Pattern.compile("^\\s*[(\\[]?(?:[월화수목금토일](?:요일)?|" + ENGLISH_WEEKDAY + ")[)\\]]?(?=$|[\\s,:·-])",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> WEEKDAYS = List.of("mon", "tue", "wed", "thu", "fri", "sat", "sun");
    private static final Pattern WEEKDAY_AT_END = Pattern.compile(
            "(?<![가-힣])[(\\[]?([월화수목금토일](?:요일)?|" + ENGLISH_WEEKDAY + ")[)\\]]?[\\s,.]+$", Pattern.CASE_INSENSITIVE);
    /** 날짜 앞에 붙은 말. {@code 월요일 2026.12.21}, {@code 날짜: 12/21} */
    private static final Pattern LABEL_BEFORE_DATE = Pattern.compile(
            "^(?:(?:날짜|일자|date|일지|오늘(?:의)?(?:\\s*운동)?|운동\\s*(?:일지|기록|일기|노트|날짜|일)?)\\s*[:\\-]?\\s*)?"
                    + "(?:[(\\[]?(?:[월화수목금토일](?:요일)?|" + ENGLISH_WEEKDAY + ")[)\\]]?[\\s,.]+)?(?=\\S*\\d|[a-z]{3})", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_BEFORE_DATE = Pattern.compile("^(\\D{1,30}?)((?:19|20)\\d{2}\\s*(?:[-./]|년).*)$");
    /** {@code 1/2 스쿼트}는 1월 2일일 수도, 절반만 앉는 스쿼트일 수도 있다 */
    private static final Pattern FRACTION = Pattern.compile("^(?:1/2|1/4|3/4)\\s");
    /** 날짜가 아니라 {@code 12/10회}, {@code 12.5 x 10}처럼 값이 이어지는 경우 */
    private static final Pattern VALUE_CONTINUES = Pattern.compile(
            "^[\\s(/-]*(?:맨몸|완료|kg|lb|킬로|키로|파운드|회|개|번|세트|셋|set|rep|초|분|시간|실패|성공|씩|각|워밍|웜\\s*업|warm|[x×*=,~+→>@]|-\\s*\\d)",
            Pattern.CASE_INSENSITIVE);

    /** {@code 10/3 휴식 90초}처럼 날짜가 아니라 세트에 붙이는 말 */
    private static final Pattern SET_DETAIL = Pattern.compile(
            "휴식|쉬고|시트|좌석|의자|템포|\\d\\s*(?:도(?![가-힣])|°)|\\b(?:rest|seat|rpe|rir)\\b", Pattern.CASE_INSENSITIVE);

    private DateReader() {
    }

    /**
     * @param currentYear 두 자리 숫자가 연도일 수 있는지 볼 때 쓰는 올해
     * @return 날짜로 읽히지 않으면 {@code null}
     */
    static DateHeading read(String line, int currentYear) {
        DateHeading heading = readDate(line, currentYear);
        if (heading != null) {
            return heading;
        }
        Matcher label = LABEL_BEFORE_DATE.matcher(line);
        if (label.find() && label.end() > 0) {
            DateHeading labelled = readDate(line.substring(label.end()), currentYear);
            DayOfWeek weekday = labelled == null || labelled.weekday() != null ? null : WEEKDAY_AT_END.matcher(label.group()).results()
                    .map(match -> weekday(match.group(1))).findFirst().orElse(null);
            return weekday == null ? labelled : new DateHeading(labelled.form(), labelled.date(), labelled.year(), labelled.month(),
                    labelled.day(), weekday, labelled.entry());
        }
        Matcher title = TITLE_BEFORE_DATE.matcher(line);
        if (title.matches() && !LineReader.isExercise(title.group(1)) && !LineReader.isPlan(title.group(1))) {
            DateHeading dated = readDate(title.group(2), currentYear);
            return dated != null && dated.form() == Form.FULL ? dated : null;
        }
        return null;
    }

    private static DateHeading readDate(String line, int currentYear) {
        Matcher full = FULL_DATE.matcher(line);
        if (full.matches()) {
            return fullDate(number(full, 1), number(full, 2), number(full, 3), full.group(4));
        }
        Matcher loose = LOOSE_FULL_DATE.matcher(line);
        if (loose.matches() && isMonthDay(number(loose, 2), number(loose, 3)) && isDateLabel(loose.group(4))) {
            return fullDate(number(loose, 1), number(loose, 2), number(loose, 3), loose.group(4));
        }
        Matcher shortKorean = SHORT_KOREAN_DATE.matcher(line);
        if (shortKorean.matches()) {
            return fullDate(CENTURY + number(shortKorean, 1), number(shortKorean, 2), number(shortKorean, 3), shortKorean.group(4));
        }
        DateHeading english = readEnglish(line);
        if (english != null) {
            return english;
        }
        Matcher korean = MONTH_DAY.matcher(line);
        if (korean.matches()) {
            return withoutYear(Form.WITHOUT_YEAR, number(korean, 1), number(korean, 2), korean.group(3));
        }
        if (DAY_LABEL.matcher(line).matches()) {
            return DateHeading.unknown(Form.DAY_LABEL);
        }
        DateHeading dayOnly = readDayOnly(line);
        if (dayOnly != null) {
            return dayOnly;
        }
        Matcher slash = SLASH_DATE.matcher(line);
        if (slash.matches() && isDateLabel(slash.group(3)) && isMonthDay(slash)) {
            if (FRACTION.matcher(line).find() && LineReader.isExercise(line)) {
                return DateHeading.unknown(Form.UNSUPPORTED);
            }
            Form form = withoutMarks(slash.group(3)).isEmpty() ? Form.BARE_SLASH : Form.WITHOUT_YEAR;
            return withoutYear(form, number(slash, 1), number(slash, 2), slash.group(3));
        }
        DateHeading shortYear = readShortYear(line, currentYear);
        return shortYear != null ? shortYear : readDotOrDash(line);
    }

    /** {@code Dec 21, 2026}, {@code 21 Dec} */
    private static DateHeading readEnglish(String line) {
        Matcher monthFirst = MONTH_FIRST.matcher(line);
        Matcher dayFirst = DAY_FIRST.matcher(line);
        boolean first = monthFirst.matches();
        if (!first && !dayFirst.matches()) {
            return null;
        }
        Matcher matcher = first ? monthFirst : dayFirst;
        String rest = matcher.group(4);
        if (!isDateLabel(rest)) {
            return null;
        }
        int month = MONTHS.indexOf(matcher.group(first ? 1 : 2).substring(0, 3).toLowerCase(Locale.ROOT)) + 1;
        int day = number(matcher, first ? 2 : 1);
        return matcher.group(3) == null
                ? withoutYear(Form.WITHOUT_YEAR, month, day, rest) : fullDate(number(matcher, 3), month, day, rest);
    }

    private static DateHeading readDayOnly(String line) {
        Matcher matcher = DAY_ONLY.matcher(line);
        if (!matcher.matches()) {
            return null;
        }
        Matcher weekday = WEEKDAY.matcher(matcher.group(2));
        boolean named = weekday.find();
        String label = named ? matcher.group(2).substring(weekday.end()).strip() : matcher.group(2).strip();
        if (!label.isEmpty() && !LineReader.BODY_PART.matcher(label).matches()) {
            return null;
        }
        DayOfWeek day = named ? weekday(weekday.group()) : null;
        return day == null ? DateHeading.unknown(Form.UNSUPPORTED)
                : new DateHeading(Form.DAY_OF_MONTH, null, 0, 0, number(matcher, 1), day, null);
    }

    /** @return {@code (월)}, {@code Monday}의 요일. 요일이 아니면 {@code null} */
    private static DayOfWeek weekday(String text) {
        String name = text.replaceAll("[\\s(\\[]", "").toLowerCase(Locale.ROOT);
        int korean = name.isEmpty() ? -1 : "월화수목금토일".indexOf(name.charAt(0));
        int index = korean >= 0 ? korean : name.length() < 3 ? -1 : WEEKDAYS.indexOf(name.substring(0, 3));
        return index < 0 ? null : DayOfWeek.of(index + 1);
    }

    /** {@code 26.12.21}, {@code 26/12/21}, {@code 261221}. 최근 몇 해가 아니면 연도로 보지 않는다. */
    private static DateHeading readShortYear(String line, int currentYear) {
        Matcher matcher = SHORT_YEAR_DATE.matcher(line);
        if (!matcher.matches() || matcher.group(2).isEmpty() && !line.matches("^\\D?\\d{6}(?!\\d).*")) {
            return null;
        }
        int year = CENTURY + number(matcher, 1);
        int month = number(matcher, 3);
        int day = number(matcher, 4);
        String rest = withoutMarks(matcher.group(5));
        if (year < currentYear - RECENT_YEARS || year > currentYear + 1 || !isMonthDay(month, day) || !isDateLabel(rest)) {
            return null;
        }
        boolean maybeReps = rest.isBlank() && (matcher.group(2).equals("/") || matcher.group(2).equals("-"));
        return new DateHeading(maybeReps ? Form.BARE_SHORT_YEAR : Form.SHORT_YEAR, null, year, month, day, null, entryAfterDate(rest));
    }

    private static DateHeading readDotOrDash(String line) {
        Matcher date = DOT_OR_DASH_DATE.matcher(line);
        if (date.matches() && isMonthDay(number(date, 1), number(date, 3)) && isDateLabel(date.group(4))) {
            boolean bare = withoutMarks(date.group(4)).isEmpty();
            boolean spaced = !date.group(2).strip().equals(date.group(2));
            if (!bare || !spaced) {
                Form form = !bare ? Form.WITHOUT_YEAR : date.group(2).equals("-") ? Form.BARE_DASH : Form.BARE_DOT;
                return withoutYear(form, number(date, 1), number(date, 3), date.group(4));
            }
        }
        for (Pattern pattern : List.of(UNSUPPORTED_DATE, COMPACT_DATE, FOUR_DIGITS)) {
            Matcher other = pattern.matcher(line);
            if (other.matches() && isMonthDay(other) && isDateLabel(other.group(3))
                    && !isSlashListOnly(line, other.group(3))) {
                return DateHeading.unknown(Form.UNSUPPORTED);
            }
        }
        return null;
    }

    private static DateHeading fullDate(int year, int month, int day, String rest) {
        return DateHeading.full(dateOrNull(year, month, day), entryAfterDate(rest));
    }

    /** {@code 20/12/10}만 있는 줄은 횟수 나열로 보고 날짜로 단정하지 않는다. */
    private static boolean isSlashListOnly(String line, String rest) {
        return rest.isBlank() && line.indexOf('/') >= 0;
    }

    /** {@code 10/3!!}처럼 글자 없이 기호만 이어지면 아무것도 적지 않은 것과 같다. */
    private static String withoutMarks(String rest) {
        return rest.codePoints().anyMatch(Character::isLetterOrDigit) ? rest : "";
    }

    /** 날짜 뒤에 올 수 있는 글인지. 값이 이어지면 날짜가 아니라 세트를 적은 줄이다. */
    private static boolean isDateLabel(String rest) {
        if (rest.isBlank()) {
            return true;
        }
        if (VALUE_CONTINUES.matcher(rest).find() || SET_DETAIL.matcher(rest).find()) {
            return false;
        }
        String label = WEEKDAY.matcher(rest).replaceFirst("");
        if (label.chars().noneMatch(Character::isDigit)) {
            return true;
        }
        return switch (LineReader.readRecord(label.strip())) {
            case Entry entry -> entry.name() != null;
            case Unreadable unreadable -> unreadable.endsExercise();
            case Total total -> false;
            default -> true;
        };
    }

    private static DateHeading withoutYear(Form form, int month, int day, String rest) {
        return isMonthDay(month, day)
                ? new DateHeading(form, null, 0, month, day, weekdayOf(rest), entryAfterDate(rest)) : DateHeading.unknown(Form.INVALID);
    }

    private static DayOfWeek weekdayOf(String rest) {
        Matcher weekday = WEEKDAY.matcher(rest);
        return weekday.find() ? weekday(weekday.group()) : null;
    }

    /** 날짜와 같은 줄에 적힌 운동 기록. {@code 가슴 1시간}처럼 부위와 시간만 있으면 제목으로 본다. */
    private static Entry entryAfterDate(String rest) {
        String text = WEEKDAY.matcher(rest).replaceFirst("").strip();
        if (text.isEmpty()) {
            return null;
        }
        LineContent content = LineReader.readRecord(text);
        boolean unread = content instanceof Unreadable unreadable && unreadable.kind() == LineKind.SET;
        if (unread || content instanceof Several) {
            return LineReader.unreadableSet(true);
        }
        if (!(content instanceof Entry entry)) {
            return null;
        }
        boolean label = entry.name() == null || LineReader.BODY_PART.matcher(entry.name()).matches();
        boolean measured = text.matches("(?i).*\\d\\s*(?:kg|lbs?|회|개|세트|셋|sets?|reps?).*") || !label;
        return measured ? entry : null;
    }

    private static boolean isMonthDay(Matcher matcher) {
        return isMonthDay(number(matcher, 1), number(matcher, 2));
    }

    private static boolean isMonthDay(int month, int day) {
        try {
            MonthDay.of(month, day);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    private static int number(Matcher matcher, int group) {
        return Integer.parseInt(matcher.group(group));
    }

    /** @return 달력에 없거나 받아들이지 않는 연도의 날짜면 {@code null} */
    static LocalDate dateOrNull(int year, int month, int day) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return null;
        }
    }
}
