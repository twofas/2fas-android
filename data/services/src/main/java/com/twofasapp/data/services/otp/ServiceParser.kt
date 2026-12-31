package com.twofasapp.data.services.otp

import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.domain.OtpAuthLink
import com.twofasapp.common.domain.Service
import com.twofasapp.parsers.ServiceIcons
import com.twofasapp.parsers.SupportedServices

object ServiceParser {

    private val emailAddress = Regex("""[^\s:@]+@[^\s:@]+\.[^\s:@]+""")

    fun parseService(link: OtpAuthLink): Service {
        val labelToMatch = labelToMatch(link.issuer, link.label)
        val supportedService = SupportedServices.list.firstOrNull { it.isMatching(link.issuer, labelToMatch) }
        val issuer = link.issuer

        var name = supportedService?.name ?: ""
        val account = parseAccount(link.issuer, link.label)

        // If name is still empty, just grab the issuer
        if (name.isBlank()) {
            if (issuer.isNullOrEmpty().not()) {
                name = issuer!!
            } else {
                val (labelPart1, labelPart2) = splitLabel(link.label)
                if (labelPart1.contains("@").not()) {
                    name = labelPart1
                }
            }
        }

        val digits = try {
            link.params[OtpAuthLink.ParamDigits]?.toInt()
        } catch (e: Exception) {
            null
        }

        val period = try {
            link.params[OtpAuthLink.ParamPeriod]?.toInt()
        } catch (e: Exception) {
            null
        }

        val algorithm = try {
            link.params[OtpAuthLink.ParamAlgorithm]
        } catch (e: Exception) {
            null
        }

        val counter = try {
            link.params[OtpAuthLink.ParamCounter]?.toInt()
        } catch (e: Exception) {
            if (link.type.equals("hotp", true)) {
                1
            } else {
                null
            }
        }

        val iconCollectionId = supportedService?.iconCollection?.id ?: ServiceIcons.defaultCollectionId

        return Service(
            id = 0L,
            serviceTypeId = supportedService?.id,
            secret = link.secret,
            code = null,
            name = if (name.isBlank()) "Unknown" else name.take(30),
            info = if (name == account) null else account?.take(50),
            authType = Service.AuthType.valueOf(link.type.uppercase()),
            link = link.link,
            issuer = issuer,
            period = period,
            digits = digits,
            hotpCounter = counter,
            hotpCounterTimestamp = null,
            algorithm = parseSupportedAlgorithm(algorithm),
            groupId = null,
            imageType = if (iconCollectionId == ServiceIcons.defaultCollectionId) Service.ImageType.Label else Service.ImageType.IconCollection,
            iconCollectionId = iconCollectionId,
            iconLight = ServiceIcons.getIcon(iconCollectionId, isDark = false),
            iconDark = ServiceIcons.getIcon(iconCollectionId, isDark = true),
            labelText = if (iconCollectionId == ServiceIcons.defaultCollectionId) name.uppercase().take(2) else null,
            labelColor = if (iconCollectionId == ServiceIcons.defaultCollectionId) Service.Tint.values().random() else null,
            badgeColor = null,
            tags = supportedService?.tags.orEmpty(),
            isDeleted = false,
            updatedAt = System.currentTimeMillis(),
            source = Service.Source.Link,
            assignedDomains = listOf(),
            backupSyncStatus = BackupSyncStatus.NOT_SYNCED,

        )
    }

    /**
     * When the issuer is known, an email address in the label only tells whose account it is, not which service it is for.
     * Without this, "Example:jane@protonmail.com" is recognized as "OnMail".
     */
    private fun labelToMatch(issuer: String?, label: String): String {
        return if (issuer.isNullOrBlank()) label else label.replace(emailAddress, "")
    }

    private fun parseAccount(issuer: String?, label: String): String? {
        val (labelPart1, labelPart2) = splitLabel(label)

        return when {
            labelPart2.isNullOrBlank().not() -> labelPart2
            labelPart1.isNotBlank() && labelPart1 != issuer -> labelPart1
            else -> null
        }
    }

    private fun splitLabel(label: String): Pair<String, String?> {
        val matches = label.split(":".toRegex())

        return when (matches.size) {
            2 -> Pair(matches.first().trim(), matches.last().trim())
            else -> Pair(label.trim(), null)
        }
    }

    fun parseSupportedAlgorithm(otpAlgorithm: String?): Service.Algorithm? =
        when {
            otpAlgorithm == null -> null
            otpAlgorithm.equals("SHA1", ignoreCase = true) -> Service.Algorithm.SHA1
            otpAlgorithm.equals("SHA224", ignoreCase = true) -> Service.Algorithm.SHA224
            otpAlgorithm.equals("SHA256", ignoreCase = true) -> Service.Algorithm.SHA256
            otpAlgorithm.equals("SHA384", ignoreCase = true) -> Service.Algorithm.SHA384
            otpAlgorithm.equals("SHA512", ignoreCase = true) -> Service.Algorithm.SHA512
            else -> null
        }
}