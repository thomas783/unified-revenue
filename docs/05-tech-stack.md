# 기술 스택과 버전 선택 초안

> 상태: 초안 (2026-12-02). 과제 정의서 §5의 기술 스택 요구를 원문대로 옮기고, 2026-12-02 기준으로 확인한 지원 일정과 공식 문서를 근거로 버전과 도구의 선택지를 정리한 문서입니다.

> 확인 일자: 2026-12-02. 지원 종료일, 최신 패치, 관리 의존성 버전은 이 날짜에 출처에서 직접 확인한 값입니다. 출처 목록은 문서 끝에 있습니다. 남은 일수는 2026-12-02를 기준으로 코드로 계산했습니다.

## 읽는 법

- 이 문서에 적은 선택은 모두 아직 정하지 않았습니다. 항목마다 선택지와 "제안(미확정)"을 나란히 두고, 상태를 "미결정"으로 적습니다.
- 과제 정의서는 절 번호(§5 등)로, 샘플 레코드는 `source_txn_id`로 가리킵니다. 추론한 내용에는 "추론:"을 붙입니다.
- 스펙 해석과 테이블 설계 자체는 [02](./02-spec-ambiguities.md)와 [03](./03-design-considerations.md)에서 다룹니다. 이 문서는 그 결정을 담을 기술의 선택만 다룹니다.

## 1. §5 원문

§5 "5. 기술스택"은 다음 다섯 항목으로 되어 있습니다.

> - Spring / Spring Boot (Spring이나 JDK의 제약사항은 없지만, 유지보수되고 있는 버전을 사용 부탁 드립니다.)
> - JPA
> - Kotlin (Option): 사용가능하면 Kotlin으로 개발 부탁 드립니다.
> - RDB 연동 및 설계 (테이블 스키마도 함께 제출해주세요.)
> - 이 외 필요한 추가 기술 스택은 자유롭게 선택해 진행해주세요.

| 항목 | 읽은 내용 |
|---|---|
| Spring / Spring Boot | 버전 제약은 없지만 유지보수 중인 버전을 요청합니다. 추론: 이 요청은 Spring과 JDK 모두에 적용되는 것으로 읽힙니다. |
| JPA | "(Option)"이 붙지 않았으므로 필수로 읽습니다. |
| Kotlin | "(Option)"이지만 "사용가능하면" Kotlin을 요청하므로 선호 사항입니다. |
| RDB | 연동과 설계를 직접 하고, 테이블 스키마를 프로젝트와 "함께" 제출합니다. 별도 제출물을 요구하지는 않습니다. |
| 추가 스택 | 자유롭게 고를 수 있습니다. 추론: 의사 결정을 중시하는 §7의 취지에 따라, 추가한 기술마다 근거를 남겨야 합니다. |

§5 전체 맥락은 [00](./00-assignment.md)에 있습니다.

## 2. "유지보수되고 있는 버전"의 기준

Spring Boot 3.5는 OSS 지원이 2026-06-30에 끝났지만, 상용 지원은 2032-06-30까지 이어집니다. 그래서 "유지보수"를 어느 지원으로 보느냐에 따라 후보가 달라집니다.

| 선택지 | 장점 | 단점 |
|---|---|---|
| A. OSS 지원 기간 안의 버전만 인정합니다. | 누구나 무료로 패치를 받을 수 있는 버전이므로 리뷰어가 따로 확인할 필요가 없습니다. | 고를 수 있는 라인이 줄어듭니다. |
| B. 상용 지원까지 포함합니다. | 3.5처럼 익숙한 라인을 쓸 수 있습니다. | 상용 지원 계약을 전제하게 됩니다. 공개 저장소에서는 3.5.16(2026-06-25) 이후 패치를 받을 수 없습니다. |

- 제안(미확정): A. 추론: 리뷰어가 상용 지원 계약을 갖고 있다고 가정할 근거가 없으므로, OSS 지원 기준이 오해의 여지가 가장 적습니다.
- 상태: 미결정

## 3. Spring Boot 버전 라인

### 3.1 지원 일정

| 라인 | 첫 GA (Maven Central 게시일) | 최신 패치 | OSS 지원 종료 | 상용 지원 종료 | 2026-12-02 기준 OSS 잔여 |
|---|---|---|---|---|---|
| 3.5 | 2025-05-22 | 3.5.16 (2026-06-25) | 2026-06-30 | 2032-06-30 | 종료 후 155일 경과 |
| 4.0 | 2025-11-20 | 4.0.10 (2026-11-19) | 2026-12-31 | 2027-12-31 | 29일 |
| 4.1 | 2026-06-10 | 4.1.3 (2026-11-19) | 2027-07-31 | 2028-07-31 | 241일 |
| 4.2 | 2026-11-19 | 4.2.0 (2026-11-19) | 2027-12-31 | 2028-12-31 | 394일 |

