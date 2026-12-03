# 통합 매출 적재 및 당일 첫 매출 알림

카드(신한·KB국민·현대·BC), 배달앱(배달의민족·쿠팡이츠·요기요), 네이버 스마트스토어 매출을 하나의 표준 포맷으로 받아 API로 단일 테이블에 적재하는 과제입니다. 적재한 데이터를 기준으로 사업장·영업일마다 "오늘 첫 매출" 알림을 콘솔에 정확히 1회 출력하고, 매출마다 입금예정일을 계산합니다. 요구사항 전문은 [docs/00-assignment.md](./docs/00-assignment.md)에 있습니다.

## 현재 상태 (2026-12-03)

- 프로젝트 골격(Gradle 프로젝트, `compose.yaml`, 스모크 테스트, GitHub Actions CI)을 추가했습니다. 첫 Flyway 마이그레이션(스키마, 2026·2027년 공휴일)도 추가했습니다. 적재 API, 첫 매출 알림, 입금예정일 같은 기능 코드는 아직 없습니다.
- 기술 스택([docs/05-tech-stack.md](./docs/05-tech-stack.md))과 설계 쟁점([docs/03](./docs/03-design-considerations.md))은 대부분 정했습니다. 스펙 해석([docs/02](./docs/02-spec-ambiguities.md))은 현업 답변을 받은 뒤 남은 항목까지 결정했고, 주요 선택과 이유는 아래 "주요 선택" 절에 있습니다.
- "(예정)"이 붙은 파일과 디렉터리는 아직 없습니다.

## 기술 스택

| 영역 | 사용 기술 |
|---|---|
| 언어와 런타임 | Kotlin 2.4.21, JDK 21 |
| 프레임워크 | Spring Boot 4.2.0, Spring Data JPA(Hibernate 7.4) |
| DB와 스키마 | PostgreSQL 18(`postgres:18.7`), Flyway, `ddl-auto=validate` |
| 빌드 | Gradle 9.9.3(Kotlin DSL, wrapper 포함) |
| 테스트 | Kotest 6.2.7(단위 `DescribeSpec`, 통합 `BehaviorSpec`), Kotest Arb, Testcontainers |
| 부하 테스트 | k6 2.4.0(Docker 이미지) |
| 관측성 | Micrometer, Prometheus 3.13.5 |
| CI | GitHub Actions(PR과 `main` 푸시마다 `./gradlew build`) |

각 기술을 고른 근거와 고정한 버전은 [docs/05-tech-stack.md](./docs/05-tech-stack.md)에 있습니다.

## 주요 선택

과제 정의서와 샘플만으로 정할 수 없었던 부분은 현업 담당자에게 질문했습니다. 답변은 "알림 지연은 4장의 '적재 완료부터 콘솔 출력까지 p95 10초 이내'를 기준으로 보고, 그 밖에는 별도 조건이 없으니 필요한 가정을 두고 진행하라"는 것이었습니다([docs/08](./docs/08-questions-for-practitioners.md)). 그래서 아래처럼 정했습니다. 근거 열의 S-NN은 [docs/02](./docs/02-spec-ambiguities.md), D-NN은 [docs/03](./docs/03-design-considerations.md), E-NN은 [docs/09](./docs/09-erd.md)의 항목이며, 선택지와 트레이드오프는 그 문서에 있습니다.

