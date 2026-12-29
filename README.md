# FitBridge BE

휴대폰 메모장에 적은 운동 기록을 붙여넣으면, 애매한 표기만 확인하고 주간 운동 통계를 보여주는 웹서비스 **FitBridge**의 백엔드입니다.

> **현재 상태: Gradle 뼈대까지 완료, 파서 구현 전.** API 서버는 실행되지만 아직 제공하는 기능이 없습니다. 기술 스택과 배포 구성은 확정했고, API는 초안이라 개발하면서 바뀔 수 있습니다.

- 프론트엔드 저장소: [FitBridge_FE](https://github.com/yongseong123/FitBridge_FE)

## 핵심 원칙

- **추측해서 확정하지 않는다.** `60 10 3`처럼 순서나 단위가 모호하면 이유와 후보를 돌려주고 사용자에게 확인받습니다.
- **원문을 잃지 않는다.** 해석하지 못한 줄도 버리지 않고 줄 번호, 이유와 함께 반환합니다.
- **같은 메모를 다시 보내도 기록이 늘지 않는다.** 요청 재전송과 내용 중복을 따로 처리합니다.
- **해석 규칙은 한 곳에만 둔다.** 기준 구현은 이 저장소의 `parser` 모듈이며, 프론트엔드에서 따로 해석하지 않습니다.
- **메모 원문을 남기지 않는다.** 기본 설정에서 원문을 영구 저장하거나 요청 로그에 기록하지 않습니다.

## 기술 스택

2026-12-29에 확정했습니다. 실무에서 널리 쓰이는지, 월 10달러 이하로 운영할 수 있는지, 서버 구성부터 자동 배포와 모니터링까지 직접 해볼 수 있는지를 기준으로 골랐습니다. 많은 사용자를 감당하는 확장성은 기준에 넣지 않았습니다.

| 영역 | 기술 | 도입 시점 |
|---|---|---|
| 언어·빌드 | Java 21, Gradle Wrapper | 적용됨 |
| API | Spring Boot 4.2, Spring MVC, Bean Validation | 적용됨 |
| 테스트 | JUnit 6, AssertJ, MockMvc | 적용됨 |
| API 문서 | springdoc-openapi (Swagger UI) | A단계 |
| 저장 | PostgreSQL 18, Spring Data JPA, Flyway | B단계 |
| DB 통합 테스트 | Testcontainers | B단계 |
| 인증 | Spring Security, Google 로그인(OAuth2), 서버 세션(Spring Session JDBC) | B단계 |
| CI/CD | GitHub Actions, GitHub Container Registry | CI 적용됨, 배포는 1차 배포 |
| 서버 | AWS EC2 `t4g.small`(서울), Docker Compose, Nginx, Let's Encrypt | 1차 배포 |
| 모니터링 | Actuator, Micrometer, Grafana Cloud | 1차 배포 |

프론트엔드 스택은 [FitBridge_FE](https://github.com/yongseong123/FitBridge_FE#기술-스택)에 있습니다.

## 배포 구성 (계획)

```mermaid
flowchart LR
  user[휴대폰 브라우저] --> cf[CloudFront]
  cf -->|화면| web[(S3)]
  cf -->|"/api/*"| nginx
  subgraph ec2[EC2 · Docker Compose]
    nginx[Nginx · HTTPS] --> api[Spring Boot API]
    api --> db[(PostgreSQL)]
  end
  api -.->|지표| grafana[Grafana Cloud]
  db -.->|매일 백업| backup[(S3)]
  actions[GitHub Actions] -->|이미지| ghcr[GHCR]
  actions -->|배포 명령| ec2
  ghcr --> ec2
```

- **화면과 API를 같은 도메인으로 제공합니다.** 로그인 쿠키를 그대로 쓸 수 있고 CORS 설정이 필요 없습니다.
- **세션을 PostgreSQL에 저장합니다.** 다시 배포해도 로그인이 풀리지 않으며, Redis를 따로 두지 않습니다.
- **AWS 접근 키를 저장하지 않고 SSH 포트를 열지 않습니다.** GitHub Actions는 OIDC로 임시 권한을 받고, 배포 명령은 AWS Systems Manager로 보냅니다.
- **외부 모니터링에는 지표만 보냅니다.** 메모 원문은 로그와 지표 어디에도 남기지 않습니다.

배포 순서:

- [ ] **1차 배포** (A단계 완료 후) — 도메인, HTTPS, 화면과 API 자동 배포, 모니터링과 비용 알림
- [ ] **2차 배포** (B단계) — PostgreSQL, S3 백업과 복구 연습, Google 로그인
- [ ] **배포 개선** (2차 배포 후) — Terraform으로 인프라 코드화, 무중단 배포

Redis, Kafka, Spring Batch, QueryDSL, Kubernetes는 필요하다는 근거가 생기기 전에는 도입하지 않습니다.

## 디렉토리 구조

```text
FitBridge_BE/
├─ parser/                  메모 변환 규칙 (Spring에 의존하지 않는 Java 모듈)
│  └─ src/
│     ├─ main/java/com/fitbridge/parser/
│     └─ test/java/com/fitbridge/parser/
└─ api/                     HTTP API (Spring Boot)
   └─ src/
      ├─ main/java/com/fitbridge/api/
      ├─ main/resources/
      └─ test/java/com/fitbridge/api/
```

`api`가 `parser`를 사용하며, 반대 방향의 의존은 두지 않습니다.

## 빌드와 테스트

JDK 21이 필요합니다. Gradle은 저장소에 포함된 Wrapper를 사용하므로 따로 설치하지 않아도 됩니다. Windows PowerShell 기준이며, macOS와 Linux에서는 `./gradlew`를 사용합니다.

```powershell
.\gradlew.bat test            # 전체 테스트
.\gradlew.bat :parser:test    # 파서 테스트만
.\gradlew.bat :api:bootRun    # API 서버 실행
```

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

- [ ] **A. 변환 시제품** — 붙여넣기, 날짜·종목 분리, 원문 대조, 후보 선택, 주간 요약 (DB 없음)
- [ ] **B. 첫 사용자용 버전** — TXT·MD 파일, 개인 규칙, 승인 저장, 재가져오기, 주간·월간 통계, CSV
- [ ] **C. 편의 기능** — Android 공유, iPhone 단축어, 수요가 확인된 외부 형식
- [ ] **D. 확장 후보** — 상세 통계, 결산 이미지, OCR, 선택적 AI 보조

## 테스트 데이터

저장소에는 직접 만든 합성 예시만 넣습니다. 실제 사용자의 운동 메모는 커밋하지 않습니다.
