<div align="center">

# FitBridge BE

**휴대폰 메모장에 적은 운동 기록을 읽어, 애매한 표기만 확인받고 주간 통계로 바꾸는 API 서버입니다.**

[![CI](https://github.com/yongseong123/FitBridge_BE/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/yongseong123/FitBridge_BE/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-0d1f1a?logo=openjdk)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-0d1f1a?logo=springboot)
![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-0d1f1a?logo=mysql)
![Testcontainers](https://img.shields.io/badge/Testcontainers-0d1f1a?logo=testcontainers)

[아키텍처](#아키텍처) · [파서](#파서) · [저장](#저장과-비교) · [API](#api) · [빌드와 테스트](#빌드와-테스트) · [프론트엔드 저장소](https://github.com/yongseong123/FitBridge_FE)

</div>

> **현재 상태: B단계(첫 사용자용 버전) 배포까지 개발 완료.** 메모 해석, 로그인, 저장과 비교, 가져오기 취소, 개인 규칙, 주간·월간 통계, CSV, 계정 삭제가 되고 [화면](https://github.com/yongseong123/FitBridge_FE#화면)과 연결했습니다. 배포한 서버에서 Google 로그인, 저장, 주간 통계를 PC와 휴대폰(갤럭시, 아이폰)으로 확인했습니다. DB 백업을 빈 DB에 복구해 기록이 같은 것도 확인했습니다. 그 뒤로 사람들이 메모를 적는 여러 방법을 읽도록 파서를 넓혔고(해석 규칙 0.4.0), 저장한 기록을 화면에서 직접 고치고 지울 수 있게 했습니다. 부하 테스트와 브라우저 테스트가 남았습니다.

## 한눈에 보기

사람마다 다르게 적는 메모를 규칙으로 읽습니다. AI에 맡기지 않으므로 같은 메모와 같은 답이면 결과도 언제나 같습니다.

```text
2026-12-21 가슴              →  2026년 12월 21일
벤치프레스                   →  종목: 벤치프레스
60kg × 8회 × 2세트           →  60kg 8회, 60kg 8회
70kg 1회 실패                →  실패한 시도. 볼륨에 넣지 않음
스쿼트 80kg 5회 RPE 8        →  80kg 5회. RPE 8은 저장하지 않는다고 알림
러닝 5km 30분                →  5km를 30분에
다음주 72.5kg 도전           →  제외: 앞으로의 계획
풀업 7/6/5                   →  질문: 세트별 횟수인가요, 세트별 중량인가요?
```

### 핵심 원칙

- **추측해서 확정하지 않는다.** `60 10 3`처럼 순서나 단위가 모호하면 이유와 후보를 돌려주고 사용자에게 확인받습니다.
- **조용히 빠뜨리지 않는다.** 해석하지 못한 줄은 줄 번호, 이유와 함께 반환하고, 줄에서 떼어 낸 말(`RPE 8`, `(힘들었음)`)도 따로 알립니다. 줄에 적힌 숫자 중 어디에도 쓰지 않은 것이 있으면 그 줄을 확정하지 않습니다.
- **같은 메모를 다시 보내도 기록이 늘지 않는다.** 요청 재전송과 내용 중복을 따로 처리합니다.
- **해석 규칙은 한 곳에만 둔다.** 기준 구현은 이 저장소의 `parser` 모듈이며, 프론트엔드에서 따로 해석하지 않습니다.
- **메모 원문을 남기지 않는다.** 기본 설정에서 원문을 영구 저장하거나 요청 로그에 기록하지 않습니다.

## 아키텍처

모듈은 둘입니다. `parser`는 메모를 기록으로 바꾸는 순수 Java 모듈이고, `api`는 HTTP, 로그인, 저장을 맡습니다. `api`가 `parser`를 사용하며 반대 방향의 의존은 두지 않습니다. 그래서 해석 규칙은 서버나 DB 없이 빠르게 테스트할 수 있습니다.

```mermaid
flowchart TB
  web["화면 (FitBridge_FE)"] -->|"/api/v1 요청, JWT 확인"| api

  subgraph api["api 모듈 · Spring Boot"]
    imports["imports<br/>미리보기, 저장, 직접 고치기, 취소"]
    reports["reports<br/>주간·월간 통계"]
    workouts["workouts<br/>기록 읽기·쓰기, CSV"]
    rules["rules<br/>개인 규칙, 별칭"]
    account["account<br/>로그인, 계정"]
    imports --> rules
    imports --> workouts
    reports --> workouts
  end

  subgraph parser["parser 모듈 · 순수 Java"]
    memo["WorkoutMemoParser<br/>메모 → 기록과 질문"]
    summary["WorkoutSummary<br/>합계 계산"]
  end

  imports --> memo
  reports --> summary
  account <-->|OAuth2| google[Google]
  workouts --> db[(MySQL)]
  rules --> db
  account --> db
```

통계는 저장 전 미리보기와 저장 후 조회가 같은 계산 코드(`WorkoutSummary`)를 쓰므로 두 값이 어긋나지 않습니다. 부위는 메모에 적지 않아도 종목 이름으로 찾아 주로 쓰는 부위 하나로 셉니다. 사용자가 정한 부위, 종목 사전, `~벤치프레스`나 `~스쿼트`처럼 부위가 분명한 동작 이름의 순서로 봅니다. 그래도 모르는 종목은 짐작하지 않고 따로 모아 알리며, 사용자가 부위를 정할 수 있습니다.

### 메모가 기록이 되기까지

```mermaid
sequenceDiagram
  participant web as 화면
  participant api as imports
  participant parser as parser
  participant db as MySQL

  rect rgba(143, 211, 180, 0.15)
    Note over web,db: 미리보기. 저장하지 않는다
    web->>api: POST /imports/preview (메모, 지금까지의 답)
    api->>db: 로그인했으면 개인 규칙 읽기
    api->>parser: 해석
    parser-->>api: 기록, 줄별 판정, 질문
    api->>db: 같은 날짜의 저장된 기록 읽기
    api-->>web: 결과, 질문, 주간 합계, 저장된 기록과 비교
  end

  rect rgba(255, 163, 105, 0.15)
    Note over web,db: 저장
    web->>api: POST /imports/commit (메모, 답, 고른 날짜, 요청 번호)
    api->>parser: 다시 해석
    api->>db: 트랜잭션 시작, 사용자 줄 잠금
    api->>db: 미리보기 뒤에 기록이 바뀌었는지 확인
    api->>db: 기록과 이전 내용을 묶어서 저장
    api-->>web: 201 저장한 결과
  end
```

서버는 미리보기 결과를 보관하지 않습니다. 저장할 때 메모와 답을 다시 받아 처음부터 해석하므로, 화면이 고친 값이 그대로 저장되는 일이 없습니다.

### 로그인

```mermaid
sequenceDiagram
  participant web as 브라우저
  participant api as API
  participant google as Google

  web->>api: GET /auth/login/google
  api-->>google: 로그인 화면으로 이동
  google-->>api: 확인된 사용자
  api-->>web: 갱신 토큰 (HttpOnly 쿠키, 30일)
  web->>api: POST /auth/refresh
  api-->>web: 접근 토큰 (JWT, 15분)
  web->>api: Authorization 헤더로 요청
```

- 갱신 토큰의 원문은 쿠키로만 보내고 DB에는 SHA-256 해시만 둡니다. 서버가 다시 시작돼도 로그인이 풀리지 않습니다.
- 토큰을 주소에 넣지 않습니다. Google에서 받은 토큰은 저장하지 않고, 사용자 구분값과 표시 이름만 보관합니다.
- 계정을 지우면 모든 기록이 함께 지워지고, 만료되지 않은 접근 토큰도 바로 거절합니다.

## 파서

한 줄만 보고 알 수 있는 것과 앞뒤를 봐야 아는 것을 나눠서 읽습니다. 각 단계는 모르면 넘겨짚지 않고 이유를 남깁니다.

```mermaid
flowchart TB
  input["메모 원문"] --> line

  subgraph line["1. 한 줄씩 읽기 · LineReader"]
    normalize["표기 통일<br/>전각 문자, ㎏, 줄표, 표, 목록 번호"] --> kind{"줄의 종류"}
    kind -->|"숫자가 있는 줄"| notes["기록하지 않는 말 떼기<br/>Annotation"]
    notes --> token["조각으로 나누기<br/>Token"]
    token --> sets["세트로 읽기<br/>SetReader, SetSplitter"]
    sets --> check["쓰지 않은 숫자가 없는지 확인<br/>NumberCheck"]
    kind --> others["날짜 · 글 · 합계<br/>계획 · 휴식 · 메모"]
  end

  subgraph group["2. 앞뒤를 보고 묶기 · MemoReader"]
    date["날짜로 나누기<br/>DateSplitter"] --> exercise["종목으로 나누기<br/>ExerciseGroup"]
    exercise --> fill["중량과 단위 이어받기<br/>적힌 세트 수와 비교"]
    fill --> sameday["같은 날짜가 두 번인지 확인"]
  end

  line --> group
  fill <-->|"모호하면 묻고, 답이 있으면 적용"| questions["Questions<br/>이번 답 → 개인 규칙"]
  sameday <--> questions
  group --> output["ParsedMemo<br/>기록 · 줄별 판정 · 질문"]
```

| 단계 | 하는 일 | 코드 |
|---|---|---|
| 표기 통일 | 해석용 사본에서만 바꿉니다. 원문은 그대로 돌려줍니다. 표는 머리글에 적힌 뜻대로 풀고, `1.`, `2.`로 이어지는 목록 번호는 뗍니다 | `LineReader.normalize`, `TableReader`, `ListNumbers`, `Numerals`, `Notation` |
| 줄의 종류 | 날짜, 세트, 글, 합계, 제외할 줄, 읽지 못한 줄로 나눕니다 | `LineReader`, `DateReader`, `LineContent` |
| 떼어 낸 말 | 휴식, 시각, RPE, 템포, 칼로리, 느낌처럼 기록하지 않는 말을 떼어 따로 모읍니다. `보조`, `못 함`처럼 기록의 뜻을 바꾸는 말은 떼지 않습니다 | `Annotation` |
| 세트 읽기 | 숫자와 단위를 조각으로 나누고 세트, 제목, 모호함, 읽지 못함 중 하나로 답합니다. 기호로 나열한 세트는 하나씩 나눠 읽습니다 | `Token`, `Segment`, `SetReader`, `SetSplitter`, `Reading` |
| 누락 확인 | 줄에 적힌 숫자가 모두 기록이나 떼어 낸 말에 들어갔는지 확인합니다. 하나라도 남으면 읽지 못한 줄로 알립니다 | `NumberCheck` |
| 날짜로 나누기 | 날짜 줄마다 구역을 만듭니다. 연도가 없으면 묻고, 다음 날짜부터는 가장 가까운 해로 봅니다 | `DateSplitter`, `Section` |
| 종목으로 나누기 | 세트가 바로 이어지는 글을 종목 이름으로 봅니다. 종목을 알 수 없는 세트는 앞 종목에 넣지 않고, 다른 종목 아래에 처음 보는 이름이 나오면 묻습니다 | `ExerciseSplitter`, `ExerciseGroup`, `SideLines` |
| 질문 | 형태가 같은 표기를 한 질문으로 모으고 답을 적용합니다 | `Questions`, `NotationRules` |
| 이름과 합계 | 표준 이름과 부위를 붙이고 월요일부터 7일씩 합산합니다 | `ExerciseNames`, `BodyPart`, `WeeklySummary` |

줄의 종류와 읽은 결과는 `sealed interface`라서, 새 종류를 더하면 처리하지 않은 곳이 컴파일 오류로 드러납니다.

### 읽는 표기

묻지 않아도 뜻이 하나인 표기입니다. 아래 표는 모두 테스트에 있는 예입니다.

| 적는 방법 | 예 |
|---|---|
| 세트마다 다르게 | `60kgx10, 70kgx8` · `60kg 10회 → 70kg 8회` · `40/50/60kg 12/10/8회` · `60kg 10-10-8` |
| 줄마다 한 세트 | `1세트 60kg 10회` · `Set 1: 60kg x 10` · `1. 60kg 10회` · 마지막 줄에 `3세트` |
| 이름을 붙인 값과 표 | `무게: 60 횟수: 10 세트: 3` · 머리글이 있는 표(`\|`, 탭, 쉼표) |
| 줄임말과 한글 숫자 | `60k 10r 2s` · `3 sets of 10 reps @ 60kg` · `육십키로 열 번 세 세트` |
| 여러 종목을 한 줄에 | `벤치프레스 60kg 10회, 스쿼트 80kg 5회` · `푸시업 20회 + 스쿼트 30회 2라운드` |
| 시간과 거리 | `플랭크 1'30" 2세트` · `러닝 5km 30분` · `로잉머신 500m 3세트` |
| 맨몸 | `풀업 BW x 10` · `풀업 자중 10개씩 3세트` |
| 앞 세트에 이어서 | `동일` · `동일 8회` · `같은 무게로 8회` · `〃 8회` · `막세트 60kg 8회` · `1세트 60kg 10회`, `2세트 동일`, `3세트 동일` |
| 성공과 실패 표시 | `60kg 10회 ❌`(실패) · `80kg 5회 ✅✅❌` · `60kg 10회 3세트 (마지막 8회)` |
| 한쪽씩 | `왼쪽 12kg 10회 오른쪽 12kg 10회` · `12kg L10 R10` · `오른손 12kg 10회`, `왼손 12kg 10회` (양쪽의 값이 같으면 한 세트) |
| 날짜 | `2026-12-21` · `12월 21일 (월)` · `12.21` · 날짜 뒤에 이어 적은 기록 |

`8-10회`와 `5+회`는 실제로 몇 회를 했는지 알 수 없어 고쳐 달라고 알립니다. 빈 봉과 원판처럼 무게를 적지 않은 것은 무게를 짐작하지 않습니다.

### 줄마다 하나의 판정

| 판정 | 의미 |
|---|---|
| `READY` | 명확하게 해석됨 |
| `REVIEW` | 사용자의 선택이 필요함 |
| `UNPARSED` | 해석하지 못함 |
| `EXCLUDED` | 계획·합계·일반 문장이라 실적에서 제외함 |

실패한 시도는 판정과 별개로 수행 상태에 기록합니다.

### 확인받는 표기

아래 표기는 답하기 전까지 기록과 합계에 넣지 않습니다. 모든 질문에서 "기록하지 않음"을 고를 수 있습니다.

| 예 | 확인할 것 | 한 번에 적용되는 범위 |
|---|---|---|
| `60 10 3`, `10 10 8`, `60/10/3`, `5x5x100` | 숫자의 순서, 또는 세트별 횟수인지 | 형태가 같은 줄 |
| `10+5+3`, `8+2` | 세트별 횟수인지, 이어서 한 한 세트인지 | 형태가 같은 줄 |
| `40/50 12/10` | 중량 목록과 횟수 목록인지, 세트마다 중량과 횟수인지 | 형태가 같은 줄 |
| `60×10, 8, 6` | 맨 앞이 중량인지 | 형태가 같은 줄 |
| `60→70→80kg 10회` | 중량마다 한 세트인지, 마지막 중량만인지 | 형태가 같은 줄 |
| `60x10` | 중량과 횟수인지, 횟수와 세트 수인지 | 그 종목 |
| `7/6/5`, `20, 20, 15`, `20-20-15` | 세트별 횟수인지 | 형태가 같은 줄 |
| `10회`, `8회` 다음 줄에 `70lb` | 앞의 세트에 적용할지 | 그 종목 |
| `90kg 1(실패) 1` | 나머지 시도의 결과 | 그 줄 |
| `스쿼트 5세트` 아래에 네 세트 | 적힌 세트 그대로 기록할지 | 그 종목 |
| `좌 10 우 8`, `왼손 12kg 10회`와 `오른손 12kg 8회` | 어느 쪽으로 기록할지 | 그 세트 |
| `60kg 10회 3세트` 다음 줄에 `마지막 세트 8회` | 세 세트에 들어 있는지, 한 세트 더 한 것인지 | 그 세트 |
| 종목 아래에 나온 처음 보는 이름 | 새 종목인지, 앞 종목의 세트인지 | 같은 이름 |
| `러닝 1:30` | 분과 초인지, 시간과 분인지 | 그 종목 |
| `1세트 …`, `2세트 …` 두 줄만 있을 때 | 세트의 순서인지 세트 수인지 | 그 종목 |
| `12/21` | 연도. 적힌 요일과 맞는 해를 먼저 보여줍니다 | 메모 전체 |
| `26.12.21`, `21일 월요일` | 연, 월, 일의 순서와 빠진 월 | 메모 전체 |
| 같은 날짜가 두 번 | 따로 한 운동인지 | 그 날짜 |

- 체크하지 않은 항목(`[ ]`)은 계획으로 보고, 줄을 그어 지운 글(`~~`)과 도와준 무게(`보조 20kg`)는 확정하지 않습니다.
- 읽지 못한 줄에 종목이나 날짜가 있었다면 그 아래 세트를 앞 종목이나 앞 날짜에 넣지 않습니다. 종목인지 알 수 없는 글과 뜻 모를 숫자만 있는 줄(`사물함 12, 34`)도 다음 세트의 종목으로 쓰지 않습니다.
- `AMRAP 20분`, `타바타 4분`처럼 운동하는 방식만 적은 줄은 무엇을 몇 번 했는지 알 수 없어 기록하지 않고 알립니다. `샤워 10분`처럼 운동이 아닌 일은 제외합니다.
- 로그인한 사용자는 `60 10 3`과 `7/6/5` 같은 **형태가 같은 줄**과 처음 보는 이름의 답을 개인 규칙으로 저장할 수 있습니다. 다음 메모부터 묻지 않고 적용하되, 규칙으로 정했다고 표시하고 그때마다 바꿀 수 있습니다. 적힌 단위와 이번에 고른 답이 규칙보다 먼저입니다.
- 종목 이름은 메모에 적힌 대로 남기고, 아는 이름이면 표준 이름을 함께 붙입니다(`벤치`, `벤치프레스(바벨)`, `가슴 - 벤치프레스` → `벤치프레스`). `로우`처럼 여러 종목일 수 있는 이름은 연결하지 않으며, 개인 별칭으로 직접 정할 수 있습니다. 표준 이름이 없어도 부위는 따로 찾습니다.

### 계산 기준

- **한 주는 월요일에 시작합니다.**
- **볼륨은 kg으로 합산합니다.** lb는 합계를 낼 때만 환산하고, 적힌 값과 단위는 그대로 둡니다.
- **단위가 없는 중량은 kg으로 봅니다.** 같은 종목에 적힌 단위가 있으면 그 단위를 따릅니다.
- **한 손 중량은 적힌 값 그대로 계산합니다.** `덤벨프레스 12kg 8회`와 `각 12kg 8회`는 모두 96kg입니다.
- **워밍업 세트는 합계에 넣고 따로 표시합니다.**

### 기준 예제

파서의 첫 테스트로 사용한 합성 입력입니다.

```text
2026-12-21 가슴
벤치프레스
40kg × 10회
60kg × 8회 × 2세트
70kg 1회 실패
다음주 72.5kg 도전

2026-12-23 등
랫풀다운 45kg 12회, 10회, 8회
풀업 7/6/5
휴식 90초
```

`7/6/5`가 세트별 반복이라고 확인한 뒤의 기대값은 운동 2일, 성공 9세트, 74회, 실패 시도 1건입니다. 볼륨은 외부 중량이 확인된 6세트의 2,710kg이며, 풀업 3세트는 계산에서 제외했다고 표시합니다.

## 저장과 비교

```mermaid
erDiagram
  users ||--o{ refresh_tokens : "로그인 유지"
  users ||--o{ user_rules : "개인 규칙, 별칭, 종목의 부위"
  users ||--o{ workout_sessions : "운동 기록"
  users ||--o{ import_batches : "가져오기와 직접 고치기"
  workout_sessions ||--o{ exercise_entries : "종목"
  exercise_entries ||--o{ workout_sets : "세트"
  import_batches ||--o{ import_changes : "바뀐 내용"
  workout_sessions |o--o{ import_changes : "취소할 때 찾을 기록"

  workout_sessions {
    date workout_date
    smallint sequence_no "같은 날 몇 번째 운동인지"
    int version "동시에 고쳤는지 확인"
  }
  workout_sets {
    varchar outcome "성공, 실패, 알 수 없음"
    int reps
    int duration_seconds
    int distance_meters
    decimal weight_value "적힌 값 그대로"
    varchar weight_unit "KG 또는 LB"
  }
  import_batches {
    varchar kind "가져옴, 직접 고침, 직접 지움"
    binary request_id "재전송 확인"
    varchar parser_version "가져왔을 때만"
  }
  import_changes {
    varchar change_type "새로 만듦, 고침, 지움"
    json previous_session "고치거나 지우기 전 내용"
  }
```

- **화면이 보낸 해석 결과를 믿지 않습니다.** 메모로 저장할 때는 메모를 다시 해석합니다. 저장하려는 날짜에 답하지 않은 질문이 있으면 저장하지 않습니다. 개인 규칙으로 고른 답도 요청에 넣어야 하며, 미리보기 뒤에 바뀐 규칙이 확인 없이 적용되지 않습니다.
- **미리보기는 날짜마다 저장된 기록과 비교합니다.** 기록이 없으면 `NEW`, 같으면 `SAME`, 일부가 다르면 `CHANGED`, 어느 기록을 고칠지 알 수 없으면 `CONFLICT`입니다.
- **이미 저장한 기록과 똑같은 기록은 새로 만들지 않습니다.** 한 메모에서 같은 날 두 번 운동했다고 답했으면 내용이 같아도 둘 다 저장합니다.
- **메모에서 사라진 종목은 저장된 기록에서 지우지 않습니다.** 같은 종목이 두 번 있으면 세트까지 같은 것부터 짝짓습니다. 메모에 있는 종목만 바꾸고 나머지는 뒤에 남깁니다.
- **미리보기 뒤에 기록이 바뀌었으면 저장하지 않습니다.** 고칠 때는 버전을, 같은 날짜에 새로 만들 때는 미리보기에서 본 기록 번호(`expectedSessionIds`)를 함께 보내 확인합니다.
- **같은 요청을 다시 보내면 앞의 결과를 돌려줍니다.** 여러 날짜 중 하나라도 실패하면 아무것도 저장하지 않습니다.
- **저장한 기록은 메모 없이 직접 고치고 지울 수 있습니다.** 세트를 고치고, 더하고, 지우고, 종목이나 하루 기록을 통째로 지웁니다. 사용자가 적은 값이므로 메모에서 읽을 때와 같은 범위인지 확인하고, 화면에서 본 버전과 다르면 저장하지 않습니다. 날짜와 종목 이름은 바꾸지 않습니다.
- **직접 고치거나 지운 것도 이력에서 되돌립니다.** 지운 기록은 같은 번호로 되살립니다. 지운 뒤에 똑같은 기록을 다시 저장했으면 두 번 남지 않도록 되살리지 않습니다.
- **메모를 다시 가져와도 직접 고친 내용을 모르고 덮어쓰지 않습니다.** 직접 고친 기록이면 `edited`로, 전에 지운 기록과 종목이 겹치면 `deletedBefore`로 알립니다. 화면은 둘 다 직접 골라야만 저장합니다.
- **나중에 고치거나 지운 기록이 있으면 앞의 것을 취소할 수 없습니다.** 나중 것부터 취소하면 풀립니다.
- **규칙을 바꿔도 이미 저장한 기록은 바뀌지 않습니다.** 종목의 부위는 통계를 낼 때만 쓰므로, 바꾸면 지난 기록의 부위별 통계에도 바로 적용됩니다.

### 몇 년치 메모도 한 번에

읽기는 JPA, 쓰기는 JDBC로 나눴습니다. JPA는 번호를 DB가 정하는 테이블에 한 줄씩만 넣기 때문에, 날짜가 늘수록 DB 왕복이 함께 늘었습니다. 여러 줄을 한 명령으로 묶어(`SessionWriter`) 왕복을 줄였습니다. 저장·수정·취소가 다시 느려지지 않도록 보내는 명령 수를 테스트로 확인합니다.

| 저장하는 날짜 | 한 줄씩 | 묶어서 |
|---|---|---|
| 50일 | 0.34초 | 0.12초 |
| 200일 | 1.3초 | 0.10초 |
| 1,240일 | 8.1초 | 0.47초 |

개발 PC에서 로컬 MySQL로 저장 요청 한 번을 잰 값입니다. 배포 환경에서는 다를 수 있습니다.

## API

요청과 응답 형식은 로컬에서 서버를 실행한 뒤 Swagger UI에서 볼 수 있습니다. 미리보기와 로그인 주소를 뺀 모든 요청에는 `Authorization: Bearer 접근토큰` 헤더가 필요합니다.

| 요청 | 동작 |
|---|---|
| `POST /api/v1/imports/preview` | 메모를 해석해 기록, 줄별 판정과 이유, 질문, 주간 합계 반환. 저장하지 않음. 로그인했으면 개인 규칙을 적용하고 저장된 기록과 비교 |
| `POST /api/v1/imports/commit` | 확인한 기록을 다시 해석하고 검증해 저장 |
| `GET /api/v1/imports`, `GET /api/v1/imports/{id}` | 가져오거나 직접 고치고 지운 최근 50건, 변경 내용과 취소할 수 있는지 |
| `DELETE /api/v1/imports/{id}` | 가져오기, 직접 고치기, 지우기를 취소하고 이전 기록으로 되돌리기 |
| `GET /api/v1/workouts?from=&to=` | 저장한 기록 조회 (최대 366일) |
| `POST /api/v1/workouts/{id}/preview` | 고치면 합계가 어떻게 달라지는지 계산. 저장하지 않음 |
| `PUT /api/v1/workouts/{id}?requestId=` | 기록의 세트를 직접 고치기. 보내지 않은 종목은 지움 |
| `DELETE /api/v1/workouts/{id}?requestId=&expectedVersion=` | 기록 지우기 |
| `GET /api/v1/workouts/export?from=&to=` | 저장한 기록을 CSV로 내보내기 (최대 366일) |
| `GET /api/v1/reports/weekly?start=2026-12-21` | 시작일부터 7일간의 통계. 날짜, 부위, 종목, 한 세트의 횟수별 합계와 최근 8주의 추이 |
| `GET /api/v1/reports/monthly?month=2026-12` | 한 달 통계. 위와 같은 합계에 최근 6개월의 추이, 지난달과 견줄 누적 합계, 자주 한 종목의 최고 중량을 더함 |
| `GET·POST /api/v1/rules`, `PUT·DELETE /api/v1/rules/{id}` | 개인 규칙, 종목 별칭, 종목의 부위 |
| `GET /api/v1/auth/login/google` | Google 로그인 시작 |
| `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout` | 갱신 토큰 쿠키로 접근 토큰 받기, 로그아웃 |
| `GET /api/v1/me`, `DELETE /api/v1/me` | 내 정보, 계정과 모든 데이터 삭제 |

### 메모 해석 요청

```json
{
  "referenceDate": "2026-12-29",
  "documents": [{ "documentId": "memo-1", "content": "2026-12-23 등\n풀업 7/6/5" }],
  "answers": [{ "questionKey": "SLASH_MEANING:N(/N)+", "choice": "REPS_PER_SET" }]
}
```

- 응답의 질문마다 `questionKey`와 선택지가 있습니다. 답할 때는 메모와 **지금까지의 모든 답**을 함께 다시 보내고, 답을 되돌릴 때는 그 답을 빼고 보냅니다.
- 한 번에 메모 10개, 모두 합쳐 200,000자, 1MB, 5,000세트까지 받습니다. 형태가 같은 질문은 메모가 여러 개여도 한 번만 합니다.
- 한 접속자가 1분에 120번까지 요청할 수 있습니다. 넘으면 429와 다시 보낼 수 있을 때까지의 초(`Retry-After`)를 돌려줍니다.
- 오류는 RFC 9457 형식에 `code`를 더해 응답하며, 거절된 입력값은 넣지 않습니다.

## 기술 스택

2026-12-29에 프론트엔드와 함께 확정했습니다. 모두 무료로 쓸 수 있습니다.

| 영역 | 기술 | 상태 |
|---|---|---|
| 언어·빌드 | Java 21, Gradle Wrapper | 적용됨 |
| API | Spring Boot 4.2, Spring MVC, Bean Validation | 적용됨 |
| API 문서 | springdoc-openapi (Swagger UI) | 적용됨 |
| 저장 | MySQL 8.4, Spring Data JPA(운동 기록 읽기), JDBC(쓰기와 나머지 테이블), Flyway | 적용됨 |
| 로그인 | Spring Security, JWT, Google 로그인(OAuth2) | 적용됨 |
| 테스트 | JUnit 6, AssertJ, MockMvc, Testcontainers | 적용됨 |
| 부하 시험 | k6 | 적용됨 (상태 확인 주소만) |
| 실행 환경 | Docker, Docker Compose | 적용됨 |
| 상태 확인 | Spring Boot Actuator | 적용됨 |
| CI | GitHub Actions | 적용됨 |
| 배포 | Railway (API, MySQL), Vercel (화면) | 적용됨 |

프론트엔드 스택은 [FitBridge_FE](https://github.com/yongseong123/FitBridge_FE#기술-스택)에 있습니다.

## 빌드와 테스트

JDK 21과 Docker가 필요합니다. Gradle은 저장소에 포함된 Wrapper를 사용하고 MySQL은 Docker로 실행하므로 따로 설치하지 않아도 됩니다. Windows PowerShell 기준이며, macOS와 Linux에서는 `./gradlew`를 사용합니다.

```powershell
.\gradlew.bat test            # 전체 테스트. 테스트용 MySQL을 잠깐 띄웁니다
.\gradlew.bat :parser:test    # 파서 테스트만. Docker가 없어도 됩니다
.\gradlew.bat :api:bootRun    # API 서버 실행. MySQL도 함께 켜고 끕니다
docker compose down -v        # 로컬 DB를 지우고 처음부터 다시 만들기
```

서버를 실행하면 API 문서는 `http://localhost:8080/swagger-ui.html`, 상태 확인은 `http://localhost:8080/actuator/health`에서 볼 수 있습니다. API 문서는 `bootRun`으로 실행할 때만 열리고 배포한 서버에서는 닫혀 있습니다.

| 테스트 | 확인하는 것 |
|---|---|
| `parser` | 표기별 해석, 질문과 답, 읽지 못한 줄, 조용히 빠지는 값이 없는지, 여러 메모, 개인 규칙. 서버와 DB 없이 실행 |
| `api` | 실제 MySQL 8.4에서 저장, 비교, 직접 고치기와 지우기, 취소, 재전송, 동시 요청, 권한, 테이블 제약 |

CI는 푸시할 때마다 빌드와 전체 테스트를 실행합니다.

### 로컬에서 Google 로그인

설정하지 않아도 서버는 시작되고 로그인만 되지 않습니다. 로그인하려면 Google Cloud에서 OAuth 웹 클라이언트를 만들고, 승인된 리디렉션 URI에 `http://localhost:5173/api/v1/auth/callback/google`을 등록한 뒤 환경 변수를 넣어 실행합니다. 값은 저장소에 넣지 않습니다.

```powershell
$env:SPRING_PROFILES_ACTIVE = 'google'
$env:GOOGLE_CLIENT_ID = '클라이언트 ID'
$env:GOOGLE_CLIENT_SECRET = '클라이언트 보안 비밀번호'
.\gradlew.bat :api:bootRun
```

화면(`FitBridge_FE`)도 함께 켜고 `http://localhost:5173`에서 로그인합니다.

## 디렉토리 구조

```text
FitBridge_BE/
├─ compose.yaml             로컬 개발용 MySQL
├─ Dockerfile               배포용 API 이미지
├─ load-test/               배포 서버와 같은 메모리에서 하는 부하 시험 (k6)
├─ parser/                  메모 변환 규칙 (Spring에 의존하지 않는 Java 모듈)
│  └─ src/
│     ├─ main/java/com/fitbridge/parser/
│     └─ test/java/com/fitbridge/parser/
└─ api/                     HTTP API (Spring Boot)
   └─ src/
      ├─ main/java/com/fitbridge/api/
      │  ├─ account/        로그인 유지, 내 정보, 계정 삭제
      │  ├─ imports/        미리보기, 저장, 비교, 직접 고치기, 이력과 취소
      │  ├─ workouts/       저장한 기록의 조회와 쓰기, CSV
      │  ├─ reports/        주간·월간 통계
      │  ├─ rules/          개인 규칙, 종목 별칭, 종목의 부위
      │  └─ common/         보안 설정, 오류 응답, 공통 값
      ├─ main/resources/
      │  └─ db/migration/   테이블을 만들고 바꾸는 SQL (Flyway)
      └─ test/java/com/fitbridge/api/
```

## 배포 구성

```mermaid
flowchart LR
  user[휴대폰 브라우저] --> web[Vercel · 화면]
  web -->|"/api/*"| api
  subgraph railway[Railway]
    api[Spring Boot API] -->|내부 네트워크| db[(MySQL)]
  end
  github[GitHub main 푸시] -.->|자동 배포| web
  github -.->|자동 배포| api
```

- **CI를 통과한 `main`만 API로 배포합니다.** 화면은 푸시하면 바로 배포되므로 두 저장소 모두 전체 테스트를 통과한 뒤에 푸시합니다.
- **화면과 API를 같은 도메인으로 제공합니다.** `/api/*` 요청은 Vercel이 API로 전달합니다. 로그인 쿠키를 그대로 쓸 수 있고 CORS 설정이 필요 없습니다.
- **DB는 인터넷에 공개하지 않습니다.** API와 MySQL을 같은 Railway 프로젝트에 두고 내부 네트워크로만 연결합니다.
- **무료 플랜의 한도 안에서 운영합니다.** API와 DB의 메모리는 0.5GB씩이고, 한동안 요청이 없으면 꺼졌다가 다음 요청 때 다시 켜집니다. 그때는 첫 응답이 늦거나 한 번 실패할 수 있습니다. API가 꺼져 있을 때 첫 응답은 약 30초, 그다음 응답은 약 0.3초 걸렸습니다. API가 DB보다 먼저 깨어나면 시작에 실패하고, Railway가 다시 시작합니다.
- **DB 디스크도 0.5GB입니다.** 빈 DB가 약 0.2GB를 쓰므로 사용량을 지켜봅니다.
- **DB 백업은 직접 실행합니다.** 자동으로 백업하지 않으므로, DB가 망가지면 마지막 백업 뒤의 기록은 되살릴 수 없습니다. 30일이 지난 백업은 다음 백업 때 지웁니다.
- **화면을 거친 요청만 받습니다.** Vercel이 붙인 `PROXY_SECRET`이 없거나 틀리면 해석이나 DB 조회를 하기 전에 403으로 거절합니다. 상태 확인 주소만 예외입니다.
- **접속자는 Vercel이 알려준 주소로 구분합니다.** 방문자가 이 주소를 꾸며 보내도 Vercel이 실제 주소로 바꿉니다.

API를 배포할 때는 다음 환경 변수를 넣습니다.

| 이름 | 값 |
|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://호스트:포트/DB이름` |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | MySQL 계정 |
| `JWT_SECRET` | 32바이트 이상의 임의 문자열. 없으면 서버가 시작되지 않음 |
| `SPRING_PROFILES_ACTIVE` | `google`. Google 로그인을 켬 |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google Cloud에서 만든 OAuth 웹 클라이언트의 값 |
| `WEB_URL` | 화면 주소. 끝에 `/`를 붙이지 않음. 기본값은 `http://localhost:5173` |
| `PROXY_SECRET` | 임의 문자열. Vercel에도 같은 값을 넣음. 두 값이 다르면 모든 요청이 403으로 거절됨. 없으면 바로 온 요청을 거절하지 않고 모든 방문자의 요청 수를 함께 셈 |
| `RATE_LIMIT_PER_MINUTE` | 한 접속자가 1분에 보낼 수 있는 요청 수. 넣지 않으면 120 |

## 개발 단계

- [x] **준비** — 저장소, 기술 스택, MySQL과 테이블, JWT 검증, 자동 테스트, 배포용 이미지
- [x] **A. 변환 시제품** — 붙여넣기, 날짜·종목 분리, 원문 대조, 후보 선택, 주간 요약 (저장하지 않음)
- [x] **B. 첫 사용자용 버전** — Google 로그인, TXT·MD 파일, 개인 규칙, 승인 저장, 재가져오기, 주간·월간 통계, CSV, 화면 연결
- [x] **파서 확장** — 여러 가지 날짜·세트·표 표기, 누락 확인, 거리, 부위 자동 연결과 직접 정하기
- [x] **저장한 기록 고치기** — 세트·종목·하루 기록을 직접 고치고 지우기, 이력에서 되돌리기
- [ ] **1차 배포** — Railway와 Vercel에 배포, 배포된 주소에서 로그인·저장·통계 확인, DB 백업과 복구 (완료). 부하 테스트, 브라우저 테스트 (남음)
- [ ] **C. 편의 기능** — Android 공유, iPhone 단축어, 수요가 확인된 외부 형식
- [ ] **D. 확장 후보** — 종목별 상세 통계, 결산 이미지, OCR, 선택적 AI 보조

## 테스트 데이터

저장소에는 직접 만든 합성 예시만 넣습니다. 실제 사용자의 운동 메모는 커밋하지 않습니다.