| 항목 | 선택 | 이유 | 근거 |
|---|---|---|---|
| 알림 지연 기준 | §4의 "적재 완료 → 콘솔 출력 p95 10초". 적재 완료는 원본 행을 커밋한 시점 | 현업 답변이 §4를 기준으로 삼았고, 느린 입금예정일 계산을 이 구간 밖에 둘 수 있습니다. | S-01 |
| 쓰기 경로 | 원본 행을 입금예정일 없이 먼저 커밋하고, 입금예정일은 별도 스케줄러가 채움 | 느린 저장 작업이 알림 지연에 더해지지 않습니다. | D-01 |
| 중복 판단 | 승인과 취소 테이블마다 (source, source_txn_id) 유일 제약 | 출처 안의 고유성만 가정하는 가장 단순한 키이고, 인스턴스가 여러 개여도 DB가 중복을 막습니다. | S-09, D-03 |
| 취소 | 승인은 `revenue`, 취소는 `revenue_claim`에 따로 쌓고 (source, source_txn_id)로 연결. 같은 키의 취소가 있으면 취소된 거래이고, 취소가 먼저 온 거래는 승인이 늦게 와도 알리지 않음 | 적재가 INSERT만으로 끝나 여러 인스턴스에서도 행 잠금 경합이 없고, 도착 순서와 상관없이 두 레코드의 원문이 남습니다. | S-10, S-12, E-7 |
| 같은 키의 다른 내용 | 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 응답, 로그, 지표로 드러냄 | 드물게 일어나는 이상이라 단순하게 처리합니다. 이 경우의 원문은 남지 않습니다. | E-8 |
| 지원하는 상태 | 표준 `status`는 APPROVED와 CANCELED만 받음. 그 밖의 값은 그 레코드만 INVALID | 의미를 모르는 상태를 추측해 저장하지 않습니다. 원천의 세부 상태는 원문에 남습니다. | E-10 |
| 첫 매출 판정 | 시스템에 먼저 저장된 승인 건. 영업일이 오늘(KST)이고 금액이 0보다 큰 건만 대상, 네이버 배송비 라인은 제외. 이미 알린 거래가 취소돼도 다시 알리지 않음 | 출력한 알림은 고칠 수 없으므로 더 이른 거래를 기다리지 않고, "오늘 첫 매출"이라는 문구와 동작을 맞춥니다. | S-02, S-03, S-11, S-12 |
| 알림 정확히 1회 | 사업장·영업일 유일 제약을 둔 알림 대기 행(트랜잭셔널 아웃박스)을 매출과 같은 트랜잭션에 저장 | 누락과 중복을 모두 막아야 합니다. 출력 직후 기록하기 전에 프로세스가 멈추는 구간에서만 다시 출력될 수 있습니다. | D-02 |
| 입금예정일 | business_date 다음 날부터 주말과 관공서 공휴일을 뺀 두 번째 영업일. 취소 행도 같은 규칙(차감 예정일). 채널이 준 정산일은 원문으로만 보존. 공휴일 데이터가 없는 연도에 닿으면 계산하지 않고 대기 | 알림 단위와 같은 날짜 하나로 계산하고, 정의서의 "+2 영업일" 규칙을 그대로 따릅니다. 공휴일을 모른 채 계산한 틀린 값을 저장하지 않습니다. | S-05~S-08, E-11 |
| 상호명 | 운영에는 사업장 테이블이 이미 있다고 가정. 이 저장소에서는 같은 역할의 테이블과 샘플 상호명으로 재현. 테이블에 없는 사업장은 "사업장 1001" 같은 대체 문구로 출력 | 카드와 네이버 레코드에는 상호명이 없습니다. | S-13 |
| 알림 문구 | 제목과 본문 두 줄, "오늘도 힘내세요!" 포함, 시각은 KST HH:mm, 채널 이름은 코드의 표에서 가져옴(KB·현대·BC 카드 이름은 가정), 네이버의 00:00은 그대로 출력 | 정의서 템플릿을 그대로 따르고, 받은 값을 보정하지 않습니다. | S-04, S-14, S-15 |
| 금액 | amount를 그대로 저장하고 알림에 사용 | 원문을 보존합니다. 채널별 구성식은 추론이어서 검증이나 재계산에 쓰지 않습니다. | S-18 |
| 민감 필드 | card_number는 저장하지 않음. 승인번호와 가맹점번호는 저장하되 로그·콘솔·오류 메시지에 출력하지 않음 | 알림, 중복 판단, 입금예정일 어디에도 card_number가 필요하지 않습니다. | D-10 |
| 규모 | 무상태 인스턴스 여러 개와 PostgreSQL 하나, 하루 수백만 건 기준. 주기 작업은 `FOR UPDATE SKIP LOCKED`로 나눠 처리. 파티셔닝은 아직 하지 않음. 메시지 큐는 도입 여부를 검토 중 | 정확성이 인스턴스가 하나라는 가정에 기대지 않게 합니다. | D-07, E-4 |
| 시간대 | JVM, DB, Clock 모두 Asia/Seoul. 시각 컬럼은 timestamptz | "오늘"과 영업일 판정이 실행 환경에 따라 달라지지 않습니다. | D-09 |
| 범위 밖 | 만나서결제와 카드 승인의 이중 적재 | 두 레코드의 ID가 달라 추정 매칭이 필요하고, 오탐 위험이 큽니다. | S-11 |

