package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.DateHeading;
import com.fitbridge.parser.LineContent.DateHeading.Form;
import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Entry.Link;
import com.fitbridge.parser.LineContent.Excluded;
import com.fitbridge.parser.LineContent.Repeated;
import com.fitbridge.parser.LineContent.Several;
import com.fitbridge.parser.LineContent.SideTitle;
import com.fitbridge.parser.LineContent.Text;
import com.fitbridge.parser.LineContent.Text.Role;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.LineContent.Unreadable;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous.Scope;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Weight.Unit;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 한 줄의 종류를 구분한다. */
final class LineReader {

    static final int MAX_LENGTH = 500;

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;

    /** Markdown 인용 기호 */
    private static final Pattern QUOTE_MARK = Pattern.compile("^(?:>\\s*)+");
    /** {@code **벤치**}, {@code *벤치*}처럼 글을 꾸미는 기호. {@code 60*10*3}의 곱셈은 건드리지 않는다 */
    private static final Pattern STRONG_MARK = Pattern.compile("(?<!\\d)(?:\\*\\*|__)|(?:\\*\\*|__)(?!\\d)|`");
    /** 그림 문자. 여러 번 적은 체크 표시는 세트 수일 수 있고, {@code ❌}는 기록의 뜻을 바꾸므로 남긴다 */
    private static final Pattern PICTURE = Pattern.compile("[\\p{IsExtended_Pictographic}&&[^✖✔✅☑☐↔❌👎🚫⛔🙅❎]]|[★☆♥♡♪※\\x{1F3FB}-\\x{1F3FF}]");
    private static final Pattern FRAME = Pattern.compile("^[=\\-~]{2,}\\s*(?=[^\\s=\\-~])|(?<=[^\\s=\\-~])\\s*[=\\-~]{2,}$");
    private static final Pattern SINGLE_CHECK = Pattern.compile("^[✔✓✅☑]+\\s*(?=\\S)|(?<![✔✓✅☑❌✕✖×○\\s])\\s*[✔✓✅☑]$");
    /** 하지 못했다는 뜻일 수 있는 표시. 세트의 횟수 바로 뒤에 하나만 적은 {@code ❌}만 실패로 읽는다 */
    private static final Pattern NEGATIVE_MARK = Pattern.compile("[❌👎🚫⛔🙅❎]");
    private static final Pattern FAILED_MARK = Pattern.compile(
            "(\\d\\s*(?:회|개|번|reps?)?)\\s*\\(?❌\\)?(?!\\s*[❌✅✔✓☑○×✕✖ox])", FLAGS);
    private static final Pattern EMPHASIS_MARK = Pattern.compile("(?<!\\S)([*_])(?![\\s\\d*_])([^*_]*[^\\s*_])\\1(?!\\S)");
    /** 줄을 그어 지웠거나, 체크하지 않은 칸인지 목록 기호인지 알 수 없는 □로 시작하는 줄 */
    private static final Pattern UNCERTAIN = Pattern.compile("~~[^~]+~~|^□");
    private static final Pattern UNCERTAIN_MARK = Pattern.compile("~~|^□+");
    /** 목록 기호와 Markdown 제목. {@code 1. 60kg}의 1은 목록 번호로 보고 {@code 12.5kg}은 건드리지 않는다. */
    private static final Pattern LIST_MARK = Pattern.compile(
            "^(?:[-*+•·▪◦‣○●■▶▷→✓✔☑①-⑳└├ㄴㅡ]\\s*|[a-d]\\d?[.)]\\s*|#{1,6}\\s+|\\[x]\\s*|\\d{1,2}\\)\\s*"
                    + "|\\d{1,2}\\.\\s+(?=\\D|\\d+(?:\\.\\d+)?\\s*(?:kg|lb|회|개|세트|초|분|km)))+", FLAGS);
    private static final Pattern UNCHECKED = Pattern.compile("^(?:\\[\\s?]|☐)+");

    /** 운동의 값일 수 없는 긴 숫자. 여러 패턴으로 되풀이해 살피지 않고 바로 알린다 */
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{13}");

    private static final Pattern PLAN = Pattern.compile(
            "다음\\s*주|다음\\s*번|다음에|다음엔|담주|담엔|내일|목표(?!\\s*(?:달성|성공|완료|초과))|예정(?!보다|대로)|계획(?!대로)|하기로"
                    + "|도전(?!\\s*(?:성공|실패|완료))");
    /** 기록 뒤에 이 말로 끝나면 줄 전체가 앞으로 할 일이다 */
    private static final Pattern PLANNED_TAIL = Pattern.compile("(?:목표|예정|계획|하기로(?:\\s*함)?|내일|담주|다음\\s*주|다음\\s*번?|할\\s*것|하자|해야지)[\\s.!~)]*$");
    private static final Pattern CHALLENGE_TAIL = Pattern.compile("^도전[\\s.!~)]*$");
    private static final Pattern CHALLENGED = Pattern.compile("도전\\s*(?=성공|실패|완료)");
    private static final Pattern REST_WORD = Pattern.compile("휴식|쉬는|쉬고|쉬기|\\brest\\b", FLAGS);
    private static final Pattern TOTAL = Pattern.compile("^(?:총합|합계|총|토탈|total|=)", FLAGS);
    private static final Pattern TOTAL_COUNT = Pattern.compile(
            "^(?:총|합계|총합|토탈|total)?\\s*[:=]?\\s*(\\d{1,6})\\s*(회|개|세트|셋트|셋|reps?|sets?)(?![가-힣a-z])\\s*$", FLAGS);
    /** 숫자가 있어도 운동 기록이 아닌 줄 */
    private static final Pattern PERSONAL_NOTE = Pattern.compile(
            "체중|몸무게|인바디|체지방|골격근|칼로리|심박|걸음|수면|기상|취침|운동\\s*시간|소요", FLAGS);
    private static final Pattern COUNTED = Pattern.compile("\\d\\s*(?:회|개|번|세트|셋트|셋|reps?|sets?)(?![가-힣a-z])", FLAGS);
    /** {@code 1분 (워밍업)}처럼 앞 종목의 세트에 붙인 설명. {@code 워밍업 5분}은 따로 한 운동이다 */
    private static final Pattern WARMUP_NOTE = Pattern.compile("[(\\[]\\s*(?:워밍|웜|준비|warm)", FLAGS);
    private static final Pattern WARMUP = Pattern.compile("(?:워밍\\s*업|웜\\s*업|준비\\s*세트|warm\\s*-?\\s*up)(?:\\s*세트)?|^w(?=\\s+\\d)", FLAGS);

    /** 해석에서 빼는 벤치 각도 */
    private static final Pattern ANGLE = Pattern.compile("(?<!\\d)(\\d{1,3})(\\s*(?:도(?![가-힣])|°))");
    private static final Pattern VALUES_START = Pattern.compile("(?:각각?\\s*)?(?:(?<![가-힣a-z])(?:왼쪽|왼손|왼팔|왼발|왼다리|왼|좌측|좌|left|l|오른쪽|오른손|오른팔|오른발|오른다리|오른|오|우측|우|right|r)\\s*:?\\s*(?=\\d))?(?:맨몸[\\s/,:-]*)?(?:(?<![a-z])x\\s*|[×✕✖*@]\\s*)?\\d|맨몸\\s*$", FLAGS);
    private static final char MASK = '\uE000';
    private static final char RESERVED_END = '\uE01F';

