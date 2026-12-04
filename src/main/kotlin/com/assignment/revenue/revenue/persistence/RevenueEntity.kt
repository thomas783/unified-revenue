package com.assignment.revenue.revenue.persistence

import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 매출. 승인과 취소를 같은 형태로 담고, 같은 거래의 승인과 취소는 status가 다른 두 행이다(docs/ERD.md 3.1절, E-7).
 * 행은 적재 SQL(RevenueIngestRepository)이 여러 행 INSERT … ON CONFLICT로 넣으므로 애플리케이션은 이 엔티티를 만들지 않는다.
 * 적재 뒤 바뀌지 않는 컬럼만 매핑하고, 애플리케이션은 이 엔티티를 읽기만 한다. 입금예정일 보강 컬럼은 보강에 필요한 컬럼만 담은
 * DepositTargetEntity가 맡는다. 보강이 이 엔티티로 행을 잠그면 묶음마다 jsonb 원문까지 읽어 오기 때문이다(docs/LOAD_TEST.md 9절).
 */
@Entity
@Table(name = "revenue")
class RevenueEntity {

    @Id
    @Column(name = "id")
    var id: Long = 0
        protected set

    @Column(name = "business_id", nullable = false, updatable = false)
    var businessId: Long = 0
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "revenue_type", nullable = false, updatable = false, length = 20)
    lateinit var revenueType: RevenueType
        protected set

    @Column(name = "source", nullable = false, updatable = false, length = 30)
    lateinit var source: String
        protected set

    @Column(name = "source_txn_id", nullable = false, updatable = false, length = 100)
    lateinit var sourceTxnId: String
        protected set

    /** 표준 포맷의 status(APPROVED, CANCELED). 유일 키(source, source_txn_id, status)의 일부다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false, length = 20)
    lateinit var status: RecordStatus
        protected set

    @Column(name = "amount", nullable = false, updatable = false)
    var amount: Long = 0
        protected set

    @Column(name = "transacted_at", nullable = false, updatable = false)
    lateinit var transactedAt: OffsetDateTime
        protected set

    @Column(name = "business_date", nullable = false, updatable = false)
    lateinit var businessDate: LocalDate
        protected set

    /** 받은 레코드 원문에서 card_number를 뺀 JSON(docs/DESIGN_DECISIONS.md D-10). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", nullable = false, updatable = false)
    lateinit var rawPayload: String
        protected set

    @Column(name = "received_at", nullable = false, updatable = false)
    lateinit var receivedAt: OffsetDateTime
        protected set

    /** 저장 시각(DB 기본값 clock_timestamp()). 알림 지연의 시작점이다(docs/SPEC_DECISIONS.md S-01). */
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    lateinit var createdAt: OffsetDateTime
        protected set
}
