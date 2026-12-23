/*
 This file is part of UniPatcher.

 UniPatcher is free software: you can redistribute it and/or modify
 it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.
 */

package org.emunix.unipatcher.fushigi

import org.json.JSONObject
import java.net.URLEncoder

data class FushigiRule(
    val offset: Long,
    val length: Long,
    val xor: String,
    val fill: String,
    val hex: String,
)

data class FushigiEdition(
    val size: Long,
    val limit: Long,
    val refHead: String,
    val altHead: String,
    val rules: List<FushigiRule>,
)

data class FushigiGame(
    val key: String,
    val name: String,
    val vers: String,
    val crcs: List<String>,
    val patch: String,
    val alt: String,
    val urls: List<String>,
    val sha256: String,
    val out: String,
    val edition: FushigiEdition?,
) {
    fun sources(): List<String> {
        val custom = urls.map { it.trim() }.filter { it.isNotEmpty() }
        if (custom.isNotEmpty()) return custom
        val list = mutableListOf(MODELSCOPE_BASE + encode(patch))
        if (alt.isNotEmpty()) list.add(GITHUB_BASE + encode(alt))
        return list
    }

    private fun encode(name: String): String =
        URLEncoder.encode(name, "UTF-8").replace("+", "%20")
}

data class FushigiManifest(
    val listVersion: String,
    val games: List<FushigiGame>,
)

const val MODELSCOPE_BASE =
    "https://modelscope.cn/datasets/flyheadko/TRANSLATE/resolve/master/"
const val GITHUB_BASE =
    "https://github.com/EiliaLan/fushigi_patcher/releases/download/1.0/"

val MANIFEST_URLS = listOf(
    MODELSCOPE_BASE + "manifest.json",
    GITHUB_BASE + "manifest.json",
)

fun parseManifest(text: String): FushigiManifest {
    val root = JSONObject(text)
    val gamesJson = root.optJSONArray("games")
    val games = mutableListOf<FushigiGame>()
    if (gamesJson != null) {
        for (i in 0 until gamesJson.length()) {
            val g = gamesJson.optJSONObject(i) ?: continue
            val crcs = mutableListOf<String>()
            g.optJSONArray("crcs")?.let { arr ->
                for (j in 0 until arr.length()) crcs.add(arr.optString(j))
            }
            val urls = mutableListOf<String>()
            g.optJSONArray("urls")?.let { arr ->
                for (j in 0 until arr.length()) urls.add(arr.optString(j))
            }
            var edition: FushigiEdition? = null
            g.optJSONObject("edition")?.let { e ->
                val rules = mutableListOf<FushigiRule>()
                e.optJSONArray("rules")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val r = arr.optJSONObject(j) ?: continue
                        rules.add(
                            FushigiRule(
                                offset = r.optLong("o"),
                                length = r.optLong("n"),
                                xor = r.optString("x"),
                                fill = r.optString("b"),
                                hex = r.optString("h"),
                            )
                        )
                    }
                }
                edition = FushigiEdition(
                    size = e.optLong("size"),
                    limit = e.optLong("limit"),
                    refHead = e.optString("refHead"),
                    altHead = e.optString("altHead"),
                    rules = rules,
                )
            }
            games.add(
                FushigiGame(
                    key = g.optString("key"),
                    name = g.optString("name"),
                    vers = g.optString("vers"),
                    crcs = crcs,
                    patch = g.optString("patch"),
                    alt = g.optString("alt"),
                    urls = urls,
                    sha256 = g.optString("sha256"),
                    out = g.optString("out"),
                    edition = edition,
                )
            )
        }
    }
    return FushigiManifest(
        listVersion = root.optString("listVersion"),
        games = games,
    )
}
