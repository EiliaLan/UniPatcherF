/*
 This file is part of UniPatcher.

 UniPatcher is free software: you can redistribute it and/or modify
 it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.
 */

package org.emunix.unipatcher.ui.main

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.emunix.unipatcher.MIME_TYPE_ALL_FILES
import org.emunix.unipatcher.R
import org.emunix.unipatcher.ui.components.rememberOutputFilePicker
import org.emunix.unipatcher.ui.theme.maxContentWidth
import org.emunix.unipatcher.viewmodels.FushigiViewModel

private val Cream = Color(0xFFFFFDF5)
private val Brown = Color(0xFF5C4033)
private val Peach = Color(0xFFFFE8D6)
private val LeafGreen = Color(0xFF1E6B3A)
private val Coral = Color(0xFFFF7F50)

@Composable
fun FushigiScreen(
    viewModel: FushigiViewModel,
    registerRunAction: (String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val romName by viewModel.romName.collectAsStateWithLifecycle()
    val gameInfo by viewModel.gameInfo.collectAsStateWithLifecycle()
    val suggestedOutputName by viewModel.suggestedOutputName.collectAsStateWithLifecycle()
    val log by viewModel.log.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val canStart by viewModel.canStart.collectAsStateWithLifecycle()

    val context = LocalContext.current

    val outputPicker = rememberOutputFilePicker(
        suggestedName = suggestedOutputName,
        mimeType = MIME_TYPE_ALL_FILES,
        onFileCreated = viewModel::start,
    )
    val canStartNow by rememberUpdatedState(canStart)
    val outputPickerNow by rememberUpdatedState(outputPicker)

    DisposableEffect(viewModel) {
        registerRunAction(MainRoutes.FUSHIGI) {
            if (canStartNow) outputPickerNow()
        }
        onDispose { registerRunAction(MainRoutes.FUSHIGI, {}) }
    }

    val romPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> viewModel.romSelected(uri) }
        }
    }

    val pickRom: () -> Unit = {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = MIME_TYPE_ALL_FILES
        }
        try {
            romPicker.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.error_file_picker_app_is_no_installed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Cream),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .maxContentWidth()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            Text(
                text = stringResource(R.string.fushigi_title),
                color = Brown,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.fushigi_subtitle),
                color = Brown.copy(alpha = 0.75f),
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(20.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !running) { pickRom() },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Peach),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.fushigi_select_iso),
                        color = LeafGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = romName.ifEmpty {
                            stringResource(R.string.main_activity_tap_to_select)
                        },
                        color = Brown,
                        fontSize = 14.sp,
                    )
                }
            }

            if (gameInfo.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = gameInfo,
                            color = Brown,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { outputPicker() },
                enabled = canStart && !running,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LeafGreen,
                    contentColor = Color.White,
                    disabledContainerColor = Peach,
                    disabledContentColor = Brown.copy(alpha = 0.5f),
                ),
            ) {
                Text(
                    text = stringResource(R.string.fushigi_start),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            progress?.let { value ->
                Spacer(Modifier.height(20.dp))
                LinearProgressIndicator(
                    progress = { value.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Coral,
                    trackColor = Peach,
                )
            }

            if (log.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Peach.copy(alpha = 0.55f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        log.forEach { line ->
                            Text(
                                text = line,
                                color = Brown,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
