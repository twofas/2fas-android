// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.android.ktx.shareFile
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.MdtTheme
import com.twofasapp.core.design.foundation.button.Button
import com.twofasapp.core.design.foundation.button.ButtonStyle
import com.twofasapp.core.design.foundation.checked.Switch
import com.twofasapp.core.design.foundation.dialog.InfoDialog
import com.twofasapp.core.design.foundation.dialog.LoadingDialog
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.topbar.TopAppBar
import com.twofasapp.core.design.ktx.toastShort
import com.twofasapp.core.design.theme.DialogPadding
import com.twofasapp.core.design.theme.RoundedShape12
import com.twofasapp.core.design.theme.ScreenPadding
import com.twofasapp.locale.MdtLocale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import com.twofasapp.locale.R as LocaleR

@Composable
internal fun ExportQrCodesScreen(
    onBackClick: () -> Unit,
    onSecurityClick: () -> Unit,
    onAuthenticateShareClick: () -> Unit,
    onAuthenticateSaveClick: () -> Unit,
    viewModel: ExportQrCodesViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = MdtLocale.strings

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            viewModel.saveZipToUri(uri.toString())
        } else {
            viewModel.onSavePickerDismissed()
        }
    }

    uiState.events.firstOrNull()?.let { event ->
        LaunchedEffect(event) {
            viewModel.consumeEvent(event)
            when (event) {
                is ExportQrCodesUiEvent.ShowSharePicker -> context.shareFile(
                    uri = event.uri.toUri(),
                    mimeType = "application/zip",
                    chooserTitle = strings.exportTokensTitle,
                    subject = event.filename,
                )

                is ExportQrCodesUiEvent.LaunchSavePicker -> saveLauncher.launch(event.filename)

                ExportQrCodesUiEvent.SaveSuccess -> {
                    context.toastShort(strings.backupDownloadSuccess)
                    onBackClick()
                }

                ExportQrCodesUiEvent.ExportError -> context.toastShort(strings.exportFileCreationError)
            }
        }
    }

    BackHandler(enabled = uiState.isExporting) {
        viewModel.cancelExport()
    }

    Content(
        uiState = uiState,
        onBackClick = onBackClick,
        onSecurityClick = onSecurityClick,
        onToggleRiskAccepted = { viewModel.toggleRiskAccepted() },
        onAuthenticateShareClick = onAuthenticateShareClick,
        onAuthenticateSaveClick = onAuthenticateSaveClick,
        onCancelExportClick = { viewModel.cancelExport() },
    )
}

@Composable
private fun Content(
    uiState: ExportQrCodesUiState,
    onBackClick: () -> Unit = {},
    onSecurityClick: () -> Unit = {},
    onToggleRiskAccepted: () -> Unit = {},
    onAuthenticateShareClick: () -> Unit = {},
    onAuthenticateSaveClick: () -> Unit = {},
    onCancelExportClick: () -> Unit = {},
) {
    val strings = MdtLocale.strings
    var showNoLockDialog by remember { mutableStateOf(false) }
    val actionsEnabled = uiState.riskAccepted && uiState.hasServices && uiState.isExporting.not()

    Scaffold(
        topBar = {
            TopAppBar(title = strings.exportTokensTitle)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MdtTheme.color.background)
                .padding(padding),
        ) {
            ExportHeaderSection(
                title = strings.exportQrTitle,
                description = strings.exportQrDescription,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            ExportFooterSection(
                riskAccepted = uiState.riskAccepted,
                actionsEnabled = actionsEnabled,
                hasLock = uiState.hasLock,
                onToggleRiskAccepted = onToggleRiskAccepted,
                onAuthenticateShareClick = onAuthenticateShareClick,
                onAuthenticateSaveClick = onAuthenticateSaveClick,
                onMissingLockClick = { showNoLockDialog = true },
                onCancelClick = onBackClick,
            )
        }

        ExportDialogs(
            showNoLockDialog = showNoLockDialog,
            isExporting = uiState.isExporting,
            onDismissNoLockDialog = { showNoLockDialog = false },
            onSecurityClick = onSecurityClick,
            onCancelExportClick = onCancelExportClick,
        )
    }
}

