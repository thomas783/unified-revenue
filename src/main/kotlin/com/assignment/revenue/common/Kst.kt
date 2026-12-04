package com.assignment.revenue.common

import java.time.ZoneId

/** 서비스 전체의 기준 시간대(docs/DESIGN_DECISIONS.md D-09). 영업일, "오늘", 알림 시각을 모두 이 시간대로 판단한다. */
val KST: ZoneId = ZoneId.of("Asia/Seoul")
