package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CardinalityUnknownReason
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexLimitExceededException
import org.slf4j.LoggerFactory

/**
 * Selects deterministic matching values across disjoint length slices for [PatternValueGenerator].
 *
 * For small offsets (`0 <= remaining < MAX_UNKNOWN_SLICE_SCAN`), attempts direct `generateAt`
 * before falling back to `cardinality()` so large exact/unambiguous slices avoid unnecessary
 * `BigInteger` cardinality computation.
 */
internal object ValidSliceSelector {
    internal const val MAX_UNKNOWN_SLICE_SCAN: Long = 4_096L

    private val log = LoggerFactory.getLogger(PatternValueGenerator::class.java)

    internal interface SliceOps<T> {
        fun generateAt(slice: T, index: Long): String
        fun cardinality(slice: T): Cardinality
        fun values(slice: T): Sequence<String>
    }

    private object DeregexSliceOps : SliceOps<Deregex> {
        override fun generateAt(slice: Deregex, index: Long): String = slice.generateAt(index)
        override fun cardinality(slice: Deregex): Cardinality = slice.cardinality()
        override fun values(slice: Deregex): Sequence<String> = slice.values()
    }

    fun selectAcrossSlices(
        pattern: String,
        slices: List<Deregex>,
        variationIndex: Long,
    ): String? = selectAcrossSlices(pattern, slices, variationIndex, DeregexSliceOps)

    @Suppress("ReturnCount")
    internal fun <T> selectAcrossSlices(
        pattern: String,
        slices: List<T>,
        variationIndex: Long,
        ops: SliceOps<T>,
    ): String? {
        var remaining = variationIndex
        var totalExactCount = 0L
        val exactSliceCounts = LongArray(slices.size)
        val unknownSlices = BooleanArray(slices.size)

        for (i in slices.indices) {
            val step = if (remaining < MAX_UNKNOWN_SLICE_SCAN) {
                selectDirectOrFallback(slices[i], remaining, ops)
            } else {
                selectByCardinality(pattern, slices[i], variationIndex, remaining, ops)
            }
            when (step) {
                is SliceStep.Found -> return step.value
                is SliceStep.Unresolvable -> return null
                is SliceStep.Exhausted -> {
                    exactSliceCounts[i] = step.count
                    unknownSlices[i] = step.isUnknown
                    remaining -= step.count
                    totalExactCount += step.count
                }
            }
        }

        if (totalExactCount <= 0L) {
            return null
        }
        return selectWrappedIndex(slices, exactSliceCounts, unknownSlices, variationIndex % totalExactCount, ops)
    }

    private fun <T> selectDirectOrFallback(
        slice: T,
        remaining: Long,
        ops: SliceOps<T>,
    ): SliceStep {
        val failure: RuntimeException = try {
            return SliceStep.Found(ops.generateAt(slice, remaining))
        } catch (exhausted: IndexOutOfBoundsException) {
            exhausted
        } catch (limitExceeded: RegexLimitExceededException) {
            limitExceeded
        }
        return when (val cardinality = ops.cardinality(slice)) {
            is Cardinality.ExceedsLimit -> throw failure
            is Cardinality.Exact -> {
                val exactLong = cardinality.exactLongOrNull()
                if (exactLong != null && remaining >= exactLong) {
                    SliceStep.Exhausted(count = exactLong, isUnknown = false)
                } else {
                    throw failure
                }
            }
            is Cardinality.Unknown -> {
                val scan = scanUnknownSlice(slice, remaining, ops)
                if (scan.foundValue != null) {
                    SliceStep.Found(scan.foundValue)
                } else {
                    SliceStep.Exhausted(count = scan.seenCount, isUnknown = true)
                }
            }
        }
    }

    private fun <T> selectByCardinality(
        pattern: String,
        slice: T,
        variationIndex: Long,
        remaining: Long,
        ops: SliceOps<T>,
    ): SliceStep = when (val cardinality = ops.cardinality(slice)) {
        is Cardinality.ExceedsLimit -> SliceStep.Found(ops.generateAt(slice, remaining))
        is Cardinality.Exact -> {
            val exactLong = cardinality.exactLongOrNull()
            if (exactLong == null || remaining < exactLong) {
                SliceStep.Found(ops.generateAt(slice, remaining))
            } else {
                SliceStep.Exhausted(count = exactLong, isUnknown = false)
            }
        }
        is Cardinality.Unknown -> when (cardinality.reason) {
            // Only the count is too expensive: generateAt finds the value without going through the ones before it
            CardinalityUnknownReason.WORK_LIMIT_EXCEEDED -> SliceStep.Found(ops.generateAt(slice, remaining))
            CardinalityUnknownReason.STATE_LIMIT_EXCEEDED -> {
                log.warn(
                    "Variation index {} exceeds unknown-cardinality scan limit {} for pattern '{}'",
                    variationIndex,
                    MAX_UNKNOWN_SLICE_SCAN,
                    pattern,
                )
                SliceStep.Unresolvable
            }
        }
    }

    private fun <T> selectWrappedIndex(
        slices: List<T>,
        sliceCounts: LongArray,
        unknownSlices: BooleanArray,
        wrappedIndex: Long,
        ops: SliceOps<T>,
    ): String? {
        var offset = wrappedIndex
        for (i in slices.indices) {
            val count = sliceCounts[i]
            if (offset < count) {
                return if (unknownSlices[i]) {
                    scanUnknownSlice(slices[i], offset, ops).foundValue
                } else {
                    ops.generateAt(slices[i], offset)
                }
            }
            offset -= count
        }
        return null
    }

    private fun <T> scanUnknownSlice(
        slice: T,
        targetOffset: Long,
        ops: SliceOps<T>,
    ): UnknownScanResult {
        val iterator = ops.values(slice).iterator()
        var seen = 0L
        while (iterator.hasNext()) {
            val value = iterator.next()
            if (seen == targetOffset) {
                return UnknownScanResult(foundValue = value, seenCount = seen + 1L)
            }
            seen++
        }
        return UnknownScanResult(foundValue = null, seenCount = seen)
    }

    private sealed interface SliceStep {
        data class Found(val value: String) : SliceStep
        data class Exhausted(val count: Long, val isUnknown: Boolean) : SliceStep
        data object Unresolvable : SliceStep
    }

    private data class UnknownScanResult(
        val foundValue: String?,
        val seenCount: Long,
    )
}
