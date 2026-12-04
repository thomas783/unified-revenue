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
            StorageConstraints.identifierViolation("S".repeat(30), "\uD83D\uDE00".repeat(100)) shouldBe null
        }

        it("서로게이트 짝 하나를 한 글자로 세므로, 31글자부터 막는다") {
            StorageConstraints.identifierViolation("\uD83D\uDE00".repeat(31), "X") shouldBe "source는 30자 이하여야 합니다."
            StorageConstraints.identifierViolation("S", "\uD83D\uDE00".repeat(101)) shouldBe "source_txn_id는 100자 이하여야 합니다."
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
            listOf("a\u0000b", "a\uD800", "\uDC00a", "a\uDC00", "\uDE00\uD83D").forEach {
                StorageConstraints.isStorableText(it).shouldBeFalse()
            }
        }
    }

    describe("unstorableTextViolation") {

        it("중첩된 배열 안의 값까지 보고, 문제가 든 최상위 필드 이름으로 알린다") {
            val payload = mapper.readTree("""{"ok": "a", "items": [{"name": "\u0000"}]}""") as ObjectNode

            StorageConstraints.unstorableTextViolation(payload).shouldNotBeNull() shouldStartWith "items 값에"
        }

        it("중첩된 객체의 필드 이름도 보고, 최상위 필드 이름에 문제가 있으면 이름을 쓰지 않고 알린다") {
            val nested = mapper.readTree("""{"meta": {"k\u0000": 1}}""") as ObjectNode
            val topLevel = mapper.readTree("""{"k\u0000": 1}""") as ObjectNode

            StorageConstraints.unstorableTextViolation(nested).shouldNotBeNull() shouldStartWith "meta 값에"
            StorageConstraints.unstorableTextViolation(topLevel).shouldNotBeNull() shouldStartWith "필드 이름에"
        }

        it("숫자, 불리언, null 값은 검사할 문자가 없으므로 통과한다") {
            StorageConstraints.unstorableTextViolation(mapper.readTree("""{"n": 1, "b": true, "z": null, "d": 1.5}""") as ObjectNode) shouldBe null
        }

        it("문제가 없으면 null이다") {
            StorageConstraints.unstorableTextViolation(mapper.readTree("""{"a": ["b", {"c": 1}]}""") as ObjectNode) shouldBe null
        }
    }
})
