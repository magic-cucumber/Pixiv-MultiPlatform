package top.kagg886.pmf2.backend.database.converters

import androidx.room3.ColumnTypeConverter
import co.touchlab.kermit.Severity

class SeverityConverter {
    @ColumnTypeConverter
    fun convertSeverity(value: Severity): Int {
        return value.ordinal
    }

    @ColumnTypeConverter
    fun reConvertSeverity(value: Int): Severity {
        return Severity.entries.first { it.ordinal == value }
    }
}