- 지원 종료일은 spring.io의 지원 일정 API와 endoflife.date가 같은 값을 보여 줍니다. 두 출처는 라인의 출시일을 달의 마지막 날(예: 4.2는 2026-11-30)로 적기 때문에, 첫 GA 날짜는 Maven Central의 게시일을 따랐습니다.
- Maven Central의 `maven-metadata.xml`에서 `release` 값은 4.2.0입니다. 4.3 계열은 아직 게시되지 않았습니다.
- Spring Initializr(start.spring.io)는 4.2.0, 4.1.3, 4.0.10을 선택지로 제공하고, 기본값은 4.2.0입니다. 3.5는 선택지에 없습니다.

### 3.2 라인별 관리 의존성

각 라인의 최신 패치에 들어 있는 `spring-boot-dependencies` BOM에서 확인한 값입니다.

| 항목 | 4.0.10 | 4.1.3 | 4.2.0 |
|---|---|---|---|
| Spring Framework | 7.0.11 | 7.0.11 | 7.1.0 |
| Hibernate ORM | 7.2.25.Final | 7.4.15.Final | 7.4.15.Final |
| Kotlin (BOM 관리 버전) | 2.2.21 | 2.3.21 | 2.4.21 |
| Jackson 3 (`jackson-bom`) | 3.1.8 | 3.1.8 | 3.1.8 |
| Flyway | 11.14.1 | 12.4.0 | 12.11.0 |
| PostgreSQL JDBC | 42.7.14 | 42.7.14 | 42.7.14 |
| Testcontainers | 2.0.5 | 2.0.5 | 2.0.5 |
| JUnit Jupiter | 6.0.3 | 6.0.3 | 6.1.3 |
| 지원 Java 범위 | 17 이상 (마이그레이션 가이드) | 17 이상 27 이하 | 17 이상 27 이하 |
| 지원 Gradle | 확인하지 않음 | 8.14 이상의 8.x, 9.x | 8.14 이상의 8.x, 9.x |

### 3.3 선택지

| 선택지 | 판단 근거 |
|---|---|
| 3.5 | OSS 지원이 끝났으므로 이 문서 2절의 A 기준에서는 후보가 될 수 없습니다. |
| 4.0 | OSS 지원이 29일 남았습니다. 추론: 제출하거나 검토하는 시점에는 지원이 끝나 있을 가능성이 큽니다. 관리 Kotlin 2.2.21은 Java 25 바이트코드를 만들지 못합니다(Kotlin 2.3.0부터 가능). Hibernate 7.2에는 Jackson 3용 JSON `FormatMapper`가 없습니다(7.3부터 Javadoc에 있음). |
| 4.1 (4.1.3) | GA 후 175일이 지났고 세 번째 패치까지 나왔습니다. OSS 지원은 2027-07-31까지입니다. Spring Framework는 7.0 계열입니다. |
| 4.2 (4.2.0) | OSS 지원이 2027-12-31까지로 가장 깁니다. Initializr 기본값입니다. 반면 GA 후 13일밖에 지나지 않은 첫 릴리스입니다. Spring Framework 7.1을 따르므로 `RestTemplate` 지원이 deprecated 되었고, 4.0에서 deprecated 된 클래스·메서드·속성이 제거되었습니다. |

4.2 릴리스 노트의 "Upgrading from Spring Boot 4.1" 절에서 이 과제 범위에 해당하는 변경은 `RestTemplate` deprecation 정도입니다. 나머지(forwarded header 속성, Tomcat 속성 이동, AMQP 모듈 이름 변경, Pulsar, Redis, WebFlux multipart 등)는 이 과제가 쓰지 않을 가능성이 큰 영역입니다. 추론: 4.1과 4.2 사이에서 코드 작성 방식이 크게 달라지지는 않습니다.

- 제안(미확정): 4.2 라인의 최신 패치(현재 4.2.0)로 시작합니다. 지원 기간이 가장 길고, Initializr가 만든 골격을 그대로 쓸 수 있기 때문입니다. 4.2.0에서 막히는 결함을 만나면 4.1.3으로 내리고, 그 경위를 [07](./07-ai-review-log.md)이나 README에 남깁니다.
- 상태: 미결정

