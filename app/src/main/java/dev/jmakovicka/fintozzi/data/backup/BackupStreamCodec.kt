package dev.jmakovicka.fintozzi.data.backup

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.PushbackInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class RawBackupRecord(
    val entity: String,
    val values: Map<String, String>,
)

internal data class RawBackupFile(
    val header: BackupHeader,
    val records: List<RawBackupRecord>,
)

internal object BackupStreamCodec {

    @Throws(IOException::class)
    fun read(
        inputStream: InputStream,
        forceUnescapeNewlines: Boolean = false,
    ): RawBackupFile {
        val decompressed = decompressIfGzip(inputStream)
        val reader = BufferedReader(InputStreamReader(decompressed, StandardCharsets.UTF_8), 65535)

        var packageName: String? = null
        var versionCode: Long? = null
        var versionName: String? = null
        var databaseVersion: Int? = null
        var escapedNewlines = false
        var sawStartMarker = false
        var insideEntity = false
        var currentEntity: String? = null
        val currentValues = LinkedHashMap<String, String>()
        val records = mutableListOf<RawBackupRecord>()

        while (true) {
            val line = reader.readLine() ?: break
            when {
                line == BackupProtocol.MARKER_START -> {
                    sawStartMarker = true
                }
                line == BackupProtocol.MARKER_END -> {
                    break
                }
                !sawStartMarker && !line.startsWith("$") -> {
                    val colonIndex = line.indexOf(':')
                    if (colonIndex > 0) {
                        val key = line.substring(0, colonIndex).trim()
                        val value = line.substring(colonIndex + 1).trim()
                        when (key) {
                            BackupProtocol.HEADER_PACKAGE -> packageName = value
                            BackupProtocol.HEADER_VERSION_CODE -> versionCode = value.toLongOrNull()
                            BackupProtocol.HEADER_VERSION_NAME -> versionName = value
                            BackupProtocol.HEADER_DATABASE_VERSION -> databaseVersion = value.toIntOrNull()
                            BackupProtocol.HEADER_ESCAPED_NEWLINES -> {
                                escapedNewlines = value == "1" || value.equals("true", ignoreCase = true)
                            }
                        }
                    }
                }
                line == BackupProtocol.ENTITY_END -> {
                    val entity = currentEntity
                    if (insideEntity && entity != null && currentValues.isNotEmpty()) {
                        records.add(RawBackupRecord(entity, LinkedHashMap(currentValues)))
                    }
                    currentEntity = null
                    currentValues.clear()
                    insideEntity = false
                }
                line.startsWith(BackupProtocol.ENTITY_PREFIX) -> {
                    val entity = line.substring(BackupProtocol.ENTITY_PREFIX.length).trim()
                    if (entity.isNotEmpty()) {
                        currentEntity = entity
                        currentValues.clear()
                        insideEntity = true
                    }
                }
                insideEntity -> {
                    val colonIndex = line.indexOf(':')
                    if (colonIndex > 0) {
                        val columnName = line.substring(0, colonIndex)
                        val rawValue = line.substring(colonIndex + 1)
                        currentValues[columnName] = if (escapedNewlines || forceUnescapeNewlines || columnName == "aliases") {
                            unescapeValue(rawValue)
                        } else {
                            rawValue
                        }
                    }
                }
            }
        }

        if (!sawStartMarker && records.isEmpty()) {
            throw BackupFormatException("File is not a valid Financisto or Fintozzi backup.")
        }

        val header = BackupHeader(
            packageName = packageName,
            versionCode = versionCode,
            versionName = versionName,
            databaseVersion = databaseVersion,
            escapedNewlines = escapedNewlines,
        )
        return RawBackupFile(header = header, records = records)
    }

    @Throws(IOException::class)
    fun write(
        outputStream: OutputStream,
        header: BackupHeader,
        records: Sequence<RawBackupRecord>,
        useGzip: Boolean = true,
    ) {
        val targetStream = if (useGzip) GZIPOutputStream(outputStream) else outputStream
        val writer = BufferedWriter(OutputStreamWriter(targetStream, StandardCharsets.UTF_8), 65535)

        header.packageName?.let { writer.writeLine("${BackupProtocol.HEADER_PACKAGE}:$it") }
        header.versionCode?.let { writer.writeLine("${BackupProtocol.HEADER_VERSION_CODE}:$it") }
        header.versionName?.let { writer.writeLine("${BackupProtocol.HEADER_VERSION_NAME}:$it") }
        header.databaseVersion?.let { writer.writeLine("${BackupProtocol.HEADER_DATABASE_VERSION}:$it") }
        if (header.escapedNewlines) {
            writer.writeLine("${BackupProtocol.HEADER_ESCAPED_NEWLINES}:1")
        }
        writer.writeLine(BackupProtocol.MARKER_START)

        for (record in records) {
            writer.writeLine("${BackupProtocol.ENTITY_PREFIX}${record.entity}")
            for ((key, rawValue) in record.values) {
                writer.write(key)
                writer.write(':'.code)
                writer.write(
                    if (header.escapedNewlines) escapeValue(rawValue) else sanitizeValue(rawValue),
                )
                writer.write('\n'.code)
            }
            writer.writeLine(BackupProtocol.ENTITY_END)
        }

        writer.write(BackupProtocol.MARKER_END)
        writer.flush()
        if (targetStream is GZIPOutputStream) {
            targetStream.finish()
        }
    }

    private fun BufferedWriter.writeLine(text: String) {
        write(text)
        write('\n'.code)
    }

    internal fun escapeValue(value: String): String {
        if ('\\' !in value && '\n' !in value && '\r' !in value) return value
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    internal fun unescapeValue(value: String): String {
        if ('\\' !in value) return value
        val sb = StringBuilder(value.length)
        var i = 0
        val lastIndex = value.length - 1
        while (i <= lastIndex) {
            val ch = value[i]
            if (ch == '\\' && i < lastIndex) {
                when (val next = value[i + 1]) {
                    'n' -> {
                        sb.append('\n')
                        i += 2
                    }
                    'r' -> {
                        sb.append('\r')
                        i += 2
                    }
                    '\\' -> {
                        sb.append('\\')
                        i += 2
                    }
                    else -> {
                        sb.append('\\').append(next)
                        i += 2
                    }
                }
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun sanitizeValue(value: String): String {
        if ('\n' !in value && '\r' !in value) return value
        return value.replace('\r', ' ').replace('\n', ' ')
    }

    @Throws(IOException::class)
    internal fun decompressIfGzip(input: InputStream): InputStream {
        val pushback = PushbackInputStream(input, 2)
        val header = ByteArray(2)
        val bytesRead = pushback.read(header)
        if (bytesRead <= 0) {
            return pushback
        }
        pushback.unread(header, 0, bytesRead)
        if (bytesRead == 2) {
            val magic = (header[0].toInt() and 0xff) or ((header[1].toInt() shl 8) and 0xff00)
            if (magic == GZIPInputStream.GZIP_MAGIC) {
                return GZIPInputStream(pushback)
            }
        }
        return pushback
    }
}
