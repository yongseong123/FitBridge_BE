package com.fitbridge.parser;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 종목 이름을 표준 이름으로 연결한다. 이름 전체가 같을 때만 연결하고 일부만 보고 짐작하지 않는다.
 *
 * <p>{@code 로우}, {@code 벤트오버 로우}, {@code 컬}처럼 여러 종목일 수 있는 이름은 사전에 넣지 않는다.
 */
public final class ExerciseNames {

    /** 표준 이름 뒤에 같은 종목을 가리키는 다른 이름을 적는다. */
    private static final List<Entry> DICTIONARY = List.of(
            new Entry(BodyPart.CHEST, List.of("벤치프레스", "벤치", "플랫 벤치프레스", "바벨 벤치프레스", "플랫 바벨 벤치프레스", "bench press", "barbell bench press")),
            new Entry(BodyPart.CHEST, List.of("인클라인 벤치프레스", "인클라인 벤치", "인클라인 바벨 벤치프레스", "incline bench press")),
            new Entry(BodyPart.CHEST, List.of("디클라인 벤치프레스", "디클라인 벤치", "decline bench press")),
            new Entry(BodyPart.CHEST, List.of("덤벨프레스", "덤벨 벤치프레스", "덤벨 벤치", "플랫 덤벨프레스", "dumbbell bench press")),
            new Entry(BodyPart.CHEST, List.of("인클라인 덤벨프레스", "인클라인 덤벨 벤치프레스", "incline dumbbell press")),
            new Entry(BodyPart.CHEST, List.of("체스트프레스", "체스트 프레스 머신", "머신 체스트프레스", "chest press")),
            new Entry(BodyPart.CHEST, List.of("펙덱플라이", "펙덱", "팩덱", "팩덱플라이", "펙덱 플라이 머신", "pec deck", "pec deck fly")),
            new Entry(BodyPart.CHEST, List.of("덤벨플라이", "dumbbell fly")),
            new Entry(BodyPart.CHEST, List.of("케이블 크로스오버", "크로스오버", "cable crossover")),
            new Entry(BodyPart.CHEST, List.of("딥스", "dips")),
            new Entry(BodyPart.CHEST, List.of("푸시업", "푸쉬업", "팔굽혀펴기", "push up", "push-up", "pushup")),
            new Entry(BodyPart.BACK, List.of("풀업", "턱걸이", "pull up", "pull-up", "pullup")),
            new Entry(BodyPart.BACK, List.of("친업", "chin up", "chin-up", "chinup")),
            new Entry(BodyPart.BACK, List.of("랫풀다운", "렛풀다운", "랫 풀 다운", "lat pulldown", "lat pull down")),
            new Entry(BodyPart.BACK, List.of("바벨로우", "바벨 로우", "벤트오버 바벨로우", "barbell row")),
            new Entry(BodyPart.BACK, List.of("덤벨로우", "원암 덤벨로우", "dumbbell row")),
            new Entry(BodyPart.BACK, List.of("시티드 로우", "시티드 케이블 로우", "seated row", "seated cable row")),
            new Entry(BodyPart.BACK, List.of("티바로우", "T바로우", "T바 로우", "t-bar row")),
            new Entry(BodyPart.BACK, List.of("펜들레이로우", "pendlay row")),
            new Entry(BodyPart.SHOULDERS, List.of("페이스풀", "face pull")),
            new Entry(BodyPart.BACK, List.of("데드리프트", "데드", "컨벤셔널 데드리프트", "컨벤 데드리프트", "deadlift", "conventional deadlift")),
            new Entry(BodyPart.LEGS, List.of("루마니안 데드리프트", "루마니안 데드", "RDL", "romanian deadlift")),
            new Entry(BodyPart.LEGS, List.of("스모 데드리프트", "스모 데드", "sumo deadlift")),
            new Entry(BodyPart.LEGS, List.of("스티프 레그 데드리프트", "스티프 데드리프트", "stiff leg deadlift")),
            new Entry(BodyPart.LEGS, List.of("스쿼트", "백스쿼트", "바벨 스쿼트", "바벨 백스쿼트", "squat", "back squat")),
            new Entry(BodyPart.LEGS, List.of("프론트 스쿼트", "front squat")),
            new Entry(BodyPart.LEGS, List.of("핵스쿼트", "핵스쿼트 머신", "hack squat")),
            new Entry(BodyPart.LEGS, List.of("고블릿 스쿼트", "goblet squat")),
            new Entry(BodyPart.LEGS, List.of("불가리안 스플릿 스쿼트", "불가리안 스쿼트", "bulgarian split squat")),
            new Entry(BodyPart.LEGS, List.of("레그프레스", "leg press")),
            new Entry(BodyPart.LEGS, List.of("레그 익스텐션", "leg extension")),
            new Entry(BodyPart.LEGS, List.of("레그컬", "leg curl")),
            new Entry(BodyPart.LEGS, List.of("런지", "lunge", "lunges")),
            new Entry(BodyPart.LEGS, List.of("워킹 런지", "walking lunge")),
            new Entry(BodyPart.LEGS, List.of("힙쓰러스트", "힙 쓰러스트", "힙스러스트", "hip thrust")),
            new Entry(BodyPart.LEGS, List.of("카프레이즈", "calf raise")),
            new Entry(BodyPart.SHOULDERS, List.of("오버헤드프레스", "OHP", "밀리터리프레스", "바벨 숄더프레스", "overhead press", "military press")),
            new Entry(BodyPart.SHOULDERS, List.of("덤벨 숄더프레스", "덤벨 숄더 프레스", "dumbbell shoulder press")),
            new Entry(BodyPart.SHOULDERS, List.of("사이드 레터럴 레이즈", "사레레", "사이드레이즈", "레터럴 레이즈", "덤벨 사이드 레터럴 레이즈", "lateral raise", "side lateral raise")),
            new Entry(BodyPart.SHOULDERS, List.of("프론트 레이즈", "front raise")),
            new Entry(BodyPart.BACK, List.of("슈러그", "shrug")),
            new Entry(BodyPart.ARMS, List.of("바벨컬", "바벨 컬", "barbell curl")),
            new Entry(BodyPart.ARMS, List.of("덤벨컬", "덤벨 컬", "dumbbell curl")),
            new Entry(BodyPart.ARMS, List.of("해머컬", "해머 컬", "hammer curl")),
            new Entry(BodyPart.ARMS, List.of("라잉 트라이셉스 익스텐션", "스컬크러셔", "skull crusher")),
            new Entry(BodyPart.ARMS, List.of("트라이셉스 푸시다운", "삼두 푸시다운", "케이블 푸시다운", "triceps pushdown")),
            new Entry(BodyPart.CORE, List.of("플랭크", "plank")),
            new Entry(BodyPart.CORE, List.of("크런치", "crunch")),
            new Entry(BodyPart.CORE, List.of("싯업", "윗몸일으키기", "sit up", "sit-up")),
            new Entry(BodyPart.CORE, List.of("행잉 레그레이즈", "hanging leg raise")),
            new Entry(BodyPart.CARDIO, List.of("러닝", "런닝", "달리기", "running")));