    /** 종목 이름이 아니라 세트를 꾸미는 말 */
    private static final Pattern SET_PREFIX = Pattern.compile("^(?:본|탑|백\\s*오프|드[랍롭]|마지막|추가|메인|첫|그\\s*다음|top|back\\s*-?off|drop|working)\\s*(?:세트|셋|set)?$", FLAGS);
    static final Pattern BODY_PART = Pattern.compile(
            "^(?:(?:가슴|등|하체|상체|전신|어깨|이두|삼두|팔|복근|복부|코어|엉덩이|다리|유산소)(?:\\s*운동)?[\\s,/+&·]*)+$");
    static final Pattern KNOWN_EXERCISE = Pattern.compile(
            "프레스|스쿼트|데드|로우|풀\\s*다운|풀\\s*업|턱걸이|친업|딥스|컬|레이즈|플라이|익스텐션|런지|푸[시쉬]\\s*업|팔굽혀펴기"
                    + "|크런치|플랭크|싯업|윗몸|벤치|킥백|슈러그|쓰러스트|버피|런닝|러닝|사이클|풀오버|케이블|머신|레그"
                    + "|스쾃|스캇|스퀏|푸[시쉬]\\s*다운|브[릿리]지|덕션|스윙|로잉|조깅|걷기|달리기|줄넘기|스텝|계단|수영|자전거|트레드밀|버드독|데드버그"
                    + "|\\bbench|\\bsquat|dead\\s*lift|\\bpress\\b|\\brow\\b|pull\\s*-?\\s*up|pull\\s*down|push\\s*-?\\s*up|\\bcurl|\\braise|\\bfly\\b|extension|\\blunge|\\bplank", FLAGS);
    private static final Pattern SENTENCE = Pattern.compile(
            "^(?:오늘|어제|컨디션|느낌|참고|메모)|(?:다|요|네|듯|까|죠|뻐근|별로|ㅠ|ㅜ|ㅋ|ㅎ|[.!?~])$|^\\(.*\\)$");
    /** 운동한 시간을 적은 줄의 앞부분 */
    private static final Pattern MASKED_ANGLE = Pattern.compile("[\\uE000-\\uE009]+\\s*(?:도|°)");
    private static final Pattern VALUE_WITH_UNIT = Pattern.compile("\\d(?:\\s*(?:kg|lbs?|회|개|번|세트|셋트|셋|sets?|reps?|초|분|시간))?", FLAGS);
    private static final Pattern WHOLE_WORKOUT = Pattern.compile(
            "^(?:오늘|총|전체|가슴|등|하체|상체|전신|어깨|이두|삼두|팔|다리)?\\s*운동$");
    /** 종목 이름 뒤에 붙는, 이름이 아닌 말 */
    private static final Pattern NAME_SUFFIX = Pattern.compile("\\s+(?:총|맨몸|드[랍롭]\\s*(?:세트|셋)?|슈퍼\\s*세트|본\\s*세트|탑\\s*세트)$");
    /** 종목 이름 앞에 붙은, 이름이 아닌 말 */
    private static final Pattern NAME_PREFIX = Pattern.compile("^(?:오늘(?:은|도)?\\s+|(?:다시|또|이어서|마지막(?:으로|은)?|추가(?:로)?)\\s+|(?:메모|기록|운동|종목|운동명|exercise)\\s*:\\s*)", FLAGS);
    /** 한 줄이나 표에서 값의 이름으로 적은 말 */
    private static final String FIELD = "(?:무게|중량|횟수|반복|세트\\s*수|세트|시간|거리|weight|reps?|sets?)";
    private static final Pattern FIELD_PREFIX = Pattern.compile("^(" + FIELD + ")((?:\\s*[/,·]\\s*" + FIELD + ")*)\\s*(:\\s*|\\s+(?=\\d))", FLAGS);
    /** {@code 무게: 60 횟수: 10회}처럼 이름과 함께 적은 값 */
    private static final Pattern FIELD_VALUE = Pattern.compile("(?<![가-힣a-z\\d])(" + FIELD + ")\\s*:\\s*(\\d+(?:\\.\\d+)?)(?![\\d.:])(?=\\s*(?:[,/·|]|$|(" + FIELD
            + ")\\s*:|(\\p{L})))", FLAGS);
    private static final Pattern BARE_LIST = Pattern.compile("\\d+(?:\\.\\d+)?(?:[\\s,/-]+\\d+(?:\\.\\d+)?)+");
    /** {@code Set 1: 60kg × 10}, {@code 1st 60kg 10회}의 순번 */
    private static final Pattern SET_ORDINAL = Pattern.compile(
            "^(?:(?:set|세트)\\s*#?\\d{1,2}\\s*[:.)\\-]?|\\d{1,2}(?:st|nd|rd|th)(?:\\s*(?:set|세트))?\\s*[:.)\\-]?|\\d{1,2}\\s*(?:회차|번째(?:\\s*세트)?)\\s*[:.)\\-]?)\\s*(?=\\d|맨몸|x\\s*\\d)", FLAGS);
    /** 여러 종목을 한 줄에 적을 때 종목 사이에 쓰는 기호 */
    private static final Pattern EXERCISE_SEPARATOR = Pattern.compile("\\s*(?:<?-+>|↔|[,/+&;→])\\s*(?=[^\\s\\d.,/+&;→()@×*-])");
    private static final Pattern ROUNDS = Pattern.compile("\\s*[,x×*(]?\\s*(\\d{1,2})\\s*(?:라운드|바퀴|rounds?)\\s*\\)?\\s*$", FLAGS);
    /** {@code (버피 15회 + 크런치 20회) x 3세트} */
    private static final Pattern GROUPED_ROUNDS = Pattern.compile("^\\((.+)\\)\\s*[x×*]?\\s*(\\d{1,2})\\s*(?:세트|셋트|셋|sets?)$", FLAGS);
    /** 중량을 적지 않는 것이 보통이라 숫자가 횟수일 때가 많은 종목 */
    private static final Pattern BODYWEIGHT_EXERCISE = Pattern.compile("맨몸|풀\\s*업|턱걸이|친업|딥스?$|푸[시쉬]\\s*업|팔굽|버피|싯업|윗몸|크런치|레그\\s*레이즈|pull\\s*-?\\s*up|push\\s*-?\\s*up|chin\\s*-?\\s*up|sit\\s*-?\\s*up|\\bdips?\\b|burpee", FLAGS);
    private static final Pattern LOADED = Pattern.compile("케이블|머신|덤벨|바벨|중량|웨이티드|어시스트|weighted|cable|machine", FLAGS);
    private static final Pattern COUNTED_SETS = Pattern.compile("\\d\\s*(?:세트|셋트|셋|sets?)(?![가-힣a-z])", FLAGS);
    private static final Pattern SIDES = Pattern.compile(
            "(?<![가-힣a-z])(?:왼쪽|왼손|왼팔|왼|좌측|좌|left|l)\\s*:?\\s*(\\d{1,4})\\s*(?:회|개|번)?\\s*[,/·]?\\s*"
                    + "(?:오른쪽|오른손|오른팔|오른|오|우측|우|right|r)\\s*:?\\s*(\\d{1,4})\\s*(?:회|개|번)?(?![가-힣a-z\\d.])"
                    + "|(?<![\\d/])(\\d{1,4})\\s*/\\s*(\\d{1,4})\\s*(?:회|개|번)?\\s*\\(\\s*(?:좌\\s*/\\s*우|l\\s*/\\s*r)\\s*\\)", FLAGS);
    /** {@code 5회 O O X}. 같은 표시만 이어지면 세트 수인지 장식인지 알 수 없다 */
    private static final Pattern OUTCOME_MARKS = Pattern.compile("(\\d{1,4})\\s*(?:회|개|번)\\s+((?:[ox○×✕✖❌✅✔✓☑]\\s*){2,20})$", FLAGS);
    /** 앞 세트에 이어서 한 세트라는 말. 종목의 이름이 아니다 */
    private static final String SAME = "동일(?:하게|\\s*(?:무게|중량)(?:로|으로)?)?|상동|(?:위|앞)(?:와|에|랑|하고)?\\s*(?:동일(?:하게)?|같음|같이|같은\\s*(?:무게|중량))"
            + "|같은\\s*(?:무게|중량)(?:로|으로)?|[〃″\"]+(?:\\s*[〃″\"]+)*|\\bditto\\b|\\bsame\\b";
    private static final Pattern REPEATED = Pattern.compile("^\\(?(?:" + SAME + ")\\)?[\\s.!~]*$", FLAGS);
    /** {@code 2세트 동일}, {@code 3세트 〃 8회} */
    private static final Pattern NUMBERED_REPEAT = Pattern.compile("^(\\d{1,2})\\s*(?:세트|셋트|셋|set)\\s*[:.)-]?\\s*\\(?(?:" + SAME + ")\\)?[\\s.!~]*$", FLAGS);
    /** {@code 이렇게 묶어서 5세트}, {@code 위 3세트 반복} */
    private static final Pattern REPEATED_ABOVE = Pattern.compile("^(?:이렇게|이걸|이것을|위(?:에|의)?(?:\\s*(?:운동|동작|것)(?:들?을)?)?|여기까지)\\s*(?:(?:묶어서|묵어서|합쳐서|모두|전부|다|총)\\s*)*"
            + "(\\d{1,2})\\s*(?:세트|셋트|셋|sets?|라운드|바퀴|rounds?)\\s*(?:반복|씩|함|했음|했다)?[\\s.!~]*$", FLAGS);
    private static final Pattern NUMBERED_SAME = Pattern.compile("^(\\d{1,2}\\s*(?:세트|셋트|셋|set)\\s*[:.)-]?\\s*)(?:" + SAME + ")\\s*[:,]?\\s*(?=\\d)", FLAGS);
    private static final Pattern CONTINUED = Pattern.compile("^(?:" + SAME + "|또\\s*한\\s*번|또|다시|추가로|이어서|계속|연속(?:으로)?|연달아"
            + "|(?:첫|둘|셋|넷|다섯|여섯)째(?:\\s*세트)?|(?:첫|두|세|네|다섯|여섯)\\s*번째(?:\\s*(?:세트|셋))?|(?:한\\s*번|한\\s*세트)\\s*더)"
            + "(?:\\s*[:,]?\\s*)(?=\\d|맨몸|x\\s*\\d)", FLAGS);
    private static final Pattern LAST_SET = Pattern.compile("^(?:마지막|막)(?:\\s*(?:세트|셋트|셋|판|set))?(\\s*(?:만|은|는))?\\s*:?\\s*(?=\\d|맨몸|x\\s*\\d)", FLAGS);
    /** {@code 60kg 10회 3세트 (마지막 8회)} */
    private static final Pattern LAST_OF_SETS = Pattern.compile("^(.*\\d\\s*(?:세트|셋트|셋|sets?))\\s*([,/(]?)\\s*(?:마지막|막)\\s*(?:세트|셋트|셋|set)?\\s*(?:만|은|는)?\\s*:?\\s*(\\d[^()]*?)\\s*\\)?\\s*$", FLAGS);
    private static final String LEFT_SIDE = "(?:왼쪽|왼손|왼팔|왼발|왼다리|왼|좌측|좌|left|l)";
    private static final String RIGHT_SIDE = "(?:오른쪽|오른손|오른팔|오른발|오른다리|오른|오|우측|우|right|r)";
    /** {@code 왼손 12kg 10회}. 값 바로 앞에 한쪽만 적은 줄 */
    private static final Pattern ONE_SIDE = Pattern.compile("(?:\\((?:(" + LEFT_SIDE + ")|" + RIGHT_SIDE + ")\\)|(?<![가-힣a-z\\d])(?:(" + LEFT_SIDE + ")|"
            + RIGHT_SIDE + "))\\s*[:\\-]?\\s*(?=\\d)", FLAGS);
    /** {@code 왼쪽 덤벨컬 12kg 10회}. 이름의 일부로 남기면 왼쪽과 오른쪽이 다른 종목이 된다 */
    private static final Pattern SIDE_BEFORE_NAME = Pattern.compile("^(?:(왼쪽|왼손|왼팔|왼발|왼다리|좌측)|(?:오른쪽|오른손|오른팔|오른발|오른다리|우측))\\s*:?\\s+(?=[가-힣a-z])", FLAGS);
    private static final Pattern SIDE_AFTER_NAME = Pattern.compile("^(.+?)(?:\\s+(?:(왼쪽|왼손|왼팔|왼발|왼다리|좌측)|(?:오른쪽|오른손|오른팔|오른발|오른다리|우측))|\\s*\\((?:(왼쪽|왼손|왼팔|왼발|왼다리|좌측)|(?:오른쪽|오른손|오른팔|오른발|오른다리|우측))\\))$");
    private static final Pattern SIDE_TITLE = Pattern.compile("^(?:(왼쪽|왼손|왼팔|왼발|왼다리|좌측)|(?:오른쪽|오른손|오른팔|오른발|오른다리|우측))(?:\\s*먼저)?$");
    /** {@code 왼쪽 12kg 10회 오른쪽 12kg 8회} */
    private static final Pattern TWO_SIDES = Pattern.compile("^(.*?)(?<![가-힣a-z])(?:(" + LEFT_SIDE + ")|" + RIGHT_SIDE
            + ")\\s*:?\\s*(\\d.*?)\\s*[,/·]?\\s*(?<![가-힣a-z])(?:(" + LEFT_SIDE + ")|" + RIGHT_SIDE + ")\\s*:?\\s*(\\d.*)$", FLAGS);
    /** {@code 좌우 각 10회}. 양쪽을 같게 했다는 뜻이라 한 세트로 읽는다 */
    private static final Pattern BOTH_SIDES = Pattern.compile(
            "(?<![가-힣])좌\\s*/?\\s*우\\s*(?:각각?|모두|둘\\s*다)?\\s*(?=\\d+(?:\\.\\d+)?\\s*(?:kg|lb|회|개|번|초|분))", FLAGS);
    /** 종목이 아니라 운동하는 방식. 안에서 무엇을 몇 번 했는지 알 수 없다 */
    private static final Pattern WORKOUT_STYLE = Pattern.compile("^(?:amrap|emom|타바타|tabata|서킷(?:\\s*트레이닝)?|circuit|for\\s*time)$", FLAGS);
    private static final Pattern DAILY_LIFE = Pattern.compile(
            "^(?:샤워|사우나|반신욕|목욕|찜질방?|냉탕|온탕|이동|출근|퇴근|식사|아침|점심|저녁|간식|낮잠|대기|주차|탈의|환복|수다)(?:\\s*시간)?$");
    /** 종목 사전에는 없지만 처음 보는 이름인지 묻지 않아도 따로 한 운동인 말 */
    private static final Pattern ACTIVITY = Pattern.compile("^(?:(?:전신|상체|하체|동적|정적|마무리)\\s*)?(?:워밍업|웜업|쿨\\s*다운|hiit|스트레칭|폼\\s*롤러?(?:링)?|마사지|유산소|요가|필라테스|명상)(?:\\s*운동)?$", FLAGS);
    private static final Pattern COLON_TIME = Pattern.compile("(?<![\\d:])(\\d{1,3}):([0-5]\\d)(?::([0-5]\\d))?(?![\\d:])");
    private static final Pattern CARDIO_DISTANCE = Pattern.compile("러닝|런닝|달리기|조깅|걷기|산책|워킹(?!\\s*런지)|사이클|싸이클|자전거|로잉|수영|마라톤|트레드밀|running|treadmill|cycling|rowing|\\brun\\b|\\bwalk\\b|\\bbike\\b", FLAGS);
    /** 음수로 적은 중량은 도와준 무게일 때가 많다 */
    private static final Pattern NEGATIVE = Pattern.compile("(?:^|\\s)-\\d+(?:\\.\\d+)?\\s*(?:kg|lb)", FLAGS);
    private static final Pattern TRAILING_NOISE = Pattern.compile("[\\s.,!~ㅋㅎㅠㅜ]{1,500}$");
    private static final Pattern NAME_EDGE = Pattern.compile("^[\\s,:;=/·+\\-\\[(]+|[\\s,:;=/·+\\-\\[(!]+$");
    /** 세트를 셀 때마다 그은 표시나 {@code 20초/10초}처럼 운동과 휴식을 이은 시간. 몇 세트인지 확정할 수 없다 */
    private static final Pattern TALLY = Pattern.compile("(?:\\d\\s*초\\s*/\\s*\\d+\\s*초.*|/{2,}|\\|{2,}|[○●]{2,}|[✓✔✅☑]{2,}|正+)\\s*$");
    private static final Pattern OPENING_BRACKET = Pattern.compile("[(\\[]\\s*$");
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
            } else if (c == '➔' || c == '➜' || c == '➡' || c == '⇒' || c == '↘' || c == '►') {
                result.append('→');
            } else if (c == '…') {
                result.append(' ');
            } else if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\uFEFF' || c == '\uFE0F') {
                continue;
            } else if (c == '\t') {
                // 표의 칸을 나누는 데 쓴 탭은 남긴다.
                result.append(c);
            } else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                result.append(' ');
            } else if (c >= MASK && c <= RESERVED_END) {
                // 각도를 가리거나 표를 읽는 데 쓰는 문자라서 원문에 있던 것은 모르는 글자로 바꾼다.
                result.append('?');
            } else {
                result.append(c);
            }
        }
        String normalized = result.toString();
        return normalized.isBlank() ? "" : normalized.replaceAll("^ +| +$", "");
    }

    /**
     * @param text {@link #normalize}한 줄. 비어 있지 않다
     * @param year 사용자의 올해. {@code 26/12/21}의 26이 연도일 수 있는지 볼 때만 쓴다
     */
    static LineContent read(String text, int year) {
        String plain = STRONG_MARK.matcher(QUOTE_MARK.matcher(text).replaceFirst("")).replaceAll("");
        plain = EMPHASIS_MARK.matcher(PICTURE.matcher(plain).replaceAll(" ")).replaceAll("$2").strip();
        String line = LIST_MARK.matcher(plain).replaceFirst("").strip();
        if (UNCHECKED.matcher(line).find()) {
            return withhold(read(UNCHECKED.matcher(line).replaceFirst("").strip(), year), true);
        }
        if (UNCERTAIN.matcher(line).find()) {
            return withhold(read(UNCERTAIN_MARK.matcher(line).replaceAll("").strip(), year), false);
        }
        line = LIST_MARK.matcher(FRAME.matcher(line).replaceAll("").strip()).replaceFirst("").strip();
        line = SINGLE_CHECK.matcher(line).replaceAll("").strip();
        if (line.isEmpty()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        Matcher negative = NEGATIVE_MARK.matcher(line);
        if (negative.find() && (negative.start() == 0 || !hasDigit(line))) {
            return withoutMark(read(negative.replaceAll(" ").strip(), year));
        }
        if (LONG_NUMBER.matcher(line).find()) {
            return new Unreadable(LineKind.UNKNOWN, ReasonCode.VALUE_OUT_OF_RANGE, false);
        }
        DateHeading date = DateReader.read(line, year);
        return date != null ? date : readRecord(line);
    }

    /** {@code 벤치프레스 ❌}처럼 어느 세트에 붙인 표시인지 알 수 없는 줄. 기록이었을 수 있으면 읽지 못했다고 알린다. */
    private static LineContent withoutMark(LineContent content) {
        boolean record = content instanceof Entry || content instanceof Unreadable
                || content instanceof DateHeading heading && heading.entry() != null
                || content instanceof Text text && text.role() == Role.KNOWN_EXERCISE;
        if (record) {
            return withhold(content, false);
        }
        return content instanceof Text text && text.role() == Role.MAYBE_EXERCISE
                ? new Excluded(LineKind.NOTE, ReasonCode.NOTE, true) : content;
    }

    /**
     * 하지 않았거나 지운 줄. 기록하지 않지만, 날짜나 종목이었다면 다음 줄이 그 앞의 날짜나 종목으로 읽히지 않게 한다.
     *
     * @param content 표시를 떼고 읽은 내용
     * @param planned 체크하지 않은 항목인지. 아니면 지웠는지 기록인지 알 수 없는 줄이다
     */
    private static LineContent withhold(LineContent content, boolean planned) {
        if (content instanceof DateHeading) {
            return DateHeading.unknown(Form.UNSUPPORTED);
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
    static Entry unreadableSet(boolean hasWeight) {
        return new Entry(null, false, SetReader.UNKNOWN, false, hasWeight, Set.of(), null, null, List.of(), Link.NONE);
    }

    /** 날짜가 아닌 줄이나 날짜 뒤에 이어진 글을 읽는다. */
    static LineContent readRecord(String original) {
        return readRecord(original, new Annotation());
    }

    private static LineContent readRecord(String original, Annotation notes) {
        if (REPEATED.matcher(original).matches()) {
            return new Entry(null, false, SetReader.UNKNOWN, false, false, Set.of(), null, null, List.of(), Link.REPEAT);
        }
        Matcher numbered = NUMBERED_REPEAT.matcher(original);
        if (numbered.matches()) {
            return new Entry(null, false, SetReader.UNKNOWN, false, false, Set.of(), Integer.valueOf(numbered.group(1)),
                    SetReader.UNKNOWN, List.of(), Link.REPEAT);
        }
        // 이 말들은 모두 이, 위, 여로 시작한다.
        if (!original.isEmpty() && "이위여".indexOf(original.charAt(0)) >= 0) {
            Matcher above = REPEATED_ABOVE.matcher(Numerals.toDigits(original));
            if (above.matches()) {
                return new Repeated(Integer.parseInt(above.group(1)));
            }
        }
        Matcher same = NUMBERED_SAME.matcher(original);
        if (same.find()) {
            return readRecord(same.replaceFirst("$1"), notes);
        }
        LineContent linked = readLinked(original, notes);
        if (linked != null) {
            return linked;
        }
        Matcher plan = PLAN.matcher(original);
        if (plan.find()) {
            String done = original.substring(0, plan.start()).replaceAll("[\\s(\\[,·/-]+$", "");
            String rest = original.substring(done.length());
            if (!isRecord(done) || PLANNED_TAIL.matcher(rest).find()) {
                boolean title = KNOWN_EXERCISE.matcher(original).find() && !hasDigit(original);
                return new Excluded(LineKind.PLAN, ReasonCode.PLAN, title);
            }
            if (CHALLENGE_TAIL.matcher(rest.strip()).find()) {
                // 성공했는지 적지 않은 도전은 기록인지 계획인지 알 수 없다.
                return readEntry(done, done, false, notes);
            }
            notes.leaveOut(rest);
            return readRecord(done, notes);
        }
        String line = CHALLENGED.matcher(notes.remove(TableReader.SIDE_NOTE, original)).replaceAll("");
        boolean hadRest = REST_WORD.matcher(line).find();
        if (hadRest) {
            String active = notes.removeRest(line);
            if (!hasDigit(active)) {
                String name = cleanName(active.replaceAll("세트\\s*(?:간|사이)|휴식|쉬는\\s*시간|후$", " "));
                return isExercise(name) ? readText(name) : new Excluded(LineKind.REST, ReasonCode.REST);
            }
            if (REST_WORD.matcher(active).find() || isOnlyTimeAfterRest(line, active)) {
                return readEntry(active, active, false, notes);
            }
            line = NAME_EDGE.matcher(active).replaceAll("").strip();
        }
        if (TOTAL.matcher(line).find()) {
            return readTotal(line, notes);
        }
        if (PERSONAL_NOTE.matcher(line).find() && !isExercise(line) && !COUNTED.matcher(line).find() && !keepsRecord(line)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        String unmeasured = line;
        line = notes.removeMeasurements(Numerals.toDigits(line));
        line = readFields(line);
        Matcher field = FIELD_PREFIX.matcher(line);
        if (field.find() && !(field.group(3).isBlank() && SET_ORDINAL.matcher(line).find())) {
            String values = line.substring(field.end()).strip();
            String unit = field.group(2).isEmpty() ? unitOf(field.group(1)) : null;
            if (unit != null && BARE_LIST.matcher(values).matches()) {
                // 무게 40 50 60의 뜻은 적혀 있으므로 순서를 묻지 않는다. 다음 줄의 횟수와 잇는 것은 지원하지 않는다.
                return unreadableSet(unit.equals("@"));
            }
            line = unit != null && values.matches("\\d+(?:\\.\\d+)?") ? withUnit(values, unit) : values;
        }
        boolean measurementsOnly = !hasDigit(line) && hasDigit(unmeasured);
        if (measurementsOnly && !isExercise(line)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (!hasDigit(line)) {
            return readText(line);
        }
        LineContent several = readSeveral(line, notes);
        return several != null ? several : readEntry(original, line, true, notes);
    }

    /** {@code 동일 8회}, {@code 막세트 60kg 8회}처럼 앞 세트에 이어 적은 줄. 아니면 {@code null} */
    private static LineContent readLinked(String original, Annotation notes) {
        Matcher last = LAST_SET.matcher(original);
        boolean isLast = last.find();
        Matcher continued = CONTINUED.matcher(original);
        if (!isLast && !continued.find()) {
            return null;
        }
        LineContent content = readRecord(original.substring(isLast ? last.end() : continued.end()).strip(), notes);
        if (!(content instanceof Entry entry) || entry.name() != null) {
            return content;
        }
        // 마지막 세트만 8회는 세트를 더한 것이 아니라 앞에 적은 세트를 고친 것이고, 동일 3세트는 모두 몇 세트인지 알 수 없다.
        boolean unclear = isLast && last.group(1) != null
                || entry.reading() instanceof Reading.Heading heading && heading.declaredSets() != null;
        return unclear ? unreadableSet(entry.hasWeight()) : isLast ? entry.link(Link.LAST) : entry;
    }

    /** {@code 무게: 60 횟수: 10 세트: 3}을 {@code @60 10회 3세트}로 바꾼다. 단위를 함께 적었으면 이름만 뗀다. */
    private static String readFields(String line) {
        Matcher several = FIELD_PREFIX.matcher(line);
        if (several.find() && !several.group(2).isEmpty()) {
            // 무게/횟수/세트: 60kg / 10회 / 3세트의 세트는 바로 뒤의 60kg을 가리키지 않는다.
            return line;
        }
        return FIELD_VALUE.matcher(line).replaceAll(match -> {
            String before = line.substring(0, match.start());
            if (before.matches(".*\\d\\s+") && before.indexOf(':') < 0) {
                // 1 세트: 60kg의 세트는 앞의 1에 붙은 순번이다.
                return Matcher.quoteReplacement(match.group());
            }
            String unit = unitOf(match.group(1));
            boolean unitWritten = match.group(4) != null && match.group(3) == null;
            return Matcher.quoteReplacement(unitWritten ? match.group(2) : unit == null ? match.group() : withUnit(match.group(2), unit));
        });
    }

    private static String withUnit(String value, String unit) {
        return unit.equals("@") ? unit + value : value + unit;
    }

    /** @return 값의 이름으로 정해지는 단위. 중량은 kg인지 lb인지 적지 않았으므로 {@code @}로 표시한다. 시간과 거리는 {@code null} */
    private static String unitOf(String field) {
        String name = field.toLowerCase(Locale.ROOT);
        return name.matches("무게|중량|weight") ? "@" : name.matches("횟수|반복|reps?") ? "회" : name.matches("세트.*|sets?") ? "세트" : null;
    }

    private static boolean hasDigit(String text) {
        return text.chars().anyMatch(Character::isDigit);
    }

    static boolean isPlan(String text) {
        return PLAN.matcher(text).find();
    }

    /** 이름 전체나 일부가 종목으로 아는 말인지 */
    static boolean isExercise(String text) {
        return KNOWN_EXERCISE.matcher(text).find() || ExerciseNames.isKnown(text);
    }

    /** 처음 보는 이름이어도 앞 종목의 세트에 붙인 말일 수 없는, 따로 한 운동인지 */
    static boolean isActivity(String name) {
        return ACTIVITY.matcher(name).matches();
    }

    /** 뒤에 다른 말이 없었다면 세트로 읽었을 글인지 */
    private static boolean isRecord(String text) {
        return !text.isBlank() && readRecord(text) instanceof Entry entry
                && (entry.reading() instanceof Reading.Sets || entry.reading() instanceof Reading.Ambiguous);
    }

    /** 측정값을 떼어 내도 기록이 남는 줄인지. {@code 스텝밀 20분 칼로리 250}은 기록이고 {@code 수면 7시간}은 아니다 */
    private static boolean keepsRecord(String line) {
        String rest = new Annotation().removeMeasurements(line);
        return !rest.equals(line) && hasDigit(rest) && !PERSONAL_NOTE.matcher(rest).find();
    }

    /** {@code 플랭크 1분 쉬고 1분}은 뒤의 시간이 운동인지 휴식인지 알 수 없다. */
    private static boolean isOnlyTimeAfterRest(String line, String active) {
        boolean restFirst = line.matches("^\\s*\\d+\\s*(?:초|분).*") || line.matches(".*(?:휴식|쉬는|쉼|rest)\\s*(?:시간)?\\s*[:은]?\\s*\\d.*");
        return !restFirst && Token.split(active).stream().filter(Token::isNumber).allMatch(token -> token.label() == Label.SECONDS);
    }

    /** {@code 총 3세트 벤치프레스 60kg 10회}처럼 합계를 뜻하는 말로 시작해도 기록일 수 있다. */
    private static LineContent readTotal(String line, Annotation notes) {
        Total total = readTotal(line);
        if (total.value() == null) {
            LineContent content = readRecord(TOTAL.matcher(line).replaceFirst("").strip(), notes);
            if (content instanceof Entry entry && isRecord(entry)) {
                return entry.name() != null && isExercise(entry.name()) ? content : entry.hasWeight() ? unreadableSet(true) : total;
            }
        }
        return total;
    }

    private static boolean isRecord(Entry entry) {
        return entry.reading() instanceof Reading.Sets || entry.reading() instanceof Reading.Ambiguous;
    }

    /**
     * 한 줄에 적은 여러 종목을 읽는다.
     *
     * @return 모든 조각이 아는 종목의 세트로 읽히지 않으면 {@code null}
     */
    private static LineContent readSeveral(String line, Annotation notes) {
        Matcher rounds = ROUNDS.matcher(line);
        Matcher grouped = GROUPED_ROUNDS.matcher(line);
        boolean inBrackets = grouped.matches();
        boolean repeated = inBrackets || rounds.find();
        String[] parts = EXERCISE_SEPARATOR.split(inBrackets ? grouped.group(1) : repeated ? line.substring(0, rounds.start()) : line);
        if (parts.length < 2) {
            return null;
        }
        boolean setsOnlyAtEnd = COUNTED_SETS.matcher(parts[parts.length - 1]).find() && !COUNTED_SETS.matcher(parts[0]).find();
        if (setsOnlyAtEnd) {
            // 벤치 60kg 10회 + 푸시업 15회 3세트는 3세트가 마지막 종목의 것인지 전체의 것인지 알 수 없다.
            return null;
        }
        List<Entry> entries = new ArrayList<>();
        for (String part : parts) {
            if (!hasDigit(part) || !(readEntry(part, part, true, new Annotation()) instanceof Entry entry) || entry.name() == null
                    || !isExercise(entry.name()) || !(entry.reading() instanceof Reading.Sets sets)) {
                return null;
            }
            int times = repeated ? Integer.parseInt(inBrackets ? grouped.group(2) : rounds.group(1)) : 1;
            List<Reading.SetValue> values = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                values.addAll(sets.values());
            }
            if (values.isEmpty() || values.size() > SetReader.MAX_SETS_PER_LINE) {
                return null;
            }
            entry.leftOut().forEach(notes::leaveOut);
            entries.add(entry.reading(new Reading.Sets(List.copyOf(values))));
        }
        entries.set(0, entries.getFirst().leftOut(notes.leftOut()));
        return new Several(List.copyOf(entries));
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
        String text = NAME_PREFIX.matcher(WARMUP.matcher(line).replaceAll("").strip()).replaceFirst("");
        if (!isExercise(text)) {
            text = WARMUP.matcher(line).replaceAll("").strip();
        }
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
        if (WORKOUT_STYLE.matcher(name).matches()) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE, true);
        }
        Matcher side = SIDE_TITLE.matcher(name);
        if (side.matches()) {
            return new SideTitle(side.group(1) != null ? Link.LEFT : Link.RIGHT);
        }
        Link link = Link.NONE;
        Matcher before = SIDE_BEFORE_NAME.matcher(name);
        Matcher after = SIDE_AFTER_NAME.matcher(name);
        if (before.find() && isExercise(name.substring(before.end()))) {
            link = before.group(1) != null ? Link.LEFT : Link.RIGHT;
            name = name.substring(before.end());
        } else if (after.matches() && isExercise(after.group(1))) {
            link = after.group(2) != null || after.group(3) != null ? Link.LEFT : Link.RIGHT;
            name = after.group(1);
        }
        boolean known = isExercise(name);
        if (known && joinsExercises(name)) {
            return new Unreadable(LineKind.EXERCISE, ReasonCode.UNKNOWN_NOTATION, true);
        }
        boolean sentence = SENTENCE.matcher(text).find() || endsWithNoun(text) && !ExerciseNames.isKnown(name);
        if (known && sentence && !text.matches("^\\(.*\\)$")) {
            // 벤치프레스 많이 했음은 기록일 수 있어 알린다.
            return new Unreadable(LineKind.NOTE, ReasonCode.UNKNOWN_NOTATION, false);
        }
        if (SENTENCE.matcher(text).find() || !known && endsWithNoun(text) || name.codePoints().noneMatch(Character::isLetter)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        return new Text(name, known ? Role.KNOWN_EXERCISE : Role.MAYBE_EXERCISE, link);
    }

    /** {@code 벤치프레스 + 바벨로우}처럼 여러 종목을 이은 이름인지. 아래 세트가 어느 종목의 것인지 알 수 없다. */
    private static boolean joinsExercises(String name) {
        String[] parts = name.split("\\s*[+/&,]\\s*");
        return parts.length > 1 && Arrays.stream(parts).filter(LineReader::isExercise).count() > 1;
    }

    /** {@code 아픔}, {@code 힘들었음}처럼 받침 ㅁ으로 끝나는 문장인지. 햄과 암은 종목 이름에 쓴다. */
    private static boolean endsWithNoun(String text) {
        char last = text.charAt(text.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 16 && last != '햄' && last != '암';
    }

    /**
     * @param written  숫자를 빠뜨리지 않았는지 견줄 원래 글
     * @param readable 세트의 값으로 확정해도 되는 줄인지. 아니면 어느 종목의 줄인지만 본다
     */
    private static LineContent readEntry(String written, String line, boolean readable, Annotation notes) {
        boolean warmup = WARMUP.matcher(line).find();
        boolean tally = TALLY.matcher(line).find() && !OUTCOME_MARKS.matcher(line).find();
        String text = warmup ? WARMUP.matcher(line).replaceAll(" ") : line;
        text = ANGLE.matcher(text).replaceAll(match -> mask(match.group(1)) + match.group(2));
        text = Notation.unify(text.replaceFirst("^[\\s:.-]+(?=\\d)", ""), CARDIO_DISTANCE.matcher(text).find());
        Matcher ordinal = SET_ORDINAL.matcher(text);
        String setOrdinal = ordinal.find() ? ordinal.group() : "";
        text = ordinal.reset().replaceFirst("");
        text = notes.removeMachineStep(TRAILING_NOISE.matcher(text).replaceFirst(""));
        boolean emptyBar = Annotation.hasEmptyBar(text);
        boolean addedToBar = emptyBar && text.indexOf('+') >= 0;
        if (emptyBar) {
            text = notes.removeEmptyBar(text);
        }
        text = FAILED_MARK.matcher(text).replaceAll("$1 실패 ").strip();
        text = notes.remove(BOTH_SIDES, text);
        Link link = Link.NONE;
        Matcher before = SIDE_BEFORE_NAME.matcher(text);
        if (before.find()) {
            link = before.group(1) != null ? Link.LEFT : Link.RIGHT;
            notes.leaveOut(before.group());
            text = text.substring(before.end());
        }
        Matcher side = ONE_SIDE.matcher(text);
        if (link == Link.NONE && side.find() && !hasDigit(text.substring(0, side.start())) && !ONE_SIDE.matcher(text.substring(side.end())).find()) {
            link = side.group(1) != null || side.group(2) != null ? Link.LEFT : Link.RIGHT;
            notes.leaveOut(side.group());
            text = (text.substring(0, side.start()) + " " + text.substring(side.end())).strip();
        }
        text = nameFirst(text);

        Matcher start = VALUES_START.matcher(text);
        if (!start.find()) {
            // 각도나 좌석 번호만 있는 줄은 종목 이름으로 볼 수 있다.
            String name = cleanName(text);
            return name.isEmpty() ? new Excluded(LineKind.NOTE, ReasonCode.NOTE) : readText(name);
        }
        String prefix = text.substring(0, start.start());
        String name = NAME_SUFFIX.matcher(notes.removeSide(cleanName(prefix))).replaceFirst("");
        String unprefixed = NAME_PREFIX.matcher(name).replaceFirst("");
        name = isExercise(unprefixed) ? unprefixed : name;
        int bracket = openBracket(prefix, text);
        // (10kg 12회 + 8kg 10회) 3세트처럼 값을 묶은 괄호는 값에 넣는다.
        Matcher opening = OPENING_BRACKET.matcher(prefix);
        String values = leaveOutAngles(notes.removeNotes(text.substring(opening.find() ? opening.start() : start.start())), notes);
        List<Token> tokens = Token.split(values);
        if (!readable || NEGATIVE_MARK.matcher(name).find() || bracket >= 0 || tally || addedToBar || NEGATIVE.matcher(line).find()) {
            return unreadable(bracket >= 0 ? cleanName(prefix.substring(0, bracket)) : name, tokens);
        }
        Reading reading = readValues(values, tokens, name);

        boolean measured = tokens.stream().anyMatch(Token::isLabelled);
        long numbers = tokens.stream().filter(Token::isNumber).count();
        if (!measured && reading instanceof Reading.Unreadable && SENTENCE.matcher(line).find() && numbers < 2
                && !name.isEmpty() && !isExercise(name)) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (SET_PREFIX.matcher(name).matches()) {
            name = "";
        }
        boolean onlyTime = tokens.stream().allMatch(token -> token.label() == Label.SECONDS);
        if (name.isEmpty() && warmup && onlyTime && !WARMUP_NOTE.matcher(line).find()) {
            name = "워밍업";
        }
        boolean bodyPart = BODY_PART.matcher(name).matches() && !name.contains("유산소");
        if (WORKOUT_STYLE.matcher(name).matches()) {
            return new Unreadable(LineKind.SET, ReasonCode.UNKNOWN_NOTATION, true);
        }
        if (onlyTime && (bodyPart || DAILY_LIFE.matcher(name).matches() || WHOLE_WORKOUT.matcher(name).matches())) {
            return new Excluded(LineKind.NOTE, ReasonCode.NOTE);
        }
        if (bodyPart) {
            // 가슴 60kg 10회는 어느 종목인지 알 수 없다.
            return new Unreadable(LineKind.SET, ReasonCode.NO_EXERCISE, true);
        }
        boolean unmatched = name.chars().filter(c -> c == '(').count() != name.chars().filter(c -> c == ')').count();
        if (unmatched || SENTENCE.matcher(name).find() || joinsExercises(name)
                || !NumberCheck.accountsForAll(written, List.of(name, values, setOrdinal), notes.leftOut())) {
            return unreadable(name, tokens);
        }

        Set<Unit> units = EnumSet.noneOf(Unit.class);
        tokens.stream().map(token -> token.label().unit()).filter(unit -> unit != null).forEach(units::add);
        boolean hasWeight = !units.isEmpty() || reading instanceof Reading.Ambiguous ambiguous
                && ambiguous.type() == QuestionType.NUMBER_ORDER || hasWrittenWeight(reading);
        boolean counted = tokens.size() > 1 && tokens.getFirst().label() == Label.SETS
                && tokens.getFirst().number().compareTo(BigDecimal.valueOf(SetReader.MAX_SETS_PER_LINE)) <= 0;
        Integer setNumber = counted ? tokens.getFirst().number().intValue() : null;
        Reading unnumbered = counted ? SetReader.read(tokens.subList(1, tokens.size())) : null;
        boolean nameUnsure = !name.isEmpty() && !measured && reading instanceof Reading.Unreadable && !isExercise(name);
        return new Entry(name.isEmpty() ? null : name, nameUnsure, reading, warmup, hasWeight, units, setNumber, unnumbered,
                notes.leftOut(), link);
    }

    /** {@code 60kg 10회 벤치프레스}처럼 값 뒤에 종목을 적었으면 이름을 앞으로 옮긴다. 아는 이름과 꼭 같을 때만 옮긴다. */
    private static String nameFirst(String text) {
        if (text.isEmpty() || !Character.isDigit(text.charAt(0)) || !Annotation.hasLetter(text)) {
            return text;
        }
        Matcher known = KNOWN_EXERCISE.matcher(text);
        if (!known.find()) {
            return text;
        }
        Matcher value = VALUE_WITH_UNIT.matcher(text);
        int from = 0;
        while (value.find() && value.end() <= known.start()) {
            from = value.end();
        }
        int to = known.end();
        while (to < text.length() && !Character.isDigit(text.charAt(to))) {
            to++;
        }
        String name = cleanName(text.substring(from, to));
        return from == 0 || !ExerciseNames.isKnown(name) ? text : name + " " + text.substring(0, from) + " " + text.substring(to);
    }

    private static String leaveOutAngles(String values, Annotation notes) {
        Matcher angle = MASKED_ANGLE.matcher(values);
        while (angle.find()) {
            notes.leaveOut(unmask(angle.group()));
        }
        return angle.reset().replaceAll(" ");
    }

    /** 좌우를 따로 적었거나 {@code 1:30}처럼 읽는 방법이 둘이면 각각 읽어서 묻는다. */
    private static Reading readValues(String values, List<Token> tokens, String name) {
        Matcher sides = SIDES.matcher(values);
        if (sides.find()) {
            String left = sides.group(1) != null ? sides.group(1) : sides.group(3);
            String right = sides.group(2) != null ? sides.group(2) : sides.group(4);
            Reading first = readInstead(values, sides, left + "회");
            if (left.equals(right)) {
                return first;
            }
            Map<Choice, Reading> options = new LinkedHashMap<>();
            options.put(new Choice("LEFT", "왼쪽 횟수로 기록 (" + left + "회)"), first);
            options.put(new Choice("RIGHT", "오른쪽 횟수로 기록 (" + right + "회)"), readInstead(values, sides, right + "회"));
            return new Reading.Ambiguous(QuestionType.NUMBER_ORDER, "왼쪽 " + left + ", 오른쪽 " + right, Scope.LINE, null, options);
        }
        Matcher twoSides = TWO_SIDES.matcher(values);
        if (twoSides.matches() && (twoSides.group(2) == null) != (twoSides.group(4) == null)) {
            return readTwoSides(twoSides);
        }
        Matcher last = LAST_OF_SETS.matcher(values);
        if (last.matches()) {
            return readLastOfSets(last);
        }
        Matcher marks = OUTCOME_MARKS.matcher(values);
        if (marks.find()) {
            String written = marks.group(2).toLowerCase(Locale.ROOT).replaceAll("[○✅✔✓☑]", "o").replaceAll("[×✕✖❌]", "x").replaceAll("\\s", "");
            if (written.indexOf('o') < 0 || written.indexOf('x') < 0) {
                return SetReader.UNKNOWN;
            }
            StringBuilder sets = new StringBuilder();
            written.chars().forEach(mark -> sets.append(marks.group(1)).append(mark == 'o' ? "회 성공 " : "회 실패 "));
            return readInstead(values, marks, sets.toString());
        }
        Matcher time = COLON_TIME.matcher(values);
        if (time.find()) {
            if (time.group(3) != null) {
                return readInstead(values, time, "%s시간 %s분 %s초".formatted(time.group(1), time.group(2), time.group(3)));
            }
            String seconds = time.group(2).equals("00") ? "" : time.group(2) + "초";
            Reading minutes = readInstead(values, time, time.group(1) + "분 " + seconds);
            BodyPart part = ExerciseNames.bodyPart(name);
            if (Integer.parseInt(time.group(1)) >= 5 || part != null && part != BodyPart.CARDIO) {
                return minutes;
            }
            Map<Choice, Reading> options = new LinkedHashMap<>();
            options.put(new Choice("MINUTES_SECONDS", "분:초"), minutes);
            options.put(new Choice("HOURS_MINUTES", "시간:분"), readInstead(values, time, time.group(1) + "시간 " + (seconds.isEmpty() ? "" : time.group(2) + "분")));
            return new Reading.Ambiguous(QuestionType.TIME_FORMAT, time.group(), Scope.EXERCISE, "N:N", options);
        }
        if (BODYWEIGHT_EXERCISE.matcher(name).find() && !LOADED.matcher(name).find()) {
            Reading reading = SetReader.askRepsOrWeight(tokens);
            if (reading != null) {
                return reading;
            }
        }
        return SetReader.read(tokens);
    }

    private static Reading readTwoSides(Matcher sides) {
        Reading first = SetReader.read(Token.split(sides.group(1) + " " + sides.group(3)));
        Reading second = SetReader.read(Token.split(sides.group(1) + " " + sides.group(5)));
        if (!(first instanceof Reading.Sets a) || !(second instanceof Reading.Sets b) || a.values().size() != b.values().size()) {
            return SetReader.UNKNOWN;
        }
        if (a.equals(b)) {
            return a;
        }
        boolean leftFirst = sides.group(2) != null;
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(SideLines.CHOICES.getFirst(), leftFirst ? a : b);
        options.put(SideLines.CHOICES.getLast(), leftFirst ? b : a);
        return new Reading.Ambiguous(QuestionType.NUMBER_ORDER, SideLines.SAMPLE, Scope.LINE, null, options);
    }

    /** 괄호 안에 적은 마지막 세트는 앞의 세트에 들어 있고, 이어 적었으면 한 세트를 더 한 것일 수도 있어 묻는다. */
    private static Reading readLastOfSets(Matcher matcher) {
        if (!(SetReader.read(Token.split(matcher.group(1))) instanceof Reading.Sets sets) || sets.values().size() < 2
                || !(SetReader.read(Token.split(matcher.group(3))) instanceof Reading.Sets last) || last.values().size() >= sets.values().size()) {
            return SetReader.UNKNOWN;
        }
        Reading.SetValue before = sets.values().getLast();
        if (last.values().stream().anyMatch(written -> (written.reps() == null) != (before.reps() == null))) {
            return SetReader.UNKNOWN;
        }
        List<Reading.SetValue> written = last.values().stream().map(value -> value.inheriting(before.weight())).toList();
        List<Reading.SetValue> added = new ArrayList<>(sets.values());
        added.addAll(written);
        List<Reading.SetValue> included = new ArrayList<>(sets.values().subList(0, sets.values().size() - written.size()));
        included.addAll(written);
        if (matcher.group(2).equals("(")) {
            return new Reading.Sets(List.copyOf(included));
        }
        List<Choice> choices = ExerciseGroup.lastSetChoices(sets.values().size(), written.size());
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(choices.getFirst(), new Reading.Sets(List.copyOf(included)));
        options.put(choices.getLast(), new Reading.Sets(List.copyOf(added)));
        return new Reading.Ambiguous(QuestionType.LAST_SET, "마지막 " + matcher.group(3).strip(), Scope.LINE, null, options);
    }

    /** 다시 읽을 곳이 더 있으면 확정하지 않는다. */
    private static Reading readInstead(String values, Matcher matcher, String replacement) {
        return SetReader.read(Token.split(values.substring(0, matcher.start()) + " " + replacement + " " + values.substring(matcher.end())));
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
        boolean exercise = isExercise(name)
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

    static String cleanName(String text) {
        String name = EMPTY_BRACKETS.matcher(text.replaceAll("[✔✓✅☑]", " ")).replaceAll(" ");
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
}
