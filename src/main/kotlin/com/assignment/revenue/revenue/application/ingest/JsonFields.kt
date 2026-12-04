package com.assignment.revenue.revenue.application.ingest

import tools.jackson.databind.JsonNode

/** 필드가 문자열이면 그 값, 없거나 다른 타입이면 null이다. */
internal fun JsonNode.textOrNull(field: String): String? = this[field]?.takeIf { it.isString }?.stringValue()

/** 필드가 64비트 범위의 JSON 정수면 그 값, 아니면 null이다. 문자열로 온 숫자는 받지 않는다. */
internal fun JsonNode.longOrNull(field: String): Long? =
    this[field]?.takeIf { it.isIntegralNumber && it.canConvertToLong() }?.longValue()

/** 필드가 enum 상수 이름과 정확히 같은 문자열이면 그 상수, 아니면 null이다. */
internal inline fun <reified E : Enum<E>> JsonNode.enumOrNull(field: String): E? =
    textOrNull(field)?.let { value -> enumValues<E>().firstOrNull { it.name == value } }