## 4. JDK

### 4.1 후보와 지원 기간

| JDK | 구분 | 보안 지원 종료 (Eclipse Temurin) | 비고 |
|---|---|---|---|
| 17 | LTS | 2029-01-31 | Initializr의 기본 Java 버전입니다. |
| 21 | LTS | 2031-09-30 | |
| 25 | LTS | 2033-09-30 | Kotlin으로 Java 25 바이트코드를 만들려면 Kotlin 2.3.0 이상이 필요합니다. |
| 26 | 비LTS | 2026-09-22 (종료) | 후보에서 제외합니다. |
| 27 | 비LTS | 2027-03-23 | 지원 기간이 짧아 후보에서 제외합니다. |

- Adoptium은 LTS의 종료일을 "At least"로 적어, 최소 보장 기간이라고 밝힙니다.
- Spring Boot 4.1.3과 4.2.0은 Java 17 이상 27 이하를 지원합니다. 세 LTS가 모두 범위 안에 있습니다.
- Gradle 9.9.3은 JVM 17~27에서 실행됩니다. 툴체인으로 Java 25를 쓰려면 Gradle 9.1.0 이상이 필요합니다.
- 현재 작업 환경의 기본 JDK는 17.0.14입니다. 17이 아닌 버전을 고르면 JDK를 따로 설치하거나 Gradle 툴체인 자동 다운로드를 설정해야 합니다(9절 참고).

### 4.2 선택지

| 선택지 | 장점 | 단점 |
|---|---|---|
| 17 | 추가 설치가 필요 없고, Initializr 기본값과 같습니다. | 세 LTS 중 지원이 가장 먼저 끝납니다. 가상 스레드처럼 21 이후에 정식으로 들어온 기능을 쓸 수 없습니다. |
| 21 | 지원이 2031-09-30까지 남아 있습니다. 추론: 현재 가장 널리 쓰이는 LTS라서 리뷰어 환경과 도구 호환성 문제가 가장 적을 것으로 보입니다. | 작업 환경에 JDK 21을 설치하거나 툴체인 자동 다운로드를 설정해야 합니다. |
| 25 | 지원 기간이 가장 깁니다. | Kotlin 2.3.0 이상이 필요합니다(4.1·4.2의 관리 버전은 조건을 만족합니다). 추론: 정적 분석 도구 같은 주변 플러그인이 아직 Java 25를 지원하지 않을 수 있습니다. |

- 제안(미확정): 21. Gradle 툴체인으로 버전을 고정해, 로컬 기본 JDK와 리뷰어 환경이 달라도 같은 JDK로 빌드되게 합니다.
- 상태: 미결정

## 5. Kotlin 버전 하한

| 근거 | 내용 |
|---|---|
| Spring Boot 4.0 마이그레이션 가이드 | "Spring Boot applications can also be developed using Kotlin where v2.2 or later must be used." |
| Spring Boot 레퍼런스 (4.2.0) | "Spring Boot requires at least Kotlin 2.2.x and manages a suitable Kotlin version through dependency management." |
| Spring Framework 7.0 릴리스 노트 | Spring Framework 7.0은 Kotlin 2.2를 기준으로 삼습니다("embraces Kotlin 2.2"). |
| Kotlin 2.3 릴리스 노트 | "Starting with Kotlin 2.3.0, the compiler can generate classes containing Java 25 bytecode." |

- 하한은 2.2입니다. BOM이 관리하는 버전은 4.1.3에서 2.3.21, 4.2.0에서 2.4.21입니다.
- Kotlin Gradle 플러그인 버전은 BOM이 정하지 않으므로 `plugins` 블록에 직접 적습니다. Initializr는 4.2.0 골격에서 `kotlin("jvm")`, `kotlin("plugin.spring")`, `kotlin("plugin.jpa")`를 모두 2.4.21로 맞춰 생성합니다.
- `kotlin("plugin.spring")`과 `kotlin("plugin.jpa")`는 엄밀히 필수는 아니지만 사실상 표준입니다. 인자 없는 생성자와 open 클래스를 손으로 작성해도 되기 때문입니다.
- Spring Framework 7.0 릴리스 노트는 nullness 애너테이션이 JSpecify로 바뀌어 "Spring Framework Kotlin APIs nullability may have changed, requiring code changes in Kotlin projects."라고 경고합니다. 추론: Boot 3 기준으로 작성된 Kotlin 예제는 nullability 때문에 그대로 컴파일되지 않을 수 있습니다.
- 제안(미확정): 선택한 Boot 패치의 BOM 관리 버전과 같은 Kotlin 플러그인 버전을 씁니다(4.2.0이면 2.4.21).
- 상태: 미결정

