package com.fitbridge.parser;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 종목 이름을 표준 이름으로 연결한다. 이름 전체가 같을 때만 연결하고 일부만 보고 짐작하지 않는다.
 * 기호와 {@code [메인]}, 앞에 적은 부위처럼 종목을 바꾸지 않는 말은 떼고 견준다.
 *
 * <p>{@code 로우}, {@code 벤트오버 로우}, {@code 컬}처럼 여러 종목일 수 있는 이름은 사전에 넣지 않는다.
 */
public final class ExerciseNames {

    /** 표준 이름 뒤에 같은 종목을 가리키는 다른 이름을 적는다. */
    private static final List<Entry> DICTIONARY = List.of(
            new Entry(BodyPart.CHEST, List.of("벤치프레스", "벤치", "벤프", "바벨벤치", "플랫 벤치프레스", "바벨 벤치프레스", "플랫 바벨 벤치프레스", "bench press", "barbell bench press")),
            new Entry(BodyPart.CHEST, List.of("인클라인 벤치프레스", "인클라인 벤치", "인클벤치", "인클 벤치프레스", "인클라인 바벨 벤치프레스", "incline bench press")),
            new Entry(BodyPart.CHEST, List.of("디클라인 벤치프레스", "디클라인 벤치", "decline bench press")),
            new Entry(BodyPart.CHEST, List.of("덤벨프레스", "덤벨 벤치프레스", "덤벨 벤치", "플랫 덤벨프레스", "dumbbell bench press")),
            new Entry(BodyPart.CHEST, List.of("인클라인 덤벨프레스", "인클 덤벨프레스", "덤벨 인클라인 프레스", "인클라인 덤벨 벤치프레스", "incline dumbbell press")),
            new Entry(BodyPart.CHEST, List.of("체스트프레스", "체스트 프레스 머신", "머신 체스트프레스", "chest press")),
            new Entry(BodyPart.CHEST, List.of("스미스 벤치프레스", "스미스머신 벤치프레스", "스미스 벤치", "smith machine bench press")),
            new Entry(BodyPart.CHEST, List.of("체스트플라이", "머신 플라이", "플라이 머신", "chest fly")),
            new Entry(BodyPart.CHEST, List.of("케이블플라이", "cable fly")),
            new Entry(BodyPart.CHEST, List.of("펙덱플라이", "펙덱", "팩덱", "팩덱플라이", "펙덱 플라이 머신", "pec deck", "pec deck fly")),
            new Entry(BodyPart.CHEST, List.of("덤벨플라이", "dumbbell fly")),
            new Entry(BodyPart.CHEST, List.of("케이블 크로스오버", "크로스오버", "cable crossover")),
            new Entry(BodyPart.CHEST, List.of("딥스", "dips")),
            new Entry(BodyPart.CHEST, List.of("푸시업", "푸쉬업", "팔굽혀펴기", "팔굽", "push up", "push-up", "pushup")),
            new Entry(BodyPart.BACK, List.of("풀업", "턱걸이", "pull up", "pull-up", "pullup")),
            new Entry(BodyPart.BACK, List.of("친업", "chin up", "chin-up", "chinup")),
            new Entry(BodyPart.BACK, List.of("랫풀다운", "렛풀다운", "랫 풀 다운", "랫풀", "렛풀", "레풀다운", "lat pulldown", "lat pull down")),
            new Entry(BodyPart.BACK, List.of("바벨로우", "바벨 로우", "벤트오버 바벨로우", "barbell row")),
            new Entry(BodyPart.BACK, List.of("덤벨로우", "원암 덤벨로우", "dumbbell row")),
            new Entry(BodyPart.BACK, List.of("시티드 로우", "시티드 케이블 로우", "시티드로우 머신", "seated row", "seated cable row")),
            new Entry(BodyPart.BACK, List.of("티바로우", "T바로우", "T바 로우", "t-bar row")),
            new Entry(BodyPart.BACK, List.of("롱풀", "롱풀로우", "long pull")),
            new Entry(BodyPart.BACK, List.of("암풀다운", "스트레이트 암 풀다운", "straight arm pulldown")),
            new Entry(BodyPart.BACK, List.of("백익스텐션", "back extension")),
            new Entry(BodyPart.BACK, List.of("펜들레이로우", "pendlay row")),
            new Entry(BodyPart.SHOULDERS, List.of("페이스풀", "face pull")),
            new Entry(BodyPart.BACK, List.of("데드리프트", "데드", "컨벤셔널 데드리프트", "컨벤 데드리프트", "바벨 데드리프트", "deadlift", "conventional deadlift")),
            new Entry(BodyPart.LEGS, List.of("루마니안 데드리프트", "루마니안 데드", "루데", "RDL", "romanian deadlift")),
            new Entry(BodyPart.LEGS, List.of("스모 데드리프트", "스모 데드", "sumo deadlift")),
            new Entry(BodyPart.LEGS, List.of("스티프 레그 데드리프트", "스티프 데드리프트", "stiff leg deadlift")),
            new Entry(BodyPart.LEGS, List.of("스쿼트", "스쾃", "스퀏", "스콰트", "백스쿼트", "백스쾃", "바벨 스쿼트", "바벨 백스쿼트", "squat", "back squat")),
            new Entry(BodyPart.LEGS, List.of("프론트 스쿼트", "프론트 스쾃", "front squat")),
            new Entry(BodyPart.LEGS, List.of("브이스쿼트", "V스쿼트", "v squat")),
            new Entry(BodyPart.LEGS, List.of("힙 어덕션", "이너타이", "hip adduction")),
            new Entry(BodyPart.LEGS, List.of("힙 어브덕션", "아웃타이", "아우터타이", "hip abduction")),
            new Entry(BodyPart.LEGS, List.of("핵스쿼트", "핵스쿼트 머신", "hack squat")),
            new Entry(BodyPart.LEGS, List.of("고블릿 스쿼트", "goblet squat")),
            new Entry(BodyPart.LEGS, List.of("불가리안 스플릿 스쿼트", "불가리안 스쿼트", "불가리안", "bulgarian split squat")),
            new Entry(BodyPart.LEGS, List.of("레그프레스", "leg press")),
            new Entry(BodyPart.LEGS, List.of("레그 익스텐션", "leg extension")),
            new Entry(BodyPart.LEGS, List.of("레그컬", "leg curl")),
            new Entry(BodyPart.LEGS, List.of("런지", "lunge", "lunges")),
            new Entry(BodyPart.LEGS, List.of("워킹 런지", "walking lunge")),
            new Entry(BodyPart.LEGS, List.of("힙쓰러스트", "힙 쓰러스트", "힙스러스트", "힙쓰", "hip thrust")),
            new Entry(BodyPart.LEGS, List.of("카프레이즈", "calf raise")),
            new Entry(BodyPart.SHOULDERS, List.of("오버헤드프레스", "OHP", "밀리터리프레스", "밀프", "바벨 오버헤드프레스", "바벨 숄더프레스", "overhead press", "military press")),
            new Entry(BodyPart.SHOULDERS, List.of("덤벨 숄더프레스", "덤벨 숄더 프레스", "덤숄프", "dumbbell shoulder press")),
            new Entry(BodyPart.SHOULDERS, List.of("사이드 레터럴 레이즈", "사이드 래터럴 레이즈", "래터럴 레이즈", "사레레", "사이드레이즈", "레터럴 레이즈", "덤벨 사이드 레터럴 레이즈", "lateral raise", "side lateral raise")),
            new Entry(BodyPart.SHOULDERS, List.of("프론트 레이즈", "front raise")),
            new Entry(BodyPart.SHOULDERS, List.of("벤트오버 레터럴 레이즈", "벤오레", "벤레레", "벤트오버 래터럴 레이즈", "bent over lateral raise")),
            new Entry(BodyPart.SHOULDERS, List.of("리버스 펙덱", "리버스 펙덱 플라이", "리버스 팩덱", "reverse pec deck")),
            new Entry(BodyPart.SHOULDERS, List.of("아놀드프레스", "덤벨 아놀드 프레스", "arnold press")),
            new Entry(BodyPart.BACK, List.of("슈러그", "shrug")),
            new Entry(BodyPart.ARMS, List.of("바벨컬", "바벨 컬", "바벨 이두컬", "barbell curl")),
            new Entry(BodyPart.ARMS, List.of("덤벨컬", "덤벨 컬", "덤벨 이두컬", "dumbbell curl")),
            new Entry(BodyPart.ARMS, List.of("해머컬", "해머 컬", "hammer curl")),
            new Entry(BodyPart.ARMS, List.of("라잉 트라이셉스 익스텐션", "스컬크러셔", "skull crusher")),
            new Entry(BodyPart.ARMS, List.of("트라이셉스 푸시다운", "삼두 푸시다운", "케이블 푸시다운", "푸시다운", "푸쉬다운", "트라이셉스 푸쉬다운", "삼두 푸쉬다운", "케이블 푸쉬다운", "triceps pushdown")),
            new Entry(BodyPart.CORE, List.of("플랭크", "plank")),
            new Entry(BodyPart.CORE, List.of("크런치", "crunch")),
            new Entry(BodyPart.CORE, List.of("싯업", "윗몸일으키기", "sit up", "sit-up")),
            new Entry(BodyPart.CORE, List.of("행잉 레그레이즈", "행잉 레그 레이즈", "hanging leg raise")),
            new Entry(BodyPart.CARDIO, List.of("러닝", "런닝", "달리기", "조깅", "running")),
            new Entry(BodyPart.CARDIO, List.of("트레드밀", "러닝머신", "런닝머신", "treadmill")),
            new Entry(BodyPart.CARDIO, List.of("천국의 계단", "스텝밀", "stairmaster")),
            new Entry(BodyPart.CARDIO, List.of("로잉머신", "로잉", "rowing machine")),
            new Entry(BodyPart.CARDIO, List.of("실내자전거", "사이클", "싸이클", "cycling")));

