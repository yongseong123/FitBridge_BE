package com.fitbridge.parser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 머리글이 있는 표의 줄을 {@code 벤치프레스 60kg 10회 3세트}처럼 바꾼다. 값의 뜻은 머리글에 적힌 이름으로만 정한다.
 *
 * <p>머리글이 없으면 칸을 나눈 기호만 떼고, 숫자의 뜻은 다른 줄과 똑같이 정하거나 묻는다.
 */
final class TableReader {

    /** 머리글이나 구분선이던 줄의 자리에 넣는 표시 */
    static final String HEADER = "\uE010";
    /** 종목 열이 있어 앞에서 적던 종목이 끝나는 표의 머리글 */
    static final String NAMED_HEADER = "\uE013";

    private static final String NOTE_START = "\uE011";
    private static final String NOTE_END = "\uE012";
    /** 운동의 값이 아닌 열에 적힌 글 */
    static final Pattern SIDE_NOTE = Pattern.compile(NOTE_START + "[^" + NOTE_END + "]*" + NOTE_END);

    private static final Pattern DIVIDER = Pattern.compile("^[|\\s:+-]*-{2,}[|\\s:+-]*$");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern WHOLE_NUMBER = Pattern.compile("\\d{1,2}");

    private enum Column {
        DATE("날짜|일자|date"),
        EXERCISE("종목|종목명|운동|운동명|운동종목|exercise|name"),
        WEIGHT("무게|중량|weight"),
        KILOGRAMS("무게\\(?kg\\)?|중량\\(?kg\\)?|weight\\(?kg\\)?|kg"),
        POUNDS("weight\\(?lbs?\\)?|무게\\(?lbs?\\)?|중량\\(?lbs?\\)?|lbs?"),
        REPS("횟수|반복|반복수|회|개수|reps?"),
        SETS("세트수|sets"),
        /** 순번일 수도, 세트 수일 수도 있는 열 */
        SET("세트|set|셋트"),
        SECONDS("시간\\(?초\\)?|초|sec|seconds?"),
        MINUTES("시간\\(?분\\)?|분|min|minutes?"),
        OTHER("비고|메모|노트|note|notes|휴식|rest|rpe|rir|부위|볼륨|volume|시간|번호|no\\.?|#");

        private final Pattern names;

        Column(String names) {
            this.names = Pattern.compile(names);
        }

        static Column of(String cell) {
            String name = cell.replaceAll("[\\s*_]", "").toLowerCase(Locale.ROOT);
            return Arrays.stream(values()).filter(column -> column.names.matcher(name).matches()).findFirst().orElse(null);
        }
    }

    private TableReader() {
    }