## 6. Boot 4에서 코드에 영향을 주는 변경

### 6.1 Boot 3 관용구와 Boot 4 관용구

| 영역 | Boot 3 시절 관용구 | Boot 4.x 기준 | 근거 |
|---|---|---|---|
| 웹 스타터 | `spring-boot-starter-web` | `spring-boot-starter-webmvc` | 마이그레이션 가이드. 4.2.0에도 `spring-boot-starter-web`이 게시되어 있지만, POM 설명에 "deprecated in favor of spring-boot-starter-webmvc"라고 적혀 있습니다. |
| 테스트 스타터 | `spring-boot-starter-test` 하나 | 기술별 테스트 스타터(`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-flyway-test` 등) | 마이그레이션 가이드: "all test "starter" POMs bring `spring-boot-starter-test` transitively." |
| 목 빈 | `@MockBean`, `@SpyBean` | `@MockitoBean`, `@MockitoSpyBean` | 마이그레이션 가이드: "Spring Boot's `@MockBean` and `@SpyBean` support has been removed in this release" |
| JSON 라이브러리 | `com.fasterxml.jackson.databind.*`, `com.fasterxml.jackson.module:jackson-module-kotlin` | `tools.jackson.*`, `tools.jackson.module:jackson-module-kotlin` | 마이그레이션 가이드: "Spring Boot now uses Jackson 3 as its preferred JSON library." |
| JSON 애너테이션 | `com.fasterxml.jackson.annotation.*` | 그대로 `com.fasterxml.jackson.annotation.*` | `jackson-databind` 3.1.8 POM 주석: "Annotations remain at Jackson 2.x group id" |
| 매퍼 커스터마이징 | `ObjectMapper` 빈 정의, `Jackson2ObjectMapperBuilderCustomizer` | `JsonMapper` 빈 정의, `JsonMapperBuilderCustomizer` | 마이그레이션 가이드: "defining an `ObjectMapper` bean is no longer sufficient." |
| Flyway | `flyway-core` 단독 의존성 | `spring-boot-starter-flyway`와 DB별 모듈(`org.flywaydb:flyway-database-postgresql` 또는 `org.flywaydb:flyway-mysql`) | 마이그레이션 가이드와 Spring Boot how-to 문서 |
| `@EntityScan` | `org.springframework.boot.autoconfigure.domain.EntityScan` | `org.springframework.boot.persistence.autoconfigure.EntityScan` | 마이그레이션 가이드 |
| `TestRestTemplate` | 자동 구성 | `@AutoConfigureTestRestTemplate`를 붙여야 합니다. 4.2에서는 `RestTemplate` 자체가 deprecated 되었으므로 `RestTestClient`를 권장합니다. | 마이그레이션 가이드, 4.2 릴리스 노트 |
| AOP 스타터 | `spring-boot-starter-aop` | `spring-boot-starter-aspectj` | 마이그레이션 가이드 |

Flyway의 DB별 모듈에 대해, Spring Boot how-to 문서는 "Other cases require also a database-specific module. For example, use `org.flywaydb:flyway-database-postgresql` with PostgreSQL and `org.flywaydb:flyway-mysql` with MySQL."라고 적습니다. Maven Central에는 `flyway-database-postgresql`이 10.0.0부터 있고 9.22.3에는 없습니다. 추론: Flyway 10부터 DB 지원이 별도 모듈로 나뉘었기 때문에, Boot 3 초기의 예제에는 이 모듈이 빠져 있습니다.

### 6.2 Hibernate ORM 7

Boot 4.1.3과 4.2.0은 Hibernate ORM 7.4.15.Final을, 4.0.10은 7.2.25.Final을 관리합니다. 분석 단계의 설명 중 일부는 Hibernate 6을 기준으로 쓰여 있었으므로, 7 계열 문서로 다시 확인했습니다.

