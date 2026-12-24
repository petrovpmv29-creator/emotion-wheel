package ru.therapycopilot.audio

import android.content.Context
import android.net.Uri
import ru.therapycopilot.domain.ModelArchive
import ru.therapycopilot.domain.ModelImportException
import java.io.File

class ModelStore(private val context: Context) {
    val modelDir: File = File(context.filesDir, "vosk-model")

    fun isReady(): Boolean = runCatching {
        ModelArchive.validate(modelDir)
        true
    }.getOrDefault(false)

    fun importFrom(uri: Uri): String {
        context.contentResolver.openInputStream(uri).use { input ->
            if (input == null) throw ModelImportException("Не удалось открыть выбранный файл.")
            ModelArchive.unpack(input, modelDir)
        }
        return "Модель сохранена. Разговор в файл не записывается."
    }
}
