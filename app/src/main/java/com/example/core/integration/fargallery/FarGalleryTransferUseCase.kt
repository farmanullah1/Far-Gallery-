package com.example.core.integration.fargallery

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Orchestrates the Far-Gallery -> Vault-Secure-App "Hide in Vault" flow:
 * 1. Builds package-scoped ACTION_SEND_MULTIPLE intent with protocol extras
 * 2. Launches Vault and waits for per-item result envelope
 * 3. On VERIFIED/DUPLICATE_REUSED, reports verified URIs back to caller for source deletion
 */
class FarGalleryTransferUseCase(
    private val ctx: Context,
    private val activity: ComponentActivity,
    private val gateway: SimServiceGateway,
    private val scope: CoroutineScope,
    private val onHideResult: (verifiedUris: List<Uri>, failedCount: Int) -> Unit
) {

    private val vaultPackage = FarGalleryIntegrationContract.VAULT_PACKAGE

    /** Pending URIs awaiting Vault result, keyed by transferId. */
    private var pendingUrisByTransfer = mutableMapOf<String, List<Uri>>()

    /** Launcher for Vault import; returns per-item result envelope. */
    private val vaultResultLauncher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            val transferId = data.getStringExtra(FarGalleryIntegrationContract.RESULT_TRANSFER_ID) ?: ""
            val protocolVersion = data.getIntExtra(FarGalleryIntegrationContract.RESULT_PROTOCOL_VERSION, 0)
            val itemResults = data.getParcelableArrayListExtra<Parcelable>(
                FarGalleryIntegrationContract.RESULT_ITEM_RESULTS
            ) ?: emptyList()
            val pendingUris = pendingUrisByTransfer.remove(transferId) ?: emptyList()

            scope.launch {
                handleVaultResult(transferId, protocolVersion, itemResults, pendingUris)
            }
        }

    fun hideUris(uriStrings: List<String>) {
        val uris = uriStrings.mapNotNull { Uri.parse(it) }
        if (uris.isEmpty()) return

        scope.launch {
            val status = gateway.inspectStatus()
            if (status.state != SimServiceConnectionState.Ready) {
                onHideResult(emptyList(), uris.size)
                return@launch
            }

            val transferId = java.util.UUID.randomUUID().toString()
            pendingUrisByTransfer[transferId] = uris

            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                setPackage(vaultPackage)
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris.map { it as Parcelable }.toMutableList())
                putExtra(FarGalleryIntegrationContract.EXTRA_PROTOCOL_VERSION, FarGalleryIntegrationContract.PROTOCOL_VERSION)
                putExtra(FarGalleryIntegrationContract.EXTRA_TRANSFER_ID, transferId)
                putExtra(FarGalleryIntegrationContract.EXTRA_SOURCE_APP, FarGalleryIntegrationContract.SOURCE_APP_VALUE)
                putExtra(FarGalleryIntegrationContract.EXTRA_DESTINATION_FOLDER, FarGalleryIntegrationContract.DESTINATION_FOLDER_VALUE)
                putExtra(FarGalleryIntegrationContract.EXTRA_IMPORT_MODE, FarGalleryIntegrationContract.IMPORT_MODE_VALUE)
                putExtra(FarGalleryIntegrationContract.EXTRA_SOURCE_ACTION, FarGalleryIntegrationContract.SOURCE_ACTION_VALUE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }

            vaultResultLauncher.launch(intent)
        }
    }

    private suspend fun handleVaultResult(
        transferId: String,
        protocolVersion: Int,
        itemResults: List<Parcelable>,
        pendingUris: List<Uri>
    ) {
        if (protocolVersion != FarGalleryIntegrationContract.PROTOCOL_VERSION) {
            onHideResult(emptyList(), pendingUris.size)
            return@launch
        }

        var verifiedCount = 0
        var failedCount = 0

        itemResults.forEach { parcelable ->
            val bundle = parcelable as? android.os.Bundle ?: return@forEach
            val status = bundle.getString(FarGalleryIntegrationContract.RESULT_ITEM_STATUS) ?: ""
            when (status) {
                FarGalleryIntegrationContract.STATUS_VERIFIED,
                FarGalleryIntegrationContract.STATUS_DUPLICATE_REUSED -> verifiedCount++
                else -> failedCount++
            }
        }

        val verifiedUris = pendingUris.take(verifiedCount)
        onHideResult(verifiedUris, failedCount + (pendingUris.size - verifiedCount))
    }
}