| 항목 | 확인한 내용 | 근거 |
|---|---|---|
| JPA 버전 | "7.0 migrates to Jakarta Persistence 3.2 which is fairly disruptive." | Hibernate 7.0 마이그레이션 가이드 |
| 제거된 API | "All forms of `Session#save`, `Session#update`, `Session#saveOrUpdate` have been removed." `Session#delete`도 `Session#remove`로 대체되었습니다. | Hibernate 7.0 마이그레이션 가이드 |
| 라이선스 | "Starting with 7.0, Hibernate ORM will be licensed under the Apache License 2.0." | Hibernate 7.0 마이그레이션 가이드 |
| HQL 멱등 삽입 | insert 문의 conflict 절(`JpaConflictClause`, @since 6.5)이 7.x Javadoc에도 있습니다. 표준 JPQL에는 INSERT가 없지만, Hibernate 전용 HQL의 `insert ... on conflict ... do nothing`으로 네이티브 SQL 없이 멱등 삽입을 표현할 수 있습니다. | Hibernate 7.1 Javadoc |
| JSON 컬럼 매핑 | `Jackson3JsonFormatMapper`는 7.3과 7.4 Javadoc에 있고 7.2 Javadoc에는 없습니다. 7.4에서 Jackson 3만 있을 때 이 매퍼가 자동으로 선택되는지는 확인하지 못했습니다. | Hibernate 7.2·7.3·7.4 Javadoc |

분석 단계에서는 "멱등 삽입은 표준 JPA로 표현할 수 없어 네이티브 SQL이 필요하다"고 썼다가, 검증 단계에서 위의 HQL conflict 절을 근거로 보정되었습니다. 이 보정은 AI 결과 검토에 기록할 사례가 될 수 있습니다([07](./07-ai-review-log.md)). 멱등 삽입을 HQL, 네이티브 SQL, 조회 후 삽입 가운데 무엇으로 구현할지는 [03](./03-design-considerations.md)에서 다룹니다.

### 6.3 AI 도구가 Boot 3 관용구를 내놓기 쉬운 이유

- 추론: Boot 3.x는 3.0(2022-11-24 출시)부터 4.0.0(2025-11-20 게시)까지 약 3년 동안 주력 라인이었습니다. 공개된 예제, 블로그 글, Q&A 대부분이 이 기간과 그 이전에 쓰였으므로, 모델이 학습한 관용구도 Boot 2·3 기준에 치우쳐 있을 가능성이 큽니다.
- 추론: 일부 실수는 빌드에서 걸러지지 않습니다. `@MockBean`은 제거되었으므로 컴파일 오류가 납니다. 반면 `spring-boot-starter-web`은 4.2.0에도 deprecated 상태로 남아 있어서 그대로 빌드됩니다. Jackson 2가 다른 의존성을 따라 클래스패스에 들어와 있으면 `com.fasterxml.jackson.databind.ObjectMapper` import도 컴파일되므로, Spring MVC가 쓰지 않는 매퍼를 설정하는 실수가 드러나지 않을 수 있습니다.
- 대응 제안(미확정):
  - 프로젝트 골격은 Initializr로 생성합니다. 2026-12-02에 4.2.0·Kotlin·Gradle Kotlin DSL로 생성해 보니 `spring-boot-starter-webmvc`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `tools.jackson.module:jackson-module-kotlin`, 기술별 테스트 스타터가 들어 있었습니다.
  - 저장소의 `CLAUDE.md`에 Boot 3 관용구를 쓰지 말라는 규칙을 둡니다(초안에 반영되어 있음).
  - §2 샘플 JSON을 원문 그대로 API에 보내는 바인딩 테스트로 직렬화 계층을 확인합니다.
  - AI가 낸 Boot 3 관용구를 고친 내역은 [07](./07-ai-review-log.md)에 남깁니다.
- 상태: 미결정

## 7. RDB

### 7.1 스펙에서 나오는 요구

| 요구 | 근거 | DB에 필요한 기능 |
|---|---|---|
| 같은 거래는 한 번만 저장 | §1 목표 2 "같은 거래가 여러 번 들어와도 테이블에는 한 번만 저장", 성공 지표 "중복 적재율 0% (멱등 키 기준)" | 유니크 제약, 충돌 시 무시하거나 갱신하는 삽입 문법 |
| 알림은 사업장·영업일당 1회 | §1 목표 3, §3 "여러 채널 매출이 동시에 들어와도, 같은 거래가 다시 들어와도 알림은 한 번이어야 합니다." | 동시 요청에서도 1회를 보장하는 유니크 제약. 매출 테이블 안에서 처리한다면 부분 유니크 인덱스 |
| 채널마다 다른 필드 | §2: 14건의 공통 필드는 8개이고, 채널별 필드의 합집합은 27개입니다(코드로 다시 셈). | 넓은 nullable 테이블 또는 JSON 컬럼 |
| 앞자리 0 식별자 | §2.1 50001의 `merchant_number` "0012345678", `card_number` "0000000016054829" | 문자열 컬럼 타입 (DB 제품과 무관) |
| 스키마 제출 | §5 "테이블 스키마도 함께 제출해주세요." | 명시적인 DDL 관리 (8절) |
| 리뷰어 실행 | §6 "소스 코드를 포함한 프로젝트 전체" | 추론: 리뷰어가 별도 설치 없이 띄울 수 있는 로컬 실행 방법(Docker Compose 등) |