    /**
     * 부위를 정하는 동작. 사전에 없는 이름은 이 동작으로 끝나고 앞에 {@link #MODIFIERS}만 있을 때 부위를 안다.
     *
     * <p>{@code 로우}, {@code 컬}, {@code 레이즈}처럼 그것만으로 부위를 알 수 없는 말은 넣지 않는다.
     * 표준 이름은 통계를 합치는 기준이므로 이 규칙으로 정하지 않는다. {@code 포즈 스쿼트}의 부위는 알아도 스쿼트와 합치지 않는다.
     */
    private static final Map<BodyPart, List<String>> MOVES = Map.of(
            BodyPart.CHEST, List.of("벤치프레스", "벤치", "벤프", "체스트프레스", "체스트플라이", "펙덱", "팩덱", "펙덱플라이", "버터플라이", "케이블플라이",
                    "덤벨플라이", "머신플라이", "플라이머신", "크로스오버", "딥스", "체스트딥스", "푸시업", "푸쉬업", "인클라인프레스", "디클라인프레스", "플랫프레스",
                    "인클라인", "인클", "디클라인", "플랫머신프레스", "인클라인머신프레스", "인클라인스미스프레스", "덤벨프레스", "덤벨풀오버", "인클라인플라이", "benchpress", "bench", "chestfly", "cablefly", "chestpress", "pushup"),
            BodyPart.BACK, List.of("풀업", "친업", "턱걸이", "랫풀다운", "렛풀다운", "랫풀", "렛풀", "레풀", "레풀다운", "암풀다운", "롱풀", "롱풀로우", "하이로우", "로우로우",
                    "머신로우", "케이블로우", "바벨로우", "덤벨로우", "티바로우", "t바로우", "벤트오버로우", "시티드로우", "원암로우", "인버티드로우", "체스트서포티드로우", "펜들레이로우",
                    "백익스텐션", "하이퍼익스텐션", "굿모닝", "랙풀", "데드리프트", "슈러그", "latpulldown", "seatedrow", "pullup", "chinup", "deadlift", "barbellrow"),
            BodyPart.LEGS, List.of("스쿼트", "스쾃", "스퀏", "레그프레스", "레그익스텐션", "레그컬", "런지", "런지워크", "스텝업", "힙쓰러스트", "힙스러스트", "힙쓰러스트머신",
                    "힙어덕션", "힙어브덕션", "이너타이", "아웃타이", "아우터타이", "글루트브릿지", "힙브릿지", "덩키킥", "카프레이즈", "루마니안데드리프트", "루마니안데드",
                    "루데", "rdl", "스티프데드", "스티프데드리프트", "스모데드리프트", "스모데드", "레그데드리프트", "케틀벨스윙", "노르딕컬", "노르딕햄스트링",
                    "squat", "legpress", "legextension", "legcurl", "lunge", "calfraise", "hipthrust", "romaniandeadlift"),
            BodyPart.SHOULDERS, List.of("숄더프레스", "숄프", "덤숄프", "오버헤드프레스", "밀리터리프레스", "밀프", "아놀드프레스", "비하인드넥프레스", "푸시프레스",
                    "푸쉬프레스", "바이킹프레스", "랜드마인프레스", "사레레", "사이드레이즈", "레터럴레이즈", "래터럴레이즈", "프론트레이즈", "벤오레", "리어델트플라이", "리어델트",
                    "리버스펙덱", "리버스펙덱플라이", "리버스플라이", "페이스풀", "업라이트로우", "lateralraise", "shoulderpress", "frontraise", "facepull", "overheadpress"),
            BodyPart.ARMS, List.of("이두컬", "바벨컬", "덤벨컬", "이지바컬", "ez바컬", "케이블컬", "프리처컬", "프리쳐컬", "컨센트레이션컬", "해머컬", "리스트컬",
                    "리버스컬", "인클라인덤벨컬", "스파이더컬", "푸시다운", "푸쉬다운", "프레스다운", "트라이셉스익스텐션", "오버헤드익스텐션", "라잉익스텐션", "덤벨킥백",
                    "트라이셉스킥백", "삼두킥백", "벤치딥스", "클벤", "클로즈그립벤치", "클로즈그립벤치프레스", "jm프레스", "스컬크러셔", "bicepcurl", "bicepscurl", "hammercurl", "tricepspushdown", "triceppushdown"),
            BodyPart.CORE, List.of("플랭크", "크런치", "싯업", "윗몸일으키기", "레그레이즈", "니레이즈", "러시안트위스트", "ab슬라이드", "앱슬라이드", "앱롤러",
                    "롤아웃", "마운틴클라이머", "데드버그", "버드독", "브이업", "v업", "우드찹", "할로우바디홀드", "할로우홀드", "토즈투바", "드래곤플래그", "plank", "crunch", "situp"),
            BodyPart.CARDIO, List.of("러닝", "런닝", "러닝머신", "런닝머신", "트레드밀", "걷기", "워킹", "인터벌", "인터벌러닝", "사이클", "싸이클", "자전거", "스피닝",
                    "천국의계단", "스텝밀", "스텝퍼", "스텝머신", "계단오르기", "마이마운틴", "일립티컬", "로잉", "로잉머신", "에어바이크", "어썰트바이크", "줄넘기", "버피", "버피테스트",
                    "수영", "조깅", "등산", "running", "treadmill", "cycling", "rowing"));

