# 통합 매출 적재 및 당일 첫 매출 알림

카드(신한·KB국민·현대·BC), 배달앱(배달의민족·쿠팡이츠·요기요), 네이버 스마트스토어 매출을 하나의 표준 포맷으로 받아 API로 단일 테이블에 적재하는 과제입니다. 적재한 데이터를 기준으로 사업장·영업일마다 "오늘 첫 매출" 알림을 콘솔에 정확히 1회 출력하고, 매출마다 입금예정일을 계산합니다. 요구사항 전문은 [docs/00-assignment.md](./docs/00-assignment.md)에 있습니다.

## 현재 상태 (2026-12-03)

- 저장소에는 아직 문서만 있고, 애플리케이션 코드와 Gradle 프로젝트는 없습니다.
- 기술 스택은 정했습니다([docs/05-tech-stack.md](./docs/05-tech-stack.md)). 스펙 해석과 설계 쟁점은 대부분 아직 정하지 않았습니다([docs/02](./docs/02-spec-ambiguities.md), [docs/03](./docs/03-design-considerations.md)).
- 아래 "실행", "테스트", "부하 테스트" 절의 명령은 프로젝트 골격을 추가한 뒤부터 동작합니다. "(예정)"이 붙은 파일과 디렉터리도 아직 없습니다.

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

각 기술을 고른 근거와 고정한 버전은 [docs/05-tech-stack.md](./docs/05-tech-stack.md)에 있습니다.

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

- Spring Boot의 Docker Compose 지원이 `compose.yaml`(예정)의 PostgreSQL과 Prometheus 컨테이너를 띄우고, DB 접속 정보를 애플리케이션에 자동으로 연결합니다.
- 애플리케이션이 시작할 때 Flyway가 `src/main/resources/db/migration`(예정)의 마이그레이션을 적용하고, Hibernate가 엔티티와 스키마가 맞는지 검증합니다(`ddl-auto=validate`).
- 애플리케이션을 멈추면(`Ctrl+C`) 컨테이너도 멈춥니다(`docker compose stop`). 컨테이너까지 지우려면 `docker compose down`을 실행합니다.

| 주소 | 내용 |
|---|---|
| http://localhost:8080 | 애플리케이션. API 명세는 설계([docs/03](./docs/03-design-considerations.md) D-05)를 정한 뒤 이 README에 추가합니다. |
| http://localhost:8080/actuator/health | 상태 확인 |
| http://localhost:8080/actuator/prometheus | Micrometer 지표(Prometheus 형식) |
| http://localhost:9090 | Prometheus. `/actuator/prometheus`에서 애플리케이션 지표를 수집합니다(수집 설정은 예정). |

## 테스트

```bash
./gradlew test
```

- 단위 테스트는 Kotest `DescribeSpec`, 통합 테스트는 Kotest `BehaviorSpec`으로 작성합니다.
- 통합 테스트는 Testcontainers로 `postgres:18.7` 컨테이너를 띄우므로 Docker가 켜져 있어야 합니다.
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
├── CLAUDE.md                  # 과제 전용 AI 에이전트 지침
├── README.md
├── docs/                      # 요구사항, 분석, 설계, 기술 스택, AI 활용 기록
├── build.gradle.kts           # (예정)
├── settings.gradle.kts        # (예정)
├── gradlew, gradle/wrapper/   # (예정) Gradle wrapper 9.9.3
├── compose.yaml               # (예정) postgres:18.7, prom/prometheus:v3.13.5
├── prometheus/prometheus.yml  # (예정) Prometheus 수집 설정
├── load-test/                 # (예정) k6 스크립트
└── src/
    ├── main/kotlin/           # (예정)
    ├── main/resources/db/migration/  # (예정) Flyway 마이그레이션 = 제출 스키마
    ├── test/kotlin/           # (예정) Kotest 스펙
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

## 작업 방식

- 모든 변경은 브랜치에서 원자적인 커밋으로 나누고, PR을 거쳐 `main`에 merge commit으로 반영합니다. 커밋을 하나로 합치거나(squash) 이력을 다시 쓰지 않습니다. 규칙은 [CLAUDE.md](./CLAUDE.md)의 "브랜치, 커밋, PR" 절에 있습니다.
- AI 도구는 Claude Code를 사용합니다. 단계별 도구와 모델은 [docs/06](./docs/06-submission-and-ai-usage.md) 4절에 기록합니다.

## AI 결과 검토

AI가 낸 결과를 고치거나 버린 기록은 [docs/07-ai-review-log.md](./docs/07-ai-review-log.md)에 쌓고 있습니다. 이 절에 어떤 형태로 옮길지는 [docs/07](./docs/07-ai-review-log.md)의 결정 07-1에서 정합니다.