"단일 테이블"이 보조 테이블을 허용하는지와 JSON 컬럼을 쓸지는 [02](./02-spec-ambiguities.md)와 [03](./03-design-considerations.md)에서 다룹니다.

### 7.2 제품 비교

| 기준 | PostgreSQL | MySQL | H2 (내장) |
|---|---|---|---|
| 멱등 삽입 | `INSERT ... ON CONFLICT DO NOTHING` 또는 `DO UPDATE`. 충돌 대상(conflict_target)을 지정할 수 있습니다. | `INSERT IGNORE` 또는 `ON DUPLICATE KEY UPDATE` | 운영 DB와 문법이 다를 수 있습니다. |
| 멱등 삽입의 부작용 | 충돌 대상을 지정하면 그 제약의 충돌만 건너뜁니다. | `INSERT IGNORE`는 중복 키 외의 오류도 경고로 바꾸고, 변환 오류가 난 값은 "adjusted to the closest values and inserted" 됩니다. | |
| 부분 유니크 인덱스 | 지원합니다. `ON CONFLICT`가 `index_predicate`로 부분 유니크 인덱스를 추론합니다. | WHERE 절이 있는 부분 인덱스 문법이 없습니다(일반 지식이며, 이번에 문서로 다시 확인하지는 않았습니다). | |
| JSON 컬럼 | `jsonb`, `json` | `JSON` | 운영 DB와 문법이 다를 수 있습니다. |
| ID 생성과 배치 삽입 | SEQUENCE를 쓸 수 있어 Hibernate JDBC 배치가 가능합니다. | 시퀀스가 없어(일반 지식) IDENTITY를 주로 씁니다. Hibernate는 IDENTITY 엔티티 삽입을 배치하지 않습니다. | |
| 지원 중인 버전 | 19(2026-11 출시), 18(지원 종료 2030-11-14, 최신 18.7), 17(2029-11-08), 16, 15. 14는 2026-11-12에 종료되었습니다. | LTS 8.4(Premier 지원 종료 2029-04-30), LTS 9.7(Premier 지원 종료 2031-04-30). 8.0은 2026-04-30에 지원이 모두 끝났습니다. | |
| Spring Boot 연동 | Docker Compose 지원이 `postgres` 이미지를 인식합니다. Flyway 모듈은 `flyway-database-postgresql`입니다. | Docker Compose 지원이 `mysql` 이미지를 인식합니다. Flyway 모듈은 `flyway-mysql`입니다. | 추가 설치가 필요 없습니다. |

H2는 실행하기 가장 쉽지만, upsert·JSON·잠금 문법이 운영 DB와 달라 "RDB 연동 및 설계"를 보여 주기에는 설득력이 떨어질 수 있습니다.

- 제안(미확정): PostgreSQL 18. 충돌 대상을 지정하는 `ON CONFLICT`, 부분 유니크 인덱스, `jsonb`, SEQUENCE 기반 배치를 모두 쓸 수 있어 7.1절의 요구를 가장 폭넓게 충족합니다. 19는 첫 마이너(19.0)만 나온 상태이고 Flyway 12.11이 19를 지원하는지 확인하지 못했으므로, 지원 기간이 충분한 18을 제안합니다.
- 로컬 실행 제안(미확정): `compose.yaml`과 `spring-boot-docker-compose`(developmentOnly)를 씁니다. Initializr는 이미지 태그를 `postgres:latest`로 생성하므로, 재현성을 위해 `postgres:18`처럼 메이저 버전을 고정합니다.
- 상태: 미결정

## 8. 스키마 관리 ("테이블 스키마 제출")

