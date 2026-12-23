/*
 This file is part of UniPatcher.

 UniPatcher is free software: you can redistribute it and/or modify
 it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.
 */

package org.emunix.unipatcher.fushigi

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.zip.CRC32

data class FushigiMatch(
    val game: FushigiGame?,
    val edition: String,
    val crc: String,
    val size: Long,
) {
    val known: Boolean get() = game != null && edition != "unknown"
}

object FushigiRom {

    private fun crcHex(value: Long): String = "%08X".format(value)

    private fun headCrc(open: () -> InputStream?, limit: Long): String {
        val crc = CRC32()
        val input = open() ?: throw IOException("cannot open file")
        input.use {
            val buf = ByteArray(1 shl 20)
            var read = 0L
            while (read < limit) {
                val want = minOf(buf.size.toLong(), limit - read).toInt()
                val n = it.read(buf, 0, want)
                if (n < 0) break
                crc.update(buf, 0, n)
                read += n
            }
        }
        return crcHex(crc.value)
    }

    private fun fullCrc(open: () -> InputStream?): String {
        val crc = CRC32()
        val input = open() ?: throw IOException("cannot open file")
        input.use {
            val buf = ByteArray(4 shl 20)
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                crc.update(buf, 0, n)
            }
        }
        return crcHex(crc.value)
    }

    fun identify(
        manifest: FushigiManifest,
        size: Long,
        open: () -> InputStream?,
    ): FushigiMatch {
        for (game in manifest.games) {
            val ed = game.edition ?: continue
            if (ed.size != size) continue
            val head = headCrc(open, ed.limit)
            val edition = when {
                head.equals(ed.refHead, ignoreCase = true) -> "ref"
                head.equals(ed.altHead, ignoreCase = true) -> "alt"
                else -> "unknown"
            }
            return FushigiMatch(game, edition, head, size)
        }
        val crc = fullCrc(open)
        for (game in manifest.games) {
            if (game.crcs.any { it.equals(crc, ignoreCase = true) }) {
                val edition = when {
                    game.edition == null -> "only"
                    crc.equals(game.crcs.firstOrNull() ?: "", ignoreCase = true) -> "ref"
                    else -> "alt"
                }
                return FushigiMatch(game, edition, crc, size)
            }
        }
        return FushigiMatch(null, "unknown", crc, size)
    }

    fun normalize(
        src: File,
        dst: File,
        rules: List<FushigiRule>,
        onProgress: (Float) -> Unit,
    ) {
        val total = src.length().coerceAtLeast(1)
        var done = 0L
        src.inputStream().use { input ->
            dst.outputStream().use { output ->
                val buf = ByteArray(8 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    onProgress(done.toFloat() / total)
                }
            }
        }
        RandomAccessFile(dst, "rw").use { file ->
            for (rule in rules) {
                when {
                    rule.xor.isNotEmpty() -> {
                        val value = rule.xor.toInt(16)
                        val bytes = ByteArray(rule.length.toInt())
                        file.seek(rule.offset)
                        file.readFully(bytes)
                        for (i in bytes.indices) {
                            bytes[i] = (bytes[i].toInt() xor value).toByte()
                        }
                        file.seek(rule.offset)
                        file.write(bytes)
                    }
                    rule.fill.isNotEmpty() -> {
                        val value = rule.fill.toInt(16).toByte()
                        file.seek(rule.offset)
                        file.write(ByteArray(rule.length.toInt()) { value })
                    }
                    else -> {
                        val bytes = hexDecode(rule.hex.trim())
                        file.seek(rule.offset)
                        file.write(bytes)
                    }
                }
            }
        }
    }

    private fun hexDecode(hex: String): ByteArray {
        val text = if (hex.length % 2 != 0) "0$hex" else hex
        val out = ByteArray(text.length / 2)
        for (i in out.indices) {
            out[i] = text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }
}
