package com.assignment.revenue.deposit.persistence

import java.time.LocalDate

/** 입금예정일을 채울 행. */
data class DepositTarget(val id: Long, val businessDate: LocalDate)
