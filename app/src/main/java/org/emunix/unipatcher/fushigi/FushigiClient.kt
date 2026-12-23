/*
 This file is part of UniPatcher.

 UniPatcher is free software: you can redistribute it and/or modify
 it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.
 */

package org.emunix.unipatcher.fushigi

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object FushigiClient {

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
        conn.setRequestProperty("Accept", "*/*")
        return conn
    }

    fun fetchManifest(cacheFile: File): FushigiManifest {
        var lastError: Exception? = null
        for (url in MANIFEST_URLS) {
            try {
                val conn = open(url)
                try {
                    if (conn.responseCode != 200) {
                        throw IOException("HTTP ${conn.responseCode}")
                    }
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val manifest = parseManifest(text)
                    if (manifest.games.isNotEmpty()) {
                        try {
                            cacheFile.writeText(text)
                        } catch (_: Exception) {
                        }
                        return manifest
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (cacheFile.exists()) {
            return parseManifest(cacheFile.readText())
        }
        throw lastError ?: IOException("manifest unavailable")
    }

    data class DownloadResult(val file: File, val route: String, val bytes: Long, val ms: Long)

    fun routeOf(url: String): String = when {
        url.contains("modelscope.cn") -> "modelscope"
        url.contains("github.com") -> "github"
        url.contains("ms.morrigan.cv") -> "worker"
        url.contains("eilialan.github.io") -> "pages"
        url.contains("patches.morrigan.cv") -> "pi"
        url.contains("gitlab.com") -> "gitlab"
        else -> "unknown"
    }

    fun downloadPatch(
        game: FushigiGame,
        dir: File,
        onProgress: (Float) -> Unit,
    ): DownloadResult {
        val name = game.patch.substringAfterLast('/').ifEmpty { "patch.bin" }
        val dst = File(dir, name)
        var lastError: Exception? = null
        for (url in game.sources()) {
            val t0 = System.currentTimeMillis()
            try {
                val conn = open(url)
                try {
                    if (conn.responseCode != 200) {
                        throw IOException("HTTP ${conn.responseCode}")
                    }
                    val total = conn.contentLengthLong
                    val part = File(dir, "$name.part")
                    var got = 0L
                    conn.inputStream.use { input ->
                        part.outputStream().use { output ->
                            val buf = ByteArray(1 shl 18)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                got += n
                                if (total > 0) onProgress(got.toFloat() / total)
                            }
                        }
                    }
                    if (total > 0 && got < total) {
                        part.delete()
                        throw IOException("incomplete download")
                    }
                    if (game.sha256.isNotEmpty() &&
                        !sha256(part).equals(game.sha256, ignoreCase = true)
                    ) {
                        part.delete()
                        throw IOException("checksum mismatch")
                    }
                    if (dst.exists()) dst.delete()
                    if (!part.renameTo(dst)) {
                        part.copyTo(dst, overwrite = true)
                        part.delete()
                    }
                    return DownloadResult(
                        dst, routeOf(url), got, System.currentTimeMillis() - t0,
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("download failed")
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 18)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun send(
        kind: String,
        game: String,
        file: String,
        route: String,
        ok: Boolean,
        bytes: Long,
        ms: Long,
        note: String,
    ) {
        Thread {
            try {
                val body = JSONObject()
                    .put("kind", kind)
                    .put("game", game)
                    .put("file", file)
                    .put("route", route)
                    .put("ok", ok)
                    .put("bytes", bytes)
                    .put("ms", ms)
                    .put("note", note)
                    .toString()
                val conn = open("https://dl.morrigan.cv/report")
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("Content-Type", "text/plain")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
            }
        }.start()
    }
}
