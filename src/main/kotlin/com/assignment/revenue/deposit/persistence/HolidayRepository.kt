package com.assignment.revenue.deposit.persistence

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.LocalDate

@Repository
class HolidayRepository(
    private val jdbcTemplate: JdbcTemplate,
) {

    fun findHolidays(): Set<LocalDate> =
        jdbcTemplate.queryForList("SELECT holiday_date FROM holiday", LocalDate::class.java).filterNotNull().toSet()

    /** 공휴일 행이 하나라도 있는 연도. 1월 1일은 매년 공휴일이므로 적재된 연도에는 행이 반드시 있다(docs/09-erd.md 3.5절). */
    fun findLoadedYears(): Set<Int> =
        jdbcTemplate.queryForList("SELECT DISTINCT EXTRACT(YEAR FROM holiday_date)::int FROM holiday", Int::class.java)
            .filterNotNull()
            .toSet()
}