    /** @param lines 정리한 줄. 빈 줄은 빈 글이고, 읽지 않을 줄은 {@code null}이다 */
    static List<String> toLines(List<String> lines) {
        List<String> result = new ArrayList<>(lines);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isEmpty()) {
                continue;
            }
            String separator = separator(line);
            List<Column> columns = separator == null ? List.of() : columns(cells(line, separator));
            if (columns.isEmpty()) {
                result.set(i, withoutBars(line));
                continue;
            }
            result.set(i, columns.contains(Column.EXERCISE) ? NAMED_HEADER : HEADER);
            List<Integer> rows = new ArrayList<>();
            int next = i + 1;
            while (next < lines.size() && lines.get(next) != null && isRow(lines.get(next), separator, columns.size())) {
                if (DIVIDER.matcher(lines.get(next)).matches()) {
                    result.set(next, HEADER);
                } else {
                    rows.add(next);
                }
                next++;
            }
            readRows(lines, result, rows, separator, columns);
            i = next - 1;
        }
        return result;
    }

    private static void readRows(
            List<String> lines, List<String> result, List<Integer> rows, String separator, List<Column> columns) {
        List<Map<Column, String>> table = rows.stream().map(row -> row(cells(lines.get(row), separator), columns)).toList();
        String date = "";
        for (int i = 0; i < table.size(); i++) {
            Map<Column, String> row = table.get(i);
            String written = row.getOrDefault(Column.DATE, "");
            String text = toLine(row, isSetNumber(table, i));
            result.set(rows.get(i), written.isEmpty() || written.equals(date) ? text : (written + " " + text).strip());
            date = written.isEmpty() ? date : written;
        }
    }

    private static String toLine(Map<Column, String> row, boolean setNumber) {
        List<String> parts = new ArrayList<>();
        parts.add(row.getOrDefault(Column.EXERCISE, ""));
        String weight = row.getOrDefault(Column.WEIGHT, "");
        parts.add(NUMBER.matcher(weight).matches() ? "@" + weight : weight);
        parts.add(withUnit(row.get(Column.KILOGRAMS), "kg"));
        parts.add(withUnit(row.get(Column.POUNDS), "lb"));
        parts.add(withUnit(row.get(Column.REPS), "회"));
        parts.add(withUnit(row.get(Column.SECONDS), "초"));
        parts.add(withUnit(row.get(Column.MINUTES), "분"));
        parts.add(withUnit(row.get(Column.SETS), "세트"));
        parts.add(setNumber ? "" : withUnit(row.get(Column.SET), "세트"));
        parts.add(row.containsKey(Column.OTHER) ? NOTE_START + row.get(Column.OTHER) + NOTE_END : "");
        return String.join(" ", parts.stream().filter(part -> !part.isEmpty()).toList());
    }

    private static String withUnit(String cell, String unit) {
        return cell == null ? "" : NUMBER.matcher(cell).matches() ? cell + unit : cell;
    }

    /** 세트 열의 값이 같은 종목에서 1, 2, 3으로 이어지면 세트 수가 아니라 순번이다. */
    private static boolean isSetNumber(List<Map<Column, String>> table, int index) {
        int start = index;
        while (start > 0 && continuesSets(table, start)) {
            start--;
        }
        boolean alone = start == index && (index + 1 == table.size() || !continuesSets(table, index + 1));
        return !alone && setOf(table.get(start)) == 1;
    }

    private static boolean continuesSets(List<Map<Column, String>> table, int index) {
        Map<Column, String> row = table.get(index);
        Map<Column, String> before = table.get(index - 1);
        String name = row.getOrDefault(Column.EXERCISE, "");
        return setOf(before) > 0 && setOf(row) == setOf(before) + 1
                && (name.isEmpty() || name.equals(before.getOrDefault(Column.EXERCISE, "")));
    }

    private static int setOf(Map<Column, String> row) {
        String set = row.getOrDefault(Column.SET, "");
        return WHOLE_NUMBER.matcher(set).matches() ? Integer.parseInt(set) : 0;
    }

    private static Map<Column, String> row(List<String> cells, List<Column> columns) {
        Map<Column, String> row = new EnumMap<>(Column.class);
        for (int i = 0; i < columns.size(); i++) {
            String cell = i < cells.size() ? cells.get(i) : "";
            if (!cell.isEmpty() && !cell.equals("-")) {
                row.merge(columns.get(i), cell, (a, b) -> a + ", " + b);
            }
        }
        return row;
    }

    /** @return 모든 칸이 아는 이름이고 운동의 값을 적는 열이 둘 이상인 머리글의 열. 아니면 빈 목록 */
    private static List<Column> columns(List<String> cells) {
        List<Column> columns = new ArrayList<>();
        for (String cell : cells) {
            Column column = Column.of(cell);
            if (column == null) {
                return List.of();
            }
            columns.add(column);
        }
        long values = columns.stream().filter(column -> column != Column.OTHER).distinct().count();
        boolean repeated = columns.stream().filter(column -> column != Column.OTHER).count() != values;
        return values < 2 || repeated ? List.of() : columns;
    }

    private static boolean isRow(String line, String separator, int columns) {
        int cells = cells(line, separator).size();
        return !line.isEmpty() && (DIVIDER.matcher(line).matches() || cells > 1 && cells <= columns);
    }

    private static String separator(String line) {
        return line.indexOf('|') >= 0 ? "\\|" : line.indexOf('\t') >= 0 ? "\t" : line.indexOf(',') >= 0 ? "," : null;
    }

    private static List<String> cells(String line, String separator) {
        String row = separator.equals("\\|") ? line.replaceAll("^\\s*\\||\\|\\s*$", "") : line;
        return Arrays.stream(row.split(separator, -1)).map(String::strip).toList();
    }

    /** {@code | 벤치 | 60kg | 10회 |}의 기호를 뗀다. */
    private static String withoutBars(String line) {
        if (line.indexOf('|') < 0 && line.indexOf('\t') < 0) {
            return line;
        }
        return String.join(" ", cells(line.replace('\t', '|'), "\\|").stream().filter(cell -> !cell.isEmpty()).toList()).strip();
    }
}
