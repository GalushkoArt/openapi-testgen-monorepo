package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode

internal data class GeneratorCacheKey(
    val pattern: String,
    val matchMode: MatchMode,
    val compileCap: Int,
    val options: PatternGenerationOptions,
)

/**
 * Thread-safe weighted LRU cache for compiled [Deregex] instances.
 *
 * Enforces both an entry-count ceiling and a total retained-byte ceiling using
 * [Deregex.estimatedMemoryBytes], skipping single entries that exceed [maxSingleEntryBytes]
 * and re-accounting entry weights after lazy complement materialization.
 */
internal class BoundedGeneratorCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
    private val maxSingleEntryBytes: Long = DEFAULT_MAX_SINGLE_ENTRY_BYTES,
) {
    private data class CacheEntry(
        val generator: Deregex,
        val weightBytes: Long,
    )

    private val map = LinkedHashMap<GeneratorCacheKey, CacheEntry>(INITIAL_CAPACITY, LOAD_FACTOR, true)
    private var totalBytes: Long = 0L

    @Synchronized
    fun get(key: GeneratorCacheKey): Deregex? = map[key]?.generator

    @Synchronized
    fun putIfAbsentOrGet(key: GeneratorCacheKey, generator: Deregex): Deregex {
        map[key]?.let { existing ->
            return existing.generator
        }
        val weight = generator.estimatedMemoryBytes()
        if (weight <= 0L || weight > maxSingleEntryBytes) {
            return generator
        }
        map[key] = CacheEntry(generator, weight)
        totalBytes += weight
        evictIfNeeded()
        return generator
    }

    @Synchronized
    fun refreshWeight(key: GeneratorCacheKey, generator: Deregex) {
        val entry = map[key] ?: return
        if (entry.generator !== generator) {
            return
        }
        val newWeight = generator.estimatedMemoryBytes()
        totalBytes -= entry.weightBytes
        if (newWeight <= 0L || newWeight > maxSingleEntryBytes) {
            map.remove(key)
            return
        }
        map[key] = CacheEntry(generator, newWeight)
        totalBytes += newWeight
        evictIfNeeded()
    }

    @Synchronized
    fun entryCount(): Int = map.size

    @Synchronized
    fun currentTotalBytes(): Long = totalBytes

    private fun evictIfNeeded() {
        if (map.size <= maxEntries && totalBytes <= maxTotalBytes) {
            return
        }
        val iterator = map.entries.iterator()
        while (iterator.hasNext() && (map.size > maxEntries || totalBytes > maxTotalBytes)) {
            val eldest = iterator.next()
            totalBytes -= eldest.value.weightBytes
            iterator.remove()
        }
    }

    internal companion object {
        internal const val DEFAULT_MAX_ENTRIES: Int = 128
        internal const val DEFAULT_MAX_TOTAL_BYTES: Long = 16L * 1024L * 1024L
        internal const val DEFAULT_MAX_SINGLE_ENTRY_BYTES: Long = 4L * 1024L * 1024L

        private const val INITIAL_CAPACITY: Int = 32
        private const val LOAD_FACTOR: Float = 0.75f
    }
}
