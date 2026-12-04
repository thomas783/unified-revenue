package com.assignment.revenue.deposit.domain

import java.time.LocalDate

/** 입금예정일 계산 결과. 공휴일이 적재되지 않은 연도에 닿으면 계산하지 않고 그 연도를 알린다(docs/09-erd.md E-11). */
sealed interface DepositDateResult {
    data class Calculated(val depositDate: LocalDate) : DepositDateResult

    data class WaitingCalendar(val year: Int) : DepositDateResult
}