## 사전 준비

| 필요한 것 | 용도 | 비고 |
|---|---|---|
| Docker Desktop(또는 Docker Engine과 Docker Compose 2.2.0 이상) | 로컬 실행 시 PostgreSQL·Prometheus, 테스트 시 Testcontainers, 부하 테스트 시 k6 | 명령을 실행하기 전에 Docker 데몬이 켜져 있어야 합니다. |
| JDK 17 이상 | Gradle wrapper 실행 | 빌드와 테스트는 Gradle 툴체인이 고정한 JDK 21로 실행합니다. 로컬에 JDK 21이 없으면 Gradle이 내려받습니다. |

Gradle, PostgreSQL, Prometheus, k6는 따로 설치하지 않아도 됩니다.

## 실행

```bash
./gradlew bootRun
```

- Spring Boot의 Docker Compose 지원이 `compose.yaml`의 PostgreSQL과 Prometheus 컨테이너를 띄우고, DB 접속 정보를 애플리케이션에 자동으로 연결합니다.
- 애플리케이션이 시작할 때 Flyway가 `src/main/resources/db/migration`의 마이그레이션(스키마와 공휴일)을 적용하고, Hibernate가 엔티티와 스키마가 맞는지 검증합니다(`ddl-auto=validate`).
- `bootRun`은 `local` 프로파일로 실행됩니다. 이 프로파일에서는 `src/main/resources/db/seed`의 과제 샘플 사업장(상호명 세 건)도 함께 넣습니다. 운영에는 사업장 테이블이 이미 채워져 있다고 가정하므로, 샘플 데이터는 운영 마이그레이션 위치에 두지 않았습니다([docs/09](./docs/09-erd.md) E-6).
- 시간대는 모두 KST입니다. 애플리케이션은 시작할 때 JVM 기본 시간대를 `Asia/Seoul`로 바꾸고, PostgreSQL 컨테이너도 `timezone=Asia/Seoul`로 뜹니다([docs/03](./docs/03-design-considerations.md) D-09).
- DB에 직접 접속하려면 `docker compose exec postgres psql -U revenue -d revenue`를 실행합니다. PostgreSQL의 호스트 포트는 실행할 때마다 임의로 정해집니다.
- 애플리케이션을 멈추면(`Ctrl+C`) 컨테이너도 멈춥니다(`docker compose stop`). 컨테이너까지 지우려면 `docker compose down`을 실행합니다.

| 주소 | 내용 |
|---|---|
| http://localhost:8080 | 애플리케이션. API 명세는 적재 API를 구현한 뒤 이 README에 추가합니다([docs/03](./docs/03-design-considerations.md) D-05). |
| http://localhost:8080/actuator/health | 상태 확인 |
| http://localhost:8080/actuator/prometheus | Micrometer 지표(Prometheus 형식) |
| http://localhost:9090 | Prometheus. `prometheus/prometheus.yml` 설정에 따라 `/actuator/prometheus`에서 애플리케이션 지표를 5초 간격으로 수집합니다. |

## 테스트

```bash
./gradlew test
```

- 단위 테스트는 Kotest `DescribeSpec`, 통합 테스트는 Kotest `BehaviorSpec`으로 작성합니다.
- 통합 테스트는 Testcontainers로 `postgres:18.7` 컨테이너를 `timezone=Asia/Seoul`로 띄우므로 Docker가 켜져 있어야 합니다. 테스트 JVM은 `-Duser.timezone=Asia/Seoul`로 실행합니다.
- 테스트도 `local` 프로파일로 실행되어 샘플 사업장이 들어갑니다.
- 지금 있는 테스트는 세 개입니다. `TimeConfigSpec`(단위)은 Clock의 시간대를, `ApplicationSmokeSpec`(통합)은 컨텍스트 로딩, JVM·DB 세션 시간대, actuator 엔드포인트를, `SchemaSpec`(통합)은 마이그레이션 적용 이력, 공휴일, 샘플 사업장, 유일·CHECK 제약, 부분 인덱스를 확인합니다.
- 과제 정의서 §2의 샘플 14건은 원문 JSON 그대로 테스트 픽스처로 씁니다.
- 스펙 하나만 실행하려면 `./gradlew test --tests '*스펙이름*'`처럼 필터를 줍니다.

## 부하 테스트

