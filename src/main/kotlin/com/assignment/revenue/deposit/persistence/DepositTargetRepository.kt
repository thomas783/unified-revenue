package com.assignment.revenue.deposit.persistence

import com.assignment.revenue.record.persistence.RevenueEntity
import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints

/**
 * 입금예정일을 채울 매출 행을 고른다. 승인과 취소 행을 같은 규칙으로 처리한다(docs/ERD.md 5절, docs/SPEC_DECISIONS.md S-08).
 * 잠금 대기시간 -2는 Hibernate에서 FOR UPDATE SKIP LOCKED가 되어, 인스턴스와 스레드가 다른 트랜잭션이 잡은 행을 건너뛰고 나눠 가져간다.
 * 상태는 파라미터가 아니라 리터럴로 쓴다. 파라미터로 넘기면 PostgreSQL의 일반 계획이 부분 인덱스(WHERE deposit_status = …)를 쓰지 못한다.
 */
interface DepositTargetRepository : JpaRepository<RevenueEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query(
        "select r from RevenueEntity r " +
            "where r.depositStatus = com.assignment.revenue.record.domain.DepositStatus.PENDING order by r.id",
    )
    fun findPendingForUpdate(limit: Limit): List<RevenueEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query(
        "select r from RevenueEntity r " +
            "where r.depositStatus = com.assignment.revenue.record.domain.DepositStatus.WAITING_CALENDAR " +
            "and r.depositWaitingYear in :years order by r.id",
    )
    fun findWaitingCalendarForUpdate(years: Collection<Int>, limit: Limit): List<RevenueEntity>
}
