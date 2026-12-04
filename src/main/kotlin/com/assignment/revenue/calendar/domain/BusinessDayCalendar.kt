package com.assignment.revenue.calendar.domain

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 주말과 관공서 공휴일을 뺀 영업일 달력(docs/SPEC_DECISIONS.md S-06, S-07).
 * 공휴일 목록에 없는 평일은 영업일로 센다. 다음 연도 공휴일은 연말 전에 넣는다(docs/ERD.md 3.5절, E-11).
 */
class BusinessDayCalendar(private val holidays: Set<LocalDate>) {

    /** 기준일 다음 날부터 영업일만 세어 days번째 영업일을 돌려준다. */
    fun plusBusinessDays(base: LocalDate, days: Int): LocalDate {
        require(days > 0) { "days must be positive: $days" }
        return generateSequence(base.plusDays(1)) { it.plusDays(1) }
            .filter(::isBusinessDay)
            .elementAt(days - 1)
    }

    private fun isBusinessDay(date: LocalDate): Boolean = date.dayOfWeek !in WEEKEND && date !in holidays

    private companion object {
        val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    }
}
