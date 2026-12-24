package ru.therapycopilot.domain

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

class ModelImportException(message: String) : Exception(message)

/**
 * Распаковка модели Vosk. Разговор сюда не попадает: сохраняется только модель.
 */
object ModelArchive {
    private val requiredRelative = listOf(
        "am/final.mdl",
        "conf/mfcc.conf",
        "graph/words.txt",
    )

    fun unpack(input: InputStream, destination: File) {
        if (destination.exists()) {
            destination.deleteRecursively()
        }
        destination.mkdirs()
        val destRoot = destination.canonicalFile
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = safeTarget(destRoot, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output -> zip.copyTo(output) }
                }
                zip.closeEntry()
            }
        }
        val modelRoot = findModelRoot(destRoot)
            ?: throw ModelImportException("В архиве нет структуры модели Vosk.")
        if (modelRoot != destRoot) {
            // Поднимаем содержимое единственной корневой папки, не выходя из каталога модели.
            modelRoot.listFiles()?.forEach { child ->
                val moved = File(destRoot, child.name)
                if (!child.renameTo(moved)) {
                    child.copyRecursively(moved, overwrite = true)
                    child.deleteRecursively()
                }
            }
            modelRoot.deleteRecursively()
        }
        validate(destRoot)
    }

    fun validate(modelDir: File) {
        val root = modelDir.canonicalFile
        requiredRelative.forEach { relative ->
            val file = File(root, relative).canonicalFile
            if (!file.path.startsWith(root.path + File.separator) && file.path != root.path) {
                throw ModelImportException("Путь модели выходит за каталог.")
            }
            if (!file.isFile) {
                throw ModelImportException("В модели нет файла $relative.")
            }
        }
        val graph = File(root, "graph")
        val hasGraph = File(graph, "HCLG.fst").isFile || File(graph, "HCLr.fst").isFile
        if (!hasGraph) {
            throw ModelImportException("В модели нет графа graph/HCLG.fst или graph/HCLr.fst.")
        }
    }

    fun safeTarget(destRoot: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains(":")) {
            throw ModelImportException("Архив содержит недопустимый путь.")
        }
        val target = File(destRoot, normalized).canonicalFile
        val rootPath = destRoot.canonicalFile.path
        if (target.path != rootPath && !target.path.startsWith(rootPath + File.separator)) {
            throw ModelImportException("Архив пытается записать файл вне каталога модели.")
        }
        return target
    }

    private fun findModelRoot(dir: File): File? {
        if (looksLikeModel(dir)) return dir
        val children = dir.listFiles()?.filter { it.isDirectory }.orEmpty()
        if (children.size == 1 && looksLikeModel(children.first())) return children.first()
        return children.firstOrNull { looksLikeModel(it) }
    }

    private fun looksLikeModel(dir: File): Boolean =
        File(dir, "am/final.mdl").isFile && File(dir, "graph").isDirectory
}
