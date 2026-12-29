# FitBridge BE

<!--
유지보수 메모. HTML 주석은 Claude의 컨텍스트에 들어가지 않는다.
- 코드나 README를 읽으면 알 수 있는 내용은 적지 않는다.
- 같은 지적을 두 번 하게 되면 한 줄 추가하고, 지워도 결과가 같은 줄은 지운다.
- 예외 없이 막아야 하는 일은 여기 적지 말고 hook이나 permissions로 강제한다.
- 파서 규칙이 길어지면 .claude/rules/에 paths를 지정한 파일로 옮긴다.
-->

운동 메모를 해석해 주간 통계로 바꾸는 서비스의 백엔드다. 제품 원칙, 판정 종류, 기준 예제, API 초안, 개발 단계는 `README.md`에 있다. 기능을 추가하거나 동작을 바꾸기 전에 먼저 읽는다.

## 명령

```bash
./gradlew build                               # 작업을 마치기 전 확인. CI와 같은 명령
./gradlew :parser:test                        # 모듈 하나
./gradlew :parser:test --tests "*클래스이름"    # 테스트 클래스 하나
./gradlew :api:bootRun                        # API 서버 실행. compose.yaml의 MySQL을 함께 켜고 끈다
```

- `build`와 `api` 테스트, `bootRun`에는 Docker가 켜져 있어야 한다. `parser` 테스트는 Docker 없이 돈다. Docker를 켰다면 작업을 마친 뒤 끈다.

- 테스트가 실패하면 콘솔에는 예외 이름만 나온다. 메시지와 비교 값은 `<모듈>/build/test-results/test/*.xml`에 있다.
- Gradle을 같은 폴더에서 동시에 두 번 실행하지 않는다. 출력 폴더가 겹쳐 `Could not pack tree` 오류로 실패한 적이 있다. 모듈 병렬 실행은 이미 켜져 있다.

## 작업 방식

- 요구사항의 해석이 갈리면 임의로 고르지 않고, 선택지와 추천안을 제시해 묻는다.
- 요청한 범위만 바꾼다. 나중을 위한 추상화나 설정은 넣지 않고, 관련 없는 문제를 발견하면 고치지 말고 알린다.
- 기능은 기대 결과를, 버그는 재현 상황을 테스트로 먼저 작성한다.
- README 기준 예제의 기대값은 요구사항이다. 테스트를 통과시키려고 기대값을 바꾸지 않는다.
- 아직 구현하지 않은 동작의 테스트는 `@Disabled("A-03")`처럼 작업 번호를 적어 꺼 두고, 그 작업을 시작할 때 켠다. 구현한 동작의 테스트는 끄지 않는다.
- 완료를 알릴 때는 실행한 명령과 결과, 확인하지 못한 항목을 구분해 적는다.
- 구현 상태가 바뀌면 README의 현재 상태와 개발 단계도 함께 고친다.

## 큰 작업과 에이전트 팀

- 커밋 4개 이상이 필요하거나 명세가 없는 기능은 `/rpi-research`, `/rpi-plan`, `/rpi-implement` 순서로 진행하자고 제안한다. 더 작은 작업은 바로 구현한다.
- 에이전트 팀은 사용자가 `/agent-team`을 실행하거나 팀을 요청했을 때만 만든다. Gradle은 리드만 실행한다.
- `rpi/`의 조사와 계획은 작업용이라 git에 올리지 않는다. 계속 지켜야 할 결정은 README나 명세에 남긴다.

## 커밋과 푸시

- 커밋과 푸시는 요청받은 범위만 한다. 공개 저장소이고 모든 브랜치 푸시에서 CI가 돌기 때문에, `build`가 실패하는 상태로 푸시하지 않는다.
- 커밋 제목은 영어로 쓰고 `feat:`, `fix:`, `docs:`, `build:`, `ci:` 같은 접두어를 붙인다.

## 모듈과 의존성

