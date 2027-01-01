package com.fitbridge.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 종목 사전의 부위 */
class ExerciseNamesTest {

    @ParameterizedTest
    @CsvSource({"벤치프레스,CHEST", "벤 치,CHEST", "데드리프트,BACK", "루마니안 데드리프트,LEGS", "OHP,SHOULDERS",
            "바벨컬,ARMS", "플랭크,CORE", "러닝,CARDIO"})
    @DisplayName("표준 이름과 다른 이름 모두 주로 쓰는 부위를 찾는다")
    void findsBodyPart(String name, BodyPart expected) {
        assertThat(ExerciseNames.bodyPart(name)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            CHEST | 벤치 프레스, 벤치프레스, 벤프, 바벨벤치, 스미스 벤치프레스, 스미스머신 벤치프레스, 머신 벤치프레스, 인클라인 프레스, 인클벤치, 인클 덤벨프레스, 인클라인 덤벨 프레스
            CHEST | 인클라인 스미스 프레스, 인클라인 머신 프레스, 인클라인 체스트프레스, 디클라인 프레스, 해머 스트렝스 체스트프레스, 체스트 플라이, 체스트플라이, 머신 플라이, 플라이 머신
            CHEST | 케이블 플라이, 케이블플라이, 로우 케이블 플라이, 인클라인 덤벨 플라이, 버터플라이, 덤벨 풀오버, 중량 딥스, 어시스트 딥스, 니 푸쉬업, 와이드 푸쉬업, 벤치프레스(바벨)
            CHEST | 벤치프레스 (바벨), 덤벨 벤치 프레스, Bench Press (Barbell), Incline Bench Press (Dumbbell), Chest Fly, Cable Fly
            CHEST | DB Bench, 해머 체스트 프레스, 덤벨 인클라인 프레스, 스미스 인클라인 벤치, 플랫 머신 프레스, 케이블 체스트 프레스, 펙 덱 플라이, 스탠딩 케이블 플라이, 다이아몬드 푸시업
            CHEST | 인클라인 푸쉬업, 디클라인 덤벨 프레스, 스포토 벤치프레스, 포즈 벤치프레스, 체스트 딥스, 시티드 체스트 프레스, 인클라인 케이블 플라이, 바벨 플랫 벤치
            BACK | 랫풀다운, 랫 풀다운, 렛풀, 랫풀, 와이드 랫풀다운, 언더그립 랫풀다운, 클로즈그립 랫풀다운, 암풀다운, 스트레이트 암 풀다운, 케이블 로우, 케이블로우, 롱풀, 롱풀로우, 머신 로우
            BACK | 시티드로우 머신, 하이로우, 하이 로우, 로우로우, 티바 로우, 체스트 서포티드 로우, 원암 로우, 원암 케이블 로우, 원암덤벨로우, 인버티드 로우, 어시스트 풀업, 중량 풀업, 중량풀업
            BACK | 풀업 머신, 턱걸이 밴드, 백익스텐션, 백 익스텐션, 하이퍼 익스텐션, 하이퍼익스텐션, 굿모닝, 랙풀, 벤트오버로우, 벤트오버 로우, Lat Pulldown (Cable)
            BACK | Seated Row (Machine), Pull Up (Assisted), 데드리프트(컨벤), 바벨 데드리프트, 와이드그립 풀업, 뉴트럴그립 랫풀다운, 원암 랫풀다운, 비하인드 랫풀다운
            BACK | 티바로우 머신, 덤벨 벤트오버로우, 바벨 펜들레이 로우, 시티드 머신 로우, 와이드 케이블 로우, 데피싯 데드리프트, 트랩바 데드리프트, 밴드 풀업, 네거티브 풀업, 바벨 슈러그
            BACK | 인클라인 덤벨 로우
            LEGS | 스쿼트, 스쾃, 백스쾃, 바벨스쿼트, 프론트 스쾃, 스미스 스쿼트, 스미스머신 스쿼트, 브이스쿼트, V스쿼트, 브이 스쿼트, 점프 스쿼트, 맨몸 스쿼트, 에어 스쿼트, 덤벨 스쿼트
            LEGS | 와이드 스쿼트, 레그 프레스, 파워 레그프레스, 레그익스텐션, 레그 컬, 라잉 레그컬, 시티드 레그컬, 덤벨 런지, 바벨 런지, 스미스 런지, 리버스 런지, 스플릿 스쿼트, 스텝업
            LEGS | 힙 쓰러스트 머신, 힙어덕션, 힙 어덕션, 힙어브덕션, 이너타이, 아웃타이, 아우터타이, 글루트 브릿지, 힙 브릿지, 덩키킥, 카프 레이즈, 스탠딩 카프레이즈, 시티드 카프레이즈
            LEGS | 루마니안데드, 루데, 덤벨 루마니안 데드리프트, 덤벨 RDL, 스티프 데드, 케틀벨 스윙, 불가리안, Squat (Barbell), Leg Press
            LEGS | Leg Extension (Machine), 펜듈럼 스쿼트, 박스 스쿼트, 포즈 스쿼트, 시시 스쿼트, 원레그 레그프레스, 싱글 레그 익스텐션, 런지 워크, 덤벨 스텝업, 바벨 힙쓰러스트
            LEGS | 케이블 힙 어브덕션, 동키 카프레이즈, 레그프레스 카프레이즈, 노르딕 컬, 노르딕 햄스트링, 싱글 레그 데드리프트
            SHOULDERS | 숄더프레스, 숄더 프레스, 덤숄프, 숄프, 머신 숄더프레스, 스미스 숄더프레스, 바벨 오버헤드프레스, 오버헤드 프레스, 밀프, 아놀드프레스, 아놀드 프레스, 비하인드 넥 프레스
            SHOULDERS | 사레레, 사이드 레이즈, 사이드 래터럴 레이즈, 사이드레터럴레이즈, 케이블 사이드 레터럴 레이즈, 케이블 사레레, 머신 사이드 레터럴 레이즈, 래터럴 레이즈, 프론트레이즈
            SHOULDERS | 벤트오버 레터럴 레이즈, 벤오레, 리어 델트 플라이, 리어델트 플라이, 리버스 펙덱, 리버스 펙덱 플라이, 리버스 플라이, 페이스 풀, 업라이트 로우, 업라이트로우, 푸시프레스
            SHOULDERS | Lateral Raise (Dumbbell), Shoulder Press (Dumbbell), 시티드 덤벨 숄더프레스, 바벨 프론트 레이즈, 케이블 프론트 레이즈
            SHOULDERS | 덤벨 리어 레터럴 레이즈, 케이블 페이스풀, 바이킹 프레스, 랜드마인 프레스, 바벨 업라이트 로우, 케이블 리버스 플라이, 덤벨 아놀드 프레스
            ARMS | 이두컬, 이두 컬, 덤벨 이두컬, 바벨컬, 이지바 컬, 이지바컬, EZ바 컬, 케이블 컬, 케이블컬, 프리처컬, 프리쳐 컬, 컨센트레이션 컬, 인클라인 덤벨 컬, 해머컬, 로프 해머컬
            ARMS | 푸시다운, 푸쉬다운, 케이블 푸쉬다운, 로프 푸시다운, 로프 푸쉬다운, 트라이셉스 푸쉬다운, 삼두 푸쉬다운, 프레스다운, 트라이셉스 익스텐션, 오버헤드 익스텐션, 오버헤드 트라이셉스 익스텐션
            ARMS | 라잉 익스텐션, 덤벨 킥백, 트라이셉스 킥백, 벤치 딥스, 클로즈그립 벤치, 리스트컬, 리버스 컬, Bicep Curl, Triceps Pushdown, 바벨 이두컬, 스파이더 컬
            ARMS | 머신 프리처컬, 케이블 해머컬, 덤벨 트라이셉스 익스텐션, 케이블 오버헤드 익스텐션, 원암 케이블 푸시다운, 바벨 리스트 컬, JM 프레스, 다이아 푸시다운, 클로즈그립 벤치프레스
            CORE | 플랭크, 사이드 플랭크, 크런치, 케이블 크런치, 바이시클 크런치, 리버스 크런치, 싯업, 레그레이즈, 레그 레이즈, 행잉 레그 레이즈, 행잉레그레이즈, 행잉 니레이즈, 니레이즈
            CORE | 러시안 트위스트, AB슬라이드, 앱 슬라이드, 앱롤러, 롤아웃, 마운틴 클라이머, 데드버그, 버드독, 브이업, V업, 우드찹, 할로우 바디 홀드, 디클라인 싯업, 웨이티드 크런치
            CORE | 케이블 우드찹, 중량 플랭크, 토즈 투 바, 드래곤 플래그
            CARDIO | 러닝머신, 런닝머신, 트레드밀, 걷기, 워킹, 인터벌, 인터벌 러닝, 사이클, 싸이클, 실내자전거, 자전거, 스피닝, 천국의계단, 천국의 계단, 스텝밀, 스텝퍼, 마이마운틴, 일립티컬
            CARDIO | 로잉머신, 로잉, 줄넘기, 버피, 버피테스트, 수영, 조깅, 등산, Running, Treadmill, Cycling, 야외 러닝, 인클라인 걷기, 로잉 머신, 에어 바이크
            CARDIO | 어썰트 바이크, 스텝 머신, 계단 오르기
            """)
    @DisplayName("부위를 적지 않아도 종목 이름으로 부위를 안다")
    void findsBodyPartOfCommonNames(BodyPart expected, String names) {
        assertThat(names.split(",\\s*")).allSatisfy(name -> assertThat(ExerciseNames.bodyPart(name)).as(name).isEqualTo(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "로우", "컬", "프레스", "익스텐션", "레이즈", "머신", "케이블", "킥백", "스트레칭", "폼롤러", "요가", "필라테스", "마사지", "오늘", "점심", "축구",
            "상담", "프레스 머신", "덤벨", "바벨", "밴드", "푸시", "케이블 킥백", "사이드 밴드"})
    @DisplayName("이름만으로 부위가 확실하지 않으면 짐작하지 않는다")
    void doesNotGuess(String name) {
        assertThat(ExerciseNames.bodyPart(name)).isNull();
    }

    @Test
    @DisplayName("이름이 비슷해도 표준 이름이 아니면 다른 종목과 합치지 않는다")
    void doesNotMergeVariations() {
        assertThat(ExerciseNames.bodyPart("포즈 스쿼트")).isEqualTo(BodyPart.LEGS);
        assertThat(ExerciseNames.standardName("포즈 스쿼트")).isNull();
        assertThat(ExerciseNames.standardName("스쾃")).isEqualTo("스쿼트");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(textBlock = """
            벤치프레스 ✅, 벤치프레스
            벤치프레스(바벨), 벤치프레스
            벤치프레스 [메인], 벤치프레스
            가슴 - 벤치프레스, 벤치프레스
            가슴 벤치프레스, 벤치프레스
            가슴: 벤치, 벤치프레스
            덤벨 벤치프레스(플랫), 덤벨프레스
            벤치프레스 (인클라인), 인클라인 벤치프레스
            숄더프레스(덤벨), 덤벨 숄더프레스
            하체 레그프레스, 레그프레스
            힙쓰, 힙쓰러스트
            """)
    @DisplayName("기호와 괄호, 앞에 적은 부위만 다른 이름은 같은 종목으로 합친다")
    void mergesDecoratedNames(String name, String standard) {
        assertThat(ExerciseNames.standardName(name)).isEqualTo(standard);
        assertThat(ExerciseNames.bodyPart(name)).isEqualTo(ExerciseNames.bodyPart(standard)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"벤치프레스(클로즈그립)", "벤치프레스 (포즈)", "벤치프레스(친구 거)", "스쿼트(프론트)x", "인클라인", "레풀", "삼두 딥스"})
    @DisplayName("괄호나 앞의 말이 종목을 바꿀 수 있으면 합치지 않는다")
    void keepsMeaningfulWords(String name) {
        assertThat(ExerciseNames.standardName(name)).isNull();
    }

    @Test
    @DisplayName("저장한 별칭은 기호를 붙인 이름에도 적용한다")
    void appliesAliasToDecoratedName() {
        assertThat(ExerciseNames.standardName("특수기구 [메인]", Map.of("특수기구", "체스트프레스"))).isEqualTo("체스트프레스");
    }

    @Test
    @DisplayName("종목 위에 적은 부위 제목은 종목의 부위로 확정하지 않고 참고로 돌려준다")
    void returnsTitlePart() {
        ParsedMemo result = new WorkoutMemoParser().parse(
                new Memo("memo-1", "2026-12-21 가슴\n특수기구 60kg 10회\n등/어깨\n만능머신 20kg 10회"), LocalDate.of(2026, 12, 29), Map.of());

        assertThat(result.sessions().getFirst().exercises()).extracting(Exercise::titlePart).containsExactly(BodyPart.CHEST, null);
    }
}
