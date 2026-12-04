package com.assignment.revenue.deposit.persistence

import com.assignment.revenue.ingest.persistence.RevenueBaseEntity
import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import org.springframework.data.repository.NoRepositoryBean

/**
 * 입금예정일을 채울 행을 고른다. 승인과 취소 테이블이 같은 쿼리를 쓴다(docs/09-erd.md 5절).
 * 잠금 대기시간 -2는 Hibernate에서 FOR UPDATE SKIP LOCKED가 되어, 인스턴스와 스레드가 다른 트랜잭션이 잡은 행을 건너뛰고 나눠 가져간다.
 * 상태는 파라미터가 아니라 리터럴로 쓴다. 파라미터로 넘기면 PostgreSQL의 일반 계획이 부분 인덱스(WHERE deposit_status = …)를 쓰지 못한다.
 */
@NoRepositoryBean
interface DepositTargetRepository<T : RevenueBaseEntity> : JpaRepository<T, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query(
        "select r from #{#entityName} r " +
            "where r.depositStatus = com.assignment.revenue.deposit.domain.DepositStatus.PENDING order by r.id",
    )
    fun findPendingForUpdate(limit: Limit): List<T>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query(
        "select r from #{#entityName} r " +
            "where r.depositStatus = com.assignment.revenue.deposit.domain.DepositStatus.WAITING_CALENDAR " +
            "and r.depositWaitingYear in :years order by r.id",
    )
    fun findWaitingCalendarForUpdate(years: Collection<Int>, limit: Limit): List<T>
}