k6를 설치하지 않고 Docker 이미지로 실행합니다. 애플리케이션을 `./gradlew bootRun`으로 띄운 상태에서 실행합니다.

```bash
docker run --rm -i \
  -e BASE_URL=http://host.docker.internal:8080 \
  grafana/k6:2.4.0 run - < load-test/<스크립트>.js
```

- 컨테이너 안의 k6는 `host.docker.internal`로 호스트의 애플리케이션에 접근합니다.
- 스크립트(`load-test/`, 예정)는 관측 지표와 지연 측정 구간을 정한 뒤([docs/03](./docs/03-design-considerations.md) D-06) 추가합니다. k6 결과의 HTTP 지연은 과제가 요구하는 "적재 → 알림 출력" 지연과 다르므로, 그 지연은 Prometheus에서 애플리케이션 지표로 확인합니다.

## 저장소 구조

```text
.
├── .github/workflows/
│   ├── ci.yml                 # CI: ./gradlew build
│   └── claude-review.yml      # PR 자동 리뷰(Claude)
├── CLAUDE.md                  # 과제 전용 AI 에이전트 지침
├── README.md
├── docs/                      # 요구사항, 분석, 설계, 기술 스택, AI 활용 기록
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew, gradle/wrapper/   # Gradle wrapper 9.9.3
├── compose.yaml               # postgres:18.7, prom/prometheus:v3.13.5
├── prometheus/prometheus.yml  # Prometheus 수집 설정
├── load-test/                 # (예정) k6 스크립트
└── src/
    ├── main/kotlin/           # 애플리케이션 코드
    ├── main/resources/        # application.yaml, application-local.yaml
    ├── main/resources/db/migration/  # Flyway 마이그레이션 = 제출 스키마(V1 스키마, V2 공휴일)
    ├── main/resources/db/seed/       # 로컬·테스트 전용 샘플 사업장
    ├── test/kotlin/           # Kotest 스펙
    └── test/resources/        # (예정) §2 샘플 JSON 픽스처
```

## 문서

| 문서 | 내용 |
|---|---|
| [00-assignment.md](./docs/00-assignment.md) | 과제 정의서의 요구사항 정리 |
| [01-sample-data.md](./docs/01-sample-data.md) | 샘플 데이터 14건 분석 |
| [02-spec-ambiguities.md](./docs/02-spec-ambiguities.md) | 스펙의 모호한 지점과 결정 상태 |
| [03-design-considerations.md](./docs/03-design-considerations.md) | 설계 쟁점과 선택지 |
| [04-domain-notes.md](./docs/04-domain-notes.md) | 카드·배달앱·스마트스토어 도메인 메모 |
| [05-tech-stack.md](./docs/05-tech-stack.md) | 기술 스택과 버전 결정 근거 |
| [06-submission-and-ai-usage.md](./docs/06-submission-and-ai-usage.md) | 제출 요건, 커밋 방침, AI 도구 목록 |
| [07-ai-review-log.md](./docs/07-ai-review-log.md) | AI 결과를 고치거나 버린 기록 |
| [08-questions-for-practitioners.md](./docs/08-questions-for-practitioners.md) | 현업에게 확인할 질문, 답이 없을 때의 가정, 사용자가 정한 항목 |
| [09-erd.md](./docs/09-erd.md) | ERD와 테이블 설계 |

## 작업 방식

- 모든 변경은 브랜치에서 원자적인 커밋으로 나누고, PR을 거쳐 `main`에 merge commit으로 반영합니다. PR은 GitHub Actions CI(`./gradlew build`)가 통과해야 머지합니다. 커밋을 하나로 합치거나(squash) 이력을 다시 쓰지 않습니다. 규칙은 [CLAUDE.md](./CLAUDE.md)의 "브랜치, 커밋, PR" 절에 있습니다.
- AI 도구는 Claude Code를 사용합니다. 단계별 도구와 모델은 [docs/06](./docs/06-submission-and-ai-usage.md) 4절에 기록합니다.

## AI 결과 검토

AI가 낸 결과를 고치거나 버린 기록은 [docs/07-ai-review-log.md](./docs/07-ai-review-log.md)에 쌓고 있습니다. [docs/07](./docs/07-ai-review-log.md)의 결정 07-1에 따라, 제출 전에 이 절에 전 항목의 요약 표(번호, 요약, 처리, 검출 주체)를 두고 상세 내용은 docs/07로 링크합니다.
