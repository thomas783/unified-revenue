# 기술 스택

> 상태: 결정 (2026-12-03, 2026-12-04 갱신). 사용자가 2026-12-03에 기술 스택을 정했고, 오케스트레이터가 같은 날 버전과 호환성을 공식 출처로 확인해 고정값을 정했습니다. 2026-12-02 초안의 선택지 비교는 이 문서의 커밋 이력에 남아 있습니다.

> 확인 일자: 2026-12-02(1차 조사), 2026-12-03(결정 시점 재확인과 추가 도구 조사). 버전, 지원 종료일, 호환성은 출처에서 직접 확인한 값이고, 출처 목록은 문서 끝에 있습니다. 코드를 실행해 확인하지 못한 호환성은 "확인 필요"로 표시하고 [14절](#14-확인-필요)에 모았습니다.

## 읽는 법

- "사용자 결정"은 사용자가 직접 고른 항목이고, "오케스트레이터 결정"은 사용자가 고른 도구 안에서 버전이나 구성을 확인 결과에 따라 정한 항목입니다. 오케스트레이터 결정은 사용자가 바꿀 수 있습니다.
- 과제 정의서는 절 번호(§5 등)로 가리키고, 추론한 내용에는 "추론:"을 붙입니다.
- 스펙 해석과 테이블 설계는 [SPEC_DECISIONS](./SPEC_DECISIONS.md)와 [DESIGN_DECISIONS](./DESIGN_DECISIONS.md)에서 다룹니다. 이 문서는 그 결정을 담을 기술만 다룹니다.

## 1. 결정 요약

| ID | 항목 | 결정 | 고정값 | 결정 주체 |
|---|---|---|---|---|
| TS-1 | "유지보수되고 있는 버전"의 기준 | 해소: Boot 4.2는 OSS 지원 기간 안에 있으므로, OSS 기준과 상용 지원 기준 어느 쪽으로 보아도 유지보수 버전입니다. | | |
| TS-2 | Spring Boot | 4.2 라인 | 4.2.0 | 사용자 |
| TS-3 | JDK | 21 LTS, Gradle 툴체인으로 고정 | 21 | 사용자 |
| TS-4 | Kotlin | Boot BOM이 관리하는 버전 | 2.4.21 | 오케스트레이터 |
| TS-5 | RDB | PostgreSQL 18 | 이미지 `postgres:18.7` | 사용자(제품), 오케스트레이터(버전) |
| TS-6 | 스키마 관리 | Flyway 마이그레이션, `ddl-auto=validate` | Flyway 12.11.0(BOM) | 사용자 |
| TS-7 | 빌드 도구 | Gradle Kotlin DSL | wrapper 9.9.3 | 사용자(Gradle), 오케스트레이터(Kotlin DSL) |
| TS-8 | 통합 테스트 DB | Testcontainers와 Docker | Testcontainers 2.0.5(BOM) | 사용자 |
| TS-9 | 테스트 프레임워크 | Kotest. 단위 테스트는 `DescribeSpec`, 통합 테스트는 `BehaviorSpec` | Kotest 6.2.7, `kotest-runner-junit6` | 사용자(도구, 스펙 스타일), 오케스트레이터(버전, 러너) |
| TS-10 | 테스트 데이터 생성 | Kotest Arb(`kotest-property`) | 6.2.7 | 사용자 |
| TS-11 | 부하 테스트 | k6, Docker 이미지로 실행 | `grafana/k6:2.4.0` | 사용자(도구), 오케스트레이터(버전) |
| TS-12 | 관측성 | Micrometer와 Prometheus. Prometheus 서버는 compose로 함께 띄웁니다. | Micrometer 1.18.0(BOM), `prom/prometheus:v3.13.5` | 사용자(도구, 서버 포함), 오케스트레이터(버전) |
| TS-13 | 로컬 실행 | Docker Compose와 Spring Boot Docker Compose 지원 | `compose.yaml`에 PostgreSQL과 Prometheus | 사용자(Docker), 오케스트레이터(구성) |
| TS-14 | CI | GitHub Actions. PR과 `main` 푸시마다 `./gradlew build`. PR마다 Claude 코드 리뷰(16.1절) | `actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`, `anthropics/claude-code-action@v1`, 러너 `ubuntu-24.04` | 사용자(도구), 오케스트레이터(구성) |

Spring Boot BOM이 관리하는 의존성(Kotlin, Hibernate, Flyway, Testcontainers, Micrometer 등)은 빌드 파일에 버전을 적지 않습니다. BOM 밖에 있는 Kotest만 `kotest-bom`으로 버전을 고정합니다.

## 2. §5 원문

> - Spring / Spring Boot (Spring이나 JDK의 제약사항은 없지만, 유지보수되고 있는 버전을 사용 부탁 드립니다.)
> - JPA
> - Kotlin (Option): 사용가능하면 Kotlin으로 개발 부탁 드립니다.
> - RDB 연동 및 설계 (테이블 스키마도 함께 제출해주세요.)
> - 이 외 필요한 추가 기술 스택은 자유롭게 선택해 진행해주세요.

§5 전체 맥락은 [ASSIGNMENT](./ASSIGNMENT.md)에 있습니다. 추론: §7이 의사 결정을 중시하므로, "추가 기술 스택"(TS-9~TS-13)도 고른 근거를 남깁니다.

## 3. Spring Boot 4.2.0 (TS-2)

### 3.1 지원 일정 (2026-12-03 재확인)

| 라인 | 최신 패치 | OSS 지원 종료 | 상용 지원 종료 |
|---|---|---|---|
| 3.5 | 3.5.16 | 2026-06-30 (종료) | 2032-06-30 |
| 4.0 | 4.0.10 | 2026-12-31 | 2027-12-31 |
| 4.1 | 4.1.3 | 2027-07-31 | 2028-07-31 |
| 4.2 | 4.2.0 (2026-11-19) | 2027-12-31 | 2028-12-31 |

- 4.2를 고른 근거: 지원 기간이 가장 길고, Spring Initializr의 기본값이라 생성한 골격을 그대로 쓸 수 있습니다.
- 감수한 위험: 4.2.0은 라인의 첫 릴리스입니다. 4.2.0에서 막히는 결함을 만나면 4.1.3으로 내리고, 그 경위를 [AI_REVIEW_LOG](./AI_REVIEW_LOG.md)이나 README에 남깁니다.
- 4.2에서 이 과제와 관련된 변경은 `RestTemplate` 지원의 deprecation 정도입니다. 테스트에서 HTTP를 호출할 때는 JDK `java.net.http.HttpClient`로 요청 본문 문자열을 그대로 보냅니다.

### 3.2 4.2.0 BOM이 관리하는 주요 버전

| 항목 | 버전 | 비고 |
|---|---|---|
| Spring Framework | 7.1.0 | |
| Hibernate ORM | 7.4.15.Final | PostgreSQL 14 이상을 지원합니다. |
| Kotlin | 2.4.21 | |
| Jackson 3 (`jackson-bom`) | 3.1.8 | |
| Flyway | 12.11.0 | 12.x의 마지막 릴리스입니다. |
| PostgreSQL JDBC | 42.7.14 | |
| Testcontainers | 2.0.5 | 2026-12-03 기준 최신입니다. |
| Micrometer | 1.18.0 | 2026-11-19 릴리스입니다. |
| Prometheus Java client (`prometheus-metrics-*`) | 1.10.0 | |
| JUnit (`junit-bom`) | 6.1.3 | Kotest 러너 선택에 영향을 줍니다(10.1절). |
| Kotest | 관리하지 않음 | 직접 고정합니다. |

## 4. JDK 21 (TS-3)

- 21은 LTS이고, Eclipse Temurin 기준 보안 지원이 2031-09-30까지입니다. Boot 4.2.0은 Java 17 이상 27 이하를 지원합니다.
- 작업 환경의 기본 JDK는 17.0.14입니다. 그래서 Gradle 툴체인으로 21을 고정하고, `settings.gradle.kts`에 `org.gradle.toolchains.foojay-resolver-convention` 플러그인을 적용해 로컬에 JDK 21이 없으면 내려받게 합니다. Initializr가 생성한 `settings.gradle.kts`에는 이 플러그인이 없으므로 직접 추가합니다.
- Gradle 9.9.3 자체는 JVM 17~27에서 실행됩니다. 따라서 Gradle을 실행할 JDK(17 이상)만 있으면, 빌드와 테스트는 툴체인의 JDK 21로 진행됩니다.

## 5. Kotlin 2.4.21 (TS-4)

- Spring Boot 4.x가 요구하는 하한은 Kotlin 2.2입니다. 4.2.0 BOM은 2.4.21을 관리하고, Initializr는 `kotlin("jvm")`, `kotlin("plugin.spring")`, `kotlin("plugin.jpa")`를 모두 2.4.21로 생성합니다. Kotlin Gradle 플러그인 버전은 BOM이 정하지 않으므로 `plugins` 블록에 같은 값을 적습니다.
- Spring Framework 7.0부터 nullness 애너테이션이 JSpecify로 바뀌었습니다. 릴리스 노트는 "Spring Framework Kotlin APIs nullability may have changed, requiring code changes in Kotlin projects."라고 경고합니다. 추론: Boot 3 기준으로 쓰인 Kotlin 예제는 nullability 때문에 그대로 컴파일되지 않을 수 있습니다.
- Initializr 골격에는 `@Entity`를 open으로 만드는 `allOpen` 설정이 없어서, JPA 엔티티를 open으로 컴파일하도록 `build.gradle.kts`에 추가했습니다.

## 6. Boot 4에서 코드에 영향을 주는 변경

### 6.1 Boot 3 관용구와 Boot 4 관용구

| 영역 | Boot 3 시절 관용구 | Boot 4.x 기준 | 근거 |
|---|---|---|---|
| 웹 스타터 | `spring-boot-starter-web` | `spring-boot-starter-webmvc` | 마이그레이션 가이드. 4.2.0에도 `spring-boot-starter-web`이 게시되어 있지만 POM 설명에 "deprecated in favor of spring-boot-starter-webmvc"라고 적혀 있습니다. |
| 테스트 스타터 | `spring-boot-starter-test` 하나 | 기술별 테스트 스타터(`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-flyway-test` 등) | 마이그레이션 가이드: "all test "starter" POMs bring `spring-boot-starter-test` transitively." |
| 목 빈 | `@MockBean`, `@SpyBean` | `@MockitoBean`, `@MockitoSpyBean` | 마이그레이션 가이드: "Spring Boot's `@MockBean` and `@SpyBean` support has been removed in this release" |
| JSON 라이브러리 | `com.fasterxml.jackson.databind.*`, `com.fasterxml.jackson.module:jackson-module-kotlin` | `tools.jackson.*`, `tools.jackson.module:jackson-module-kotlin` | 마이그레이션 가이드: "Spring Boot now uses Jackson 3 as its preferred JSON library." |
| JSON 애너테이션 | `com.fasterxml.jackson.annotation.*` | 그대로 `com.fasterxml.jackson.annotation.*` | `jackson-databind` 3.1.8 POM 주석: "Annotations remain at Jackson 2.x group id" |
| 매퍼 커스터마이징 | `ObjectMapper` 빈 정의, `Jackson2ObjectMapperBuilderCustomizer` | `JsonMapper` 빈 정의, `JsonMapperBuilderCustomizer` | 마이그레이션 가이드: "defining an `ObjectMapper` bean is no longer sufficient." |
| Flyway | `flyway-core` 단독 의존성 | `spring-boot-starter-flyway`와 `org.flywaydb:flyway-database-postgresql` | 마이그레이션 가이드, Spring Boot how-to 문서 |
| `@EntityScan` | `org.springframework.boot.autoconfigure.domain.EntityScan` | `org.springframework.boot.persistence.autoconfigure.EntityScan` | 마이그레이션 가이드 |
| HTTP 테스트 클라이언트 | `TestRestTemplate` 자동 구성 | `RestTestClient` 권장. `TestRestTemplate`은 `@AutoConfigureTestRestTemplate`이 필요하고, 4.2에서 `RestTemplate`이 deprecated 되었습니다. | 마이그레이션 가이드, 4.2 릴리스 노트 |
| AOP 스타터 | `spring-boot-starter-aop` | `spring-boot-starter-aspectj` | 마이그레이션 가이드 |
| Testcontainers 모듈 | `org.testcontainers:postgresql`, `org.testcontainers.containers.PostgreSQLContainer` | `org.testcontainers:testcontainers-postgresql`, `org.testcontainers.postgresql.PostgreSQLContainer` | Testcontainers 2.0.0 릴리스 노트. 새 클래스는 제네릭이 아니라서 Kotlin에서 self-type 우회가 필요 없습니다. |

### 6.2 Hibernate ORM 7

| 항목 | 확인한 내용 | 근거 |
|---|---|---|
| JPA 버전 | "7.0 migrates to Jakarta Persistence 3.2 which is fairly disruptive." | Hibernate 7.0 마이그레이션 가이드 |
| 제거된 API | `Session#save`, `Session#update`, `Session#saveOrUpdate`가 제거되었고, `Session#delete`는 `Session#remove`로 대체되었습니다. | Hibernate 7.0 마이그레이션 가이드 |
| HQL 멱등 삽입 | insert 문의 conflict 절(`JpaConflictClause`, @since 6.5)이 7.x에도 있어서, `insert ... on conflict ... do nothing`을 네이티브 SQL 없이 표현할 수 있습니다. | Hibernate 7.1 Javadoc |
| JSON 컬럼 매핑 | `Jackson3JsonFormatMapper`는 7.3과 7.4 Javadoc에 있습니다. Jackson 3만 있을 때 자동으로 선택되는지는 확인하지 못했습니다(확인 필요). | Hibernate 7.3·7.4 Javadoc |

멱등 삽입을 HQL, 네이티브 SQL, 조회 후 삽입 가운데 무엇으로 구현할지는 [DESIGN_DECISIONS](./DESIGN_DECISIONS.md)의 D-03에서 정합니다.

### 6.3 AI 도구가 Boot 3 관용구를 내놓기 쉬운 이유

- 추론: Boot 3.x는 약 3년 동안 주력 라인이었으므로, 모델이 학습한 공개 예제도 Boot 2·3 기준에 치우쳐 있을 가능성이 큽니다.
- 추론: 일부 실수는 빌드에서 걸러지지 않습니다. `@MockBean`은 제거되었으므로 컴파일 오류가 나지만, `spring-boot-starter-web`은 deprecated 상태로 남아 있어서 그대로 빌드됩니다. Jackson 2가 다른 의존성을 따라 클래스패스에 들어오면 `com.fasterxml.jackson.databind.ObjectMapper`도 컴파일되므로, Spring MVC가 쓰지 않는 매퍼를 설정하는 실수가 드러나지 않을 수 있습니다.
- 대응: 골격은 Initializr로 생성하고, `CLAUDE.md`에 Boot 3 관용구 금지 규칙을 두고, §2 샘플 JSON을 원문 그대로 API에 보내는 바인딩 테스트로 직렬화 계층을 확인합니다. AI가 낸 Boot 3 관용구를 고친 내역은 [AI_REVIEW_LOG](./AI_REVIEW_LOG.md)에 남깁니다.

## 7. PostgreSQL 18 (TS-5)

### 7.1 고른 근거

| 요구 | 근거 | PostgreSQL에서 쓰는 기능 |
|---|---|---|
| 같은 거래는 한 번만 저장 | §1 목표 2, 성공 지표 "중복 적재율 0% (멱등 키 기준)" | 충돌 대상을 지정하는 `INSERT ... ON CONFLICT`. 지정한 제약의 충돌만 건너뜁니다. |
| 알림은 사업장·영업일당 1회 | §1 목표 3, §3 | 유니크 제약. 매출 테이블 안에서 처리한다면 부분 유니크 인덱스(`ON CONFLICT`가 `index_predicate`로 추론) |
| 채널마다 다른 필드 | §2: 공통 필드 8개, 채널별 필드 합집합 27개 | `jsonb` 컬럼 |
| 배치 삽입 | 배열 요청 | SEQUENCE 기반 ID. Hibernate JDBC 배치가 가능합니다. |
| 앞자리 0 식별자 | §2.1 50001의 `merchant_number` "0012345678" 등 | 문자열 컬럼(DB 제품과 무관) |

- MySQL은 `INSERT IGNORE`가 중복 키 외의 오류도 경고로 바꾸고, 시퀀스가 없어 IDENTITY를 주로 쓰므로 Hibernate 배치 삽입이 되지 않습니다. H2는 upsert·JSON·잠금 문법이 운영 DB와 달라 "RDB 연동 및 설계"를 보여 주기 어렵습니다.

### 7.2 버전과 이미지

- 이미지는 `postgres:18.7`로 고정하고, `compose.yaml`과 Testcontainers 설정에 같은 태그를 씁니다. 18.7은 2026-11-12에 나온 18의 최신 마이너이고, 18의 지원 종료일은 2030-11-14입니다.
- Initializr는 이미지 태그를 `postgres:latest`로 생성합니다. 그런데 PostgreSQL 19가 2026-11-19에 나오면서, 2026-12-03 현재 `latest`는 19.0을 가리킵니다. Flyway 문서의 지원 목록은 PostgreSQL 12~18이고, Flyway 12.11.0 소스에서도 검증된 최신 메이저는 18입니다(19에서는 경고 로그만 남김). Hibernate 7.4.15의 CI도 14~18만 다룹니다. 그래서 `latest`를 쓰지 않습니다.
- `18`처럼 메이저만 고정하면 보안 패치를 자동으로 받지만, 실행 시점마다 버전이 달라질 수 있습니다. 리뷰어 환경에서 같은 결과를 내는 쪽을 우선해 `18.7`로 고정했습니다.
- 태그 `18.7`은 Debian trixie 이미지이고 arm64와 amd64를 모두 제공합니다. 추론: alpine 이미지는 musl을 쓰므로 locale과 collation이 Debian 이미지와 다를 수 있어서 쓰지 않습니다.
- 18 이미지부터 데이터 디렉터리가 바뀌었습니다. 볼륨을 붙인다면 `/var/lib/postgresql`에 붙여야 하고, 예전 경로(`/var/lib/postgresql/data`)에 무엇이든 붙어 있으면 초기화 단계에서 종료됩니다. Spring Boot 문서가 권하는 대로 compose에는 `pg_isready` 헬스체크를 둡니다.

## 8. 스키마 관리: Flyway와 `ddl-auto=validate` (TS-6)

- 마이그레이션 파일은 `src/main/resources/db/migration/V1__create_schema.sql` 하나이고, 스키마와 2026·2027년 공휴일을 함께 담습니다. 이 파일이 §5가 요구하는 "테이블 스키마"이며, README에서 경로와 테이블별 역할을 안내합니다. 처음에는 V1(스키마), V2(공휴일), V3(사업장 기본키 이름 변경), V4(승인과 취소를 `revenue` 한 테이블로 합침) 네 파일이었습니다. 제출 전까지 배포한 적이 없으므로 2026-12-04에 하나로 합쳤습니다(사용자). 앞으로 스키마를 바꿀 때는 새 버전 파일을 추가합니다.
- 의존성은 `spring-boot-starter-flyway`와 `org.flywaydb:flyway-database-postgresql`입니다. Flyway 10부터 DB 지원이 별도 모듈로 나뉘었으므로 DB 모듈이 빠지면 안 됩니다.
- `spring.jpa.hibernate.ddl-auto=validate`로 두어, 엔티티와 마이그레이션이 어긋나면 애플리케이션 시작 단계에서 드러나게 합니다. Spring Boot how-to 문서는 스키마 생성 수단을 하나만 쓰라고 권하므로 `schema.sql`은 쓰지 않습니다.
- Flyway 12.11.0은 12.x의 마지막 릴리스이고 13.x가 따로 나와 있지만, Boot BOM이 관리하는 버전을 그대로 씁니다. 13.13.0도 PostgreSQL 18까지만 검증하므로 올릴 이유가 없습니다.
- 2026-12-04에 최종 스키마를 저장소 루트의 `db/schema.sql` 한 파일로도 두고, `SchemaTest`가 이 파일과 마이그레이션 결과의 구조(컬럼, 제약, 인덱스, 시퀀스, 주석)를 비교하게 했습니다(사용자). 같은 날 마이그레이션을 V1 하나로 합치면서 V1 자체가 최종 스키마가 되었으므로, 이 파일과 비교 테스트를 지웠습니다.

## 9. 빌드: Gradle Kotlin DSL (TS-7)

- 빌드 스크립트도 Kotlin으로 써서 언어를 통일합니다. Initializr의 `gradle-project-kotlin` 형식으로 생성하고, Gradle wrapper(9.9.3)를 저장소에 함께 커밋해 리뷰어가 Gradle을 따로 설치하지 않게 합니다.
- Kotest는 6.2.7부터 Gradle 9.9와 호환됩니다. 6.2.6 이하에서는 Gradle 9.9에서 `--tests` 필터와 test-retry가 동작하지 않아 모든 스펙이 실행되는 문제가 있었습니다. 따라서 Kotest 6.2.7이 하한입니다.

## 10. 테스트

### 10.1 Kotest 6.2.7 (TS-9)

| 항목 | 결정 | 근거 |
|---|---|---|
| 버전 | `testImplementation(platform("io.kotest:kotest-bom:6.2.7"))` | 6.2.7은 2026-11-11에 나온 최신 안정 버전입니다. Boot BOM이 관리하지 않으므로 직접 고정합니다. |
| 러너 | `io.kotest:kotest-runner-junit6` | Kotest가 6.1.0부터 JUnit 6용으로 내는 모듈입니다. `kotest-runner-junit5`는 JUnit Platform 1.13.4를 선언하지만, Boot 4.2.0은 JUnit 6.1.3을 관리합니다. 두 러너는 같은 엔진 클래스를 등록하므로, 문제가 생기면 junit5 러너로 한 줄만 바꾸면 됩니다. |
| 단언 | `io.kotest:kotest-assertions-core` | |
| Spring 연동 | `io.kotest:kotest-extensions-spring` | Kotest 6부터 확장은 `io.kotest` 그룹에서 core와 같은 버전으로 나옵니다. 예전 `io.kotest.extensions:kotest-extensions-spring`(1.3.0에서 멈춤)은 쓰지 않습니다. |
| Gradle 설정 | `useJUnitPlatform()`만 둡니다. | JVM 전용 프로젝트에는 `io.kotest` Gradle 플러그인이 필요 없습니다(Kotest 설정 문서). |
| 빼는 의존성 | `kotlin-test-junit5` | Kotest 단언이 `kotlin.test`를 대신합니다. |

스펙 스타일과 작성 규칙은 다음과 같습니다.

- 단위 테스트는 `DescribeSpec`(`describe`/`it`)으로 쓰고 Spring 컨텍스트를 띄우지 않습니다.
- 통합 테스트는 `BehaviorSpec`(`given`/`when`/`then`)으로 쓰고, `@SpringBootTest`, Testcontainers 설정 `@Import`, `SpringExtension`을 붙입니다. 두 스타일 모두 6.2.7에 있고 deprecated가 아닙니다.
- `SpringExtension`은 `@ApplyExtension(SpringExtension::class)`로 통합 테스트에만 적용합니다. 6.1.3부터 상위 클래스의 애너테이션도 찾으므로, 통합 테스트용 추상 기반 클래스에 한 번만 붙일 수 있습니다. 추론: 프로젝트 설정에 전역으로 등록하면 단위 스펙에도 Spring 확장이 적용되므로 그렇게 하지 않습니다.
- 생성자 주입은 `@ApplyExtension`이나 프로젝트 설정으로 확장을 등록했을 때만 동작합니다. 스펙 안에서 `extensions`를 재정의하는 방식으로는 생성자 주입이 되지 않습니다.
- 프로젝트 설정 클래스가 필요하면 `io.kotest.provided.ProjectConfig`에 둡니다. Kotest 6은 클래스패스 스캔을 없앴기 때문에, 위치가 틀리면 아무 경고 없이 무시됩니다.
- 트랜잭션 주의: 기본 모드에서는 리프 테스트마다 트랜잭션을 열고 롤백합니다. `BehaviorSpec`에서 리프는 `then`이므로, `given`과 `when` 본문에서 쓴 데이터는 테스트 트랜잭션 밖에서 실행되어 롤백되지 않습니다(Kotest 소스에서 추론). 동시성 테스트는 어차피 테스트 트랜잭션 없이 실제 커밋을 확인해야 하므로, 통합 테스트는 각 시나리오가 시작할 때 테이블을 비우는 방식으로 격리합니다(구현에서 이 방식으로 확정).
- 확인 필요: `kotest-extensions-spring` 6.2.7은 Spring 5.3.39를 기준으로 컴파일되었고, Kotest가 Spring 7이나 Boot 4와의 호환을 문서로 밝힌 적은 없습니다. 바이트코드로 확인한 결과 확장이 호출하는 Spring API는 7.1.0에 모두 그대로 있고, Boot 4와 Kotest 6.1.2를 함께 쓴 사용 사례(이슈 #5666)도 있습니다. 프로젝트 골격 PR에서 스모크 테스트로 확인합니다.

### 10.2 테스트 데이터: §2 샘플과 Kotest Arb (TS-10)

- §2 샘플 14건은 원문 JSON 그대로 픽스처 파일로 두고 씁니다(`CLAUDE.md` 테스트 원칙).
- 무작위 데이터가 필요하면 Kotest Arb(`io.kotest:kotest-property`, 6.2.7)를 씁니다. `Arb.bind<T>()`로 data class를 만들고 속성별 Arb를 바꿀 수 있으며, `Arb.stringPattern`으로 고정 형식 문자열을, `orNull()`로 nullable 값을 만듭니다. Kotest와 같은 버전으로 함께 릴리스되므로 호환성 위험이 없습니다. 단, `Arb.bind`가 value class를 지원하는지는 문서에 없습니다(확인 필요).
- 결정 경위: 사용자는 처음에 KotlinFixture(`com.appmattus.fixture`)를 골랐습니다. 검증해 보니 마지막 릴리스가 1.2.0(2021-10, Kotlin 1.5.31 기준)이었습니다. Kotest 연동 모듈 `fixture-kotest` 1.2.0이 호출하는 `BuildersKt.arbitrary(Function1)`는 Kotest 6.2.7에 없어서 `NoSuchMethodError`가 예상되었습니다. 본체에도 클래스패스 스캔 중 `NoClassDefFoundError`가 간헐적으로 나는 결함이 있었고, 이 결함은 미출시 버전에서만 고쳐졌습니다. 이 결과를 보고 사용자가 2026-12-03에 Kotest Arb로 바꿨습니다.
- Fixture Monkey(1.2.5)는 유지보수는 활발하지만, Kotest 플러그인이 Kotest 5.9.1 기준이라 Kotest 6과 맞지 않습니다. 또 `kotest-property` 6과 함께 쓰면 rgxgen 버전 충돌(1.4와 2.0)로 `@Pattern` 문자열 생성이 실패할 것으로 예상되어 고르지 않았습니다.

### 10.3 Testcontainers 2.0.5 (TS-8)

- Initializr가 생성하는 방식대로, `@TestConfiguration` 안에 `@Bean @ServiceConnection` `PostgreSQLContainer`를 두고 통합 테스트가 이를 `@Import`합니다. Spring Boot가 컨테이너 빈을 다른 빈보다 먼저 시작하고, 컨텍스트 캐시 단위로 한 번만 띄웁니다. 이미지는 `postgres:18.7`입니다.
- Testcontainers의 `@Testcontainers`/`@Container`는 JUnit Jupiter 확장이라 Kotest 스펙에서는 동작하지 않으므로 쓰지 않습니다. `spring-boot-testcontainers` 4.2.0은 JUnit에 의존하지 않습니다(POM과 등록 파일로 확인). 추론: 그래서 Kotest의 `SpringExtension`이 컨텍스트를 띄워도 `@ServiceConnection`이 동작합니다(확인 필요).
- 추론: Initializr가 넣는 `testcontainers-junit-jupiter`는 위 JUnit 확장만 제공하므로 필요 없을 가능성이 큽니다. 골격 PR에서 빼고 테스트가 통과하는지 확인합니다.
- `kotest-extensions-testcontainers`는 쓰지 않습니다. Spring Boot의 지원과 기능이 겹치고, HikariCP, `testcontainers-kafka`, `kafka-clients`까지 끌고 옵니다.
- Docker 29 호환: Docker Engine 29.0.0이 최소 API 버전을 1.44로 올리면서 Testcontainers 2.0.1 이하가 Docker를 찾지 못하는 문제가 있었고, 2.0.2와 2.0.3에서 고쳐졌습니다. 2.0.5는 API 1.44로 먼저 시도하고 실패하면 1.32로 내려갑니다. 이후 Docker 29에서 보고된 실패는 Testcontainers 모듈 버전이 섞인 경우였으므로, Testcontainers 버전은 직접 적지 않고 Boot BOM에 맡깁니다.

### 10.4 부하 테스트: k6 2.4.0 (TS-11)

- k6를 로컬에 설치하지 않고 Docker 이미지 `grafana/k6:2.4.0`으로 실행합니다. 2.4.0은 2026-11-12에 나온 최신 버전이고, k6 2.x는 2026-05-11에 GA가 되었습니다. 스크립트는 `load-test/` 디렉터리에 둡니다.
- k6는 애플리케이션, PostgreSQL과 같은 Docker 네트워크의 컨테이너로 띄워 직접 접속합니다. `host.docker.internal`로 호스트의 애플리케이션에 접속하면 Docker Desktop 네트워크 프록시 때문에 결과가 흔들렸습니다([LOAD_TEST](./LOAD_TEST.md) 2절). 작업 환경의 Docker 컨텍스트는 Docker Desktop(`desktop-linux`)입니다.
- 통과 기준은 스크립트(`thresholds`)에 두지 않고, 결과는 [LOAD_TEST](./LOAD_TEST.md)에서 해석합니다.
- 주의: k6가 재는 것은 HTTP 요청의 지연입니다. §1과 §4의 p95는 "적재 → 알림 출력" 지연이므로 애플리케이션 안에서 Micrometer로 재야 합니다. 무엇을 어느 구간으로 잴지는 [DESIGN_DECISIONS](./DESIGN_DECISIONS.md)의 D-06에서 정합니다.
- k6의 Prometheus remote write 출력(`experimental-prometheus-rw`)은 실험 기능이고 2.4.0에서 deprecated 되어 3.0에서 제거될 예정이므로 쓰지 않습니다. k6 결과는 종료 요약으로 보고, 애플리케이션 지표는 Prometheus가 수집합니다.

## 11. 관측성: Micrometer와 Prometheus (TS-12)

- `spring-boot-starter-actuator`가 Micrometer(1.18.0)를 함께 가져오므로, Prometheus용으로는 `io.micrometer:micrometer-registry-prometheus`(runtimeOnly)만 추가합니다. 둘 다 Initializr가 생성합니다.
- 노출하는 엔드포인트는 `management.endpoints.web.exposure.include=health,prometheus`로 제한합니다. 기본값은 `health`뿐이고, Spring Boot 문서는 민감한 정보가 없는지 확인한 뒤 노출하라고 경고합니다. 수집 경로는 `/actuator/prometheus`입니다.
- p95를 Prometheus에서 계산하려면 해당 타이머를 `publishPercentileHistogram()`으로 등록합니다(`FirstSaleNotificationPrinter`). 그래야 `histogram_quantile`에 필요한 `_bucket` 시계열이 나옵니다. 클라이언트 쪽 percentile은 여러 값을 합산할 수 없으므로 쓰지 않습니다.
- 지표는 `MeterRegistry`로 코드에서 직접 등록합니다. `@Timed`·`@Counted`를 쓰려면 `spring-boot-starter-aspectj`와 `management.observations.annotations.enabled=true`가 필요하므로, 애너테이션 방식은 필요해질 때 근거와 함께 제안합니다.
- 통합 테스트에서 Prometheus 출력을 확인하려면 테스트 클래스에 `@AutoConfigureMetrics`를 붙입니다. `@SpringBootTest`는 기본적으로 메모리 레지스트리만 만들기 때문입니다.
- Prometheus 서버는 `compose.yaml`에 `prom/prometheus:v3.13.5`로 띄웁니다. 3.13은 현재 LTS(2027-07-31까지 지원)이고, 최신 안정 버전 3.16은 LTS가 아니라 2026-12-16에 지원이 끝납니다. 설정 파일은 `/etc/prometheus/prometheus.yml`에 마운트하고, `scrape_interval`을 명시하고(기본값 1분), 수집 대상은 `host.docker.internal:8080`의 `/actuator/prometheus`로 둡니다(기본 경로는 `/metrics`).
- Spring Boot의 Docker Compose 지원은 `bootRun` 때마다 compose의 모든 서비스를 띄우므로 Prometheus도 함께 시작됩니다. Prometheus에 대응하는 서비스 연결은 없으므로 애플리케이션 설정에는 영향을 주지 않습니다.
- 무엇을 셀지(채널별 적재 건수, 알림 출력 건수의 정의와 태그)는 [DESIGN_DECISIONS](./DESIGN_DECISIONS.md)의 D-06에서 정합니다.

## 12. 로컬 실행 환경 (TS-13)

- `compose.yaml`에는 `postgres:18.7`과 `prom/prometheus:v3.13.5` 두 서비스를 둡니다. `spring-boot-docker-compose`(developmentOnly)가 `bootRun` 때 `docker compose up`을 실행하고, PostgreSQL 접속 정보를 자동으로 연결하고, 종료할 때 `docker compose stop`을 실행합니다. 테스트에서는 기본적으로 꺼져 있고, 테스트는 Testcontainers를 씁니다.
- 필요한 것은 Docker CLI와 Docker Compose 2.2.0 이상입니다. 작업 환경에는 Docker CLI 29.2.0과 Compose v5.0.2가 있습니다. 2026-12-03에 확인했을 때 Docker 데몬은 꺼져 있었으므로, 엔진 버전은 데몬을 켠 뒤 확인합니다.
- 추론: 애플리케이션을 여러 번 다시 띄우며 개발할 때는 `spring.docker.compose.lifecycle-management=start-only`로 두면 DB를 매번 멈추지 않아도 됩니다. 필요해지면 적용합니다.

## 13. 의존성

Initializr(Boot 4.2.0, Kotlin, Java 21)가 생성한 골격에서 아래만 바꿉니다. 버전이 없는 항목은 Boot BOM이 관리합니다.

| 구성 | 의존성 | Initializr 대비 |
|---|---|---|
| implementation | `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `spring-boot-starter-actuator`, `org.jetbrains.kotlin:kotlin-reflect`, `tools.jackson.module:jackson-module-kotlin` | 그대로 |
| runtimeOnly | `org.postgresql:postgresql`, `io.micrometer:micrometer-registry-prometheus` | 그대로 |
| developmentOnly | `spring-boot-docker-compose` | 그대로 |
| testImplementation | `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-flyway-test`, `spring-boot-starter-actuator-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql` | 그대로 |
| testImplementation | `platform("io.kotest:kotest-bom:6.2.7")`, `io.kotest:kotest-runner-junit6`, `io.kotest:kotest-assertions-core`, `io.kotest:kotest-extensions-spring`, `io.kotest:kotest-property` | 추가 |
| testImplementation | `org.jetbrains.kotlin:kotlin-test-junit5`, `org.testcontainers:testcontainers-junit-jupiter` | 제거(후자는 10.3절의 확인 후) |
| testRuntimeOnly | `org.junit.platform:junit-platform-launcher` | 그대로 |
| settings 플러그인 | `org.gradle.toolchains.foojay-resolver-convention` | 추가 |

## 14. 확인 필요

아래 항목은 문서와 바이트코드로는 문제가 없어 보였지만 실제로 실행해 보지 않은 것들입니다. 2026-12-03에 프로젝트 골격의 스모크 테스트로 다섯 항목을 확인했습니다. 스모크 테스트는 단위 `DescribeSpec` 하나(`TimeConfigSpec`)와 Testcontainers를 쓰는 통합 `BehaviorSpec` 하나(`ApplicationSmokeSpec`, 검증 3건)입니다. 아래 표의 클래스 이름은 확인 당시의 이름입니다. 이후 테스트 클래스 이름을 `<대상>Test`로 바꾸고(`ApplicationSmokeTest`, `SchemaTest`), 같은 내용을 통합 테스트가 확인하는 `TimeConfigSpec`은 지웠습니다([AI_REVIEW_LOG](./AI_REVIEW_LOG.md) R-024).

| 항목 | 확인 방법 | 결과(2026-12-03) |
|---|---|---|
| `kotest-extensions-spring` 6.2.7이 Spring Framework 7.1, Boot 4.2.0에서 동작하는지 | 통합 스펙에서 컨텍스트 로딩과 생성자 주입이 되는지 봅니다. | 동작합니다. `@ApplyExtension(SpringExtension::class)`로 컨텍스트가 뜨고, `JdbcTemplate`, `Clock`, `@LocalServerPort`가 생성자로 주입되었습니다. |
| `kotest-runner-junit6`(JUnit 6.0.3 기준)이 Boot가 관리하는 JUnit Platform 6.1.3에서 스펙을 찾는지 | `./gradlew test`와 `--tests` 필터로 두 스펙이 모두 실행되는지 봅니다. | 찾습니다. `./gradlew test`는 두 스펙(검증 4건)을 모두 실행했고, `--tests '*TimeConfigSpec*'`는 그 스펙만 실행했습니다. |
| Kotest에서 띄운 컨텍스트로 `@ServiceConnection` 컨테이너가 연결되는지 | 통합 스펙에서 Flyway 마이그레이션과 `ddl-auto=validate`가 통과하는지 봅니다. | 연결됩니다. Flyway가 Testcontainers의 PostgreSQL 18.7에 접속했습니다. 첫 스키마를 추가한 뒤 V1, V2와 샘플 사업장 시드가 적용되는 것을 `SchemaSpec`으로 확인했습니다. `BusinessEntity`를 추가한 뒤 `ddl-auto=validate`도 통과합니다. |
| `testcontainers-junit-jupiter`를 빼도 되는지 | 뺀 상태로 위 통합 스펙이 통과하는지 봅니다. | 빼도 됩니다. 이 의존성 없이 통합 스펙이 통과했습니다. |
| Docker 엔진 버전과 Testcontainers 2.0.5의 연결 | 데몬을 켠 뒤 `docker version`과 통합 스펙 실행으로 봅니다. | Docker 엔진 29.2.0(API 1.53)에서 Testcontainers 2.0.5가 연결되었습니다. 같은 날 Docker Desktop을 업데이트한 뒤 엔진 29.10.1(API 1.57)에서도 테스트 4건이 모두 통과했습니다. |
| Hibernate 7.4에서 Jackson 3만 있을 때 JSON 매퍼가 자동으로 선택되는지 | 엔티티의 문자열 필드에 `@JdbcTypeCode(SqlTypes.JSON)`을 붙여 jsonb 컬럼(`raw_payload`, `payload`)을 매핑했습니다. 별도 JSON 매퍼 설정 없이 읽기와 `ddl-auto=validate`가 통과합니다. | 확인(2026-12-04) |
| `Arb.bind`가 value class를 지원하는지 | value class를 쓰지 않아 확인하지 않았습니다. | 해당 없음 |

이 밖에 다음을 함께 확인했습니다.

- Gradle 툴체인이 foojay 플러그인(1.0.0)으로 JDK 21(Temurin 21.0.13)을 내려받아 빌드와 테스트에 썼습니다.
- `./gradlew bootRun`을 실행하자 Spring Boot의 Docker Compose 지원이 `postgres:18.7`과 `prom/prometheus:v3.13.5`를 띄웠고, 애플리케이션을 끄자 두 컨테이너도 멈췄습니다. Prometheus는 `host.docker.internal:8080/actuator/prometheus`를 정상(`up`)으로 수집했습니다.
- JVM, Clock, DB 세션 시간대가 모두 Asia/Seoul이었습니다([DESIGN_DECISIONS](./DESIGN_DECISIONS.md) D-09). compose의 PostgreSQL은 `psql`로 접속해도 `Asia/Seoul`과 `+09:00`을 돌려주므로, 서버 설정도 KST입니다.

## 15. 이 문서에서 정하지 않은 것

- 메시지 큐 같은 추가 인프라는 도입하지 않는 쪽에서 출발합니다. 쓰기 경로를 정하는 [DESIGN_DECISIONS](./DESIGN_DECISIONS.md)의 D-01에서 필요성이 드러나면 근거와 함께 먼저 제안합니다(`CLAUDE.md` 작업 원칙).
- 관측 지표의 정의와 지연 측정 구간은 D-06, 테스트 시나리오는 D-08에서 정합니다.

## 16. CI: GitHub Actions (TS-14)

- 2026-12-03에 사용자가 CI를 GitHub Actions로 정했습니다. 빌드와 테스트 워크플로는 `.github/workflows/ci.yml`이고, job 이름(`Build and test`)이 PR의 체크 이름으로 보입니다. 이 절의 나머지 항목은 이 워크플로에 대한 내용이고, PR 자동 리뷰 워크플로는 16.1절에 따로 적었습니다.
- 실행 시점은 모든 PR과 `main` 푸시입니다. PR에 기준 브랜치 필터를 두지 않았으므로, 다른 PR 위에 쌓은 PR(기준 브랜치가 `main`이 아닌 PR)에서도 실행됩니다. 단, 워크플로 파일이 PR의 head 브랜치에 있어야 실행됩니다.
- 실행 명령은 `./gradlew build`입니다. 컴파일, 테스트(Testcontainers 통합 테스트 포함), `bootJar`까지 로컬과 같은 명령으로 확인합니다.
- 러너는 `ubuntu-24.04`로 고정합니다. 이미지에 `latest`를 쓰지 않는 규칙과 같은 이유입니다. GitHub 호스트 Ubuntu 러너에서 Testcontainers 통합 테스트가 동작하는 것을 PR #4의 첫 실행에서 확인했습니다.
- `actions/setup-java`로 Temurin 21을 설치합니다. Gradle 툴체인이 요구하는 JDK 21이 이미 있으므로, foojay로 JDK를 내려받지 않습니다.
- `gradle/actions/setup-gradle`은 Gradle wrapper 파일을 알려진 체크섬과 대조하는 검증을 기본으로 수행합니다(setup-gradle 문서 "Gradle Wrapper validation").
- 캐시: setup-gradle v6의 기본 캐시(Enhanced Caching)는 독점 구성요소이고, 공개 저장소에서는 무료지만 비공개 저장소에서는 "Free Preview"입니다. 저장소를 공개로 바꿨으므로 기본값을 씁니다. 비공개로 되돌린다면 MIT 라이선스인 `cache-provider: basic`으로 바꿉니다.
- 권한은 `contents: read`만 줍니다.
- 액션 버전은 2026-12-03 기준 최신 릴리스(checkout v7.0.1, setup-java v6.3.0, gradle/actions v6.4.1)의 메이저 태그로 고정합니다.
- PR #4에서 처음 실행되어 통과했습니다. Gradle wrapper 검증도 통과했습니다.
- 알려진 문제: 2026-12-03에 새 실행의 첫 시도가 Gradle 플러그인 의존성(`kotlin-gradle-plugins-bom`)을 받다가 Maven Central의 `429 Too Many Requests`로 실패한 일이 세 번 있었습니다. 세 번 모두 실패한 job만 다시 실행하자 통과했습니다. 캐시는 복원되었는데도 이 파일을 네트워크에서 다시 받으려 한 원인은 아직 조사하지 않았습니다.

### 16.1 PR 자동 리뷰: `claude-review.yml`

- 2026-12-03에 사용자가 PR마다 Claude가 코드 리뷰를 남기는 워크플로를 추가하기로 했습니다. 워크플로는 `.github/workflows/claude-review.yml`이고, `anthropics/claude-code-action@v1`과 모델 `claude-opus-5-5`를 씁니다.
- 실행 시점은 PR을 열거나(opened), 커밋을 올리거나(synchronize), 초안을 리뷰 요청 상태로 바꾸거나(ready_for_review), 다시 열 때(reopened)입니다. 초안 PR은 건너뜁니다. 같은 PR에 새 커밋이 오면 진행 중인 리뷰를 취소하고 최신 커밋을 리뷰합니다.
- 결과는 인라인 코멘트와 종합 코멘트 하나로 남습니다. 종합 코멘트에는 판정(머지 가능, 머지 불가, 판정 보류)과 P1~P3 이슈 수를 적고, 새 커밋마다 같은 코멘트를 갱신합니다. 리뷰는 PR 승인, 변경 요청, 커밋 상태를 만들지 않습니다. 따라서 체크 목록에 보이는 `Claude code review` job의 성공은 리뷰가 끝까지 실행됐다는 뜻일 뿐이고, 판정은 종합 코멘트에서 확인합니다. 머지 조건에는 이 판정이 들어갑니다(`CLAUDE.md` "브랜치, 커밋, PR" 절, [SUBMISSION](./SUBMISSION.md) 2절).
- 리뷰 관점은 `CLAUDE.md`와 이 저장소의 결정 문서를 기준으로 합니다(스펙 근거, 원문 보존, `Asia/Seoul`과 `Clock`, `card_number` 비저장, Boot 4·Jackson 3 관용구, Kotest 규칙 등). 리뷰 job은 테스트를 실행하지 않고 코드 분석만 합니다.
- 리뷰는 운영 전제(인스턴스 여러 개가 하나의 PostgreSQL을 함께 쓰고 수백만 건 규모의 트래픽을 처리, [DESIGN_DECISIONS](./DESIGN_DECISIONS.md) D-07)를 기준으로 합니다. 그래서 리뷰 관점에 동시성·다중 인스턴스(DB 제약과 원자적 SQL, SKIP LOCKED 작업 분배, 트랜잭션 경계)와 처리량·지연(배치 적재, 폴링 쿼리 비용, 메모리·커넥션 상한)을 따로 두었습니다. 동시 실행에서 중복 적재나 알림 중복·누락이 생기는 경쟁 조건은 P1, 수백만 건 규모에서 처리량이나 지연 목표를 깨는 구조적 병목은 P2입니다. 새 인프라(메시지 큐 등)는 요구하지 않고, PostgreSQL만으로 해결할 수 없다는 근거가 있을 때만 확인 사항으로 남깁니다.
- 인증: Claude 호출에는 저장소 시크릿 `CLAUDE_CODE_OAUTH_TOKEN`을 쓰고, GitHub API 호출에는 `github_token` 입력으로 넘긴 `GITHUB_TOKEN`을 씁니다. `github_token`을 넘기지 않으면 액션이 OIDC로 Claude GitHub App 토큰을 따로 받는데, 이 토큰에는 job의 `permissions`가 적용되지 않습니다(액션의 `src/github/token.ts`, `docs/security.md`). 그래서 `GITHUB_TOKEN`을 넘겨 권한을 `contents: read`, `pull-requests: write`, `checks: read`, `statuses: read`로 제한합니다. 저장소 설정에서 GitHub Actions의 PR 승인이 꺼져 있으므로(`can_approve_pull_request_reviews: false`), 리뷰 job은 PR을 승인할 수 없습니다. 코멘트 작성자는 `github-actions[bot]`으로 표시됩니다.
- 공개 저장소에 맞춘 설정: 액션은 포크에서 온 PR을 기본값으로 건너뛰고(`allow_fork_prs` 기본값 `false`), 쓰기 권한이 없는 사용자가 실행하면 리뷰를 거부합니다. `show_full_output`은 도구 실행 결과 전체를 Actions 로그에 남기므로 켜지 않습니다.
- 러너는 `ubuntu-24.04`, `actions/checkout`은 `ci.yml`과 같은 v7을 씁니다.
- 추론: `github_token`을 넘기면 액션이 OIDC 토큰 교환을 하지 않으므로, 워크플로 파일이 기본 브랜치의 파일과 같아야 한다는 교환 단계의 검사도 거치지 않습니다. 그래서 이 워크플로를 추가하는 PR에서도 리뷰가 실행됩니다. 이 워크플로를 추가한 PR #5에서 리뷰가 실행된 것으로 확인했습니다.
- PR #5에서 처음 실행되어 인라인 코멘트 1건과 종합 코멘트(판정 "머지 가능", P3 1건)를 남겼습니다.

## 출처

확인 일자: 2026-12-02, 2026-12-03

Spring Boot와 Spring

- https://api.spring.io/projects/spring-boot/generations
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/maven-metadata.xml
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.0/spring-boot-dependencies-4.2.0.pom
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-starter-web/4.2.0/spring-boot-starter-web-4.2.0.pom
- https://start.spring.io (2026-12-03에 Boot 4.2.0, Kotlin, Java 21, 의존성 web, data-jpa, flyway, postgresql, testcontainers, actuator, prometheus, docker-compose로 골격을 생성해 확인)
- https://docs.spring.io/spring-boot/system-requirements.html
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes
- https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes
- https://docs.spring.io/spring-boot/reference/features/kotlin.html
- https://docs.spring.io/spring-boot/how-to/data-initialization.html
- https://docs.spring.io/spring-boot/reference/features/dev-services.html
- https://docs.spring.io/spring-boot/reference/testing/testcontainers.html
- https://docs.spring.io/spring-boot/4.2/reference/actuator/metrics.html
- https://docs.spring.io/spring-boot/4.2/reference/actuator/endpoints.html
- https://docs.spring.io/spring-boot/4.2/reference/actuator/observability.html
- https://docs.spring.io/spring-boot/4.2/reference/testing/spring-boot-applications.html

Hibernate, Jackson, Flyway

- https://docs.hibernate.org/orm/7.0/migration-guide/migration-guide.html
- https://docs.hibernate.org/orm/7.1/javadocs/org/hibernate/query/criteria/JpaConflictClause.html
- https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/type/format/jackson/Jackson3JsonFormatMapper.html
- https://repo1.maven.org/maven2/tools/jackson/core/jackson-databind/3.1.8/jackson-databind-3.1.8.pom
- https://documentation.red-gate.com/flyway/getting-started-with-flyway/system-requirements/supported-databases-and-versions
- https://repo1.maven.org/maven2/org/flywaydb/flyway-database-postgresql/12.11.0/

JDK, Kotlin, Gradle

- https://endoflife.date/eclipse-temurin
- https://kotlinlang.org/docs/whatsnew23.html
- https://docs.gradle.org/current/userguide/compatibility.html
- https://docs.gradle.org/current/userguide/toolchains.html
- https://services.gradle.org/versions/current

PostgreSQL과 Docker

- https://www.postgresql.org/support/versioning/
- https://www.postgresql.org/docs/release/18.7/
- https://www.postgresql.org/about/news/postgresql-19-released-3449/
- https://www.postgresql.org/docs/current/sql-insert.html
- https://hub.docker.com/v2/repositories/library/postgres/tags?name=18
- https://github.com/docker-library/official-images/blob/master/library/postgres
- https://docs.docker.com/engine/release-notes/29/
- https://docs.docker.com/desktop/features/networking/networking-how-tos/

Kotest

- https://repo1.maven.org/maven2/io/kotest/kotest-runner-junit6-jvm/6.2.7/kotest-runner-junit6-jvm-6.2.7.pom
- https://repo1.maven.org/maven2/io/kotest/kotest-bom/6.2.7/kotest-bom-6.2.7.pom
- https://github.com/kotest/kotest/releases/tag/v6.1.0
- https://github.com/kotest/kotest/releases/tag/v6.2.7
- https://kotest.io/docs/framework/project-setup.html
- https://kotest.io/docs/framework/project-config.html
- https://kotest.io/docs/extensions/spring.html
- https://github.com/kotest/kotest/blob/master/documentation/docs/release_6.0.md
- https://github.com/kotest/kotest/blob/master/documentation/docs/proptest/reflective_arbs.md
- https://github.com/kotest/kotest/issues/5666
- https://github.com/kotest/kotest/issues/6270

테스트 데이터 라이브러리(고르지 않은 후보 포함)

- https://repo1.maven.org/maven2/com/appmattus/fixture/fixture/maven-metadata.xml
- https://github.com/appmattus/kotlinfixture/issues/111
- https://github.com/appmattus/kotlinfixture/issues/116
- https://repo1.maven.org/maven2/com/navercorp/fixturemonkey/fixture-monkey-starter-kotlin/maven-metadata.xml

Testcontainers

- https://github.com/testcontainers/testcontainers-java/releases/tag/2.0.0
- https://github.com/testcontainers/testcontainers-java/releases/tag/2.0.2
- https://github.com/testcontainers/testcontainers-java/releases/tag/2.0.3
- https://github.com/testcontainers/testcontainers-java/issues/11212
- https://github.com/testcontainers/testcontainers-java/issues/11560

Micrometer, Prometheus, k6

- https://repo1.maven.org/maven2/io/micrometer/micrometer-registry-prometheus/1.18.0/micrometer-registry-prometheus-1.18.0.pom
- https://docs.micrometer.io/micrometer/reference/implementations/prometheus.html
- https://prometheus.io/docs/introduction/release-cycle/
- https://prometheus.io/docs/prometheus/latest/installation/
- https://prometheus.io/docs/prometheus/latest/configuration/configuration/
- https://github.com/prometheus/prometheus/releases
- https://github.com/grafana/k6/releases/tag/v2.4.0
- https://grafana.com/docs/k6/latest/get-started/running-k6/
- https://grafana.com/docs/k6/latest/using-k6/thresholds/
- https://grafana.com/docs/k6/latest/results-output/real-time/prometheus-remote-write/

CI(GitHub Actions)

- https://github.com/actions/checkout/releases (v7.0.1)
- https://github.com/actions/setup-java/releases (v6.3.0)
- https://github.com/gradle/actions/releases (v6.4.1)
- https://github.com/gradle/actions/blob/v6.4.1/docs/setup-gradle.md
- https://github.com/anthropics/claude-code-action/blob/v1/action.yml
- https://github.com/anthropics/claude-code-action/blob/v1/docs/security.md
- https://github.com/anthropics/claude-code-action/blob/v1/src/github/token.ts
