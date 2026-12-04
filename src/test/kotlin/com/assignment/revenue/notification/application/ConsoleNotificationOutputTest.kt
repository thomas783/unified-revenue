package com.assignment.revenue.notification.application

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class ConsoleNotificationOutputTest : DescribeSpec({

    describe("print") {

        it("문구를 표준 출력에 그대로 한 번 쓰고 줄을 바꾼다") {
            val message = "오늘 첫 매출이 확인됐어요\n맛집식당 사장님, 09:14 신한카드에서 15,000원 매출이 발생했어요. 오늘도 힘내세요!"
            val captured = ByteArrayOutputStream()
            val original = System.out
            System.setOut(PrintStream(captured, true, Charsets.UTF_8))
            try {
                ConsoleNotificationOutput().print("1", message)
            } finally {
                System.setOut(original)
            }

            // 다른 스레드의 로그가 같은 표준 출력에 섞일 수 있어, 전체가 아니라 문구가 한 번 나왔는지만 본다.
            captured.toString(Charsets.UTF_8).split(message + System.lineSeparator()).size shouldBe 2
        }
    }
})
