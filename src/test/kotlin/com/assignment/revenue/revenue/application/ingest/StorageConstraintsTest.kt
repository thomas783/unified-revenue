package com.assignment.revenue.revenue.application.ingest

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode

class StorageConstraintsTest : DescribeSpec({

    val mapper = JsonMapper.builder().build()

    describe("identifierViolation") {

        it("코드 포인트로 세어 컬럼 길이 안이면 통과한다") {
            StorageConstraints.identifierViolation("\uD83D\uDE00".repeat(30), "X".repeat(100)) shouldBe null
        }

        it("source가 30자를 넘으면 source를, 그다음 source_txn_id가 100자를 넘으면 source_txn_id를 알린다") {
            StorageConstraints.identifierViolation("S".repeat(31), "X".repeat(101)) shouldBe "source는 30자 이하여야 합니다."
            StorageConstraints.identifierViolation("SHINHAN", "X".repeat(101)) shouldBe "source_txn_id는 100자 이하여야 합니다."
        }
    }

    describe("isStorableText") {

        it("상위·하위 서로게이트 짝과 보통 문자는 저장할 수 있다") {
            StorageConstraints.isStorableText("맛집 \uD83D\uDE00").shouldBeTrue()
        }

        it("U+0000, 짝 없는 상위 서로게이트, 짝 없는 하위 서로게이트, 뒤집힌 짝은 저장할 수 없다") {
            listOf("a\u0000b", "a\uD800", "\uDC00a", "\uDE00\uD83D").forEach {
                StorageConstraints.isStorableText(it).shouldBeFalse()
            }
        }
    }

    describe("unstorableTextViolation") {

        it("중첩된 배열 안의 값까지 보고, 문제가 든 최상위 필드 이름으로 알린다") {
            val payload = mapper.readTree("""{"ok": "a", "items": [{"name": "\u0000"}]}""") as ObjectNode

            StorageConstraints.unstorableTextViolation(payload).shouldNotBeNull() shouldStartWith "items 값에"
        }

        it("문제가 없으면 null이다") {
            StorageConstraints.unstorableTextViolation(mapper.readTree("""{"a": ["b", {"c": 1}]}""") as ObjectNode) shouldBe null
        }
    }
})
