package com.example.core.integration.simservice

/**
 * Typed integration state for the external SIM Service (Vault-Secure-App) companion boundary.
 * Because no concrete companion package/IPC contract is bundled with this repository, production
 * builds bind [UnavailableSimServiceGateway] and report [NotConfigured] without guessing any
 * package names, actions, URIs, permissions, or protocol keys.
 */
enum class SimServiceConnectionState {
    NotConfigured,
    CompanionNotInstalled,
    Unsupported,
    Ready,
    Connected,
    AuthRequired,
    Unavailable,
    Error,
}

enum class SimServiceCapability {
    Handshake,
    ProtectedHandoff,
    RemoteStatus,
}

data class SimServiceStatusSnapshot(
    val state: SimServiceConnectionState,
    val protocolVersion: String? = null,
    val capabilities: Set<SimServiceCapability> = emptySet(),
    val detailCode: String? = null,
)

data class SimServiceHandoffRequest(
    val itemCount: Int,
    val displayTitle: String,
    val userConfirmed: Boolean,
)

sealed interface SimServiceResult {
    data class Ok(val referenceId: String) : SimServiceResult
    data class Blocked(
        val state: SimServiceConnectionState,
        val reasonCode: String,
    ) : SimServiceResult
}

interface SimServiceGateway {
    fun inspectStatus(): SimServiceStatusSnapshot
    suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult
}

/**
 * Default adapter shipped until an exact, versioned SIM Service companion specification exists.
 * Never probes unverified packages, transmits files, or logs device/SIM identifiers.
 */
object UnavailableSimServiceGateway : SimServiceGateway {
    const val REASON_CONTRACT_UNSPECIFIED = "CONTRACT_UNSPECIFIED"

    override fun inspectStatus(): SimServiceStatusSnapshot = SimServiceStatusSnapshot(
        state = SimServiceConnectionState.NotConfigured,
        protocolVersion = null,
        capabilities = emptySet(),
        detailCode = REASON_CONTRACT_UNSPECIFIED,
    )

    override suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult {
        return SimServiceResult.Blocked(
            state = SimServiceConnectionState.NotConfigured,
            reasonCode = REASON_CONTRACT_UNSPECIFIED,
        )
    }
}
