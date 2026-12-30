// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.home.ui.editservice

import android.app.Application
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import com.twofasapp.android.qr.QrFilenameFormatter
import com.twofasapp.android.qr.QrGenerator
import com.twofasapp.android.qr.ServiceUriFormatter
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.ktx.runSafely
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.services.GroupsRepository
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.LockMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal class EditServiceViewModel(
    private val serviceId: Long,
    private val context: Application,
    private val appBuild: AppBuild,
    private val dispatchers: Dispatchers,
    private val groupsRepository: GroupsRepository,
    private val servicesRepository: ServicesRepository,
    private val securityRepository: SecurityRepository,
    private val qrGenerator: QrGenerator,
    private val qrFilenameFormatter: QrFilenameFormatter,
    private val serviceUriFormatter: ServiceUriFormatter,
) : ViewModel() {

    val uiState = MutableStateFlow(EditServiceUiState())

    init {
        uiState.update {
            it.copy(hasLock = securityRepository.getLockMethod() != LockMethod.NoLock)
        }

        launchScoped {
            val service = servicesRepository.getService(serviceId)

            uiState.update {
                it.copy(
                    service = service,
                    persistedService = service,
                )
            }
        }

        launchScoped {
            securityRepository.observeLockMethod().collect { lockStatus ->
                uiState.update {
                    it.copy(hasLock = lockStatus != LockMethod.NoLock)
                }
            }
        }

        launchScoped {
            uiState.update { it.copy(groups = groupsRepository.observeGroups().firstOrNull().orEmpty()) }
        }
    }

    fun updateName(text: String, isValid: Boolean) {
        updateService { it.copy(name = text) }
        uiState.update { it.copy(isInputNameValid = isValid) }
    }

    fun updateInfo(text: String, isValid: Boolean) {
        updateService { it.copy(info = text) }
        uiState.update { it.copy(isInputInfoValid = isValid) }
    }

    fun deleteDomainAssignment(domain: String) {
        updateService { it.copy(assignedDomains = it.assignedDomains.minus(domain)) }
    }

    fun updateBadge(tint: Service.Tint) {
        updateService { it.copy(badgeColor = tint) }
    }

    fun updateIconType(imageType: Service.ImageType, labelText: String?, labelBackgroundColor: Service.Tint?) {
        updateService {
            it.copy(
                imageType = imageType,
                labelText = when (imageType) {
                    Service.ImageType.IconCollection -> labelText
                    Service.ImageType.Label -> labelText ?: uiState.value.service.name.take(2).uppercase()
                },
                labelColor = labelBackgroundColor,
            )
        }
    }

    fun updateBrand(brandIcon: BrandIcon) {
        updateService {
            it.copy(
                iconCollectionId = brandIcon.iconCollectionId,
            )
        }
    }

    fun updateLabel(text: String, tint: Service.Tint) {
        updateService {
            it.copy(
                labelText = text,
                labelColor = tint,
            )
        }
    }

    private fun updateService(action: (Service) -> Service) {
        uiState.update { state ->
            val updatedService = action(state.service)

            state.copy(
                service = updatedService,
                hasChanges = state.persistedService != updatedService,
            )
        }
    }

    fun updateGroup(group: Group?) {
        updateService { it.copy(groupId = group?.id) }
    }

    fun secretAuthenticated() {
        uiState.update {
            it.copy(
                isAuthenticated = true,
                isSecretVisible = true,
            )
        }
    }

    fun qrAuthenticated() {
        uiState.update {
            it.copy(
                isAuthenticated = true,
                isQrVisible = true,
            )
        }
        loadQrCodeBitmap()
    }

    fun toggleSecretVisibility() {
        uiState.update { it.copy(isSecretVisible = uiState.value.isSecretVisible.not()) }
    }

    fun toggleQrVisibility() {
        val shouldShow = uiState.value.isQrVisible.not()
        uiState.update {
            it.copy(
                isQrVisible = shouldShow,
                qrCodeBitmap = if (shouldShow) it.qrCodeBitmap else null,
            )
        }
        if (shouldShow) {
            loadQrCodeBitmap()
        }
    }

    fun onSaveQrClick() {
        val service = uiState.value.service
        val filename = qrFilenameFormatter.formatSinglePngFilename(service.name, service.info)
        publishEvent(EditServiceUiEvent.LaunchSaveQrPicker(filename))
    }

    fun onCopyUriClick() {
        val uri = serviceUriFormatter.format(uiState.value.service)
        publishEvent(EditServiceUiEvent.CopyUri(uri))
    }

    private fun loadQrCodeBitmap() {
        val service = uiState.value.service
        launchScoped {
            runSafely {
                withContext(dispatchers.io) {
                    qrGenerator.generateImageBitmap(serviceUriFormatter.format(service))
                }
            }
                .onSuccess { bitmap ->
                    if (uiState.value.isQrVisible) {
                        uiState.update { it.copy(qrCodeBitmap = bitmap) }
                    }
                }
                .onFailure { e ->
                    Flog.persist(tag = "Services", message = "Generate QR bitmap: failed error=${e::class.simpleName}")
                    publishEvent(EditServiceUiEvent.ExportQrError)
                }
        }
    }

    fun saveService() {
        launchScoped {
            servicesRepository.updateService(uiState.value.service)
            Flog.persist(tag = "Services", message = "Edit: id=${uiState.value.service.id}")
            uiState.update { it.copy(finish = true) }
        }
    }

    fun shareServiceQrCode() {
        val service = uiState.value.service
        launchScoped {
            runSafely {
                withContext(dispatchers.io) {
                    val bytes = qrGenerator.generatePngBytes(serviceUriFormatter.format(service))
                    val filename = qrFilenameFormatter.formatSinglePngFilename(service.name, service.info)
                    val exportDir = File(context.cacheDir, "export")
                    exportDir.deleteRecursively()
                    exportDir.mkdirs()

                    val file = File(exportDir, filename)
                    file.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(context, appBuild.id, file)
                    uri to filename
                }
            }
                .onSuccess { (uri, filename) ->
                    Flog.persist(tag = "Services", message = "Export QR share: id=${service.id}")
                    publishEvent(EditServiceUiEvent.ShareQrCode(uri = uri, filename = filename))
                }
                .onFailure { e ->
                    Flog.persist(tag = "Services", message = "Export QR share: failed error=${e::class.simpleName}")
                    publishEvent(EditServiceUiEvent.ExportQrError)
                }
        }
    }

    fun saveServiceQrCode(destinationUri: Uri) {
        val service = uiState.value.service
        launchScoped {
            runSafely {
                withContext(dispatchers.io) {
                    val bytes = qrGenerator.generatePngBytes(serviceUriFormatter.format(service))
                    val outputStream = runCatching { context.contentResolver.openOutputStream(destinationUri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(destinationUri, "w")

                    requireNotNull(outputStream) { "Unable to open output stream" }
                    outputStream.use { stream ->
                        stream.write(bytes)
                        (stream as? FileOutputStream)?.channel?.truncate(bytes.size.toLong())
                    }
                }
            }
                .onSuccess {
                    Flog.persist(tag = "Services", message = "Export QR save: id=${service.id}")
                    publishEvent(EditServiceUiEvent.SaveQrSuccess)
                }
                .onFailure { e ->
                    Flog.persist(tag = "Services", message = "Export QR save: failed error=${e::class.simpleName}")
                    publishEvent(EditServiceUiEvent.ExportQrError)
                }
        }
    }

    fun consumeEvent(event: EditServiceUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: EditServiceUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event).distinct()) }
    }
}