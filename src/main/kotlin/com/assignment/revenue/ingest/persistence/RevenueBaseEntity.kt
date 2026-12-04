package com.assignment.revenue.ingest.persistence

import com.assignment.revenue.deposit.domain.DepositDateResult
import com.assignment.revenue.deposit.domain.DepositStatus
import com.assignment.revenue.ingest.domain.RevenueType
import jakarta.persistence.Column
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.MappedSuperclass
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 승인(revenue)과 취소(revenue_claim)가 함께 가진 컬럼(docs/ERD.md 3.1~3.2절).
 * 행은 적재 SQL(RevenueIngestRepository)이 여러 행 INSERT … ON CONFLICT로 넣으므로 애플리케이션은 이 엔티티를 만들지 않는다.
 * 원문과 적재 결과 컬럼은 updatable = false라 UPDATE에 들어가지 않는다. 입금예정일 보강 상태만 이 엔티티의 메서드로 바꾸므로,
 * UPDATE 문은 보강 컬럼만 담은 같은 문장이 되어 JDBC 배치로 묶인다.
 */
@MappedSuperclass
abstract class RevenueBaseEntity {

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

    /** 입금예정일 계산 결과를 기록한다. 공휴일이 없는 연도에 닿았으면 그 연도를 기다리는 상태로 둔다(docs/ERD.md E-11). */
    fun recordDepositDate(result: DepositDateResult, calculatedAt: OffsetDateTime) {
        depositAttempts += 1
        when (result) {
            is DepositDateResult.Calculated -> {
                depositStatus = DepositStatus.DONE
                depositDate = result.depositDate
                depositWaitingYear = null
                depositCalculatedAt = calculatedAt
            }
            is DepositDateResult.WaitingCalendar -> {
                depositStatus = DepositStatus.WAITING_CALENDAR
                depositWaitingYear = result.year
            }
        }
    }

    /** 기다리던 연도의 공휴일이 들어왔으므로 다시 계산하도록 되돌린다. */
    fun requeueDeposit() {
        depositStatus = DepositStatus.PENDING
        depositWaitingYear = null
    }
}
