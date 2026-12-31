package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CardinalityUnknownReason
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.math.BigInteger

@Epic("Test Data Generation")
@Feature("Valid Slice Selector")
@DisplayName("ValidSliceSelector direct fast-path, fallback, rollover, and wrap-around contract")
class ValidSliceSelectorTest {

    private class FakeSlice(
        val items: List<String> = emptyList(),
        val cardinalityResult: Cardinality = Cardinality.Exact(BigInteger.valueOf(items.size.toLong())),
        val generateAtHandler: ((Long) -> String)? = null,
        val valuesHandler: (() -> Sequence<String>)? = null,
    ) {
        var generateAtCalls: Int = 0
            private set
        var cardinalityCalls: Int = 0
            private set
        var valuesCalls: Int = 0
            private set
        val generateAtIndices: MutableList<Long> = mutableListOf()

        fun generateAt(index: Long): String {
            generateAtCalls++
            generateAtIndices.add(index)
            generateAtHandler?.let { handler -> return handler(index) }
            if (index < 0L || index >= items.size.toLong()) {
                throw IndexOutOfBoundsException("Index $index out of bounds for size ${items.size}")
            }
            return items[index.toInt()]
        }

        fun cardinality(): Cardinality {
            cardinalityCalls++
            return cardinalityResult
        }

        fun values(): Sequence<String> {
            valuesCalls++
            valuesHandler?.let { handler -> return handler() }
            return items.asSequence()
        }
    }

    private object FakeSliceOps : ValidSliceSelector.SliceOps<FakeSlice> {
        override fun generateAt(slice: FakeSlice, index: Long): String = slice.generateAt(index)
        override fun cardinality(slice: FakeSlice): Cardinality = slice.cardinality()
        override fun values(slice: FakeSlice): Sequence<String> = slice.values()
    }

