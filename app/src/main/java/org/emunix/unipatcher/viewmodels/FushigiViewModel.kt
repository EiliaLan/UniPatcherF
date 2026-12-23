/*
 This file is part of UniPatcher.

 UniPatcher is free software: you can redistribute it and/or modify
 it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.
 */

package org.emunix.unipatcher.viewmodels

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.emunix.unipatcher.R
import org.emunix.unipatcher.Settings
import org.emunix.unipatcher.fushigi.FushigiClient
import org.emunix.unipatcher.fushigi.FushigiManifest
import org.emunix.unipatcher.fushigi.FushigiMatch
import org.emunix.unipatcher.fushigi.FushigiRom
import org.emunix.unipatcher.helpers.ResourceProvider
import org.emunix.unipatcher.patcher.PatcherFactory
import org.emunix.unipatcher.utils.FileUtils
import java.io.File
import javax.inject.Inject

@HiltViewModel
class FushigiViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: Settings,
    private val resourceProvider: ResourceProvider,
    private val patcherFactory: PatcherFactory,
    private val fileUtils: FileUtils,
) : ViewModel() {

    private var romUri: Uri? = null
    private var manifest: FushigiManifest? = null
    private var match: FushigiMatch? = null

    private val _romName = MutableStateFlow("")
    val romName: StateFlow<String> = _romName.asStateFlow()

    private val _gameInfo = MutableStateFlow("")
    val gameInfo: StateFlow<String> = _gameInfo.asStateFlow()

    private val _suggestedOutputName = MutableStateFlow("patched.iso")
    val suggestedOutputName: StateFlow<String> = _suggestedOutputName.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _canStart = MutableStateFlow(false)
    val canStart: StateFlow<Boolean> = _canStart.asStateFlow()

    private fun addLog(line: String) {
        _log.value = _log.value + line
    }

    private fun str(id: Int): String = resourceProvider.getString(id)

    fun romSelected(uri: Uri) = viewModelScope.launch {
        if (_running.value) return@launch
        romUri = uri
        _romName.value = fileUtils.getFileName(uri)
        _gameInfo.value = ""
        _canStart.value = false
        _log.value = emptyList()
        _running.value = true
        try {
            val size = fileUtils.getFileSize(uri) ?: 0L
            val loaded = withContext(Dispatchers.IO) {
                val cache = File(fileUtils.getTempDir(), "fushigi-manifest.json")
                val m = manifest ?: FushigiClient.fetchManifest(cache).also { manifest = it }
                addLog(str(R.string.fushigi_log_identifying))
                FushigiRom.identify(m, size) {
                    context.contentResolver.openInputStream(uri)
                }
            }
            match = loaded
            val game = loaded.game
            if (game != null && loaded.known) {
                _gameInfo.value = "${game.name}\n${game.vers}"
                _suggestedOutputName.value = game.out.ifEmpty { "patched.iso" }
                _canStart.value = true
                addLog(str(R.string.fushigi_log_identified))
            } else {
                _gameInfo.value = str(R.string.fushigi_unknown_game)
                addLog("${str(R.string.fushigi_unknown_game)} (CRC32 ${loaded.crc})")
            }
        } catch (e: Exception) {
            _gameInfo.value = str(R.string.fushigi_error)
            addLog(e.message ?: str(R.string.fushigi_error))
        } finally {
            _running.value = false
            _progress.value = null
        }
    }

    fun start(outputUri: Uri) = viewModelScope.launch {
        val uri = romUri ?: return@launch
        val current = match ?: return@launch
        val game = current.game ?: return@launch
        if (_running.value || !current.known) return@launch
        _running.value = true
        _canStart.value = false
        var route = "unknown"
        var patchBytes = 0L
        var downloadMs = 0L
        var romFile: File? = null
        var normFile: File? = null
        var patchFile: File? = null
        var outputFile: File? = null
        try {
            withContext(Dispatchers.IO) {
                addLog(str(R.string.fushigi_log_downloading))
                val downloaded = FushigiClient.downloadPatch(game, fileUtils.getTempDir()) {
                    _progress.value = it * 0.3f
                }
                patchFile = downloaded.file
                route = downloaded.route
                patchBytes = downloaded.bytes
                downloadMs = downloaded.ms

                addLog(str(R.string.fushigi_log_copying))
                romFile = fileUtils.copyToTempFile(uri)
                var src = romFile!!
                val edition = game.edition
                if (current.edition == "alt" && edition != null && edition.rules.isNotEmpty()) {
                    addLog(str(R.string.fushigi_log_preparing))
                    normFile = File.createTempFile("fushigi-norm", ".iso", fileUtils.getTempDir())
                    FushigiRom.normalize(src, normFile!!, edition.rules) {
                        _progress.value = 0.3f + it * 0.3f
                    }
                    src = normFile!!
                }

                addLog(str(R.string.fushigi_log_patching))
                _progress.value = 0.7f
                outputFile = File.createTempFile("fushigi-out", ".iso", fileUtils.getTempDir())
                val patcher = patcherFactory.createPatcher(patchFile!!, src, outputFile!!)
                patcher.apply(settings.getIgnoreChecksum())

                addLog(str(R.string.fushigi_log_saving))
                _progress.value = 0.9f
                fileUtils.copy(outputFile!!, outputUri)
            }
            _progress.value = 1f
            addLog(str(R.string.fushigi_log_done))
            FushigiClient.send(
                "android-ok", game.name, game.patch, route, true,
                patchBytes, downloadMs, "",
            )
        } catch (e: Exception) {
            addLog(e.message ?: str(R.string.fushigi_error))
            FushigiClient.send(
                "android-fail", game.name, game.patch, route, false,
                patchBytes, downloadMs, e.message ?: "",
            )
        } finally {
            fileUtils.delete(outputFile)
            fileUtils.delete(normFile)
            fileUtils.delete(romFile)
            patchFile?.let { fileUtils.delete(it) }
            _running.value = false
            _progress.value = null
            _canStart.value = match?.known == true
        }
    }
}