Spring Boot how-to 문서는 "It is recommended to use a single mechanism for schema generation."이라고 권하고, Flyway를 쓰면 `schema.sql`·`data.sql`을 함께 쓰지 말라고 합니다("not recommended and support will be removed in a future release"). 또 Flyway나 Liquibase가 감지되면 `ddl-auto`의 기본값은 `none`입니다.

| 선택지 | 장점 | 단점 |
|---|---|---|
| A. Flyway 마이그레이션 (`classpath:db/migration`의 `V1__init.sql` 등) | 앱이 시작할 때 자동으로 적용됩니다. 스키마 변경이 버전 파일로 쌓입니다. 추론: §6의 커밋 이력, §7의 "형상 관리"와 함께 스키마가 바뀐 순서가 드러납니다. | 스타터와 DB별 모듈을 추가해야 합니다. 마이그레이션이 여러 개가 되면 최종 스키마를 한눈에 보기 어렵습니다. |
| B. 단일 DDL 파일 (`schema.sql`과 `spring.sql.init`) | 단순하고, 파일 하나가 곧 제출할 스키마입니다. | 변경 이력이 남지 않습니다. 다시 실행해도 같은 결과가 나오도록 직접 작성해야 합니다. |
| C. JPA `ddl-auto`로 생성 | 설정만으로 동작합니다. | 스키마가 엔티티에서 파생되므로 유니크 제약·인덱스의 의도가 DDL로 드러나지 않습니다. §5의 "설계"를 보여 주기 어렵습니다. |

- 제안(미확정): A. `spring.jpa.hibernate.ddl-auto`는 `validate`로 두어 엔티티와 마이그레이션이 어긋나면 시작 단계에서 드러나게 합니다. README에서 마이그레이션 파일 경로와 테이블별 역할을 안내합니다. 최종 스키마를 합친 파일을 따로 둘지는 아직 정하지 않았습니다.
- 상태: 미결정

## 9. 빌드 도구

| 선택지 | 장점 | 단점 |
|---|---|---|
| Gradle Kotlin DSL | 빌드 스크립트도 Kotlin이라 언어가 통일됩니다. Initializr가 `gradle-project-kotlin` 형식으로 생성합니다. | 추론: 스크립트를 컴파일하므로 Groovy DSL보다 설정 단계가 느릴 수 있습니다. |
| Gradle Groovy DSL | Initializr의 기본 형식(`gradle-project`)입니다. | 앱 코드와 빌드 스크립트의 언어가 달라집니다. |
| Maven | 설정이 선언적입니다. Boot 4.1.3과 4.2.0은 Maven 3.6.3 이상을 지원합니다. | 추론: Kotlin 프로젝트의 공개 예제는 Gradle 쪽이 더 많습니다. |

- Boot 4.1.3과 4.2.0은 Gradle 8.14 이상의 8.x와 9.x를 지원합니다. 2026-12-02 기준 Gradle 최신 버전은 9.9.3(2026-11-27)이고, Initializr가 생성하는 wrapper도 9.9.3입니다.
- 툴체인은 `java { toolchain { languageVersion = JavaLanguageVersion.of(N) } }`로 선언합니다. Gradle 문서에 따르면, 맞는 JDK가 로컬에 없을 때 내려받으려면 `org.gradle.toolchains.foojay-resolver-convention` 같은 settings 플러그인을 적용해야 합니다. Initializr가 생성한 `settings.gradle.kts`에는 이 플러그인이 없습니다.
- 추론: Gradle wrapper를 저장소에 함께 커밋하면, 리뷰어는 Gradle을 따로 설치하지 않고 같은 버전으로 빌드할 수 있습니다.
- 제안(미확정): Gradle Kotlin DSL, wrapper 9.9.x, 4절에서 고른 JDK의 툴체인, foojay resolver convention 플러그인을 씁니다.
- 상태: 미결정

## 10. 그 밖의 선택

| 항목 | 선택지 | 제안(미확정) | 상태 |
|---|---|---|---|
| 통합 테스트용 DB | Testcontainers(`spring-boot-testcontainers`와 `@ServiceConnection`), Docker Compose 재사용, H2 | Testcontainers. 런타임과 같은 PostgreSQL에서 유니크 제약과 동시성을 시험할 수 있습니다. | 미결정 |
| 관측성(§4 "채널별 적재 건수, 알림 출력 건수") | Actuator·Micrometer 지표, 조회 API, 로그 | 측정 방식은 [03](./03-design-considerations.md)에서 정합니다. Actuator는 Initializr 의존성으로 바로 넣을 수 있습니다. | 미결정 |
| 메시지 큐 같은 추가 인프라 | 도입, 미도입 | 도입하지 않는 쪽에서 출발합니다. 필요성이 드러나면 근거와 함께 먼저 제안합니다(`CLAUDE.md` 작업 원칙). | 미결정 |

