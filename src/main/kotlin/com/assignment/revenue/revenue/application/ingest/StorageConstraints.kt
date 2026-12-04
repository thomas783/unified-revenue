package com.assignment.revenue.revenue.application.ingest

import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode

/**
 * revenue 테이블과 PostgreSQL이 그대로 받지 못하는 값을 저장 전에 거르는 규칙(docs/DESIGN_DECISIONS.md D-05의 DB 제약 사전 검사).
 * 이런 값이 한 건이라도 INSERT에 섞이면 요청 전체가 실패하거나 원문이 바뀌므로, 그 레코드만 INVALID로 돌린다.
 * 위반하면 이유를, 통과하면 null을 돌려준다. 컬럼 길이나 타입을 바꾸는 마이그레이션을 추가하면 이 규칙도 함께 바꾼다.
 */
object StorageConstraints {

    // revenue의 source varchar(30), source_txn_id varchar(100)과 같다. PostgreSQL은 코드 포인트로 센다.
    const val MAX_SOURCE_LENGTH = 30
    const val MAX_SOURCE_TXN_ID_LENGTH = 100

    private const val UNSTORABLE_TEXT = "저장할 수 없는 문자(U+0000이나 짝이 없는 서로게이트)가 있습니다."

    /** 식별자가 컬럼 길이를 넘으면 그 이유를 돌려준다. */
    fun identifierViolation(source: String, sourceTxnId: String): String? =
        when {
            source.codePointLength() > MAX_SOURCE_LENGTH -> "source는 ${MAX_SOURCE_LENGTH}자 이하여야 합니다."
            sourceTxnId.codePointLength() > MAX_SOURCE_TXN_ID_LENGTH -> "source_txn_id는 ${MAX_SOURCE_TXN_ID_LENGTH}자 이하여야 합니다."
            else -> null
        }

    /**
     * 저장할 payload(card_number를 뺀 원문)에서 그대로 저장할 수 없는 문자가 든 첫 필드를 찾는다.
     * U+0000은 jsonb와 text가 받지 않아 요청 전체가 실패하고, 짝 없는 서로게이트는 JDBC가 ?로 바꿔 원문이 달라진다.
     */
    fun unstorableTextViolation(payload: ObjectNode): String? =
        payload.properties().firstNotNullOfOrNull { (name, value) ->
            when {
                !isStorableText(name) -> "필드 이름에 $UNSTORABLE_TEXT"
                !value.isStorableTree() -> "$name 값에 $UNSTORABLE_TEXT"
                else -> null
            }
        }

    /** U+0000이 없고 서로게이트가 모두 상위·하위 짝을 이루면 true다. 응답에 식별자를 돌려줄 수 있는지 판단할 때도 쓴다. */
    fun isStorableText(text: String): Boolean =
        text.indices.none { i ->
            val c = text[i]
            c == '\u0000' ||
                (c.isHighSurrogate() && text.getOrNull(i + 1)?.isLowSurrogate() != true) ||
                (c.isLowSurrogate() && text.getOrNull(i - 1)?.isHighSurrogate() != true)
        }

    private fun JsonNode.isStorableTree(): Boolean =
        when {
            isString -> isStorableText(stringValue())
            isObject -> properties().all { (name, value) -> isStorableText(name) && value.isStorableTree() }
            isArray -> values().all { it.isStorableTree() }
            else -> true
        }

    private fun String.codePointLength(): Int = codePointCount(0, length)
}
