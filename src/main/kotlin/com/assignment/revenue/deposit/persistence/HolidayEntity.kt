package com.assignment.revenue.deposit.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDate

/**
 * 관공서 공휴일. 입금예정일의 영업일 계산에 쓴다(docs/09-erd.md 3.5절).
 * 행은 Flyway 마이그레이션으로 넣고, 애플리케이션은 읽기만 한다.
 */
@Entity
@Table(name = "holiday")
class HolidayEntity(
    @Id
    @Column(name = "holiday_date")
    val holidayDate: LocalDate,

    @Column(name = "name", nullable = false, length = 50)
    val name: String,
)
