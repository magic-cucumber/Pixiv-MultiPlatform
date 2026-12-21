package top.kagg886.pmf2.util

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * 将数字格式化为固定小数位字符串。
 *
 * 示例：
 * 1.234.toFixed(2) -> "1.23"
 * 1.239.toFixed(2) -> "1.24"
 * (-1.239).toFixed(2) -> "-1.24"
 * 1.toFixed(3) -> "1.000"
 */
public fun Number.toFixed(digits: Int): String {
    require(digits >= 0) {
        "digits must be non-negative"
    }

    val value = this.toDouble()
    val negative = value < 0
    val factor = 10.0.pow(digits)
    val scaled = floor(abs(value) * factor + 0.5).toLong()
    val integerPart = scaled / factor.toLong()
    val decimalPart = scaled % factor.toLong()

    return buildString {
        if (negative) {
            append('-')
        }
        append(integerPart)
        if (digits > 0) {
            append('.')
            append(
                decimalPart
                    .toString()
                    .padStart(digits, '0'),
            )
        }
    }
}
