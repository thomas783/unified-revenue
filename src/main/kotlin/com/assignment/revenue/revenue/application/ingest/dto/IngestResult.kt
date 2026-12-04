package com.assignment.revenue.revenue.application.ingest.dto

/** 레코드 하나의 적재 결과(docs/DESIGN_DECISIONS.md D-05). 기존 행을 갱신하지 않으므로 UPDATED는 없다. */
enum class IngestResult { CREATED, DUPLICATE, CONFLICT, INVALID }
