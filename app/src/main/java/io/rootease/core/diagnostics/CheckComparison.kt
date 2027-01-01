package io.rootease.core.diagnostics

import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem

data class CheckChange(
    val title: String,
    /** null: пункта не было в предыдущей проверке. */
    val before: CheckStatus?,
    /** null: пункт исчез в новой проверке. */
    val after: CheckStatus?
)

/** Различия статусов между двумя проверками. Смена языка изменением не считается. */
fun compareChecks(
    previous: List<ReadinessCheckItem>,
    latest: List<ReadinessCheckItem>
): List<CheckChange> {
    val old = previous.associateBy { it.id }
    val latestIds = latest.map { it.id }.toSet()
    val changed = latest.mapNotNull { item ->
        val before = old[item.id]?.status
        if (before == item.status) null else CheckChange(item.title, before, item.status)
    }
    val removed = previous.filter { it.id !in latestIds }
        .map { CheckChange(it.title, it.status, null) }
    return changed + removed
}
