package com.offline.snake.data

import com.offline.snake.model.BackupDecodeResult
import com.offline.snake.model.BackupSnapshot
import com.offline.snake.model.BonusFood
import com.offline.snake.model.Difficulty
import com.offline.snake.model.Direction
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameTheme
import com.offline.snake.model.GridPoint
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.MatchRecord
import com.offline.snake.model.SavedGameSession
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Pure-Kotlin, zero-dependency backup codec supporting API 24–35 and JVM unit tests.
 * Uses canonical JSON + SHA-256 checksum + RFC 4648 Base64URL(GZIP(JSON)) for migration codes.
 */
object BackupCodec {

    const val MIGRATION_PREFIX = "SNAKE1:"
    private const val MAX_DECOMPRESSED_BYTES = 512 * 1024 // 512 KB safety guard
    private const val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun modeBestKey(mode: GameMode, difficulty: Difficulty): String =
        "${mode.name}_${difficulty.name}"

    fun encodeJson(snapshot: BackupSnapshot): String {
        val canonicalData = buildCanonicalDataJson(
            stats = snapshot.stats,
            settings = snapshot.settings,
            history = snapshot.history,
            savedGame = snapshot.savedGame
        )
        val checksum = sha256Hex(canonicalData)
        return buildString(canonicalData.length + 160) {
            append('{')
            append("\"schemaVersion\":").append(BackupSnapshot.CURRENT_SCHEMA_VERSION).append(',')
            append("\"appId\":").append(quoteJson(BackupSnapshot.APP_ID)).append(',')
            append("\"exportedAt\":").append(snapshot.exportedAt.coerceAtLeast(0L)).append(',')
            append("\"checksum\":").append(quoteJson(checksum)).append(',')
            append("\"data\":").append(canonicalData)
            append('}')
        }
    }

