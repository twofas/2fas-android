// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services

import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.domain.OtpAuthLink
import com.twofasapp.common.domain.Service
import com.twofasapp.common.domain.WidgetCallbacks
import com.twofasapp.common.ktx.tickerFlow
import com.twofasapp.common.logger.Flog
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.storage.serializedPref
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.domain.QueuedAddServiceModal
import com.twofasapp.data.services.domain.RecentlyAddedService
import com.twofasapp.data.services.domain.RecentlyDeleted
import com.twofasapp.data.services.domain.RecentlyDeletedService
import com.twofasapp.data.services.local.BackupLocalSource
import com.twofasapp.data.services.local.ServicesLocalSource
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import com.twofasapp.data.services.otp.ServiceCodeGenerator
import com.twofasapp.data.services.otp.ServiceParser
import com.twofasapp.data.services.remote.CloudSyncWorkDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber

internal class ServicesRepositoryImpl(
    dataStoreOwner: DataStoreOwner,
    private val dispatchers: Dispatchers,
    private val timeProvider: TimeProvider,
    private val codeGenerator: ServiceCodeGenerator,
    private val local: ServicesLocalSource,
    private val widgetCallbacks: WidgetCallbacks,
    private val cloudSyncWorkDispatcher: CloudSyncWorkDispatcher,
    private val backupLocalSource: BackupLocalSource,
) : ServicesRepository, DataStoreOwner by dataStoreOwner {

    private val isTickerEnabled = MutableStateFlow(true)
    private var guideManualPrefill: String? = null
    private var queuedAddServiceModal: QueuedAddServiceModal? = null

    private val revealTimestamps = MutableStateFlow<Map<Long, Long>>(emptyMap())

    private val recentlyDeleted by serializedPref(
        name = "recentlyDeleted",
        default = RecentlyDeleted(emptyList()),
        serializer = RecentlyDeleted.serializer(),
        encrypted = true,
    )

    override fun observeServices(): Flow<List<Service>> {
        return combine(
            local.observeServices(),
            local.observeOrder(),
            revealTimestamps,
        ) { services, order, reveals ->
            services
                .sortedBy { order.ids.indexOf(it.id) }
                .map { service ->
                    val revealTimestamp = reveals[service.id] ?: return@map service

                    if (revealTimestamp > (service.revealTimestamp ?: 0L)) {
                        service.copy(revealTimestamp = revealTimestamp)
                    } else {
                        service
                    }
                }
        }
    }

    override fun observeServicesWithCode(): Flow<List<Service>> {
        return observeServices().map { services ->
            services.map { codeGenerator.generate(it) }
        }
    }

    override fun observeServicesTicker(): Flow<List<Service>> {
        return combine(
            isTickerEnabled,
            tickerFlow(1_000L),
            observeServices(),
        ) { a, b, c -> Pair(a, c) }
            .filter { it.first } // ticker enabled
            .map { (_, services) ->
                services.map { codeGenerator.generate(it) }
            }
    }

    override fun observeDeletedServices(): Flow<List<Service>> {
        return local.observeDeletedServices()
    }

    override fun observeRecentlyAddedService(): Flow<RecentlyAddedService> {
        return local.observeRecentlyAddedService()
    }

    override fun setTickerEnabled(enabled: Boolean) {
        isTickerEnabled.tryEmit(enabled)
    }

    override suspend fun getServices(): List<Service> {
        return withContext(dispatchers.io) {
            local.getServices()
        }
    }

    override suspend fun getServicesIncludingDeleted(): List<Service> {
        return withContext(dispatchers.io) {
            local.getServicesIncludingDeleted()
        }
    }

    override suspend fun getService(id: Long): Service {
        return withContext(dispatchers.io) {
            local.getService(id)
        }
    }

    override suspend fun deleteService(id: Long) {
        withContext(dispatchers.io) {
            val service = runCatching { local.getService(id) }.getOrNull()
            local.deleteService(id)
            service?.let { backupLocalSource.recordServiceDeletion(it.secret, timeProvider.systemCurrentTime()) }
            Flog.persist(tag = "Services", message = "Delete: id=$id")

            if (backupLocalSource.getRemoteBackupStatus().state == RemoteBackupStatusEntity.State.ACTIVE) {
                cloudSyncWorkDispatcher.tryDispatch(CloudSyncTrigger.ServicesChanged)
            }
        }
    }

    override suspend fun deleteServices(ids: List<Long>) {
        withContext(dispatchers.io) {
            if (ids.isEmpty()) return@withContext

            val now = timeProvider.systemCurrentTime()
            val idsSet = ids.toSet()
            val targets = local.getServicesIncludingDeleted().filter { it.id in idsSet }
            local.deleteServices(ids)
            targets.forEach { backupLocalSource.recordServiceDeletion(it.secret, now) }
            Flog.persist(tag = "Services", message = "Delete: ids=$ids")

            if (backupLocalSource.getRemoteBackupStatus().state == RemoteBackupStatusEntity.State.ACTIVE) {
                cloudSyncWorkDispatcher.tryDispatch(CloudSyncTrigger.ServicesChanged)
            }
        }
    }

    override suspend fun updateService(service: Service) {
        withContext(dispatchers.io) {
            local.updateService(
                service.copy(
                    backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                    updatedAt = timeProvider.systemCurrentTime(),
                ),
            )

            widgetCallbacks.onServiceChanged()
        }
    }

    override suspend fun updateServicesFromCloud(services: List<Service>) {
        // Method used only in cloud sync -> do not change sync status and updatedAt
        // Refactor at some point
        withContext(dispatchers.io) {
            services.forEach {
                local.updateService(it)
            }

            widgetCallbacks.onServiceChanged()
        }
    }

    override suspend fun setServiceGroup(id: Long, groupId: String?) {
        withContext(dispatchers.io) {
            local.setServiceGroup(id, groupId)
        }
    }

    override suspend fun trashService(id: Long, triggerSync: Boolean) {
        trashServices(ids = listOf(id), triggerSync = triggerSync)
    }

    override suspend fun trashServices(ids: List<Long>, triggerSync: Boolean) {
        // See TrashService.kt
        withContext(dispatchers.io) {
            if (ids.isEmpty()) return@withContext

            val now = timeProvider.systemCurrentTime()
            val idsSet = ids.toSet()
            val localServices = local.getServicesIncludingDeleted().filter { it.id in idsSet }

            local.updateServices(
                localServices.map { localService ->
                    localService.copy(
                        backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                        updatedAt = now,
                        isDeleted = true,
                    )
                },
            )

            local.deleteServicesFromOrder(localServices.map { it.id })
            localServices.forEach {
                widgetCallbacks.onServiceDeleted(it.id)
                backupLocalSource.recordServiceDeletion(it.secret, now)
            }

            // Changes made by cloud sync (triggerSync = false) are logged as a summary in CloudSync
            if (triggerSync) {
                Flog.persist(tag = "Services", message = "Trash: ids=${localServices.map { it.id }}")
            }

            if (backupLocalSource.getRemoteBackupStatus().state == RemoteBackupStatusEntity.State.ACTIVE) {
                val recentlyDeletedServices = recentlyDeleted.get()
                recentlyDeleted.set(
                    recentlyDeletedServices.copy(
                        services = recentlyDeletedServices.services.plus(
                            localServices.map { localService ->
                                RecentlyDeletedService(
                                    secret = localService.secret,
                                    deletedAt = now,
                                )
                            },
                        ),
                    ),
                )

                if (triggerSync) {
                    cloudSyncWorkDispatcher.tryDispatch(trigger = CloudSyncTrigger.ServicesChanged)
                }
            }
        }
    }

    override suspend fun restoreService(id: Long) {
        // See RestoreService.kt

        withContext(dispatchers.io) {
            val localService = local.getService(id)

            local.updateService(
                localService.copy(
                    backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                    updatedAt = timeProvider.systemCurrentTime(),
                    isDeleted = false,
                ),
            )

            local.addServiceToOrder(id)
            backupLocalSource.removeServiceDeletion(localService.secret)
            widgetCallbacks.onServiceChanged()

            Flog.persist(tag = "Services", message = "Restore: id=$id")

            if (backupLocalSource.getRemoteBackupStatus().state == RemoteBackupStatusEntity.State.ACTIVE) {
                cloudSyncWorkDispatcher.tryDispatch(CloudSyncTrigger.ServicesChanged)
            }
        }
    }

    override suspend fun updateServicesOrder(ids: List<Long>) {
        local.saveServicesOrder(ids)
    }

    override suspend fun incrementHotpCounter(service: Service) {
        withContext(dispatchers.io) {
            local.incrementHotpCounter(
                id = service.id,
                counter = (service.hotpCounter ?: 1) + 1,
                timestamp = timeProvider.systemCurrentTime(),
            )

            Flog.persist(tag = "Services", message = "HOTP counter incremented: id=${service.id} counter=${(service.hotpCounter ?: 1) + 1}")
        }
    }

    override fun pushRecentlyAddedService(recentlyAddedService: RecentlyAddedService) {
        local.pushRecentlyAddedService(recentlyAddedService)
    }

    override suspend fun isServiceExists(secret: String): Boolean {
        return getServices()
            .map { it.secret.lowercase() }
            .contains(secret.lowercase())
    }

    override fun isSecretValid(secret: String): Boolean {
        return codeGenerator.check(secret)
    }

    override fun isServiceValid(link: OtpAuthLink): Boolean {
        return try {
            val otpAlgorithm = link.params[OtpAuthLink.ParamAlgorithm]
            val otpDigits = link.params[OtpAuthLink.ParamDigits]?.toIntOrNull()
            val otpPeriod = link.params[OtpAuthLink.ParamPeriod]?.toIntOrNull()

            val algorithm = when {
                otpAlgorithm == null -> Service.Algorithm.SHA1
                otpAlgorithm.equals("SHA1", ignoreCase = true) -> Service.Algorithm.SHA1
                otpAlgorithm.equals("SHA224", ignoreCase = true) -> Service.Algorithm.SHA224
                otpAlgorithm.equals("SHA256", ignoreCase = true) -> Service.Algorithm.SHA256
                otpAlgorithm.equals("SHA384", ignoreCase = true) -> Service.Algorithm.SHA384
                otpAlgorithm.equals("SHA512", ignoreCase = true) -> Service.Algorithm.SHA512
                otpAlgorithm.equals("MD5", ignoreCase = true) -> Service.Algorithm.MD5
                else -> return false
            }

            val digits = when {
                otpDigits == 5 -> 5
                otpDigits == 6 -> 6
                otpDigits == 7 -> 7
                otpDigits == 8 -> 8
                otpDigits == null -> 6
                else -> return false
            }

            val period = when {
                otpPeriod == 10 -> 10
                otpPeriod == 30 -> 30
                otpPeriod == 60 -> 60
                otpPeriod == 90 -> 90
                otpPeriod == null -> 30
                else -> return false
            }

            codeGenerator.check(
                secret = link.secret,
                digits = digits,
                period = period,
                algorithm = algorithm,
            )
        } catch (e: Exception) {
            Timber.e(e)
            false
        }
    }

    override fun checkServiceValid(service: Service) {
        codeGenerator.generate(service)
    }

    override suspend fun addService(link: OtpAuthLink): Long {
        return withContext(dispatchers.io) {
            val service = ServiceParser.parseService(link)

            addService(service)
        }
    }

    override suspend fun addService(service: Service, triggerSync: Boolean): Long {
        return withContext(dispatchers.io) {
            // Delete duplicate, if any
            val existingService = local.getServices()
                .find { s -> s.secret.lowercase() == service.secret.lowercase() }

            existingService?.let {
                local.deleteService(it.secret)
                local.deleteServiceFromOrder(it.id)
            }

            // Insert
            val id = local.insertService(service)
            local.addServiceToOrder(id)
            backupLocalSource.removeServiceDeletion(service.secret)

            // Changes made by cloud sync (triggerSync = false) are logged as a summary in CloudSync
            if (triggerSync) {
                Flog.persist(
                    tag = "Services",
                    message = "Add: id=$id source=${service.source} authType=${service.authType}" +
                        existingService?.let { " replacedId=${it.id}" }.orEmpty(),
                )
            }

            if (triggerSync) {
                cloudSyncWorkDispatcher.tryDispatch(CloudSyncTrigger.ServicesChanged)
            }

            id
        }
    }

    override suspend fun addServices(services: List<Service>) {
        withContext(dispatchers.io) {
            if (services.isEmpty()) return@withContext

            val newServices = services.distinctBy { it.secret.lowercase() }

            // Delete duplicates, if any
            val newSecrets = newServices.map { it.secret.lowercase() }.toSet()
            val duplicates = local.getServices().filter { it.secret.lowercase() in newSecrets }

            if (duplicates.isNotEmpty()) {
                local.deleteServices(duplicates.map { it.id })
                local.deleteServicesFromOrder(duplicates.map { it.id })
            }

            // Insert
            val ids = local.insertServices(newServices)
            local.addServicesToOrder(ids)
            newServices.forEach { backupLocalSource.removeServiceDeletion(it.secret) }

            Flog.persist(tag = "Services", message = "Add: count=${ids.size} replacedDuplicates=${duplicates.size}")

            cloudSyncWorkDispatcher.tryDispatch(CloudSyncTrigger.ServicesChanged)
        }
    }

    override suspend fun addServicesFromLinks(links: List<OtpAuthLink>) {
        withContext(dispatchers.io) {
            addServices(links.map { ServiceParser.parseService(it) })
        }
    }

    override fun observeAddServiceAdvancedExpanded(): Flow<Boolean> {
        return local.observeAddServiceAdvancedExpanded()
    }

    override fun pushAddServiceAdvancedExpanded(expanded: Boolean) {
        local.pushAddServiceAdvancedExpanded(expanded)
    }

    override suspend fun revealService(id: Long) {
        revealTimestamps.update { it + (id to timeProvider.systemCurrentTime()) }

        withContext(dispatchers.io) {
            local.revealService(id)
        }
    }

    override fun setManualGuideSelectedPrefill(prefill: String?) {
        guideManualPrefill = prefill
    }

    override fun getManualGuideSelectedPrefill(): String? {
        return guideManualPrefill
    }

    override fun setQueuedAddServiceModal(modal: QueuedAddServiceModal?) {
        queuedAddServiceModal = modal
    }

    override fun getQueuedAddServiceModal(): QueuedAddServiceModal? {
        return queuedAddServiceModal
    }

    override suspend fun getRecentlyDeletedServices(): RecentlyDeleted {
        return recentlyDeleted.get()
    }

    override suspend fun removeRecentlyDeleted(secret: String) {
        getRecentlyDeletedServices().let {
            val index = it.services.indexOfFirst { service -> service.secret == secret }

            if (index > -1) {
                recentlyDeleted.set(it.copy(services = it.services.filter { service -> service.secret != secret }))
            }
        }
    }

    override suspend fun assignDomainToService(service: Service, domain: String) {
        if (service.assignedDomains.contains(domain.lowercase())) {
            return
        }

        // Remove duplicates
        val matchingServices = local.getServicesIncludingDeleted()
            .filter { it.assignedDomains.contains(domain.lowercase()) }

        matchingServices.forEach { matched ->
            updateService(
                matched.copy(
                    assignedDomains = matched.assignedDomains.minus(domain.lowercase()),
                    updatedAt = timeProvider.systemCurrentTime(),
                ),
            )
        }

        updateService(
            service.copy(
                assignedDomains = service.assignedDomains.plus(domain.lowercase()),
                updatedAt = timeProvider.systemCurrentTime(),
            ),
        )
    }
}