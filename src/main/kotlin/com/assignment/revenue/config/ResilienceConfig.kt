package com.assignment.revenue.config

import org.springframework.context.annotation.Configuration
import org.springframework.resilience.annotation.EnableResilientMethods

/** Spring Framework 7의 복원력 애너테이션(@ConcurrencyLimit 등)을 켠다. */
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
class ResilienceConfig
