package io.rootease.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

private data class Page(val titleRu: String, val textRu: String, val titleEn: String, val textEn: String)

private val pages = listOf(
    Page(
        "Что такое Root",
        "Root даёт приложениям полный доступ к телефону. Разрешай его только тем приложениям, которым доверяешь. Ошибочная команда может удалить данные или помешать телефону загрузиться.",
        "What is root",
        "Root gives apps full access to your phone. Grant it only to apps you trust. A wrong command can erase data or stop the phone from booting."
    ),
    Page(
        "Модули",
        "Модули меняют работу системы. Ставь их по одному и перезагружайся после каждого: так понятно, какой вызвал проблему. Скачивай только из источников, которым доверяешь.",
        "Modules",
        "Modules change how the system works. Install them one at a time and reboot after each, so you know which one caused a problem. Use trusted sources only."
    ),
    Page(
        "Если телефон не загружается",
        "Заранее узнай, как войти в безопасный режим и Recovery на своей модели и как отключить модули в твоём Root-приложении. Держи копию важных файлов не на телефоне.",
        "If the phone does not boot",
        "Learn in advance how to enter safe mode and recovery on your model, and how to disable modules in your root app. Keep important files backed up elsewhere."
    ),
    Page(
        "С чего начать",
        "1. «Готовность»: посмотри Smart Fix.\n2. «Настройки»: сохрани резервную копию.\n3. Только потом устанавливай модули.",
        "Where to start",
        "1. Readiness: check Smart Fix.\n2. Settings: save a backup.\n3. Only then install modules."
    )
)

@Composable
fun OnboardingDialog(isRussian: Boolean, onFinish: () -> Unit) {
    var index by remember { mutableStateOf(0) }
    val page = pages[index]
    val last = index == pages.lastIndex

    AlertDialog(
        onDismissRequest = onFinish,
        title = { Text(if (isRussian) page.titleRu else page.titleEn) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(if (isRussian) page.textRu else page.textEn)
                Text("${index + 1} / ${pages.size}")
            }
        },
        confirmButton = {
            TextButton(onClick = { if (last) onFinish() else index++ }) {
                Text(
                    if (last) { if (isRussian) "Понятно" else "Got it" }
                    else { if (isRussian) "Дальше" else "Next" }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { if (index == 0) onFinish() else index-- }) {
                Text(
                    if (index == 0) { if (isRussian) "Пропустить" else "Skip" }
                    else { if (isRussian) "Назад" else "Back" }
                )
            }
        }
    )
}
