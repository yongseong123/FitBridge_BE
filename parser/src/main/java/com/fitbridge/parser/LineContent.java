package com.fitbridge.parser;

import com.fitbridge.parser.Weight.Unit;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** 앞뒤 줄을 보기 전, 한 줄만 보고 알 수 있는 내용. */
sealed interface LineContent {

    /**
     * 날짜로 읽히는 줄.
     *
     * @param date    {@link Form#FULL}일 때의 날짜
     * @param year    두 자리로 적은 연도. 없으면 0
     * @param month   연도 없는 날짜의 월
     * @param day     연도 없는 날짜의 일
     * @param weekday 월이나 연도 없는 날짜와 함께 적은 요일. 없으면 {@code null}
     * @param entry   날짜 뒤에 함께 적힌 운동 기록. 없으면 {@code null}
     */
    record DateHeading(Form form, LocalDate date, int year, int month, int day, DayOfWeek weekday, Entry entry)
            implements LineContent {

        static DateHeading full(LocalDate date, Entry entry) {
            return new DateHeading(date == null ? Form.INVALID : Form.FULL, date, 0, 0, 0, null, entry);
        }

        static DateHeading unknown(Form form) {
            return new DateHeading(form, null, 0, 0, 0, null, null);
        }

        enum Form {
            FULL,
            /** 연도 없는 날짜 */
            WITHOUT_YEAR,
            /** {@code 12/21}만 있는 줄. 종목 아래에 있으면 횟수일 수도 있다 */
            BARE_SLASH,
            /** {@code 12-21}만 있는 줄 */
            BARE_DASH,
            /** {@code 12.21}만 있는 줄. {@code 12.5}는 중량일 수도 있다 */
            BARE_DOT,
            /** {@code 26.12.21}처럼 연도를 두 자리로 적은 날짜 */
            SHORT_YEAR,
            /** {@code 26/12/21}만 있는 줄. 종목 아래에 있으면 횟수일 수도 있다 */
            BARE_SHORT_YEAR,
            /** {@code 21일 월요일} */
            DAY_OF_MONTH,
            /** 날짜로 보이지만 지원하지 않는 표기 */
            UNSUPPORTED,
            /** 달력에 없는 날짜 */
            INVALID,
            /** {@code 월요일}, {@code 2일차}처럼 날짜를 알 수 없는 날 구분 */
            DAY_LABEL
        }
    }

    /**
     * 세트를 적은 줄.
     *
     * @param name       줄에 적힌 종목 이름. 없으면 {@code null}
     * @param nameUnsure 이름이 종목인지 알 수 없고 뜻 모를 숫자만 있어, 다음 세트의 종목으로 쓰면 안 되는지
     * @param reading    세트를 읽은 결과
     * @param warmup     워밍업 표시가 있는지
     * @param hasWeight  중량으로 볼 수 있는 숫자가 있는지. 해석하지 못해도 뒤의 세트에 앞의 중량을 잇지 않는 데 쓴다
     * @param units      직접 적힌 중량 단위
     * @param setNumber  줄 맨 앞에 적힌 세트 수. {@code 1세트 60kg 10회}처럼 순번일 수도 있다
     * @param unnumbered {@code setNumber}를 순번으로 보고 나머지만 읽은 결과. {@code setNumber}가 없으면 {@code null}
     * @param leftOut    기록하지 않고 떼어 낸 말
     * @param link       앞 줄과 이어서 봐야 뜻이 정해지는 말이 있는지
     */
    record Entry(String name, boolean nameUnsure, Reading reading, boolean warmup, boolean hasWeight, Set<Unit> units,
            Integer setNumber, Reading unnumbered, List<String> leftOut, Link link) implements LineContent {

        enum Link {
            NONE,
            /** {@code 동일}. 앞 줄과 같은 세트다 */
            REPEAT,
            /** {@code 마지막 세트 8회}. 앞 줄에 여러 세트를 적었으면 그중 마지막일 수도, 한 세트 더 한 것일 수도 있다 */
            LAST,
            /** {@code 왼손 12kg 10회} */
            LEFT,
            /** {@code 오른손 12kg 10회} */
            RIGHT;

            boolean isSide() {
                return this == LEFT || this == RIGHT;
            }
        }

        Entry reading(Reading other) {
            return new Entry(name, nameUnsure, other, warmup, hasWeight, units, setNumber, unnumbered, leftOut, link);
        }

        Entry leftOut(List<String> other) {
            return new Entry(name, nameUnsure, reading, warmup, hasWeight, units, setNumber, unnumbered, other, link);
        }

        Entry link(Link other) {
            return new Entry(name, nameUnsure, reading, warmup, hasWeight, units, setNumber, unnumbered, leftOut, other);
        }

        Entry withoutName() {
            return new Entry(null, false, reading, warmup, hasWeight, units, setNumber, unnumbered, leftOut, link);
        }
    }

    /** 한 줄에 적은 여러 종목. 모두 아는 종목이고 세트로 읽힌다. */
    record Several(List<Entry> entries) implements LineContent {
    }

    /**
     * 숫자 없이 글만 있는 줄.
     *
     * @param side {@code 덤벨컬 왼손}처럼 종목 이름에 적은 쪽
     */
    record Text(String name, Role role, Entry.Link side) implements LineContent {

        Text(String name, Role role) {
            this(name, role, Entry.Link.NONE);
        }

        enum Role {
            /** 종목 이름으로 아는 말이 들어 있음 */
            KNOWN_EXERCISE,
            /** 종목 이름일 수도 있음 */
            MAYBE_EXERCISE,
            /** {@code 가슴}, {@code 하체}처럼 부위만 적은 줄 */
            BODY_PART
        }
    }

    /** {@code 왼손}만 적은 줄. 아래에 이어지는 세트가 모두 그쪽에서 한 것이다. */
    record SideTitle(Entry.Link link) implements LineContent {
    }

    /** {@code 총 70회}. 회나 세트가 아니면 {@code label}이 {@code NONE}이고 비교하지 않는다. */
    record Total(BigDecimal value, Token.Label label) implements LineContent {
    }

    /** {@code 이렇게 묶어서 5세트}. 위에 적은 종목들을 몇 번 돌았는지 적은 줄이다. */
    record Repeated(int times) implements LineContent {
    }

    /**
     * 기록에서 빼는 줄.
     *
     * @param endsExercise 다른 종목을 적은 줄일 수 있어, 다음 세트를 앞 종목에 넣으면 안 되는지
     */
    record Excluded(LineKind kind, ReasonCode reason, boolean endsExercise) implements LineContent {

        Excluded(LineKind kind, ReasonCode reason) {
            this(kind, reason, false);
        }
    }

    /**
     * 종류를 알 수 없는 줄.
     *
     * @param endsExercise 다른 종목을 적은 줄일 수 있어, 다음 세트를 앞 종목에 넣으면 안 되는지
     */
    record Unreadable(LineKind kind, ReasonCode reason, boolean endsExercise) implements LineContent {
    }

    /** 다음 세트를 앞 종목에 넣으면 안 되는 줄인지 */
    default boolean isEndOfExercise() {
        return this instanceof Excluded excluded && excluded.endsExercise()
                || this instanceof Unreadable unreadable && unreadable.endsExercise();
    }
}
