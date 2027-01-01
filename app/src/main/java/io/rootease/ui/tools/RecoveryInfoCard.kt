package io.rootease.ui.tools

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.rootease.core.recovery.findRecovery

@Composable
fun RecoveryInfoCard(isRussian: Boolean, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val recovery = findRecovery(Build.MODEL)

    fun tr(ru: String, en: String) = if (isRussian) ru else en

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                tr("Своё рекавери для телефона", "Custom recovery for your phone"),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                tr(
                    "Рекавери это отдельная программа, которая запускается вместо Android. RootEase ничего не прошивает, а только показывает, что известно о твоей модели.",
                    "Recovery is a separate program that runs instead of Android. RootEase does not flash anything, it only shows what is known about your model."
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(tr("Твоя модель: ", "Your model: ") + Build.MODEL)
            if (recovery == null) {
                Text(
                    tr(
                        "В списке RootEase пока нет рекавери для этой модели. Не прошивай файлы от других моделей.",
                        "RootEase has no recovery listed for this model yet. Do not flash files made for other models."
                    )
                )
            } else {
                Text(recovery.name)
                Text(
                    tr(
                        "RootEase не проверял эту сборку на телефоне. До прошивки нужны: стоковая прошивка точно для твоей модели, копия важных файлов и компьютер для восстановления. Ошибка может оставить телефон без загрузки. Автор предупреждает: попытка расшифровать данные в TWRP может заблокировать хранилище на сутки.",
                        "RootEase has not tested this build. Before flashing you need stock firmware for your exact model, a backup of your files and a computer for restoring. A mistake can leave the phone unable to boot. The author warns that trying to decrypt data in TWRP can lock storage for a day."
                    ),
                    color = MaterialTheme.colorScheme.error
                )
                Button(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(recovery.sourceUrl))
                        if (runCatching { context.startActivity(intent) }.isFailure) {
                            onMessage(tr("Не найден браузер", "No browser found"))
                        }
                    }
                ) { Text(tr("Открыть страницу автора", "Open the author's page")) }
            }
        }
    }
}
