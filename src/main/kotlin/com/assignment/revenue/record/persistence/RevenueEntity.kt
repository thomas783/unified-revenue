package com.assignment.revenue.record.persistence

import com.assignment.revenue.record.domain.DepositStatus
import com.assignment.revenue.record.domain.RecordStatus
import com.assignment.revenue.record.domain.RevenueType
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
 * 원문과 적재 결과 컬럼은 updatable = false라 UPDATE에 들어가지 않는다. 입금예정일 보강 상태만 이 엔티티의 메서드로 바꾸므로,
 * UPDATE 문은 보강 컬럼만 담은 같은 문장이 되어 JDBC 배치로 묶인다.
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

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_status", nullable = false, length = 20)
    var depositStatus: DepositStatus = DepositStatus.PENDING
        protected set

    /** 입금예정일. 취소 행에서는 차감 예정일이다(docs/SPEC_DECISIONS.md S-08). */
    @Column(name = "deposit_date")
    var depositDate: LocalDate? = null
        protected set

    @Column(name = "deposit_attempts", nullable = false)
    var depositAttempts: Int = 0
        protected set

    @Column(name = "deposit_waiting_year")
    var depositWaitingYear: Int? = null
        protected set

    @Column(name = "deposit_calculated_at")
    var depositCalculatedAt: OffsetDateTime? = null
        protected set

    /** 계산한 입금예정일을 기록한다. */
    fun recordDepositDate(depositDate: LocalDate, calculatedAt: OffsetDateTime) {
        depositAttempts += 1
        depositStatus = DepositStatus.DONE
        this.depositDate = depositDate
        depositWaitingYear = null
        depositCalculatedAt = calculatedAt
    }

    /** 공휴일 데이터가 없는 연도에 닿아 계산하지 못했으므로, 그 연도의 공휴일이 들어올 때까지 기다리게 둔다(docs/ERD.md E-11). */
    fun recordWaitingCalendar(year: Int) {
        depositAttempts += 1
        depositStatus = DepositStatus.WAITING_CALENDAR
        depositWaitingYear = year
    }

    /** 기다리던 연도의 공휴일이 들어왔으므로 다시 계산하도록 되돌린다. */
    fun requeueDeposit() {
        depositStatus = DepositStatus.PENDING
        depositWaitingYear = null
    }
}