    @Test
    @DisplayName("should generate directly without calling cardinality() for 0 <= remaining < 4096")
    fun shouldSkipCardinalityForSmallOffsets() {
        val slice = FakeSlice(
            cardinalityResult = Cardinality.ExceedsLimit(4_097),
            generateAtHandler = { idx -> "val-$idx" },
        )

        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(slice), 0L, FakeSliceOps))
            .isEqualTo("val-0")
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(slice), 42L, FakeSliceOps))
            .isEqualTo("val-42")
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(slice), 4_095L, FakeSliceOps))
            .isEqualTo("val-4095")

        assertThat(slice.cardinalityCalls).isEqualTo(0)
        assertThat(slice.generateAtIndices).containsExactly(0L, 42L, 4_095L)
    }

    @Test
    @DisplayName("should roll over to slices[i].generateAt(0L) when slice 0 of size N is exhausted at variationIndex == N")
    fun shouldRollOverToNextSliceAtZeroRemainingWithoutCallingCardinalityOnTargetSlice() {
        val slice0 = FakeSlice(items = listOf("s0-0", "s0-1", "s0-2"))
        val slice1 = FakeSlice(
            cardinalityResult = Cardinality.ExceedsLimit(4_097),
            generateAtHandler = { idx -> "s1-$idx" },
        )

        val result = ValidSliceSelector.selectAcrossSlices("p", listOf(slice0, slice1), 3L, FakeSliceOps)

        assertThat(result).isEqualTo("s1-0")
        assertThat(slice0.generateAtIndices).containsExactly(3L)
        assertThat(slice0.cardinalityCalls).isEqualTo(1)
        assertThat(slice1.generateAtIndices).containsExactly(0L)
        assertThat(slice1.cardinalityCalls).isEqualTo(0)
    }

    private fun createLimitExceededException(): RegexLimitExceededException =
        try {
            Deregex.compile("a".repeat(20), RegexOptions.builder().maxPatternLength(10).build())
            error("Expected RegexLimitExceededException")
        } catch (expected: RegexLimitExceededException) {
            expected
        }

    @Test
    @DisplayName("should handle RegexLimitExceededException at remaining == 0 and 0 < remaining < 4096 on Unknown slices via scanUnknownSlice")
    fun shouldFallBackToScanUnknownSliceOnLimitExceeded() {
        val limitError = createLimitExceededException()
        val alwaysThrowLimit: (Long) -> String = { throw limitError }

        // Found at remaining == 0 via values()
        val unknownFoundAtZero = FakeSlice(
            items = listOf("u0", "u1"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
            generateAtHandler = alwaysThrowLimit,
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownFoundAtZero), 0L, FakeSliceOps))
            .isEqualTo("u0")
        assertThat(unknownFoundAtZero.generateAtCalls).isEqualTo(1)
        assertThat(unknownFoundAtZero.cardinalityCalls).isEqualTo(1)
        assertThat(unknownFoundAtZero.valuesCalls).isEqualTo(1)

        // Found at 0 < remaining < 4096 via values()
        val unknownFoundAtMid = FakeSlice(
            items = listOf("u0", "u1", "u2"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
            generateAtHandler = alwaysThrowLimit,
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownFoundAtMid), 2L, FakeSliceOps))
            .isEqualTo("u2")

        // Exhausted Unknown slice advances to next slice and preserves unknownSlices flag for wrap-around
        val unknownExhausted = FakeSlice(
            items = listOf("u0", "u1"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
            generateAtHandler = alwaysThrowLimit,
        )
        val exactSlice1 = FakeSlice(items = listOf("e0"))
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownExhausted, exactSlice1), 2L, FakeSliceOps))
            .isEqualTo("e0")

        // Wrap-around (index 4 % 3 == 1) selects from unknownExhausted via values(), never retrying failing generateAt
        val unknownForWrap = FakeSlice(
            items = listOf("u0", "u1"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
            generateAtHandler = alwaysThrowLimit,
        )
        val exactForWrap = FakeSlice(items = listOf("e0"))
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownForWrap, exactForWrap), 4L, FakeSliceOps))
            .isEqualTo("u1")
        assertThat(unknownForWrap.generateAtCalls).isEqualTo(1)
        assertThat(unknownForWrap.valuesCalls).isEqualTo(2)
    }

    @Test
    @DisplayName("should advance on RegexLimitExceededException when Exact cardinality proves remaining >= exactLong")
    fun shouldAdvanceWhenLimitExceededButExactCardinalityIsExhausted() {
        val limitError = createLimitExceededException()
        val slice0 = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.TWO),
            generateAtHandler = { throw limitError },
        )
        val slice1 = FakeSlice(items = listOf("s1-0", "s1-1"))

        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(slice0, slice1), 2L, FakeSliceOps))
            .isEqualTo("s1-0")
        assertThat(slice0.generateAtCalls).isEqualTo(1)
        assertThat(slice0.cardinalityCalls).isEqualTo(1)
        assertThat(slice1.generateAtIndices).containsExactly(0L)
        assertThat(slice1.cardinalityCalls).isEqualTo(0)
    }

    @Test
    @DisplayName("should propagate RegexLimitExceededException without retrying generateAt when Exact contains remaining or ExceedsLimit")
    fun shouldPropagateLimitExceededWithoutRetry() {
        val limitError = createLimitExceededException()
        val alwaysThrowLimit: (Long) -> String = { throw limitError }

        // Exact containing remaining == 0
        val exactContainingZero = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.TEN),
            generateAtHandler = alwaysThrowLimit,
        )
        assertThatThrownBy {
            ValidSliceSelector.selectAcrossSlices("p", listOf(exactContainingZero), 0L, FakeSliceOps)
        }.isSameAs(limitError)
        assertThat(exactContainingZero.generateAtCalls).isEqualTo(1)
        assertThat(exactContainingZero.cardinalityCalls).isEqualTo(1)

        // Exact exceeding Long.MAX_VALUE (exactLong == null)
        val hugeExact = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.ONE.shiftLeft(100)),
            generateAtHandler = alwaysThrowLimit,
        )
        assertThatThrownBy {
            ValidSliceSelector.selectAcrossSlices("p", listOf(hugeExact), 5L, FakeSliceOps)
        }.isSameAs(limitError)
        assertThat(hugeExact.generateAtCalls).isEqualTo(1)

        // ExceedsLimit at remaining == 0
        val exceedsAtZero = FakeSlice(
            cardinalityResult = Cardinality.ExceedsLimit(4_097),
            generateAtHandler = alwaysThrowLimit,
        )
        assertThatThrownBy {
            ValidSliceSelector.selectAcrossSlices("p", listOf(exceedsAtZero), 0L, FakeSliceOps)
        }.isSameAs(limitError)
        assertThat(exceedsAtZero.generateAtCalls).isEqualTo(1)
        assertThat(exceedsAtZero.cardinalityCalls).isEqualTo(1)
    }

    @Test
    @DisplayName("should handle IndexOutOfBoundsException on Unknown slices by counting via scanUnknownSlice and advancing")
    fun shouldHandleIndexOutOfBoundsOnUnknownSlice() {
        val unknownSlice0 = FakeSlice(
            items = listOf("u0", "u1"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
        )
        val unknownSlice1 = FakeSlice(
            items = listOf("v0"),
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
        )

        // Rollover into slice 1 at remaining == 0
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownSlice0, unknownSlice1), 2L, FakeSliceOps))
            .isEqualTo("v0")
        assertThat(unknownSlice1.cardinalityCalls).isEqualTo(0)

        // Exhaust both unknown slices and wrap around (index 5 % 3 == 2 -> "v0")
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownSlice0, unknownSlice1), 5L, FakeSliceOps))
            .isEqualTo("v0")
    }

    @Test
    @DisplayName("should use cardinality-first path for remaining >= 4096 and respect unknown scan cap")
    fun shouldUseCardinalityPathAtOrAboveScanCap() {
        // Unknown at >= 4096 returns null without calling generateAt or values()
        val unknownSlice = FakeSlice(
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED),
            generateAtHandler = { error("Must not call generateAt when remaining >= 4096 on Unknown slice") },
            valuesHandler = { error("Must not call values() when remaining >= 4096 on Unknown slice") },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(unknownSlice), 4_096L, FakeSliceOps)).isNull()
        assertThat(unknownSlice.cardinalityCalls).isEqualTo(1)
        assertThat(unknownSlice.generateAtCalls).isEqualTo(0)
        assertThat(unknownSlice.valuesCalls).isEqualTo(0)

        // Too much work to count, but generateAt reaches the index without counting
        val uncountedSlice = FakeSlice(
            cardinalityResult = Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED),
            generateAtHandler = { idx -> "uncounted-$idx" },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(uncountedSlice), 4_096L, FakeSliceOps))
            .isEqualTo("uncounted-4096")

        // ExceedsLimit at >= 4096 calls generateAt(remaining)
        val exceedsSlice = FakeSlice(
            cardinalityResult = Cardinality.ExceedsLimit(4_097),
            generateAtHandler = { idx -> "big-$idx" },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(exceedsSlice), 5_000L, FakeSliceOps))
            .isEqualTo("big-5000")
        assertThat(exceedsSlice.cardinalityCalls).isEqualTo(1)

        // Exact with exactLong == null at >= 4096 calls generateAt(remaining)
        val hugeExact = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.ONE.shiftLeft(100)),
            generateAtHandler = { idx -> "huge-$idx" },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(hugeExact), 5_000L, FakeSliceOps))
            .isEqualTo("huge-5000")

        // Exact containing remaining >= 4096 calls generateAt(remaining)
        val largeExact = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.valueOf(10_000L)),
            generateAtHandler = { idx -> "exact-$idx" },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(largeExact), 5_000L, FakeSliceOps))
            .isEqualTo("exact-5000")

        // Exact exhausted at >= 4096 rolls over into slice 1 with remaining == 0 (skips slice 1 cardinality!)
        val exhaustedExact = FakeSlice(
            cardinalityResult = Cardinality.Exact(BigInteger.valueOf(5_000L)),
            generateAtHandler = { idx -> "s0-$idx" },
        )
        val targetSlice1 = FakeSlice(
            cardinalityResult = Cardinality.ExceedsLimit(4_097),
            generateAtHandler = { idx -> "s1-$idx" },
        )
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(exhaustedExact, targetSlice1), 5_000L, FakeSliceOps))
            .isEqualTo("s1-0")
        assertThat(exhaustedExact.cardinalityCalls).isEqualTo(1)
        assertThat(targetSlice1.cardinalityCalls).isEqualTo(0)
        assertThat(targetSlice1.generateAtIndices).containsExactly(0L)
    }

    @Test
    @DisplayName("should return null when slices list is empty or total exact count is zero")
    fun shouldReturnNullWhenNoMatchingValuesExist() {
        assertThat(ValidSliceSelector.selectAcrossSlices("p", emptyList<FakeSlice>(), 0L, FakeSliceOps)).isNull()

        val emptyExact = FakeSlice(items = emptyList())
        assertThat(ValidSliceSelector.selectAcrossSlices("p", listOf(emptyExact), 0L, FakeSliceOps)).isNull()
    }
}
