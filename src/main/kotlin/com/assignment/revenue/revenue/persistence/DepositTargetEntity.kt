package com.assignment.revenue.revenue.persistence

import com.assignment.revenue.revenue.domain.DepositStatus
import com.assignment.revenue.revenue.domain.RecordStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 입금예정일 보강이 잠그고 바꾸는 revenue 행의 일부(docs/DESIGN_DECISIONS.md D-01). 행 전체를 담은 RevenueEntity로 잠그면
 * 묶음마다 jsonb 원문까지 읽어 오므로(docs/LOAD_TEST.md 9절), 계산에 필요한 컬럼과 보강 컬럼만 매핑한다.
 * 보강 컬럼만 updatable이라 UPDATE 문이 모두 같은 모양이 되어 JDBC 배치로 묶인다.
 */
@Entity
@Table(name = "revenue")
class DepositTargetEntity {

    @Id
    @Column(name = "id")
    var id: Long = 0
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false, length = 20)
    lateinit var status: RecordStatus
        protected set

    @Column(name = "business_date", nullable = false, updatable = false)
    lateinit var businessDate: LocalDate
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_status", nullable = false, length = 20)
    var depositStatus: DepositStatus = DepositStatus.PENDING
        protected set

    /** 입금예정일. 취소 행에서는 차감 예정일이다(docs/SPEC_DECISIONS.md S-08). */
    @Column(name = "deposit_date")
    var depositDate: LocalDate? = null
        protected set

    @Column(name = "deposit_calculated_at")
    var depositCalculatedAt: OffsetDateTime? = null
        protected set

    /** 계산한 입금예정일을 기록한다. */
    fun recordDepositDate(depositDate: LocalDate, calculatedAt: OffsetDateTime) {
        depositStatus = DepositStatus.DONE
        this.depositDate = depositDate
        depositCalculatedAt = calculatedAt
    }
}
