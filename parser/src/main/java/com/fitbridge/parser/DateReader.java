package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Unreadable;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 날짜로 시작하는 줄을 읽는다. 날짜인지 세트인지 확실하지 않으면 날짜로 단정하지 않는다. */
final class DateReader {

    /** 운동 날짜로 받아들이는 연도. 잘못 적은 연도를 그대로 저장하지 않는다 */
    private static final int MIN_YEAR = 1900;
    private static final int MAX_YEAR = 2999;

    private static final Pattern FULL_DATE = Pattern.compile(
            "^[\\[(<]?(\\d{4})\\s*(?:[-./]|년)\\s*(\\d{1,2})\\s*(?:[-./]|월)\\s*(\\d{1,2})(?!\\d)\\s*일?[.\\])>]?(.*)$");
    private static final Pattern MONTH_DAY = Pattern.compile("^[\\[(<]?(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일(?!\\s*차)[\\])>]?(.*)$");
    private static final Pattern SLASH_DATE = Pattern.compile("^[\\[(<]?(\\d{1,2})/(\\d{1,2})(?![\\d/.])\\s*[\\])>]?(.*)$");
    private static final Pattern UNSUPPORTED_DATE = Pattern.compile(
            "^[\\[(<]?(?:(?:\\d{4}|\\d{2})\\s?[-./]\\s?)?(\\d{1,2})\\s?[-./]\\s?(\\d{1,2})(?![\\d/])\\.?[\\])>]?(.*)$");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(?:\\d{4}|\\d{2})(\\d{2})(\\d{2})(?!\\d)(.*)$");
    private static final Pattern DAY_LABEL = Pattern.compile("^[\\[(<]?(?:[월화수목금토일]요일|day\\s*\\d+|\\d+\\s*일\\s*차)(?![가-힣])\\D*$",
            Pattern.CASE_INSENSITIVE);
    /** {@code 25일(금) 하체}처럼 월이 없는 날짜 */
    private static final Pattern DAY_ONLY = Pattern.compile("^[\\[(<]?\\d{1,2}\\s*일(?!\\s*차)[\\])>]?(\\D*)$");
    /** {@code Dec 25}. {@code Decline 60}은 종목이다 */
    private static final Pattern ENGLISH_DATE = Pattern.compile(
            "^(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?"
                    + "|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.?\\s*\\d{1,2}(?:st|nd|rd|th)?(?![a-z가-힣\\d])\\D*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WEEKDAY = Pattern.compile("^\\s*[(\\[]?[월화수목금토일](?:요일)?[)\\]]?(?=$|[\\s,:·-])");
    /** {@code 1/2 스쿼트}는 1월 2일일 수도, 절반만 앉는 스쿼트일 수도 있다 */
    private static final Pattern FRACTION = Pattern.compile("^(?:1/2|1/4|3/4)\\s");
    /** 날짜가 아니라 {@code 12/10회}, {@code 12.5 x 10}처럼 값이 이어지는 경우 */
    private static final Pattern VALUE_CONTINUES = Pattern.compile(
            "^\\s*(?:kg|lb|킬로|키로|파운드|회|개|번|세트|셋|set|rep|초|분|시간|[x×*=,~+]|-\\s*\\d)",
            Pattern.CASE_INSENSITIVE);

    private DateReader() {
    }

    /** @return 날짜로 읽히지 않으면 {@code null} */
    static DateHeading read(String line) {
        Matcher full = FULL_DATE.matcher(line);
        if (full.matches()) {
            LocalDate date = dateOrNull(number(full, 1), number(full, 2), number(full, 3));
            return new DateHeading(date == null ? Form.INVALID : Form.FULL, date, 0, 0, entryAfterDate(full.group(4)));
        }
        Matcher korean = MONTH_DAY.matcher(line);
        if (korean.matches()) {
            return withoutYear(korean, Form.WITHOUT_YEAR);
        }
        if (DAY_LABEL.matcher(line).matches()) {
            return withoutDate(Form.DAY_LABEL);
        }
        if (ENGLISH_DATE.matcher(line).matches()) {
            return withoutDate(Form.UNSUPPORTED);
        }
        Matcher dayOnly = DAY_ONLY.matcher(line);
        if (dayOnly.matches()) {
            String label = WEEKDAY.matcher(dayOnly.group(1)).replaceFirst("").strip();
            if (label.isEmpty() || LineReader.BODY_PART.matcher(label).matches()) {
                return withoutDate(Form.UNSUPPORTED);
            }
        }
        Matcher slash = SLASH_DATE.matcher(line);
        if (slash.matches() && isDateLabel(slash.group(3)) && isMonthDay(slash)) {
            if (FRACTION.matcher(line).find() && LineReader.KNOWN_EXERCISE.matcher(line).find()) {
                return withoutDate(Form.UNSUPPORTED);
            }
            boolean bare = slash.group(3).isBlank();
            return withoutYear(slash, bare ? Form.BARE_SLASH : Form.WITHOUT_YEAR);
        }
        for (Pattern pattern : List.of(UNSUPPORTED_DATE, COMPACT_DATE)) {
            Matcher other = pattern.matcher(line);
            if (other.matches() && isMonthDay(other) && isDateLabel(other.group(3))
                    && !isSlashListOnly(line, other.group(3))) {
                return withoutDate(Form.UNSUPPORTED);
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
        return LineReader.readRecord(label.strip()) instanceof Entry entry && entry.name() != null;
    }

    private static DateHeading withoutYear(Matcher matcher, Form form) {
        if (!isMonthDay(matcher)) {
            return withoutDate(Form.INVALID);
        }
        return new DateHeading(form, null, number(matcher, 1), number(matcher, 2), entryAfterDate(matcher.group(3)));
    }

    /** 날짜와 같은 줄에 적힌 운동 기록. {@code 가슴 1시간}처럼 부위와 시간만 있으면 제목으로 본다. */
    private static Entry entryAfterDate(String rest) {
        String text = WEEKDAY.matcher(rest).replaceFirst("").strip();
        if (text.isEmpty()) {
            return null;
        }
        LineContent content = LineReader.readRecord(text);
        if (content instanceof Unreadable unreadable && unreadable.kind() == LineKind.SET) {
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
        try {
            MonthDay.of(number(matcher, 1), number(matcher, 2));
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    private static int number(Matcher matcher, int group) {
        return Integer.parseInt(matcher.group(group));
    }

    private static DateHeading withoutDate(Form form) {
        return new DateHeading(form, null, 0, 0, null);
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
