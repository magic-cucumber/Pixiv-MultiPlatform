@file:JvmName("UtilDateKt")

package top.kagg886.pmf2.util

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char
import kotlin.jvm.JvmName

public val ChinaDateFormater: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
    year()
    char('-')
    monthNumber()
    char('-')
    day()
    char(' ')
    hour()
    char(':')
    minute()
}

public val ChinaTimeFormater: DateTimeFormat<DateTimeComponents> = DateTimeComponents.Format {
    year()
    char('-')
    monthNumber()
    char('-')
    day()
    char(' ')
    hour()
    char(':')
    minute()
    char(':')
    second()
    char('.')
    secondFraction(3)
}
