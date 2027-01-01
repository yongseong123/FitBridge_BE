package com.fitbridge.parser;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 종목이 주로 쓰는 부위. 여러 부위를 쓰는 종목도 하나로만 센다. */
public enum BodyPart {
    CHEST("가슴"),
    BACK("등"),
    LEGS("하체", "다리", "엉덩이"),
    SHOULDERS("어깨"),
    ARMS("팔", "이두", "삼두"),
    CORE("코어", "복근", "복부"),
    CARDIO("유산소");

    private final List<String> titles;

    BodyPart(String... titles) {
        this.titles = List.of(titles);
    }

    /** @return {@code 가슴}, {@code 12/21(월) 가슴}처럼 제목에 적힌 부위. 없거나 {@code 가슴/등}처럼 여럿이면 {@code null} */
    static BodyPart inTitle(String title) {
        List<String> words = Arrays.asList(title.split("[\\s,/+&·()\\[\\]]+"));
        List<BodyPart> parts = Arrays.stream(values()).filter(part -> !Collections.disjoint(part.titles, words)).toList();
        return parts.size() == 1 ? parts.getFirst() : null;
    }
}
