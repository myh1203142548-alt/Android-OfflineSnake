package com.offline.snake.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.offline.snake.model.BackupDecodeResult
import com.offline.snake.model.BackupSnapshot
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoBackupWriteResult(
    val success: Boolean,
    val uriString: String? = null,
    val timestamp: Long = 0L,
    val errorMessage: String? = null
)

class BackupManager(context: Context) {

    private val appContext = context.applicationContext

    fun isAutoBackupSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun writeAutoBackup(
        snapshot: BackupSnapshot,
        existingUri: String?
    ): AutoBackupWriteResult {
        if (!isAutoBackupSupported()) {
            return AutoBackupWriteResult(
                success = false,
                errorMessage = "当前系统低于 Android 10，请使用「导出存档文件」"
            )
        }
        val payloadBytes = BackupCodec.encodeJson(snapshot).toByteArray(Charsets.UTF_8)
        val resolver = appContext.contentResolver
        val nowMs = System.currentTimeMillis()

        // 1. Try updating our previously inserted MediaStore URI in-place
        if (!existingUri.isNullOrBlank()) {
            val reused = runCatching {
                val uri = Uri.parse(existingUri)
                resolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(payloadBytes)
                    out.flush()
                    true
                } ?: false
            }.getOrDefault(false)
            if (reused) {
                return AutoBackupWriteResult(
                    success = true,
                    uriString = existingUri,
                    timestamp = nowMs
                )
            }
        }

        // 2. Otherwise insert a fresh file into Download/SnakeOffline/ (zero permissions on API 29+)
        return runCatching {
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$AUTO_BACKUP_FOLDER"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, AUTO_BACKUP_FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val insertedUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("系统未能创建下载目录备份文件")
            try {
                resolver.openOutputStream(insertedUri, "wt")?.use { out ->
                    out.write(payloadBytes)
                    out.flush()
                } ?: throw IllegalStateException("无法写入下载目录备份文件")
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(insertedUri, doneValues, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw e
            }
            AutoBackupWriteResult(
                success = true,
                uriString = insertedUri.toString(),
                timestamp = nowMs
            )
        }.getOrElse { error ->
            AutoBackupWriteResult(
                success = false,
                errorMessage = error.message ?: "自动备份写入失败"
            )
        }
    }

    fun exportToUri(uri: Uri, snapshot: BackupSnapshot): Result<Unit> = runCatching {
        val bytes = BackupCodec.encodeJson(snapshot).toByteArray(Charsets.UTF_8)
        appContext.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IllegalStateException("无法打开目标文件进行写入")
    }

    fun importFromUri(uri: Uri): BackupDecodeResult {
        return runCatching {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return BackupDecodeResult.Error("无法打开所选存档文件")
            val text = input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_IMPORT_BYTES) {
                        return BackupDecodeResult.Error("文件过大（超过 2MB），不是有效的贪吃蛇存档")
                    }
                    out.write(buf, 0, read)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
            BackupCodec.parseAnyBackup(text)
        }.getOrElse { error ->
            BackupDecodeResult.Error("读取存档失败：${error.message ?: "未知错误"}")
        }
    }

    fun createShareFileUri(snapshot: BackupSnapshot): Result<Uri> = runCatching {
        val exportsDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        // Clean up older temporary exports
        exportsDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                runCatching { file.delete() }
            }
        }
        val target = File(exportsDir, defaultExportFileName(snapshot.exportedAt))
        target.writeBytes(BackupCodec.encodeJson(snapshot).toByteArray(Charsets.UTF_8))
        FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            target
        )
    }

    fun defaultExportFileName(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "snake_backup_${sdf.format(Date(nowMs))}.json"
    }

    companion object {
        const val AUTO_BACKUP_FOLDER = "SnakeOffline"
        const val AUTO_BACKUP_FILE_NAME = "snake_auto_backup.json"
        private const val MAX_IMPORT_BYTES = 2 * 1024 * 1024
    }
}