    fun decodeJson(raw: String): BackupDecodeResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return BackupDecodeResult.Error("存档内容为空")
        }
        val root = try {
            JsonParser(trimmed).parseRoot()
        } catch (e: Exception) {
            return BackupDecodeResult.Error("存档格式无效，无法解析 JSON 内容")
        }
        val rootObj = root as? Map<*, *>
            ?: return BackupDecodeResult.Error("存档格式无效：根节点必须是对象")

        val schemaVersion = (rootObj["schemaVersion"] as? Number)?.toInt()
            ?: return BackupDecodeResult.Error("缺少存档版本号")
        if (schemaVersion != BackupSnapshot.CURRENT_SCHEMA_VERSION) {
            return BackupDecodeResult.Error("不支持的存档版本：v$schemaVersion")
        }

        val appId = rootObj["appId"] as? String
        if (appId != BackupSnapshot.APP_ID) {
            return BackupDecodeResult.Error("非本应用的存档文件（appId 不匹配）")
        }

        val exportedAt = ((rootObj["exportedAt"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        val checksum = rootObj["checksum"] as? String
            ?: return BackupDecodeResult.Error("存档缺少校验码")
        val dataObj = rootObj["data"] as? Map<*, *>
            ?: return BackupDecodeResult.Error("存档缺少核心数据段")

        val stats = parseStats(dataObj["stats"] as? Map<*, *>)
            ?: return BackupDecodeResult.Error("存档战绩数据损坏")
        val settings = parseSettings(dataObj["settings"] as? Map<*, *>)
        val history = parseHistory(dataObj["history"] as? List<*>)
        val hasSavedGameField = dataObj.containsKey("savedGame") && dataObj["savedGame"] != null
        val savedGame = if (hasSavedGameField) {
            parseSavedGame(dataObj["savedGame"] as? Map<*, *>)
                ?: return BackupDecodeResult.Error("存档残局数据损坏")
        } else {
            null
        }

        val recomputedCanonical = buildCanonicalDataJson(stats, settings, history, savedGame)
        val recomputedChecksum = sha256Hex(recomputedCanonical)
        if (!checksum.equals(recomputedChecksum, ignoreCase = true)) {
            return BackupDecodeResult.Error("存档校验失败：文件可能已损坏或被修改")
        }

        return BackupDecodeResult.Success(
            BackupSnapshot(
                schemaVersion = schemaVersion,
                exportedAt = exportedAt,
                stats = stats,
                settings = settings,
                history = history,
                savedGame = savedGame
            )
        )
    }

    fun encodeMigrationCode(snapshot: BackupSnapshot): String {
        val jsonBytes = encodeJson(snapshot).toByteArray(Charsets.UTF_8)
        val gzBytes = gzipCompress(jsonBytes)
        return MIGRATION_PREFIX + base64UrlEncode(gzBytes)
    }

    fun decodeMigrationCode(raw: String): BackupDecodeResult {
        val compact = raw.filterNot { it.isWhitespace() }
        if (compact.isEmpty()) {
            return BackupDecodeResult.Error("迁移口令为空")
        }
        if (!compact.startsWith(MIGRATION_PREFIX)) {
            return BackupDecodeResult.Error("迁移口令格式无效（应以 $MIGRATION_PREFIX 开头）")
        }
        val payload = compact.removePrefix(MIGRATION_PREFIX)
        if (payload.isEmpty()) {
            return BackupDecodeResult.Error("迁移口令内容为空")
        }
        val gzBytes = base64UrlDecode(payload)
            ?: return BackupDecodeResult.Error("迁移口令解码失败，请确认是否完整复制")
        val jsonBytes = try {
            gzipDecompress(gzBytes, MAX_DECOMPRESSED_BYTES)
        } catch (e: Exception) {
            return BackupDecodeResult.Error("迁移口令解压失败或已损坏")
        }
        return decodeJson(String(jsonBytes, Charsets.UTF_8))
    }

    fun parseAnyBackup(raw: String): BackupDecodeResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return BackupDecodeResult.Error("存档内容为空")
        }
        val compactStart = trimmed.filterNot { it.isWhitespace() }
        return when {
            compactStart.startsWith(MIGRATION_PREFIX) -> decodeMigrationCode(trimmed)
            trimmed.startsWith("{") -> decodeJson(trimmed)
            else -> BackupDecodeResult.Error("未识别的存档格式：请选择 .json 存档文件或粘贴 SNAKE1: 迁移口令")
        }
    }

    fun encodeHistoryJson(history: List<MatchRecord>): String {
        val normalized = normalizeHistory(history)
        return buildString {
            append('[')
            normalized.forEachIndexed { idx, record ->
                if (idx > 0) append(',')
                appendMatchRecordJson(this, record)
            }
            append(']')
        }
    }

    fun decodeHistoryJson(raw: String?): List<MatchRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val parsed = JsonParser(raw).parseRoot() as? List<*> ?: return emptyList()
            parseHistory(parsed)
        }.getOrDefault(emptyList())
    }

    fun encodeSavedGameJson(session: SavedGameSession): String = buildString {
        appendSavedGameJson(this, session)
    }

    fun decodeSavedGameJson(raw: String?): SavedGameSession? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val map = JsonParser(raw).parseRoot() as? Map<*, *> ?: return null
            parseSavedGame(map)
        }.getOrNull()
    }

    internal fun buildCanonicalDataJson(
        stats: HighScoreStats,
        settings: GameSettings,
        history: List<MatchRecord>,
        savedGame: SavedGameSession? = null
    ): String {
        val sortedModeBests = stats.modeBests.entries
            .map { it.key to it.value.coerceAtLeast(0) }
            .sortedBy { it.first }
        val normalizedHistory = normalizeHistory(history)
        val overallBest = stats.overallBest.coerceAtLeast(0)

        return buildString {
            append('{')
            append("\"history\":[")
            normalizedHistory.forEachIndexed { idx, record ->
                if (idx > 0) append(',')
                appendMatchRecordJson(this, record)
            }
            append("],")

            // Omit "savedGame" when null so legacy v1 backups produce byte-identical canonical JSON.
            if (savedGame != null) {
                append("\"savedGame\":")
                appendSavedGameJson(this, savedGame)
                append(',')
            }

            append("\"settings\":{")
            append("\"autoBackupEnabled\":").append(settings.autoBackupEnabled).append(',')
            append("\"difficulty\":").append(quoteJson(settings.difficulty.name)).append(',')
            append("\"hapticsEnabled\":").append(settings.hapticsEnabled).append(',')
            append("\"mode\":").append(quoteJson(settings.mode.name)).append(',')
            append("\"showDPad\":").append(settings.showDPad).append(',')
            append("\"soundEnabled\":").append(settings.soundEnabled).append(',')
            append("\"theme\":").append(quoteJson(settings.theme.name))
            append("},")

            append("\"stats\":{")
            append("\"bestLength\":").append(stats.bestLength.coerceAtLeast(3)).append(',')
            append("\"modeBests\":{")
            sortedModeBests.forEachIndexed { idx, (k, v) ->
                if (idx > 0) append(',')
                append(quoteJson(k)).append(':').append(v)
            }
            append("},")
            append("\"overallBest\":").append(overallBest).append(',')
            append("\"totalApplesEaten\":").append(stats.totalApplesEaten.coerceAtLeast(0)).append(',')
            append("\"totalBonusEaten\":").append(stats.totalBonusEaten.coerceAtLeast(0)).append(',')
            append("\"totalGames\":").append(stats.totalGames.coerceAtLeast(0)).append(',')
            append("\"totalVictories\":").append(stats.totalVictories.coerceAtLeast(0))
            append("}")
            append('}')
        }
    }

    private fun appendMatchRecordJson(sb: StringBuilder, r: MatchRecord) {
        sb.append('{')
        sb.append("\"applesEaten\":").append(r.applesEaten.coerceAtLeast(0)).append(',')
        sb.append("\"bonusEaten\":").append(r.bonusEaten.coerceAtLeast(0)).append(',')
        sb.append("\"difficulty\":").append(quoteJson(r.difficulty.name)).append(',')
        sb.append("\"durationSec\":").append(r.durationSec.coerceAtLeast(0)).append(',')
        sb.append("\"endReason\":").append(quoteJson(r.endReason.name)).append(',')
        sb.append("\"id\":").append(quoteJson(r.id)).append(',')
        sb.append("\"isNewRecord\":").append(r.isNewRecord).append(',')
        sb.append("\"length\":").append(r.length.coerceAtLeast(3)).append(',')
        sb.append("\"mode\":").append(quoteJson(r.mode.name)).append(',')
        sb.append("\"playedAt\":").append(r.playedAt.coerceAtLeast(0L)).append(',')
        sb.append("\"score\":").append(r.score.coerceAtLeast(0))
        sb.append('}')
    }

    private fun normalizeHistory(history: List<MatchRecord>): List<MatchRecord> {
        return history
            .sortedWith(compareByDescending<MatchRecord> { it.playedAt }.thenBy { it.id })
            .distinctBy { it.id }
            .take(BackupSnapshot.MAX_HISTORY_RECORDS)
    }

    private fun parseStats(obj: Map<*, *>?): HighScoreStats? {
        if (obj == null) return null
        val modeBestsRaw = obj["modeBests"] as? Map<*, *> ?: emptyMap<String, Any>()
        val modeBests = linkedMapOf<String, Int>()
        for ((k, v) in modeBestsRaw) {
            val key = k as? String ?: continue
            val value = (v as? Number)?.toInt()?.coerceAtLeast(0) ?: continue
            modeBests[key] = value
        }
        return HighScoreStats(
            currentModeBest = 0,
            overallBest = ((obj["overallBest"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            totalGames = ((obj["totalGames"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            totalApplesEaten = ((obj["totalApplesEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            totalBonusEaten = ((obj["totalBonusEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            totalVictories = ((obj["totalVictories"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            bestLength = ((obj["bestLength"] as? Number)?.toInt() ?: 3).coerceAtLeast(3),
            modeBests = modeBests
        )
    }

    private fun parseSettings(obj: Map<*, *>?): GameSettings {
        if (obj == null) return GameSettings()
        return GameSettings(
            mode = parseEnum(obj["mode"] as? String, GameMode.CLASSIC),
            difficulty = parseEnum(obj["difficulty"] as? String, Difficulty.NORMAL),
            theme = parseEnum(obj["theme"] as? String, GameTheme.NEON_DARK),
            showDPad = (obj["showDPad"] as? Boolean) ?: true,
            soundEnabled = (obj["soundEnabled"] as? Boolean) ?: true,
            hapticsEnabled = (obj["hapticsEnabled"] as? Boolean) ?: true,
            autoBackupEnabled = (obj["autoBackupEnabled"] as? Boolean) ?: true
        )
    }

    private fun parseHistory(list: List<*>?): List<MatchRecord> {
        if (list == null) return emptyList()
        val parsed = ArrayList<MatchRecord>(list.size)
        for (item in list) {
            val map = item as? Map<*, *> ?: continue
            val id = (map["id"] as? String)?.takeIf { it.isNotBlank() } ?: continue
            val playedAt = ((map["playedAt"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
            val mode = parseEnum(map["mode"] as? String, GameMode.CLASSIC)
            val difficulty = parseEnum(map["difficulty"] as? String, Difficulty.NORMAL)
            val score = ((map["score"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
            val length = ((map["length"] as? Number)?.toInt() ?: 3).coerceAtLeast(3)
            val applesEaten = ((map["applesEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
            val bonusEaten = ((map["bonusEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
            val durationSec = ((map["durationSec"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
            val endReason = parseEnum(map["endReason"] as? String, GameEndReason.HIT_WALL)
            val isNewRecord = (map["isNewRecord"] as? Boolean) ?: false
            parsed.add(
                MatchRecord(
                    id = id,
                    playedAt = playedAt,
                    mode = mode,
                    difficulty = difficulty,
                    score = score,
                    length = length,
                    applesEaten = applesEaten,
                    bonusEaten = bonusEaten,
                    durationSec = durationSec,
                    endReason = endReason,
                    isNewRecord = isNewRecord
                )
            )
        }
        return normalizeHistory(parsed)
    }

    private fun appendSavedGameJson(sb: StringBuilder, s: SavedGameSession) {
        val sortedObstacles = s.obstacles.sortedWith(compareBy<GridPoint> { it.y }.thenBy { it.x })
        sb.append('{')
        sb.append("\"applesEaten\":").append(s.applesEaten.coerceAtLeast(0)).append(',')
        sb.append("\"bonusEaten\":").append(s.bonusEaten.coerceAtLeast(0)).append(',')
        if (s.bonusFood != null) {
            sb.append("\"bonusFood\":{")
            sb.append("\"maxTicks\":").append(s.bonusFood.maxTicks.coerceAtLeast(1)).append(',')
            sb.append("\"position\":{\"x\":").append(s.bonusFood.position.x).append(",\"y\":").append(s.bonusFood.position.y).append("},")
            sb.append("\"remainingTicks\":").append(s.bonusFood.remainingTicks.coerceAtLeast(1))
            sb.append("},")
        }
        sb.append("\"difficulty\":").append(quoteJson(s.difficulty.name)).append(',')
        sb.append("\"direction\":").append(quoteJson(s.direction.name)).append(',')
        sb.append("\"elapsedMs\":").append(s.elapsedMs.coerceAtLeast(0L)).append(',')
        sb.append("\"food\":{\"x\":").append(s.food.x).append(",\"y\":").append(s.food.y).append("},")
        sb.append("\"gridHeight\":").append(s.gridHeight).append(',')
        sb.append("\"gridWidth\":").append(s.gridWidth).append(',')
        sb.append("\"initialModeBest\":").append(s.initialModeBest.coerceAtLeast(0)).append(',')
        sb.append("\"isNewRecordLive\":").append(s.isNewRecordLive).append(',')
        sb.append("\"mode\":").append(quoteJson(s.mode.name)).append(',')
        sb.append("\"obstacles\":[")
        sortedObstacles.forEachIndexed { idx, pt ->
            if (idx > 0) sb.append(',')
            sb.append("{\"x\":").append(pt.x).append(",\"y\":").append(pt.y).append('}')
        }
        sb.append("],")
        sb.append("\"savedAt\":").append(s.savedAt.coerceAtLeast(0L)).append(',')
        sb.append("\"score\":").append(s.score.coerceAtLeast(0)).append(',')
        sb.append("\"snake\":[")
        s.snake.forEachIndexed { idx, pt ->
            if (idx > 0) sb.append(',')
            sb.append("{\"x\":").append(pt.x).append(",\"y\":").append(pt.y).append('}')
        }
        sb.append("],")
        sb.append("\"tickIntervalMs\":").append(s.tickIntervalMs.coerceAtLeast(1L))
        sb.append('}')
    }

    private fun parseGridPoint(obj: Map<*, *>?): GridPoint? {
        if (obj == null) return null
        val x = (obj["x"] as? Number)?.toInt() ?: return null
        val y = (obj["y"] as? Number)?.toInt() ?: return null
        return GridPoint(x, y)
    }

    private fun parseSavedGame(obj: Map<*, *>?): SavedGameSession? {
        if (obj == null) return null
        val gridWidth = (obj["gridWidth"] as? Number)?.toInt() ?: return null
        val gridHeight = (obj["gridHeight"] as? Number)?.toInt() ?: return null
        val mode = parseEnumOrNull<GameMode>(obj["mode"] as? String) ?: return null
        val difficulty = parseEnumOrNull<Difficulty>(obj["difficulty"] as? String) ?: return null
        val direction = parseEnumOrNull<Direction>(obj["direction"] as? String) ?: return null
        val food = parseGridPoint(obj["food"] as? Map<*, *>) ?: return null
        val snakeRaw = obj["snake"] as? List<*> ?: return null
        val snake = snakeRaw.map { parseGridPoint(it as? Map<*, *>) ?: return null }
        if (snake.size < 3) return null

        val obstaclesRaw = obj["obstacles"] as? List<*> ?: emptyList<Any?>()
        val obstacles = linkedSetOf<GridPoint>()
        for (item in obstaclesRaw) {
            val pt = parseGridPoint(item as? Map<*, *>) ?: return null
            obstacles.add(pt)
        }

        val bonusFood = if (obj.containsKey("bonusFood") && obj["bonusFood"] != null) {
            val bfMap = obj["bonusFood"] as? Map<*, *> ?: return null
            val pos = parseGridPoint(bfMap["position"] as? Map<*, *>) ?: return null
            val remainingTicks = (bfMap["remainingTicks"] as? Number)?.toInt() ?: return null
            val maxTicks = (bfMap["maxTicks"] as? Number)?.toInt() ?: return null
            if (remainingTicks <= 0 || maxTicks <= 0) return null
            BonusFood(position = pos, remainingTicks = remainingTicks, maxTicks = maxTicks)
        } else {
            null
        }

        return SavedGameSession(
            gridWidth = gridWidth,
            gridHeight = gridHeight,
            mode = mode,
            difficulty = difficulty,
            snake = snake,
            direction = direction,
            food = food,
            bonusFood = bonusFood,
            obstacles = obstacles,
            score = ((obj["score"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            applesEaten = ((obj["applesEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            bonusEaten = ((obj["bonusEaten"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            tickIntervalMs = ((obj["tickIntervalMs"] as? Number)?.toLong() ?: difficulty.baseTickMs)
                .coerceAtLeast(1L),
            elapsedMs = ((obj["elapsedMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L),
            initialModeBest = ((obj["initialModeBest"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
            isNewRecordLive = (obj["isNewRecordLive"] as? Boolean) ?: false,
            savedAt = ((obj["savedAt"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        )
    }

    private inline fun <reified T : Enum<T>> parseEnumOrNull(raw: String?): T? {
        if (raw.isNullOrBlank()) return null
        return runCatching { enumValueOf<T>(raw) }.getOrNull()
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    internal fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(text.toByteArray(Charsets.UTF_8))
        val hexChars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    private fun gzipCompress(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gz ->
            gz.write(bytes)
        }
        return out.toByteArray()
    }

    private fun gzipDecompress(bytes: ByteArray, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(2048)
        var total = 0
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
            while (true) {
                val read = gz.read(buf)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("Decompressed payload exceeds size limit")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    internal fun base64UrlEncode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            sb.append(BASE64_URL_ALPHABET[b0 ushr 2])
            sb.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                sb.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            }
            if (hasB2) {
                sb.append(BASE64_URL_ALPHABET[b2 and 0x3F])
            }
            i += 3
        }
        return sb.toString()
    }

    internal fun base64UrlDecode(input: String): ByteArray? {
        if (input.isEmpty()) return ByteArray(0)
        val trimmed = input.trimEnd('=')
        val mod = trimmed.length % 4
        if (mod == 1) return null

        fun decodeChar(c: Char): Int = when (c) {
            in 'A'..'Z' -> c - 'A'
            in 'a'..'z' -> c - 'a' + 26
            in '0'..'9' -> c - '0' + 52
            '-', '+' -> 62
            '_', '/' -> 63
            else -> -1
        }

        val outLen = (trimmed.length * 3) / 4
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < trimmed.length) {
            val c0 = decodeChar(trimmed[i])
            val c1 = if (i + 1 < trimmed.length) decodeChar(trimmed[i + 1]) else -1
            val c2 = if (i + 2 < trimmed.length) decodeChar(trimmed[i + 2]) else -2
            val c3 = if (i + 3 < trimmed.length) decodeChar(trimmed[i + 3]) else -2
            if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null

            val v2 = if (c2 >= 0) c2 else 0
            val v3 = if (c3 >= 0) c3 else 0

            out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (c2 >= 0 && outIdx < outLen) {
                out[outIdx++] = (((c1 and 0x0F) shl 4) or (v2 ushr 2)).toByte()
            }
            if (c3 >= 0 && outIdx < outLen) {
                out[outIdx++] = (((v2 and 0x03) shl 6) or v3).toByte()
            }
            i += 4
        }
        return out
    }

    private fun quoteJson(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    /**
     * Minimal RFC 8259 recursive-descent JSON parser.
     * Supports objects, arrays, strings (with \uXXXX escapes), numbers, booleans, and null.
     */
    private class JsonParser(private val text: String) {
        private var pos = 0

        fun parseRoot(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != text.length) {
                throw IllegalArgumentException("Unexpected trailing character at index $pos")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '${text[pos]}' at index $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') {
                    throw IllegalArgumentException("Expected object key string at index $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at index $pos")
                }
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("Unterminated JSON object")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("Unterminated JSON array")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= text.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = text[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) throw IllegalArgumentException("Invalid unicode escape")
                            val code = text.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                    }
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, pos)) {
                throw IllegalArgumentException("Expected literal $literal at index $pos")
            }
            pos += literal.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            if (text[pos] == '-') pos++
            var hasDigits = false
            while (pos < text.length && text[pos] in '0'..'9') {
                pos++
                hasDigits = true
            }
            if (!hasDigits) throw IllegalArgumentException("Invalid number at index $start")
            var isFloat = false
            if (pos < text.length && text[pos] == '.') {
                isFloat = true
                pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (isFloat) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos] <= ' ') pos++
        }
    }
}
