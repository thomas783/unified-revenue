# 아키텍처

> 상태: 결정 (2026-12-04 작성, 2026-12-05 개정). 전체 구조 그림, 패키지 구조와 의존 방향, 적재·알림·보강의 세 흐름, 영속성 방식과 연결 예산을 지금 코드 기준으로 설명합니다.

이 아키텍처의 중심 관심사는 두 가지입니다. 하나는 인스턴스 여러 개가 같은 일을 동시에 해도 한 번만 일어나야 하는 처리(중복 저장 방지, 첫 매출 알림 1회)를 DB 제약과 행 잠금으로 보장하는 것입니다. 다른 하나는 느린 입금예정일 계산이 첫 매출 알림을 늦추지 않도록 두 경로를 나누는 것입니다. 일반 원칙(의존 방향, 트랜잭션 규칙)은 루트 `CLAUDE.md`에 있고, 이 문서는 그 원칙을 이 프로젝트의 구체 구조로 옮긴 결과입니다. 결정 과정과 선택지는 [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md)와 [ERD.md](ERD.md)에 있습니다.

## 전체 구조

아래 그림은 인스턴스 하나 안에서 적재·알림·보강의 세 흐름이 어느 스레드에서 돌고 어느 테이블을 읽고 쓰는지 보여 줍니다. 운영에서는 이런 인스턴스 여러 개가 PostgreSQL 하나를 함께 씁니다. 실선은 호출과 주요 읽기·쓰기이고, 점선은 이벤트입니다. 알림 출력이 지연을 계산하려고 `revenue`의 시각을 읽는 것처럼 작은 조회는 그림에서 뺐습니다.

```mermaid
flowchart TB
    client(["적재 API 호출자"])

    subgraph request["요청 스레드(Tomcat)"]
        controller["RevenueIngestController<br/>POST /api/v1/revenues"]
        service["RevenueIngestService<br/>잠금 충돌이면 최대 3번 실행"]
        parser["RevenueRecordParser<br/>공통 필드, 채널 전략, card_number 제거"]
        subgraph ingestTx["적재 트랜잭션 하나: 동시에 최대 8개"]
            writer["RevenueIngestWriter"]
            enqueuer["FirstSaleNotificationEnqueuer"]
        end
    end

    subgraph asyncPool["applicationTaskExecutor: 8개"]
        afterCommit["커밋 직후 출력<br/>Dispatcher.onEnqueued"]
    end

    subgraph schedulerPool["taskScheduler: 2개"]
        polling["5초 주기 조회<br/>Dispatcher.dispatchPending"]
        depositScheduler["1초 주기 보강<br/>DepositDateScheduler"]
    end

    printer["FirstSaleNotificationPrinter<br/>행 하나에 트랜잭션 하나"]
    enricher["DepositDateEnricher<br/>묶음 하나에 트랜잭션 하나"]
    output["NotificationOutput<br/>콘솔 구현"]
    console(["콘솔"])

    subgraph postgres["PostgreSQL"]
        business[("business")]
        notification[("first_sale_notification")]
        revenue[("revenue")]
        holiday[("holiday")]
    end

    prometheus(["Prometheus"]) -->|"5초마다 수집"| actuator["/actuator/prometheus"]

    client --> controller --> service
    service -->|"1. 검증"| parser
    service -->|"2. 저장"| writer
    writer -->|"INSERT …<br/>ON CONFLICT DO NOTHING"| revenue
    writer -.->|"ApprovalsStoredEvent<br/>트랜잭션 안에서 동기"| enqueuer
    enqueuer -->|"상호명"| business
    enqueuer -->|"이미 알린 사업장 조회<br/>알림 대기 행 INSERT"| notification
    enqueuer -.->|"FirstSaleNotificationsEnqueuedEvent<br/>커밋 뒤"| afterCommit
    afterCommit --> printer
    polling --> printer
    printer -->|"SKIP LOCKED 잠금<br/>printed_at 기록"| notification
    printer --> output --> console
    depositScheduler --> enricher
    enricher -->|"SKIP LOCKED 잠금<br/>입금예정일 UPDATE"| revenue
    enricher -->|"공휴일"| holiday
```