    /** 동작 앞에 붙어도 부위를 바꾸지 않는 말 */
    private static final Pattern MODIFIERS = Pattern.compile("(?:바벨|덤벨|스미스머신|스미스|머신|케이블|로프|이지바|ez바|밴드|케틀벨|맨몸|에어|중량|웨이티드|어시스트"
            + "|인클라인|인클|디클라인|플랫|시티드|스탠딩|라잉|벤트오버|와이드그립|와이드|언더그립|뉴트럴그립|내로우|원암|원레그|싱글레그|싱글|리버스|프론트|백|브이|v|점프"
            + "|덩키|동키|사이드|바이시클|행잉|니|해머스트렝스|해머|파워|스플릿|불가리안|체스트서포티드|스트레이트|포즈|박스|데피싯|로우|실내|야외|인버티드|컨벤셔널|컨벤"
            + "|트라이셉스|삼두|이두|오버헤드|힙|리어델트|리어|티바|t바|펜들레이|비하인드|네거티브|다이아몬드|다이아|트랩바|고블릿|워킹|펜듈럼|시시|스포토|레그프레스|클로즈그립|dumbbell|barbell"
            + "|incline|decline|seated|cable|machine|smith|db|bb)*");
    private static final Pattern SIDE_WORDS = Pattern.compile("\\([^)]*\\)|\\[[^\\]]*]|(?<=\\S\\s)(?:머신|machine|밴드)\\s*$", Pattern.CASE_INSENSITIVE);
    /** 이보다 길면 종목 이름이 아니라 문장이다 */
    private static final int MAX_NAME_LENGTH = 40;

