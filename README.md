# FitBridge BE

휴대폰 메모장에 적은 운동 기록을 붙여넣으면, 애매한 표기만 확인하고 주간 운동 통계를 보여주는 웹서비스 **FitBridge**의 백엔드입니다.

> **현재 상태: 기술 스택과 개발 환경 구성 완료, 파서 구현 전.** API 서버와 MySQL이 함께 실행되고 테이블이 만들어지지만, 아직 제공하는 기능이 없습니다. API는 초안이라 개발하면서 바뀔 수 있습니다.

- 프론트엔드 저장소: [FitBridge_FE](https://github.com/yongseong123/FitBridge_FE)

## 핵심 원칙

- **추측해서 확정하지 않는다.** `60 10 3`처럼 순서나 단위가 모호하면 이유와 후보를 돌려주고 사용자에게 확인받습니다.
- **원문을 잃지 않는다.** 해석하지 못한 줄도 버리지 않고 줄 번호, 이유와 함께 반환합니다.
- **같은 메모를 다시 보내도 기록이 늘지 않는다.** 요청 재전송과 내용 중복을 따로 처리합니다.
- **해석 규칙은 한 곳에만 둔다.** 기준 구현은 이 저장소의 `parser` 모듈이며, 프론트엔드에서 따로 해석하지 않습니다.
- **메모 원문을 남기지 않는다.** 기본 설정에서 원문을 영구 저장하거나 요청 로그에 기록하지 않습니다.

## 기술 스택

2026-12-29에 프론트엔드와 함께 확정했습니다. 모두 무료로 쓸 수 있습니다.

| 영역 | 기술 | 상태 |
|---|---|---|
| 언어·빌드 | Java 21, Gradle Wrapper | 적용됨 |
| API | Spring Boot 4.2, Spring MVC, Bean Validation | 적용됨 |
| API 문서 | springdoc-openapi (Swagger UI) | 적용됨 |
| 저장 | MySQL 8.4, Spring Data JPA, Flyway | 연결과 테이블 적용됨, 저장 기능은 B단계 |
| 로그인 | Spring Security, JWT, Google 로그인(OAuth2) | JWT 검증 적용됨, Google 로그인은 B단계 |
| 테스트 | JUnit 6, AssertJ, MockMvc, Testcontainers | 적용됨 |
| 실행 환경 | Docker, Docker Compose | 적용됨 |
| 상태 확인 | Spring Boot Actuator | 적용됨 |
| CI | GitHub Actions | 적용됨 |
| 배포 | Railway (API, MySQL), Vercel (화면) | 1차 배포 |

프론트엔드 스택은 [FitBridge_FE](https://github.com/yongseong123/FitBridge_FE#기술-스택)에 있습니다.

## 배포 구성 (계획)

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

- **화면과 API를 같은 도메인으로 제공합니다.** `/api/*` 요청은 Vercel이 API로 전달합니다. 로그인 쿠키를 그대로 쓸 수 있고 CORS 설정이 필요 없습니다.
- **DB는 인터넷에 공개하지 않습니다.** API와 MySQL을 같은 Railway 프로젝트에 두고 내부 네트워크로만 연결합니다.
- **로그인 정보를 서버 메모리에 두지 않습니다.** 접근 토큰(JWT)은 15분만 쓰고, 갱신 토큰은 `HttpOnly` 쿠키로 보내며 DB에는 해시만 저장합니다. 서버가 다시 시작돼도 로그인이 유지됩니다.
- **무료 플랜의 한도 안에서 운영합니다.** API와 DB의 메모리는 0.5GB씩이고, 한동안 요청이 없으면 꺼졌다가 다음 요청 때 다시 켜집니다. 그때는 첫 응답이 늦습니다.

API를 배포할 때는 다음 환경 변수를 넣습니다.

| 이름 | 값 |
|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://호스트:포트/DB이름` |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | MySQL 계정 |
| `JWT_SECRET` | 32바이트 이상의 임의 문자열. 없으면 서버가 시작되지 않음 |

### 배포 순서

- [ ] **미리 올려 보기** (로그인을 만들기 전) — 지금의 뼈대를 배포해 메모리와 첫 응답 시간 확인
- [ ] **1차 배포** — Google 로그인, 메모 해석, 저장과 조회, 주간·월간 통계, 계정 삭제까지 배포된 주소에서 확인

## 디렉토리 구조

```text
FitBridge_BE/
├─ compose.yaml             로컬 개발용 MySQL
├─ Dockerfile               배포용 API 이미지
├─ parser/                  메모 변환 규칙 (Spring에 의존하지 않는 Java 모듈)
│  └─ src/
│     ├─ main/java/com/fitbridge/parser/
│     └─ test/java/com/fitbridge/parser/
└─ api/                     HTTP API (Spring Boot)
   └─ src/
      ├─ main/java/com/fitbridge/api/
      ├─ main/resources/
      │  └─ db/migration/   테이블을 만들고 바꾸는 SQL (Flyway)
      └─ test/java/com/fitbridge/api/
```

`api`가 `parser`를 사용하며, 반대 방향의 의존은 두지 않습니다.

## 빌드와 테스트

JDK 21과 Docker가 필요합니다. Gradle은 저장소에 포함된 Wrapper를 사용하고 MySQL은 Docker로 실행하므로 따로 설치하지 않아도 됩니다. Windows PowerShell 기준이며, macOS와 Linux에서는 `./gradlew`를 사용합니다.

```powershell
.\gradlew.bat test            # 전체 테스트. 테스트용 MySQL을 잠깐 띄웁니다
.\gradlew.bat :parser:test    # 파서 테스트만. Docker가 없어도 됩니다
.\gradlew.bat :api:bootRun    # API 서버 실행. MySQL도 함께 켜고 끕니다
docker compose down -v        # 로컬 DB를 지우고 처음부터 다시 만들기
```

서버를 실행하면 API 문서는 `http://localhost:8080/swagger-ui.html`, 상태 확인은 `http://localhost:8080/actuator/health`에서 볼 수 있습니다.

## 메모 변환 흐름

원문 보존 → 표기 정규화 → 날짜·종목별 묶음 → 값과 단위 구분 → 해석 후보 생성 → 검증 → 사용자 확인

| 판정 | 의미 |
|---|---|
| `READY` | 명확하게 해석됨 |
| `REVIEW` | 사용자의 선택이 필요함 |
| `UNPARSED` | 해석하지 못함 |
| `EXCLUDED` | 계획·합계·일반 문장이라 실적에서 제외함 |

실패한 시도는 판정과 별개로 수행 상태에 기록합니다.

### 기준 예제

파서의 첫 테스트로 사용할 합성 입력입니다.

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

## API 초안

| 요청 | 동작 | 단계 |
|---|---|---|
| `POST /api/v1/imports/preview` | 메모를 해석해 후보, 확인 이유, 통계 미리보기 반환. 저장하지 않음 | A |
| `POST /api/v1/imports/commit` | 사용자가 확인한 기록을 다시 검증해 저장 | B |
| `GET /api/v1/reports/weekly?start=2026-12-21` | 시작일부터 7일간의 통계 조회 | B |
| `GET /api/v1/workouts/export` | 본인의 확정 기록을 CSV로 내보내기 | B |
| `DELETE /api/v1/imports/{id}` | 영향 범위를 확인한 뒤 가져오기 취소 | B |

## 개발 단계

- [x] **준비** — 저장소, 기술 스택, MySQL과 테이블, JWT 검증, 자동 테스트, 배포용 이미지
- [ ] **A. 변환 시제품** — 붙여넣기, 날짜·종목 분리, 원문 대조, 후보 선택, 주간 요약 (저장하지 않음)
- [ ] **B. 첫 사용자용 버전** — Google 로그인, TXT·MD 파일, 개인 규칙, 승인 저장, 재가져오기, 주간·월간 통계, CSV
- [ ] **C. 편의 기능** — Android 공유, iPhone 단축어, 수요가 확인된 외부 형식
- [ ] **D. 확장 후보** — 상세 통계, 결산 이미지, OCR, 선택적 AI 보조

## 테스트 데이터

저장소에는 직접 만든 합성 예시만 넣습니다. 실제 사용자의 운동 메모는 커밋하지 않습니다.
