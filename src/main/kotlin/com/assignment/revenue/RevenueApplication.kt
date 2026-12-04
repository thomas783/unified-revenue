package com.assignment.revenue

import com.assignment.revenue.config.KST
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import java.util.TimeZone

@SpringBootApplication
@ConfigurationPropertiesScan
class RevenueApplication

fun main(args: Array<String>) {
    TimeZone.setDefault(TimeZone.getTimeZone(KST))
    runApplication<RevenueApplication>(*args)
}
