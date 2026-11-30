package com.example.core.media

import com.example.core.database.SelectionSessionDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * ViewModel-scoped selection manager.
 * Keeps small selections (<= [spillThreshold]) in memory with immediate state updates and spills
 * automatically into Room `selection_session` when selection size exceeds [spillThreshold] (> 5,000 IDs)
 * so large selections never exhaust memory or hit Binder/nav-arg limits.
 */
class SelectionStore(
    private val dao: SelectionSessionDao,
    private val scope: CoroutineScope,
    val sessionId: String = "sel_${UUID.randomUUID()}",
    private val spillThreshold: Int = DEFAULT_SPILL_THRESHOLD,
) {
    private val mutex = Mutex()
    private val stateLock = Any()

    @Volatile
    private var roomBacked = false
    private val memorySet = LinkedHashSet<Long>()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    private val _isRoomBacked = MutableStateFlow(false)
    val isRoomBacked: StateFlow<Boolean> = _isRoomBacked.asStateFlow()

    suspend fun toggle(id: Long) {
        mutex.withLock {
            val needSpill: List<Long>? = synchronized(stateLock) {
                if (!roomBacked) {
                    if (id in memorySet) memorySet.remove(id) else memorySet.add(id)
                    if (memorySet.size > spillThreshold) {
                        val copy = memorySet.toList()
                        memorySet.clear()
                        roomBacked = true
                        _isRoomBacked.value = true
                        _count.value = copy.size
                        _selectedIds.value = copy.take(UI_PREVIEW_CAP).toSet()
                        copy
                    } else {
                        _count.value = memorySet.size
                        _selectedIds.value = memorySet.toSet()
                        null
                    }
                } else null
            }
            if (needSpill != null) {
                withContext(Dispatchers.IO) {
                    dao.replaceAllChunked(sessionId, needSpill)
                }
            } else if (roomBacked) {
                val now = System.currentTimeMillis()
                val (newCount, preview) = withContext(Dispatchers.IO) {
                    if (dao.contains(sessionId, id)) {
                        dao.removeChunked(sessionId, listOf(id))
                    } else {
                        dao.addChunked(sessionId, listOf(id), now)
                    }
                    val cnt = dao.count(sessionId)
                    val prev = if (cnt > 0) dao.pageIds(sessionId, UI_PREVIEW_CAP, 0).toSet() else emptySet()
                    cnt to prev
                }
                synchronized(stateLock) {
                    _count.value = newCount
                    _selectedIds.value = preview
                    if (newCount == 0) {
                        roomBacked = false
                        _isRoomBacked.value = false
                    }
                }
            }
        }
    }

    suspend fun setAll(ids: Collection<Long>) {
        mutex.withLock {
            val distinct = ids.distinct()
            if (distinct.size > spillThreshold) {
                synchronized(stateLock) {
                    memorySet.clear()
                    roomBacked = true
                    _isRoomBacked.value = true
                    _count.value = distinct.size
                    _selectedIds.value = distinct.take(UI_PREVIEW_CAP).toSet()
                }
                withContext(Dispatchers.IO) {
                    dao.replaceAllChunked(sessionId, distinct)
                }
            } else {
                val wasRoom = synchronized(stateLock) {
                    val prev = roomBacked
                    roomBacked = false
                    _isRoomBacked.value = false
                    memorySet.clear()
                    memorySet.addAll(distinct)
                    _count.value = memorySet.size
                    _selectedIds.value = memorySet.toSet()
                    prev
                }
                if (wasRoom) {
                    withContext(Dispatchers.IO) { dao.clearSession(sessionId) }
                }
            }
        }
    }

    suspend fun clear() {
        mutex.withLock {
            val wasRoom = synchronized(stateLock) {
                val prev = roomBacked
                memorySet.clear()
                roomBacked = false
                _isRoomBacked.value = false
                _count.value = 0
                _selectedIds.value = emptySet()
                prev
            }
            if (wasRoom) {
                withContext(Dispatchers.IO) { dao.clearSession(sessionId) }
            }
        }
    }

    suspend fun contains(id: Long): Boolean = mutex.withLock {
        val isRoom = synchronized(stateLock) {
            if (!roomBacked) return@withLock id in memorySet
            true
        }
        if (isRoom) withContext(Dispatchers.IO) { dao.contains(sessionId, id) } else false
    }

    suspend fun snapshotAll(): List<Long> = mutex.withLock {
        val memCopy = synchronized(stateLock) {
            if (!roomBacked) memorySet.toList() else null
        }
        memCopy ?: withContext(Dispatchers.IO) { dao.allIds(sessionId) }
    }

    suspend fun forEachChunk(chunkSize: Int = SQL_CHUNK_SIZE, block: suspend (List<Long>) -> Unit) {
        val safeChunk = chunkSize.coerceIn(1, SQL_CHUNK_SIZE)
        val memCopy = mutex.withLock {
            synchronized(stateLock) {
                if (!roomBacked) memorySet.toList() else null
            }
        }
        if (memCopy != null) {
            memCopy.chunked(safeChunk).forEach { block(it) }
        } else {
            var offset = 0
            while (true) {
                val page = withContext(Dispatchers.IO) { dao.pageIds(sessionId, safeChunk, offset) }
                if (page.isEmpty()) break
                block(page)
                if (page.size < safeChunk) break
                offset += page.size
            }
        }
    }

    fun toggleAsync(id: Long) {
        val handledSync = synchronized(stateLock) {
            if (!roomBacked) {
                val removing = id in memorySet
                val nextSize = if (removing) memorySet.size - 1 else memorySet.size + 1
                if (nextSize <= spillThreshold) {
                    if (removing) memorySet.remove(id) else memorySet.add(id)
                    _count.value = memorySet.size
                    _selectedIds.value = memorySet.toSet()
                    true
                } else false
            } else false
        }
        if (!handledSync) {
            scope.launch { toggle(id) }
        }
    }

    fun setAllAsync(ids: Collection<Long>) {
        val distinct = ids.distinct()
        val handledSync = synchronized(stateLock) {
            if (!roomBacked && distinct.size <= spillThreshold) {
                memorySet.clear()
                memorySet.addAll(distinct)
                _count.value = memorySet.size
                _selectedIds.value = memorySet.toSet()
                true
            } else false
        }
        if (!handledSync) {
            scope.launch { setAll(distinct) }
        }
    }

    fun clearAsync() {
        val handledSync = synchronized(stateLock) {
            if (!roomBacked) {
                memorySet.clear()
                _count.value = 0
                _selectedIds.value = emptySet()
                true
            } else false
        }
        if (!handledSync) {
            scope.launch { clear() }
        }
    }

    companion object {
        const val DEFAULT_SPILL_THRESHOLD = 5_000
        const val SQL_CHUNK_SIZE = 500
        const val UI_PREVIEW_CAP = 5_000
    }
}
