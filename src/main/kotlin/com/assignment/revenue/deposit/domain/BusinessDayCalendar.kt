package com.assignment.revenue.deposit.domain

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 주말과 관공서 공휴일을 뺀 영업일 달력(docs/SPEC_DECISIONS.md S-06, S-07).
 * 공휴일 행이 하나라도 있는 연도만 적재된 연도로 보고, 적재되지 않은 연도의 날짜는 영업일인지 판단하지 않는다(docs/ERD.md 3.5절).
 */
class BusinessDayCalendar(
    private val holidays: Set<LocalDate>,
    private val loadedYears: Set<Int>,
) {
    /** 기준일 다음 날부터 영업일만 세어 days번째 영업일을 돌려준다. */
    fun plusBusinessDays(base: LocalDate, days: Int): DepositDateResult {
        var date = base
        var counted = 0
        while (counted < days) {
            date = date.plusDays(1)
            if (date.year !in loadedYears) return DepositDateResult.WaitingCalendar(date.year)
            if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY || date in holidays) continue
            counted++
        }
        return DepositDateResult.Calculated(date)
    }
}
