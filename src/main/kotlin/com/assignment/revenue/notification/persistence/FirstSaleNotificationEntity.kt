package com.assignment.revenue.notification.persistence

import com.assignment.revenue.revenue.persistence.RevenueEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 첫 매출 알림 대기 행(트랜잭셔널 아웃박스, docs/DESIGN_DECISIONS.md D-02). 사업장·영업일마다 한 행만 생긴다.
 * 행은 적재 트랜잭션의 SQL(INSERT … SELECT DISTINCT ON … ON CONFLICT)이 넣고, 디스패처가 출력하기 직전에 같은 트랜잭션에서 printed_at을 채운다.
 */
@Entity
@Table(name = "first_sale_notification")
class FirstSaleNotificationEntity {

    @Id
    @Column(name = "id")
    var id: Long = 0
        protected set

    @Column(name = "business_id", nullable = false)
    var businessId: Long = 0
        protected set

    @Column(name = "business_date", nullable = false)
    lateinit var businessDate: LocalDate
        protected set

    /** 알림을 일으킨 매출(승인). 출력할 때 지연과 지표에 쓸 값만 JPQL로 골라 읽으므로(FirstSaleNotificationRepository.findPrinted) 엔티티로는 가져오지 않는다. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "revenue_id", nullable = false)
    lateinit var revenue: RevenueEntity
        protected set

    /** 출력할 문구의 재료(상호명, 거래 시각, 채널 표시 이름, 금액) JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false)
    lateinit var payload: String
        protected set

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    lateinit var createdAt: OffsetDateTime
        protected set

    @Column(name = "printed_at")
    var printedAt: OffsetDateTime? = null
        protected set
}