    private static final Pattern MARKS = Pattern.compile("[✔✓✅☑]|[!.~\\s]+$");
    private static final Pattern BRACKETS = Pattern.compile("\\s*(?:\\(([^()]*)\\)|\\[([^\\[\\]]*)])\\s*");
    /** 괄호에 적어도 종목이 달라지지 않는 말 */
    private static final Pattern NEUTRAL = Pattern.compile("메인|보조|본운동|본세트|마무리|워밍업|기본|가볍게|무겁게|main");
    /** 이름 앞에 적은 부위 */
    private static final Pattern PART_PREFIX = Pattern.compile(
            "^(가슴|등|하체|다리|어깨|이두|삼두|팔|복근|복부|코어|유산소)\\s*(?:운동)?(?:\\s*[-:/·>]\\s*|\\s+)(?=\\S)");

    private static final Map<String, String> STANDARD_NAMES = new HashMap<>();
    private static final Map<String, BodyPart> BODY_PARTS = new HashMap<>();
    private static final Map<String, BodyPart> PARTS_OF_MOVES = new HashMap<>();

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
        MOVES.forEach((part, moves) -> moves.forEach(move -> {
            if (PARTS_OF_MOVES.put(move, part) != null) {
                throw new IllegalStateException("한 동작을 두 부위에 연결할 수 없습니다: " + move);
            }
        }));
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
        for (String candidate : candidates(name)) {
            String alias = aliases.get(candidate);
            String standard = alias != null ? alias : STANDARD_NAMES.get(candidate);
            if (standard != null) {
                return standard;
            }
        }
        return null;
    }

    /**
     * 같은 종목을 가리키는 이름. 적힌 그대로가 가장 먼저다.
     *
     * <p>괄호 안의 {@code 바벨}, {@code 인클라인}은 종목을 바꾸는 말이라 떼지 않고 이름 앞에 붙여서 찾는다.
     * {@code 삼두 딥스}의 딥스는 가슴 종목이므로, 앞에 적은 부위와 사전의 부위가 다르면 연결하지 않는다.
     */
    private static List<String> candidates(String name) {
        List<String> result = new ArrayList<>(List.of(normalize(name)));
        String plain = MARKS.matcher(name).replaceAll("");
        Matcher brackets = BRACKETS.matcher(plain);
        StringBuilder modifiers = new StringBuilder();
        while (brackets.find()) {
            String note = normalize(brackets.group(1) != null ? brackets.group(1) : brackets.group(2));
            if (!note.isEmpty() && !NEUTRAL.matcher(note).matches()) {
                if (!MODIFIERS.matcher(note).matches()) {
                    return result;
                }
                modifiers.append(note);
            }
        }
        String bare = brackets.replaceAll(" ").strip();
        result.add(modifiers + normalize(bare));
        if (modifiers.toString().equals("플랫")) {
            // 벤치프레스는 따로 적지 않으면 플랫이다.
            result.add(normalize(bare));
        }
        Matcher part = PART_PREFIX.matcher(bare);
        if (part.find()) {
            String rest = modifiers + normalize(bare.substring(part.end()));
            if (BODY_PARTS.get(rest) != null && BODY_PARTS.get(rest) == BodyPart.inTitle(part.group(1))) {
                result.add(rest);
            }
        }
        return result;
    }

    /** @return 사전에 있는 표준 이름. 모르는 종목이면 {@code null} */
    public static String standardName(String name) {
        return standardName(name, Map.of());
    }

    /**
     * 사전에 있는 이름이면 그 부위를, 없으면 이름을 끝맺는 동작의 부위를 쓴다.
     *
     * @return 주로 쓰는 부위. 사전에도 없고 이름만으로 확실하지 않으면 {@code null}
     */
    public static BodyPart bodyPart(String name) {
        List<String> candidates = candidates(name);
        for (String candidate : candidates) {
            BodyPart known = BODY_PARTS.get(candidate);
            if (known != null) {
                return known;
            }
        }
        String bare = normalize(SIDE_WORDS.matcher(name.strip()).replaceAll(" "));
        BodyPart bareKnown = BODY_PARTS.get(bare);
        if (bareKnown != null) {
            return bareKnown;
        }
        for (String candidate : List.of(candidates.getFirst(), candidates.getLast(), bare)) {
            // 긴 동작부터 본다. 벤치딥스는 딥스가 아니라 벤치딥스의 부위를 쓴다.
            for (int start = 0; start < candidate.length(); start++) {
                BodyPart part = PARTS_OF_MOVES.get(candidate.substring(start));
                if (part != null && MODIFIERS.matcher(candidate.substring(0, start)).matches()) {
                    return part;
                }
            }
        }
        return null;
    }

    /** 이름 전체가 종목으로 아는 이름인지 */
    static boolean isKnown(String name) {
        return name.length() <= MAX_NAME_LENGTH && bodyPart(name) != null;
    }

    private record Entry(BodyPart bodyPart, List<String> names) {
    }
}
