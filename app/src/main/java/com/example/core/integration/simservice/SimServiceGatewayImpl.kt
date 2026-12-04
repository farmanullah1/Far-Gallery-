package com.example.core.integration.simservice

import android.content.Context
import android.content.pm.PackageManager
import com.example.core.integration.fargallery.FarGalleryIntegrationContract

/**
 * Real implementation of [SimServiceGateway] that probes the Vault-Secure-App companion
 * package for protocol v1 support. No network, no broad package queries — only the exact
 * companion package is inspected.
 */
class SimServiceGatewayImpl(private val context: Context) : SimServiceGateway {

    private val vaultPackage = FarGalleryIntegrationContract.VAULT_PACKAGE

    override fun inspectStatus(): SimServiceStatusSnapshot {
        val pm = context.packageManager
        // 1. Is the companion package installed?
        val installed = runCatching {
            pm.getPackageInfo(vaultPackage, 0)
        }.isSuccess
        if (!installed) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.CompanionNotInstalled,
                protocolVersion = null,
                capabilities = emptySet(),
                detailCode = "COMPANION_NOT_INSTALLED"
            )
        }

        // 2. Does it support protocol v1? Read manifest metadata.
        val protocolVersion = runCatching {
            pm.getApplicationInfo(vaultPackage, PackageManager.GET_META_DATA)
                .metaData?.getInt("com.aistudio.fargallery.PROTOCOL_VERSION")
        }.getOrNull()

        if (protocolVersion == null || protocolVersion != FarGalleryIntegrationContract.PROTOCOL_VERSION) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unsupported,
                protocolVersion = protocolVersion?.toString(),
                capabilities = emptySet(),
                detailCode = "PROTOCOL_VERSION_MISMATCH"
            )
        }

        // 3. Is the import entry point resolvable?
        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setPackage(vaultPackage)
            .setType("image/*")
        val resolvable = pm.resolveActivity(sendIntent, PackageManager.MATCH_DEFAULT_ONLY) != null

        if (!resolvable) {
            return SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unsupported,
                protocolVersion = protocolVersion.toString(),
                capabilities = emptySet(),
                detailCode = "IMPORT_ENTRY_NOT_RESOLVABLE"
            )
        }

        return SimServiceStatusSnapshot(
            state = SimServiceConnectionState.Ready,
            protocolVersion = protocolVersion.toString(),
            capabilities = setOf(SimServiceCapability.Handshake, SimServiceCapability.ProtectedHandoff),
            detailCode = null
        )
    }

    override suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult {
        val status = inspectStatus()
        when (status.state) {
            SimServiceConnectionState.Ready -> {
                return SimServiceResult.Ok(referenceId = java.util.UUID.randomUUID().toString())
            }
            else -> {
                return SimServiceResult.Blocked(
                    state = status.state,
                    reasonCode = status.detailCode ?: "UNKNOWN"
                )
            }
        }
    }
}