## 11. 결정 요약

| ID | 항목 | 제안(미확정) | 주요 대안 | 상태 |
|---|---|---|---|---|
| TS-1 | "유지보수 버전"의 기준 | OSS 지원 기간 | 상용 지원 포함 | 미결정 |
| TS-2 | Spring Boot 라인 | 4.2.x (현재 4.2.0) | 4.1.x (현재 4.1.3) | 미결정 |
| TS-3 | JDK | 21 LTS, Gradle 툴체인으로 고정 | 25 LTS, 17 LTS | 미결정 |
| TS-4 | Kotlin | BOM 관리 버전과 같은 플러그인 버전 (4.2.0이면 2.4.21) | 하한 2.2 이상의 다른 버전 | 미결정 |
| TS-5 | RDB | PostgreSQL 18, Docker Compose 이미지 태그 고정 | MySQL 8.4 LTS, H2 | 미결정 |
| TS-6 | 스키마 관리 | Flyway 마이그레이션, `ddl-auto=validate` | 단일 DDL 파일 | 미결정 |
| TS-7 | 빌드 도구 | Gradle Kotlin DSL, wrapper 9.9.x, foojay resolver | Gradle Groovy DSL, Maven | 미결정 |
| TS-8 | 통합 테스트 DB | Testcontainers | H2 | 미결정 |

## 12. 확인하지 못한 점

- Hibernate 7.4에서 Jackson 3만 클래스패스에 있을 때 `Jackson3JsonFormatMapper`가 자동으로 선택되는지는 확인하지 못했습니다. JSON 컬럼을 쓰기로 하면 구현 단계에서 확인해야 합니다.
- Flyway 12.11이 PostgreSQL 19를 공식 지원 목록에 올렸는지는 확인하지 못했습니다.
- MySQL에 부분 인덱스 문법이 없다는 점은 일반 지식에 근거하며, 이번에 공식 문서로 다시 확인하지는 않았습니다.
- 4.2.0 골격에는 `@Entity`를 open으로 만드는 `allOpen` 설정이 없었습니다. 지연 로딩 프록시가 필요한 구조인지에 따라 추가 여부를 정해야 합니다.

## 출처

확인 일자: 2026-12-02

Spring Boot 지원 일정과 버전

- https://endoflife.date/spring-boot
- https://api.spring.io/projects/spring-boot/generations
- https://api.spring.io/projects/spring-framework/generations
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/maven-metadata.xml
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.0.10/spring-boot-dependencies-4.0.10.pom
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.1.3/spring-boot-dependencies-4.1.3.pom
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.0/spring-boot-dependencies-4.2.0.pom
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-starter-web/4.2.0/spring-boot-starter-web-4.2.0.pom
- https://start.spring.io

Spring 공식 문서

- https://docs.spring.io/spring-boot/system-requirements.html
- https://docs.spring.io/spring-boot/4.1/system-requirements.html
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes
- https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes
- https://docs.spring.io/spring-boot/reference/features/kotlin.html
- https://docs.spring.io/spring-boot/how-to/data-initialization.html
- https://docs.spring.io/spring-boot/reference/features/dev-services.html

Hibernate, Jackson, Flyway

- https://docs.hibernate.org/orm/7.0/migration-guide/migration-guide.html
- https://docs.hibernate.org/orm/7.1/javadocs/org/hibernate/query/criteria/JpaConflictClause.html
- https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/type/format/jackson/Jackson3JsonFormatMapper.html
- https://repo1.maven.org/maven2/tools/jackson/core/jackson-databind/3.1.8/jackson-databind-3.1.8.pom
- https://repo1.maven.org/maven2/org/flywaydb/flyway-database-postgresql/

JDK, Kotlin, Gradle

- https://endoflife.date/eclipse-temurin
- https://adoptium.net/support/
- https://kotlinlang.org/docs/whatsnew23.html
- https://docs.gradle.org/current/userguide/compatibility.html
- https://docs.gradle.org/current/userguide/toolchains.html
- https://services.gradle.org/versions/current

RDB

- https://endoflife.date/postgresql
- https://www.postgresql.org/docs/current/sql-insert.html
- https://endoflife.date/mysql
- https://dev.mysql.com/doc/refman/8.4/en/insert.html
