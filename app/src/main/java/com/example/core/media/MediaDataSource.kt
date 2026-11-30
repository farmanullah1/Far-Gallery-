package com.example.core.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore

/**
 * Abstraction over MediaStore queries so repositories, chunked iterators, and scale/fault tests
 * share one query contract without duplicating selection logic.
 */
interface MediaDataSource {
    suspend fun query(
        filter: MediaFilter,
        sort: SortKey,
        descending: Boolean,
        offset: Int,
        limit: Int,
    ): List<MediaRow>

    suspend fun computeStats(filter: MediaFilter, chunkSize: Int = 1000): MediaLibraryStats

    suspend fun exists(uri: Uri): Boolean

    fun mediaStoreVersion(): Long = 0L
}

class ContentResolverMediaDataSource(
    private val resolver: ContentResolver,
    private val filesUri: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
    private val versionProvider: () -> Long = { 0L },
) : MediaDataSource {
    override suspend fun query(
        filter: MediaFilter,
        sort: SortKey,
        descending: Boolean,
        offset: Int,
        limit: Int,
    ): List<MediaRow> = queryMediaStore(
        resolver = resolver,
        base = filesUri,
        filter = filter,
        sort = sort,
        desc = descending,
        offset = offset,
        limit = limit,
    )

    override suspend fun computeStats(filter: MediaFilter, chunkSize: Int): MediaLibraryStats =
        computeMediaStats(
            resolver = resolver,
            base = filesUri,
            filter = filter,
            chunkSize = chunkSize.coerceIn(ChunkedMediaIterator.MIN_CHUNK_SIZE, ChunkedMediaIterator.MAX_CHUNK_SIZE),
        )

    override suspend fun exists(uri: Uri): Boolean =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() } ?: false

    override fun mediaStoreVersion(): Long = runCatching { versionProvider() }.getOrDefault(0L)
}
