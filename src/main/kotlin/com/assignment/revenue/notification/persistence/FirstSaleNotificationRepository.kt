package com.assignment.revenue.notification.persistence

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.LocalDate
import java.time.OffsetDateTime

interface FirstSaleNotificationRepository : JpaRepository<FirstSaleNotificationEntity, Long> {

    /**
     * afterId보다 큰 id 가운데 아직 출력하지 않은 행의 id를 오래된 순으로 돌려준다. 잠그지 않으므로 출력하기 직전에 findPendingForUpdate로 다시 잡는다.
     * 주기 조회는 앞 묶음의 마지막 id를 넘겨 이어 읽는다. 처음부터 다시 읽으면 출력에 실패해 남은 행을 같은 주기에 또 가져온다.
     */
    @Query("select n.id from FirstSaleNotificationEntity n where n.printedAt is null and n.id > :afterId order by n.id")
    fun findPendingIdsAfter(afterId: Long, limit: Limit): List<Long>

    /** 영업일에 이미 알림 대기 행이 있는 사업장의 id. 적재 트랜잭션이 상호명을 조회하고 문구를 만들기 전에 후보를 줄이는 데 쓴다. */
    @Query("select n.businessId from FirstSaleNotificationEntity n where n.businessDate = :businessDate and n.businessId in :businessIds")
    fun findNotifiedBusinessIds(businessDate: LocalDate, businessIds: Collection<Long>): List<Long>

    /**
     * 아직 출력하지 않은 행을 잠근다. 다른 트랜잭션이 잡고 있거나 이미 출력했으면 null이다.
     * 잠금 대기시간 -2는 Hibernate에서 FOR UPDATE SKIP LOCKED가 된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select n from FirstSaleNotificationEntity n where n.id = :id and n.printedAt is null")
    fun findPendingForUpdate(id: Long): FirstSaleNotificationEntity?

    /** 출력 시각을 DB 시계(clock_timestamp())로 기록한다. 지연의 시작점(revenue.created_at)과 같은 시계로 재려는 것이다(docs/DESIGN_DECISIONS.md D-06). */
    @Modifying
    @Query("update FirstSaleNotificationEntity n set n.printedAt = function('clock_timestamp') where n.id = :id")
    fun markPrinted(id: Long): Int

    @Query("select n.printedAt from FirstSaleNotificationEntity n where n.id = :id")
    fun findPrintedAt(id: Long): OffsetDateTime
}
