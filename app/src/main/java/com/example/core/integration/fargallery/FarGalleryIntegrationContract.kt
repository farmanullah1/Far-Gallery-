package com.example.core.integration.fargallery

/**
 * Shared Far-Gallery <-> Vault-Secure-App integration protocol contract (version 1).
 *
 * Both repositories must declare identical values. This file lives in Far-Gallery
 * (sender side). Vault-Secure-App maintains a mirror copy with the same values.
 *
 * Contract rules:
 * - Protocol version 1. Unknown major versions fail closed.
 * - Destination folder is exactly "Far-Gallery" (hyphen).
 * - All intent values/extras treated as untrusted; validated on receipt.
 * - content:// URIs only; never file://.
 */
object FarGalleryIntegrationContract {

    const val PROTOCOL_VERSION: Int = 1

    // Intent extra keys (sent by Far-Gallery, read by Vault)
    const val EXTRA_PROTOCOL_VERSION = "com.aistudio.fargallery.extra.PROTOCOL_VERSION"
    const val EXTRA_TRANSFER_ID = "com.aistudio.fargallery.extra.TRANSFER_ID"
    const val EXTRA_SOURCE_APP = "com.aistudio.fargallery.extra.SOURCE_APP"
    const val EXTRA_DESTINATION_FOLDER = "com.aistudio.fargallery.extra.DESTINATION_FOLDER"
    const val EXTRA_IMPORT_MODE = "com.aistudio.fargallery.extra.IMPORT_MODE"
    const val EXTRA_SOURCE_ACTION = "com.aistudio.fargallery.extra.SOURCE_ACTION"
    const val EXTRA_ITEM_IDS = "com.aistudio.fargallery.extra.ITEM_IDS"

    // Expected extra values
    const val SOURCE_APP_VALUE = "com.aistudio.fargallery.mnpxqv"
    const val DESTINATION_FOLDER_VALUE = "Far-Gallery"
    const val IMPORT_MODE_VALUE = "MOVE_TO_VAULT"
    const val SOURCE_ACTION_VALUE = "DELETE_AFTER_VERIFIED_IMPORT"

    // Result extra keys (returned by Vault to Far-Gallery via setResult)
    const val RESULT_TRANSFER_ID = "com.aistudio.fargallery.result.TRANSFER_ID"
    const val RESULT_PROTOCOL_VERSION = "com.aistudio.fargallery.result.PROTOCOL_VERSION"
    const val RESULT_ITEM_RESULTS = "com.aistudio.fargallery.result.ITEM_RESULTS"

    // Per-item result bundle keys
    const val RESULT_ITEM_ID = "com.aistudio.fargallery.result.ITEM_ID"
    const val RESULT_ITEM_STATUS = "com.aistudio.fargallery.result.ITEM_STATUS"
    const val RESULT_ITEM_SHA256 = "com.aistudio.fargallery.result.SHA256"
    const val RESULT_ITEM_SIZE_BYTES = "com.aistudio.fargallery.result.SIZE_BYTES"
    const val RESULT_ITEM_ERROR_CODE = "com.aistudio.fargallery.result.ERROR_CODE"

    // Item statuses
    const val STATUS_VERIFIED = "VERIFIED"
    const val STATUS_DUPLICATE_REUSED = "DUPLICATE_REUSED"
    const val STATUS_AUTH_REQUIRED = "AUTH_REQUIRED"
    const val STATUS_DECOY_BLOCKED = "DECOY_BLOCKED"
    const val STATUS_INVALID_URI = "INVALID_URI"
    const val STATUS_READ_FAILED = "READ_FAILED"
    const val STATUS_ENCRYPTION_FAILED = "ENCRYPTION_FAILED"
    const val STATUS_VERIFY_FAILED = "VERIFY_FAILED"
    const val STATUS_DATABASE_FAILED = "DATABASE_FAILED"
    const val STATUS_UNSUPPORTED = "UNSUPPORTED"
    const val STATUS_RETRY_REQUIRED = "RETRY_REQUIRED"

    const val VAULT_PACKAGE = "com.aistudio.simvault.pzxyvw"
    const val FAR_GALLERY_PACKAGE = "com.aistudio.fargallery.mnpxqv"
    const val META_PROTOCOL_VERSION = "com.aistudio.fargallery.PROTOCOL_VERSION"

    // Local Room operation journal constants (not sent on external intent)
    const val OP_TYPE_VAULT_HIDE = "Vault Hide"
    const val SOURCE_DELETE_PENDING_TRASH = "PENDING_TRASH"
    const val SOURCE_DELETE_PENDING_DELETE = "PENDING_DELETE"
    const val SOURCE_DELETE_TRASHED = "TRASHED"
    const val SOURCE_DELETE_DELETED = "DELETED"
    const val SOURCE_DELETE_DECLINED = "DECLINED_BY_USER"
    const val SOURCE_DELETE_NOT_APPLICABLE = "NOT_APPLICABLE"

    const val ERROR_PROTOCOL_MISMATCH = "PROTOCOL_MISMATCH"
    const val ERROR_TRANSFER_MISMATCH = "TRANSFER_ID_MISMATCH"
    const val ERROR_CANCELLED = "USER_CANCELLED"
    const val ERROR_LAUNCH_FAILED = "LAUNCH_FAILED"
    const val ERROR_EMPTY_RESULT = "EMPTY_RESULT"
}
