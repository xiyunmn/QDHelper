package com.xiyunmn.qdhelper.shared.fonts

import android.graphics.Typeface
import com.xiyunmn.qdhelper.foundation.logging.RuntimeLog
import java.io.File
import java.util.LinkedHashMap

/** Small process-local LRU keyed by the file signature as well as path and style. */
object FontTypefaceCache {
    private const val MAX_ENTRIES = 24

    private data class CacheKey(
        val path: String,
        val length: Long,
        val lastModified: Long,
        val fileKey: String?,
        val style: Int?,
        val weight: Int,
        val isolationKey: String?,
    )

    private val cache = LinkedHashMap<CacheKey, Typeface>(MAX_ENTRIES, 0.75f, true)
    private var clearGeneration: Long = 0L
    private val pathGenerations = HashMap<String, Long>()
    @Suppress("unused")
    private val changeSubscription = FontLibraryChanges.addListener(::clear)

    /** Fast non-blocking memory lookup for UI frames; returns null on cache miss without disk parsing. */
    fun peek(path: String, style: Int? = null, weight: Int = 0, isolationKey: String? = null): Typeface? {
        val normalized = FontLibraryStore.normalizePath(path)
        if (normalized.isBlank()) return null
        synchronized(cache) {
            var matchedKey: CacheKey? = null
            for (key in cache.keys) {
                if (key.path == normalized && key.style == style && key.weight == weight && key.isolationKey == isolationKey) {
                    matchedKey = key
                    break
                }
            }
            // Lookup via get() after iteration finishes so LinkedHashMap updates access-order LRU.
            return matchedKey?.let { cache[it] }
        }
    }

    fun load(path: String, style: Int? = null, weight: Int = 0, isolationKey: String? = null): Typeface? {
        val normalized = FontLibraryStore.normalizePath(path)
        if (normalized.isBlank()) return null
        val startClearGen: Long
        val startPathGen: Long
        synchronized(cache) {
            startClearGen = clearGeneration
            startPathGen = pathGenerations[normalized] ?: 0L
        }
        val file = File(normalized)
        if (!FontLibraryStore.isFontFile(file.name)) return null
        val signature = FontLibraryStore.fileSignature(file) ?: return null
        if (signature.length !in 1L..FontLibraryStore.MAX_FONT_BYTES) return null
        val key = CacheKey(signature.path, signature.length, signature.lastModified, signature.fileKey, style, weight, isolationKey)

        synchronized(cache) {
            // A replacement at the same path must not leave old Typeface instances in the map.
            val stale = cache.keys.iterator()
            while (stale.hasNext()) {
                val old = stale.next()
                if (old.path == key.path &&
                    (old.length != key.length || old.lastModified != key.lastModified || old.fileKey != key.fileKey)
                ) {
                    stale.remove()
                }
            }
            cache[key]?.let { return it }
        }

        // Perform native Typeface parsing outside the cache lock so concurrent loads do not block readers.
        val resolved = runCatching {
            // A file-backed Builder avoids the asset/style caches sharing a native role with a UI preview.
            val base = if (isolationKey == null) Typeface.createFromFile(file)
                else Typeface.Builder(file).build() ?: return null
            val styled = style?.let { Typeface.create(base, it) } ?: base
            if (weight == 0) styled else Typeface.create(styled, weight.coerceIn(100, 900), styled.isItalic)
        }.getOrElse { throwable ->
            RuntimeLog.w("Font typeface load failed: ${throwable.javaClass.name}")
            null
        } ?: return null

        val invalidated = synchronized(cache) {
            val staleGeneration = clearGeneration != startClearGen || (pathGenerations[key.path] ?: 0L) != startPathGen
            if (staleGeneration) {
                true
            } else {
                cache[key]?.let { return it }
                cache[key] = resolved
                while (cache.size > MAX_ENTRIES) {
                    val iterator = cache.entries.iterator()
                    if (iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
                false
            }
        }
        if (invalidated) {
            // Do not repopulate the cache after an invalidation; only return the face if the file is still unchanged.
            return if (FontLibraryStore.fileSignature(file) == signature) resolved else null
        }
        return resolved
    }

    fun invalidatePath(path: String) {
        val normalized = FontLibraryStore.normalizePath(path)
        if (normalized.isBlank()) return
        synchronized(cache) {
            pathGenerations[normalized] = (pathGenerations[normalized] ?: 0L) + 1L
            val entries = cache.keys.iterator()
            while (entries.hasNext()) {
                if (entries.next().path == normalized) entries.remove()
            }
        }
    }

    fun clear() {
        synchronized(cache) {
            cache.clear()
            clearGeneration += 1L
            pathGenerations.clear()
        }
        FontLibraryStore.clearProbeCache()
    }
}