- 적재는 요청 스레드의 트랜잭션 하나로 `revenue`와 `first_sale_notification`을 함께 씁니다. 알림 대기 행은 동기 이벤트로 같은 트랜잭션에서 들어가므로, 매출 행과 함께 커밋되거나 함께 롤백됩니다.
- 알림 출력은 커밋 직후 경로와 주기 조회 경로가 같은 `FirstSaleNotificationPrinter`를 부릅니다. 두 경로나 여러 인스턴스가 같은 행을 잡아도, 행 잠금과 `printed_at` 확인 때문에 한 번만 출력합니다.
- 입금예정일 보강은 알림과 다른 스레드에서 `revenue`의 PENDING 행만 다룹니다. 그래서 보강이 늦어져도 알림 경로는 기다리지 않습니다.

각 흐름의 단계는 [핵심 흐름](#핵심-흐름)에, 스레드 수와 DB 연결 예산은 [스레드와 연결 예산](#스레드와-연결-예산)에 있습니다.

## 패키지와 의존 방향

```
com.assignment.revenue
├── revenue/              매출 레코드와 그 유스케이스(적재, 입금예정일 보강)
│   ├── api/              컨트롤러(RevenueIngestController, POST /api/v1/revenues), 예외 처리기
│   │   └── dto/          응답 DTO(IngestResponse, RecordResultResponse)
│   ├── application/
│   │   ├── ingest/       입력 검증(RevenueRecordParser: 공통 필드 CommonFieldsParser, 저장 제약 StorageConstraints), 재시도(RevenueIngestService),
│   │   │   │             적재 트랜잭션(RevenueIngestWriter), 저장 이벤트(ApprovalsStoredEvent), 예외
│   │   │   ├── channel/  revenue_type별 채널 필드 전략(card, deliveryapp, onlineshopping)
│   │   │   └── dto/      처리 결과(IngestResult, ParseResult, RecordOutcome, CommonFieldsResult, ChannelFieldsResult, StoredApproval)
│   │   └── deposit/      주기 작업(DepositDateScheduler), 묶음 처리(DepositDateEnricher), 설정
│   ├── domain/           RevenueRecord, RecordKey, RevenueRowKey, RecordStatus, RevenueType, ChannelDetail, DepositStatus
│   └── persistence/      revenue 매핑(RevenueEntity, 승인 행과 취소 행을 status로 구분. 보강 컬럼은 DepositTargetEntity), 적재 SQL(RevenueIngestRepository),
│                         보강 대상을 잠그는 리포지토리(DepositTargetRepository)
├── notification/         첫 매출 알림
│   ├── application/      알림 대기 행 생성(FirstSaleNotificationEnqueuer), 커밋 이벤트(FirstSaleNotificationsEnqueuedEvent),
│   │                     후보에서 뺀 승인 수 이벤트(FirstSaleApprovalsSkippedEvent),
│   │                     커밋 직후 출력과 주기 조회(FirstSaleNotificationDispatcher),
│   │                     행 하나 출력(FirstSaleNotificationPrinter), 출력 포트와 콘솔 구현, 문구 재료 생성
│   ├── domain/           문구 재료(FirstSaleNotificationPayload), 채널 표시 이름(ChannelName), 후보에서 뺀 이유(FirstSaleSkipReason)
│   └── persistence/      아웃박스 엔티티, 잠금과 출력 기록(FirstSaleNotificationRepository),
│       │                 알림 대기 행 넣기 SQL(FirstSaleNotificationInsertRepository)
│       └── dto/          알림 대기 행(NotificationRow)
├── calendar/             영업일 달력
│   ├── domain/           주말과 공휴일을 뺀 영업일 계산(BusinessDayCalendar)
│   └── persistence/      공휴일 엔티티와 리포지토리(HolidayEntity, HolidayRepository)
├── business/             사업장 엔티티와 리포지토리(알림의 상호명)
├── common/               여러 기능이 함께 쓰는 상수: 시간대(KST), 지표 이름과 태그 키(MetricNames, MetricTags)
└── config/               스프링 설정: Clock, 비동기 실행, 주기 작업 스위치, 동시 실행 제한
```

패키지 사이의 의존은 한 방향입니다.

```
notification ──▶ revenue ──▶ calendar
     │              │
     │              ▼
     ├─────────▶ common ◀── config
     ▼
  business
```

- `revenue`는 매출 레코드(`RevenueRecord`)와 `revenue` 테이블 매핑, 그리고 이 데이터를 다루는 두 유스케이스인 적재(`application/ingest`)와 입금예정일 보강(`application/deposit`)을 함께 둡니다. `calendar`와 `common` 말고는 다른 패키지에 의존하지 않고, `notification`을 모릅니다.
- `notification`이 `revenue`에 의존하는 것은 알림이 매출 타입(`RevenueRecord`, `RevenueType`)과 매출 행 엔티티(`RevenueEntity`)를 읽고, 적재가 발행하는 `ApprovalsStoredEvent`를 받기 때문입니다. 적재는 새로 저장한 승인을 이 이벤트로 알릴 뿐, 누가 받는지 모릅니다. 알림 대기 행을 고르고 넣는 일은 `notification`의 `FirstSaleNotificationEnqueuer`가 합니다. 적재가 알림 쪽을 직접 부르지 않고 이벤트를 쓰는 이유는 [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-02에 있습니다.
- `calendar`는 공휴일 참조 데이터와 영업일 계산을 둡니다. 공휴일은 매출 데이터가 아니고, 연도마다 적재하는 생애 주기도 따로이므로 매출과 떼어 둡니다(공휴일 API 주기 수집도 후속 작업으로 여기에 들어옵니다). 지금은 입금예정일 보강만 쓰고, 다른 패키지에 의존하지 않습니다.
- 모든 기능은 `common`의 상수(시간대, 지표 이름)와 `config`가 등록한 `Clock`을 쓸 수 있습니다. `common`은 다른 패키지에 의존하지 않습니다.

## 핵심 흐름

### 1. 적재: `POST /api/v1/revenues`

1. `RevenueIngestService`가 본문이 배열인지, 1,000건 이하인지 확인합니다. 아니면 요청 전체를 400으로 거부합니다.
2. `RevenueRecordParser`가 레코드마다 단계를 이어 붙입니다. `CommonFieldsParser`가 공통 필드 8개의 형식을 검증하고, revenue_type별 전략(`ChannelFieldsParser`)이 채널 필드를 해석해 `ChannelDetail`을 만듭니다. 날짜 범위(연도 0001~9999)는 형식 검사에 들어 있습니다. 그다음 `card_number`를 지우고, `StorageConstraints`가 DB가 거부하거나 바꿔 저장할 값(식별자 길이, U+0000과 짝 없는 서로게이트)을 거릅니다. 실패한 레코드만 INVALID가 되고, 문제가 여러 개면 이 순서상 처음 걸린 것을 알립니다.
3. `RevenueIngestWriter.store`가 트랜잭션 하나로 씁니다. 동시 실행 상한(기본 8)이 트랜잭션 바깥에 걸려 있어, 한도를 기다리는 동안에는 DB 연결을 쥐지 않습니다.
   1. 같은 요청 안에서 행 키(source, source_txn_id, status)가 겹치면 배열 순서상 첫 레코드만 남깁니다.
   2. 승인과 취소를 함께 `revenue`에 여러 행 `INSERT … ON CONFLICT (source, source_txn_id, status) DO NOTHING RETURNING` 한 문장으로 넣습니다.
   3. 들어가지 않은 행은 저장된 원문과 한 번의 조회에서 jsonb로 비교해 DUPLICATE나 CONFLICT로 답합니다.
   4. 새로 들어간 승인이 있으면 그 레코드와 매출 행 id를 `ApprovalsStoredEvent`로 발행합니다. 이 이벤트는 트랜잭션 안에서 동기로 전달되므로, 받는 쪽이 쓴 행도 매출 행과 함께 커밋되거나 함께 롤백됩니다.
   5. `notification`의 `FirstSaleNotificationEnqueuer`가 이벤트를 받아, 영업일이 오늘이고 금액이 0보다 크고 알림 대상 채널인 승인으로 아웃박스 행을 넣습니다(`FirstSaleNotificationInsertRepository`). 같은 키의 취소가 있는 승인을 거르고, 사업장·영업일마다 배열 순서상 첫 건만 고르며, 이미 행이 있는 사업장·영업일은 건너뜁니다(유일 제약). 그 전에 이미 알림 대기 행이 있는 사업장을 조회 한 번으로 후보에서 빼므로, 하루 중 대부분인 이미 알린 사업장의 승인은 상호명 조회와 INSERT 없이 끝납니다. 이 리스너는 `@Transactional(propagation = MANDATORY)`이므로 트랜잭션 밖에서 불리면 바로 실패합니다.
   6. 새 아웃박스 행이 있으면 리스너가 그 id로 커밋 이벤트(`FirstSaleNotificationsEnqueuedEvent`)를 발행합니다.
   7. `RevenueIngestWriter.store`는 레코드마다의 결과(`RecordOutcome` 목록)를 돌려줍니다.
4. 잠금 충돌(데드락, 직렬화 오류)이 나면 서비스가 트랜잭션 전체를 최대 3번 실행하고, 그래도 실패하면 503으로 답합니다.

데드락을 막으려고 테이블은 `revenue` → `first_sale_notification` 순서로 쓰고, 각 INSERT의 행은 유일 키 순서로 정렬합니다. `revenue`의 행은 `RevenueRowKey`(source, source_txn_id, status) 순서입니다([ERD.md](ERD.md) 5절). 응답 형식은 [API.md](API.md)에 있습니다.

### 2. 첫 매출 알림 출력

- 적재 트랜잭션이 커밋되면 `@TransactionalEventListener(AFTER_COMMIT)`가 붙은 `@Async` 리스너가 이벤트의 id들을 출력합니다. 롤백되거나 재시도로 버려진 시도는 이벤트가 오지 않습니다.
- 커밋 직후 프로세스가 멈춰 리스너가 놓친 행은 5초 주기 조회가 출력합니다. 한 주기에 500행씩 최대 20번 찾고, 다음 묶음은 앞 묶음의 마지막 id 다음부터 찾습니다. 출력에 실패해 남은 행은 같은 주기에 다시 가져오지 않고 다음 주기에 다시 시도합니다.
- 출력은 행 하나에 트랜잭션 하나입니다. `FirstSaleNotificationPrinter`가 출력하지 않은 행을 `SKIP LOCKED`로 잠그고, `printed_at`을 DB 시계(`clock_timestamp()`)로 기록한 뒤, `NotificationOutput`(콘솔 구현)으로 두 줄을 출력합니다(알림 대기 행 id를 멱등 키로 함께 넘깁니다). 기록을 출력보다 먼저 하므로, 기록이 실패하면 출력하지 않고 롤백되어 다음 주기에 다시 시도합니다. 출력이 실패하면 예외 종류와 상관없이 기록도 롤백합니다. 지연과 지표에 쓸 매출 값(저장·수신 시각, revenue_type)은 매출 행 전체가 아니라 JPQL 프로젝션으로 그 값만 읽습니다. 리스너, 주기 조회, 다른 인스턴스가 같은 행을 잡아도 하나만 출력합니다.
- 출력한 뒤 커밋이 실패하거나 커밋하기 전에 프로세스가 멈추면 그 행은 다시 출력됩니다. 콘솔 출력은 DB 트랜잭션에 참여할 수 없으므로 이 구간이 유일하게 남는 중복 구간입니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-02).

### 3. 입금예정일 보강

- `DepositDateScheduler`가 1초마다 돕니다. PENDING 행을 1,000행씩 최대 100묶음 처리하고, 다음 묶음은 앞 묶음의 마지막 id 다음부터 가져옵니다. 승인 행과 취소 행을 가리지 않고 `revenue`에서 함께 가져옵니다.
- `DepositDateEnricher`는 묶음 하나를 트랜잭션 하나로 처리합니다. 보강에 필요한 컬럼만 매핑한 `DepositTargetEntity`로 PENDING 행을 `SKIP LOCKED`로 잠가 가져오고(jsonb 원문은 읽지 않습니다), 공휴일을 읽어 `business_date` 다음 날부터 주말과 공휴일을 뺀 두 번째 영업일을 계산합니다. 공휴일 테이블에 없는 평일은 영업일로 셉니다([ERD.md](ERD.md) 3.5절, E-11).
- 계산 결과는 엔티티 메서드(`recordDepositDate`)로 기록하고, 커밋할 때 보강 컬럼 세 개만 담은 UPDATE가 JDBC 배치로 나갑니다.
- 알림 경로와 분리되어 있으므로 보강이 늦어도 알림은 늦어지지 않습니다. 보강을 일부러 느리게 해도 알림 p95가 그대로인 것을 측정으로 확인했습니다([LOAD_TEST.md](LOAD_TEST.md) 8절).

## 영속성: JPA와 SQL

모든 테이블을 JPA 엔티티로 매핑하고, 애플리케이션이 뜰 때 `ddl-auto=validate`로 스키마와 맞는지 검증합니다. 처리마다 쓰는 방식은 다음과 같습니다.

| 처리 | 방식 | 이유 |
|---|---|---|
| 승인과 취소 저장 | `JdbcTemplate`: 여러 행 `INSERT … ON CONFLICT DO NOTHING RETURNING` | 레코드 하나가 요청 전체를 실패시키지 않게 하고, 새로 들어간 키를 돌려받아 레코드마다 결과를 가릅니다. JPA에는 이 기능이 없습니다. |
| 저장된 원문과 비교 | `JdbcTemplate`: jsonb 동등 비교 | PostgreSQL 전용 비교입니다. |
| 아웃박스 행 생성 | `JdbcTemplate`: `INSERT … SELECT DISTINCT ON … ON CONFLICT DO NOTHING` | 취소된 승인 거르기와 첫 건 고르기를 한 문장으로 원자적으로 합니다. |
| 알림 출력 | Spring Data JPA: 잠금 조회, JPQL로 `printed_at = clock_timestamp()` | 엔티티 하나를 잠그고 바꾸는 처리입니다. |
| 입금예정일 보강 | Spring Data JPA: `SKIP LOCKED` 묶음 조회, 배치 UPDATE | 엔티티 단위의 상태 변경입니다. |
| 상호명, 공휴일 조회 | Spring Data JPA | 단순 조회입니다. |

엔티티 규칙(적재 뒤 바뀌지 않는 컬럼은 `updatable = false`, 상태 변경은 평범한 값을 받는 메서드, 잠금 쿼리의 상태는 리터럴)은 `CLAUDE.md` 2절에 있습니다. 전환 전후의 성능 비교는 [LOAD_TEST.md](LOAD_TEST.md) 9절에 있습니다.

## 스레드와 연결 예산

| 실행 주체 | 스레드 | 하는 일 |
|---|---|---|
| 요청 스레드(Tomcat) | 요청마다 | 적재 트랜잭션. 동시에 최대 8개(`revenue.ingest.max-concurrent-writes`) |
| `applicationTaskExecutor` | 8개 | 커밋 직후 알림 출력(`@Async`) |
| `taskScheduler` | 2개 | 알림 주기 조회, 입금예정일 보강 |

DB 연결 풀은 10개(`spring.datasource.hikari.maximum-pool-size`)입니다. 적재가 최대 8개를 쓰고, 남은 2개를 배경 작업이 함께 씁니다. 배경 작업마다 전용 연결 풀을 두지 않고, 입구에서 적재의 몫을 제한해 배경 작업의 몫을 남기는 방식입니다. 적재가 포화에 가까운 첨두에서는 배경 작업이 연결을 기다리며 알림이 늦어질 수 있습니다. 이 용량 한계는 [LOAD_TEST.md](LOAD_TEST.md) 7.4~7.6절에 있습니다.

테스트에서는 `scheduling.enabled=false`로 주기 작업을 모두 끕니다. 커밋 직후 출력(`@Async`)은 테스트에서도 켜 둡니다.

## 시간

현재 시각은 주입한 `Clock`(KST)으로 읽고, 테스트는 `Clock`을 고정합니다. 예외는 알림 지연을 재는 두 시각입니다. `revenue.created_at`과 `first_sale_notification.printed_at`은 인스턴스 사이의 시계 차이가 들어가지 않도록 둘 다 DB 시계로 기록합니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-06).