    private static final Map<String, String> STANDARD_NAMES = new HashMap<>();
    private static final Map<String, BodyPart> BODY_PARTS = new HashMap<>();

    static {
        for (Entry entry : DICTIONARY) {
            List<String> names = entry.names();
            for (String name : names) {
                BODY_PARTS.put(normalize(name), entry.bodyPart());
                String earlier = STANDARD_NAMES.putIfAbsent(normalize(name), names.getFirst());
                if (earlier != null && !earlier.equals(names.getFirst())) {
                    throw new IllegalStateException("한 이름을 두 종목에 연결할 수 없습니다: " + name);
                }
            }
        }
    }

    private ExerciseNames() {
    }

    /** 이름을 비교할 때 쓰는 형태. 띄어쓰기, 대소문자, 보이지 않는 글자를 구분하지 않는다. */
    public static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}\\p{C}\\uFE0F]+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 개인 별칭, 표준 이름, 공통 별칭 순으로 찾는다.
     *
     * @param aliases {@link #normalize}한 이름별 표준 이름
     * @return 표준 이름. 모르는 종목이면 {@code null}
     */
    static String standardName(String name, Map<String, String> aliases) {
        String normalized = normalize(name);
        String alias = aliases.get(normalized);
        return alias != null ? alias : STANDARD_NAMES.get(normalized);
    }

    /** @return 주로 쓰는 부위. 사전에 없는 종목이면 {@code null} */
    public static BodyPart bodyPart(String name) {
        return BODY_PARTS.get(normalize(name));
    }

    private record Entry(BodyPart bodyPart, List<String> names) {
    }
}
