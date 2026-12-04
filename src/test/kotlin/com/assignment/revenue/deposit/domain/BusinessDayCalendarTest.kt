package com.assignment.revenue.deposit.domain

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate

class BusinessDayCalendarTest : DescribeSpec({

    // V2 마이그레이션에 있는 공휴일 가운데 이 테스트가 닿는 날만 둔다.
    val holidays = setOf(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-25"), LocalDate.parse("2027-01-01"))
    val calendar = BusinessDayCalendar(holidays, loadedYears = setOf(2026, 2027))

    fun plusTwo(base: String, target: BusinessDayCalendar = calendar) = target.plusBusinessDays(LocalDate.parse(base), 2)

    describe("plusBusinessDays") {

        it("기준일 다음 날부터 세어 두 번째 영업일이다(docs/SPEC_DECISIONS.md S-06의 예: 11-27 금요일 → 12-01 화요일)") {
            plusTwo("2026-11-27") shouldBe DepositDateResult.Calculated(LocalDate.parse("2026-12-01"))
        }

        it("기준일이 주말이어도 다음 날부터 영업일만 센다") {
            plusTwo("2026-11-28") shouldBe DepositDateResult.Calculated(LocalDate.parse("2026-12-01"))
        }

        it("공휴일을 휴무일로 뺀다(docs/SPEC_DECISIONS.md S-07의 12월 25일 사례)") {
            plusTwo("2026-12-24") shouldBe DepositDateResult.Calculated(LocalDate.parse("2026-12-29"))
            plusTwo("2026-12-24", BusinessDayCalendar(emptySet(), setOf(2026))) shouldBe
                DepositDateResult.Calculated(LocalDate.parse("2026-12-28"))
        }

        it("연말에서 다음 해로 넘어가며 신정과 주말을 건너뛴다") {
            plusTwo("2026-12-30") shouldBe DepositDateResult.Calculated(LocalDate.parse("2027-01-04"))
        }

        it("공휴일이 적재되지 않은 연도에 닿으면 계산하지 않고 그 연도를 알린다(docs/ERD.md E-11)") {
            plusTwo("2026-12-30", BusinessDayCalendar(holidays, setOf(2026))) shouldBe DepositDateResult.WaitingCalendar(2027)
        }

        it("기준일의 연도는 적재되지 않았어도, 세는 날들의 연도가 적재되어 있으면 계산한다") {
            plusTwo("2025-12-31") shouldBe DepositDateResult.Calculated(LocalDate.parse("2026-01-05"))
        }
    }
})