@Composable
private fun ExportHeaderSection(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DialogPadding, vertical = ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        ExportIconsAnimation()

        Text(
            text = title,
            style = MdtTheme.typo.xl.semiBold,
            color = MdtTheme.color.onSurface,
            textAlign = TextAlign.Center,
        )

        Text(
            text = description,
            style = MdtTheme.typo.sm.normal,
            color = MdtTheme.color.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ExportFooterSection(
    riskAccepted: Boolean,
    actionsEnabled: Boolean,
    hasLock: Boolean,
    onToggleRiskAccepted: () -> Unit,
    onAuthenticateShareClick: () -> Unit,
    onAuthenticateSaveClick: () -> Unit,
    onMissingLockClick: () -> Unit,
    onCancelClick: () -> Unit,
) {
    val strings = MdtLocale.strings

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RiskAcknowledgementRow(
            label = strings.exportQrToggle,
            checked = riskAccepted,
            onToggle = onToggleRiskAccepted,
        )

        ExportActionButtons(
            enabled = actionsEnabled,
            onShareClick = {
                if (hasLock) onAuthenticateShareClick() else onMissingLockClick()
            },
            onSaveClick = {
                if (hasLock) onAuthenticateSaveClick() else onMissingLockClick()
            },
        )

        Button(
            text = strings.commonCancel,
            style = ButtonStyle.Text,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exportQrCancelButton"),
            onClick = onCancelClick,
        )
    }
}

@Composable
private fun RiskAcknowledgementRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedShape12)
            .background(MdtTheme.color.surfaceContainer)
            .clickable(role = Role.Switch) { onToggle() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MdtTheme.typo.sm.medium,
            color = MdtTheme.color.onSurface,
            modifier = Modifier.weight(1f),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun ExportActionButtons(
    enabled: Boolean,
    onShareClick: () -> Unit,
    onSaveClick: () -> Unit,
) {
    val strings = MdtLocale.strings

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            text = strings.backupExportShareCta,
            leadingIcon = MdtIcons.Share,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .testTag("exportQrShareButton"),
            onClick = onShareClick,
        )

        Button(
            text = strings.backupExportCta,
            leadingIcon = MdtIcons.Download,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .testTag("exportQrSaveButton"),
            onClick = onSaveClick,
        )
    }
}

@Composable
private fun ExportDialogs(
    showNoLockDialog: Boolean,
    isExporting: Boolean,
    onDismissNoLockDialog: () -> Unit,
    onSecurityClick: () -> Unit,
    onCancelExportClick: () -> Unit,
) {
    val strings = MdtLocale.strings

    if (showNoLockDialog) {
        InfoDialog(
            onDismissRequest = onDismissNoLockDialog,
            title = strings.exportQrTitle,
            body = strings.exportPinNeeded,
            positive = stringResource(id = LocaleR.string.commons__set),
            onNegative = {},
            onPositive = onSecurityClick,
        )
    }

    if (isExporting) {
        LoadingDialog(
            onDismissRequest = {},
            title = strings.exportPleaseWait,
            onCancelClick = onCancelExportClick,
        )
    }
}

@Composable
private fun ExportIconsAnimation() {
    val maxArrowOffsetPx = with(LocalDensity.current) { 4.dp.toPx() }
    val sourceScale = remember { Animatable(1f) }
    val sourceAlpha = remember { Animatable(1f) }
    val arrowOffsetPx = remember { Animatable(0f) }
    val arrowAlpha = remember { Animatable(0.7f) }
    val targetScale = remember { Animatable(1f) }
    val targetAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        delay(1500.milliseconds)
        coroutineScope {
            launch {
                sourceScale.animateTo(0.84f, tween(220, easing = FastOutSlowInEasing))
                sourceScale.animateTo(1.04f, tween(240, easing = FastOutSlowInEasing))
                sourceScale.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
            }
            launch {
                sourceAlpha.animateTo(0.75f, tween(220, easing = FastOutSlowInEasing))
                sourceAlpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
            launch {
                delay(260.milliseconds)
                arrowOffsetPx.animateTo(maxArrowOffsetPx, tween(280, easing = FastOutSlowInEasing))
                arrowOffsetPx.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            }
            launch {
                delay(260.milliseconds)
                arrowAlpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
                arrowAlpha.animateTo(0.7f, tween(340, easing = FastOutSlowInEasing))
            }
            launch {
                delay(520.milliseconds)
                targetScale.animateTo(0.84f, tween(240, easing = FastOutSlowInEasing))
                targetScale.animateTo(1.04f, tween(240, easing = FastOutSlowInEasing))
                targetScale.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
            }
            launch {
                delay(520.milliseconds)
                targetAlpha.animateTo(0.75f, tween(240, easing = FastOutSlowInEasing))
                targetAlpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ScreenPadding),
    ) {
        Image(
            painter = painterResource(id = com.twofasapp.core.design.R.drawable.logo_auth),
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = sourceScale.value
                    scaleY = sourceScale.value
                    alpha = sourceAlpha.value
                },
        )

        Icon(
            painter = MdtIcons.ArrowForward,
            contentDescription = null,
            tint = MdtTheme.color.onSurfaceVariant,
            modifier = Modifier.graphicsLayer {
                translationX = arrowOffsetPx.value
                alpha = arrowAlpha.value
            },
        )

        Icon(
            painter = MdtIcons.Qr,
            contentDescription = null,
            tint = MdtTheme.color.primary,
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = targetScale.value
                    scaleY = targetScale.value
                    alpha = targetAlpha.value
                },
        )
    }
}

@Preview
@Composable
private fun PreviewExportQrCodes() {
    PreviewTheme {
        Content(
            uiState = ExportQrCodesUiState(
                riskAccepted = false,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewExportQrCodesAccepted() {
    PreviewTheme {
        Content(
            uiState = ExportQrCodesUiState(
                riskAccepted = true,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}