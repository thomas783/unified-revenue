package com.assignment.revenue.revenue.persistence

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints

/**
 * 입금예정일을 채울 매출 행을 고른다. 승인과 취소 행을 같은 규칙으로 처리한다(docs/ERD.md 5절, docs/SPEC_DECISIONS.md S-08).
 * 잠금 대기시간 -2는 Hibernate에서 FOR NO KEY UPDATE SKIP LOCKED가 되어, 인스턴스와 스레드가 다른 트랜잭션이 잡은 행을 건너뛰고 나눠 가져간다.
 * 상태는 파라미터가 아니라 리터럴로 쓴다. 파라미터로 넘기면 PostgreSQL의 일반 계획이 부분 인덱스(WHERE deposit_status = …)를 쓰지 못한다.
 * afterId보다 큰 id부터 고른다. 처리한 행의 부분 인덱스 항목은 VACUUM 전까지 인덱스 앞쪽에 남으므로, 스케줄러가 한 주기 안에서
 * 앞 묶음의 마지막 id를 넘겨 이어 읽어야 묶음마다 그 항목들을 처음부터 다시 지나가지 않는다.
 */
interface DepositTargetRepository : JpaRepository<DepositTargetEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query(
        "select t from DepositTargetEntity t " +
            "where t.depositStatus = com.assignment.revenue.revenue.domain.DepositStatus.PENDING and t.id > :afterId order by t.id",
    )
    fun findPendingForUpdate(afterId: Long, limit: Limit): List<DepositTargetEntity>
}
