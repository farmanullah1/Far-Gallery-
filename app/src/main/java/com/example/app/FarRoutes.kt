package com.example.app

import kotlinx.serialization.Serializable

/**
 * Type-safe Compose Navigation destinations for Far Gallery.
 *
 * All parameters are serialized directly by Navigation Compose (`2.8+`) without brittle
 * string-encoded path segments. Keep existing Vault-Secure-App exclusion intact.
 */
@Serializable
data object OnboardingRoute

@Serializable
data object MainRoute

@Serializable
data class AlbumRoute(val albumId: Long)

@Serializable
data class CollectionRoute(val kind: String)

@Serializable
data class CompareRoute(val leftId: Long, val rightId: Long)

@Serializable
data object DuplicatesRoute

@Serializable
data object ExcludedFoldersRoute

@Serializable
data object ViewerRoute

@Serializable
data object CameraRoute

@Serializable
data class EditorRoute(val uri: String, val mediaId: Long = 0L)

@Serializable
data object StorageRoute

@Serializable
data object SettingsRoute

@Serializable
data object DebugFixturesRoute

@Serializable
data object ConnectionsRoute

@Serializable
data object OperationsRoute

@Serializable
data object ErrorLogRoute
