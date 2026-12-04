package com.assignment.revenue.notification.application

/** 적재 트랜잭션이 새로 넣은 알림 대기 행의 id. 커밋된 뒤에 FirstSaleNotificationDispatcher가 받아 출력한다. */
data class FirstSaleNotificationsEnqueuedEvent(val notificationIds: List<Long>)
