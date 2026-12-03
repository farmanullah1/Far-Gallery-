package com.example.feature.diagnostics

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R
import com.example.core.common.ErrorCause
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorSeverity
import com.example.core.common.ErrorStatus

enum class ErrorFatalFilter {
    All,
    CrashesOnly,
    NonFatalOnly,
}

@Immutable
data class ErrorLogFilterState(
    val query: String = "",
    val fatalFilter: ErrorFatalFilter = ErrorFatalFilter.All,
    val severity: ErrorSeverity? = null,
    val cause: ErrorCause? = null,
    val status: ErrorStatus? = null,
) {
    val hasActiveFilter: Boolean
        get() = query.isNotBlank() ||
            fatalFilter != ErrorFatalFilter.All ||
            severity != null ||
            cause != null ||
            status != null
}

@Immutable
data class ErrorLogSummary(
    val total: Int,
    val openCount: Int,
    val crashCount: Int,
    val resolvedCount: Int,
)

fun computeErrorLogSummary(records: List<ErrorLogRecord>): ErrorLogSummary = ErrorLogSummary(
    total = records.size,
    openCount = records.count { it.status != ErrorStatus.Resolved },
    crashCount = records.count { it.isFatal },
    resolvedCount = records.count { it.status == ErrorStatus.Resolved },
)

fun filterErrorLogs(
    records: List<ErrorLogRecord>,
    filter: ErrorLogFilterState,
): List<ErrorLogRecord> {
    val q = filter.query.trim().lowercase()
    return records.filter { item ->
        val matchesFatal = when (filter.fatalFilter) {
            ErrorFatalFilter.All -> true
            ErrorFatalFilter.CrashesOnly -> item.isFatal
            ErrorFatalFilter.NonFatalOnly -> !item.isFatal
        }
        val matchesSeverity = filter.severity == null || item.severity == filter.severity
        val matchesCause = filter.cause == null || item.cause == filter.cause
        val matchesStatus = filter.status == null || item.status == filter.status
        val matchesQuery = q.isEmpty() ||
            item.errorCode.lowercase().contains(q) ||
            item.errorMessage.lowercase().contains(q) ||
            item.contextSummary.lowercase().contains(q) ||
            item.stackTrace.lowercase().contains(q) ||
            item.cause.storageKey.lowercase().contains(q)
        matchesFatal && matchesSeverity && matchesCause && matchesStatus && matchesQuery
    }
}

@StringRes
fun ErrorCause.labelRes(): Int = when (this) {
    ErrorCause.App -> R.string.error_log_cause_app
    ErrorCause.Device -> R.string.error_log_cause_device
    ErrorCause.Network -> R.string.error_log_cause_network
    ErrorCause.ThirdPartyService -> R.string.error_log_cause_third_party
    ErrorCause.Unknown -> R.string.error_log_cause_unknown
}

@StringRes
fun ErrorCause.explanationRes(): Int = when (this) {
    ErrorCause.App -> R.string.error_log_cause_explain_app
    ErrorCause.Device -> R.string.error_log_cause_explain_device
    ErrorCause.Network -> R.string.error_log_cause_explain_network
    ErrorCause.ThirdPartyService -> R.string.error_log_cause_explain_third_party
    ErrorCause.Unknown -> R.string.error_log_cause_explain_unknown
}

@StringRes
fun ErrorSeverity.labelRes(): Int = when (this) {
    ErrorSeverity.Critical -> R.string.error_log_severity_critical
    ErrorSeverity.Error -> R.string.error_log_severity_error
    ErrorSeverity.Warning -> R.string.error_log_severity_warning
    ErrorSeverity.Info -> R.string.error_log_severity_info
}

@StringRes
fun ErrorStatus.labelRes(): Int = when (this) {
    ErrorStatus.Open -> R.string.error_log_status_open
    ErrorStatus.Acknowledged -> R.string.error_log_status_acknowledged
    ErrorStatus.Resolved -> R.string.error_log_status_resolved
}