- `parser`의 main 코드에는 Spring 의존성을 넣지 않는다. `parser/build.gradle`의 Spring Boot BOM은 테스트 라이브러리 버전을 맞추는 용도다.
- 메모 해석은 `parser`에서만 한다. `api`에서 결과를 다시 해석하거나 보정하지 않는다.
- 기술 스택은 README 표대로 확정했다. 표에 없는 기술(Redis, Kafka, Spring Batch, QueryDSL, Lombok 등)은 실제로 필요하다는 근거가 생기기 전에는 도입하지 않는다. 유료 서비스는 쓰지 않는다.
- A단계 기능은 DB에 아무것도 저장하지 않는다.
- Spring Boot 4를 쓰므로 인터넷의 Boot 3 예제와 다르다.
  - 스타터: `spring-boot-starter-webmvc`, `spring-boot-starter-webmvc-test`, `spring-boot-starter-flyway`, `spring-boot-starter-security-oauth2-client`, `spring-boot-starter-security-oauth2-resource-server`
  - Testcontainers 2: `testcontainers-mysql` 라이브러리의 `org.testcontainers.mysql.MySQLContainer`
  - `@WebMvcTest`, `@AutoConfigureMockMvc`: `org.springframework.boot.webmvc.test.autoconfigure` 패키지
  - 가짜 빈: `@MockBean`은 없다. `@MockitoBean`을 쓴다.
  - JSON: Jackson 3의 `tools.jackson` 패키지. 애너테이션만 `com.fasterxml.jackson.annotation`이다.

## DB와 로그인

- 테이블은 Flyway로만 바꾼다. 첫 배포 전에는 V1을 고쳐도 되고, 고친 뒤 `docker compose down -v`로 로컬 DB를 새로 만든다. 배포한 뒤에는 새 번호의 파일을 추가한다.
- DB를 쓰는 테스트는 `@IntegrationTest`로 실제 MySQL에서 돌린다. H2 같은 메모리 DB로 대신하지 않는다.
- MySQL 버전은 `compose.yaml`, `load-test/compose.yaml`, `IntegrationTest`에서 같게 둔다.
- 사용자 데이터는 항상 로그인한 사용자의 `user_id` 조건을 넣어 조회한다. `id`만으로 찾는 메서드를 만들지 않는다.
- 토큰과 `JWT_SECRET`을 로그, URL, 예외 메시지에 남기지 않는다. `JWT_SECRET`에 기본값을 두지 않는다.

## 파서 규칙

- 날짜는 `LocalDate`, 중량은 `BigDecimal`, 운동·휴식 시간은 초 단위로 다룬다. 중량은 적힌 값과 단위를 보존하고, lb를 kg으로 바꿔 덮어쓰지 않는다.
- 한 줄만 보고 확정하지 않는다. 중량이 생략되거나 마지막 줄에만 적히기도 하므로 같은 종목의 앞뒤 줄을 함께 본다. 종목이나 날짜가 바뀌면 이어받은 중량을 초기화한다.
- 해석 근거의 우선순위는 명시된 단위, 같은 종목 묶음에서 확인한 규칙, 사용자가 저장한 규칙, 추정 순이다. 추정뿐이면 `READY`로 판정하지 않는다. 예외로, 단위가 어디에도 없는 중량은 kg으로 확정하고 `resolvedBy`를 `DEFAULT`로 남긴다.
- 없는 값을 만들지 않는다. 중량만 있으면 횟수를 채우지 않고, 제목과 본문의 세트 수가 다르면 세트를 추가하지 않고 불일치를 알린다. 연도 없는 날짜를 업로드 시각으로 채우지 않는다.
- 한 손 중량(`각 12kg`)은 적힌 값 그대로 계산하고 두 배로 하지 않는다. 워밍업 세트는 합계에 넣고 `warmup`으로 표시한다.
- 합계(`= 70`), 휴식 시간, 벤치 각도, 좌석 번호를 세트나 중량으로 읽지 않는다.
- 모르는 종목은 원문 이름으로 남긴다.
- 같은 질문 키의 줄은 선택지가 모두 같아야 한다. 표기의 형태가 다르면 키도 나눈다.
- 표기를 새로 지원할 때는 사용자가 확인하기 전과 확인한 뒤를 각각 테스트한다.

## 메모 원문 보호

- 메모 원문을 로그, 예외 메시지, 검증 오류의 거절된 입력값으로 남기지 않는다. 디버그 로그도 마찬가지다.
- 테스트와 문서에는 직접 만든 합성 메모만 쓴다.

## 언어

주석, Javadoc, `@DisplayName`, 사용자에게 보이는 메시지는 한국어로, 식별자는 영어로 쓴다.
