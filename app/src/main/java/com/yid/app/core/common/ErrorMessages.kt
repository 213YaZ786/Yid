package com.yid.app.core.common

/**
 * Turns an AppError into something a human reads, plus the action that
 * actually helps. Kept out of the UI so it can be unit tested and localised.
 * The explanation is one short fact, or empty when the headline says it all (then nothing is drawn for it).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/core/common/ErrorMessages.kt#ErrorPresentation
 */
data class ErrorPresentation(
    val headline: String,
    val explanation: String,
    val action: ErrorAction
)

/**
 * Try again, the activity log, or nothing to do but wait. OPEN_LOG is drawn as Try again on a page (ErrorPanel): the
 * log is for reporting a problem and stays in Settings.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/core/common/ErrorMessages.kt#ErrorAction
 */
enum class ErrorAction { RETRY, OPEN_LOG, NONE }

/**
 * No status code, host, number of seconds, exception text or pointer to the activity log in what a reader sees (the
 * user, 2026-12-02, "ban, remove, everywhere"): the headline alone, or a line only when it is something the reader can
 * do. Bluesky's own reasons and the host stay in the activity log.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/core/common/ErrorMessages.kt#present
 * not ported: PageNotFound and PageUnavailable (Yiḍ's mapper keeps AccountNotFound for a call with no handle, and a
 * Bluesky handle holds dots, so LinkedOut's `named` test cannot tell it from a host: the account is never named here).
 */
fun AppError.present(): ErrorPresentation = when (this) {
    AppError.Offline -> ErrorPresentation(
        headline = "You are offline",
        explanation = "",
        action = ErrorAction.RETRY
    )

    is AppError.DnsFailure -> ErrorPresentation(
        headline = "Can't reach Bluesky",
        explanation = "",
        action = ErrorAction.RETRY
    )

    is AppError.TlsFailure -> ErrorPresentation(
        headline = "The connection is not secure",
        explanation = "",
        action = ErrorAction.OPEN_LOG
    )

    is AppError.Timeout -> ErrorPresentation(
        headline = "Bluesky is slow to answer",
        explanation = "",
        action = ErrorAction.RETRY
    )

    is AppError.ClientRefused -> ErrorPresentation(
        headline = "Bluesky refused the request",
        explanation = "",
        action = ErrorAction.OPEN_LOG
    )

    // No automatic retry exists, so this must not promise one: the throttle
    // sends nothing until the cooldown is over.
    is AppError.RateLimited -> ErrorPresentation(
        headline = "Asked to slow down",
        explanation = "Try again in a few minutes",
        action = ErrorAction.NONE
    )

    is AppError.ServerError -> ErrorPresentation(
        headline = "Bluesky is having trouble",
        explanation = "",
        action = ErrorAction.RETRY
    )

    // A handle that moved is the usual cause, and Accounts' search finds the new one.
    is AppError.AccountNotFound -> ErrorPresentation(
        headline = "This account is not there",
        explanation = "Its handle may have changed",
        action = ErrorAction.NONE
    )

    is AppError.AccountUnavailable -> ErrorPresentation(
        headline = "This account can't be shown",
        explanation = "",
        action = ErrorAction.NONE
    )

    is AppError.PostUnavailable -> ErrorPresentation(
        headline = "This post can't be shown",
        explanation = "",
        action = ErrorAction.NONE
    )

    is AppError.StorageFailure -> ErrorPresentation(
        headline = "Saved posts couldn't be used",
        explanation = "Check the phone's free space",
        action = ErrorAction.RETRY
    )

    is AppError.Unknown -> ErrorPresentation(
        headline = "Something unexpected happened",
        explanation = "",
        action = ErrorAction.OPEN_LOG
    )
}
