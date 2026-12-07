package com.example.core.integration.simservice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import java.util.UUID

/**
 * Real implementation of [SimServiceGateway] that probes the Vault-Secure-App companion
 * package for protocol v1 support. No network, no broad package queries — only the exact
 * companion package is inspected.
 */
class SimServiceGatewayImpl(private val context: Context) : SimServiceGateway {

    private val vaultPackage = FarGalleryIntegrationContract.VAULT_PACKAGE

    override fun inspectStatus(): SimServiceStatusSnapshot {
        val pm = context.packageManager

        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(vaultPackage, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(vaultPackage, 0)
            }
        }.getOrNull()

        if (pkgInfo == null) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.CompanionNotInstalled,
                protocolVersion = null,
                capabilities = emptySet(),
                detailCode = "COMPANION_NOT_INSTALLED",
            )
        }

        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(
                    vaultPackage,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(vaultPackage, PackageManager.GET_META_DATA)
            }
        }.getOrNull()

        if (appInfo == null) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.CompanionNotInstalled,
                protocolVersion = null,
                capabilities = emptySet(),
                detailCode = "COMPANION_NOT_INSTALLED",
            )
        }

        if (!appInfo.enabled) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unavailable,
                protocolVersion = null,
                capabilities = emptySet(),
                detailCode = "COMPANION_DISABLED",
            )
        }

        val protocolVersion = appInfo.metaData
            ?.takeIf { it.containsKey(FarGalleryIntegrationContract.META_PROTOCOL_VERSION) }
            ?.getInt(FarGalleryIntegrationContract.META_PROTOCOL_VERSION, -1)
            ?.takeIf { it > 0 }

        if (protocolVersion == null || protocolVersion != FarGalleryIntegrationContract.PROTOCOL_VERSION) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unsupported,
                protocolVersion = protocolVersion?.toString(),
                capabilities = emptySet(),
                detailCode = "PROTOCOL_VERSION_MISMATCH",
            )
        }

        val sendSingleIntent = Intent(Intent.ACTION_SEND)
            .setPackage(vaultPackage)
            .setType("image/*")
        val sendMultipleIntent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setPackage(vaultPackage)
            .setType("*/*")

        val singleResolvable = resolveActivityCompat(pm, sendSingleIntent)
        val multipleResolvable = resolveActivityCompat(pm, sendMultipleIntent)

        if (!singleResolvable && !multipleResolvable) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unsupported,
                protocolVersion = protocolVersion.toString(),
                capabilities = emptySet(),
                detailCode = "IMPORT_ENTRY_NOT_RESOLVABLE",
            )
        }

        return SimServiceStatusSnapshot(
            state = SimServiceConnectionState.Ready,
            protocolVersion = protocolVersion.toString(),
            capabilities = setOf(
                SimServiceCapability.Handshake,
                SimServiceCapability.ProtectedHandoff,
            ),
            detailCode = null,
        )
    }

    override suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult {
        if (!request.userConfirmed) {
            return SimServiceResult.Blocked(
                state = SimServiceConnectionState.AuthRequired,
                reasonCode = "USER_CONSENT_REQUIRED",
            )
        }
        val status = inspectStatus()
        return if (status.state == SimServiceConnectionState.Ready) {
            SimServiceResult.Ok(referenceId = UUID.randomUUID().toString())
        } else {
            SimServiceResult.Blocked(
                state = status.state,
                reasonCode = status.detailCode ?: "UNKNOWN",
            )
        }
    }

    private fun resolveActivityCompat(pm: PackageManager, intent: Intent): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                ) != null
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            }
        }.getOrDefault(false)
}
