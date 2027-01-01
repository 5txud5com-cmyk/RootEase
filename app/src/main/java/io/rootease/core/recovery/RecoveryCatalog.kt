package io.rootease.core.recovery

data class CustomRecovery(
    val name: String,
    /** Точные номера моделей (Build.MODEL). Похожая модель не подходит. */
    val models: Set<String>,
    val sourceUrl: String
)

/**
 * Только неофициальные или официальные сборки с известной страницей автора.
 * Новую запись добавлять после проверки страницы и списка моделей на ней.
 */
private val RECOVERIES = listOf(
    CustomRecovery(
        name = "TWRP 3.5.2_9 (неофициальный / unofficial, 2021)",
        models = setOf("SM-G970F", "SM-G973F", "SM-G975F"),
        sourceUrl = "https://forum.xda-developers.com/t/recovery-exynos-twrp-3-5-2_9-for-s10e-s10-s10-update-2021-06-07.4067765/"
    )
)

fun findRecovery(model: String): CustomRecovery? {
    val normalized = model.trim().uppercase()
    return RECOVERIES.firstOrNull { normalized in it.models }
}
