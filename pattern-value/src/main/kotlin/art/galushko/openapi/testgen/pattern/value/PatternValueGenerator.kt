package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexGenerationException
import art.galushko.deregex.RegexOptions
import org.slf4j.LoggerFactory

/**
 * Generates deterministic string values based on ECMA-262 regular expression patterns.
 *
 * Uses the `deregex` library to produce strings that either match or do not
 * match a given OpenAPI / JSON Schema regular expression pattern.
 *
 * ## Usage
 *
 * ```kotlin
 * // Use default options
 * val generator = PatternValueGenerator()
 * val value = generator.generateValidValue("^[A-Z]{3}$", null, null, 0)
 *
 * // Custom options
 * val customGenerator = PatternValueGenerator(PatternGenerationOptions(defaultMinLength = 10))
 * ```
 *
 * ## Options
 *
 * Generation behavior is controlled by [PatternGenerationOptions] passed to the constructor:
 * - [PatternGenerationOptions.defaultMinLength]: preferred minimum length when not specified by the schema
 * - [PatternGenerationOptions.spaceChars]: characters that match `\s` (and affect `\S`)
 * - [PatternGenerationOptions.anyPrintableChars]: characters that match `.` (any printable)
 *
 * ## Limitations
 *
 * Certain regex constructs cannot be compiled into bounded finite automata:
 * - **Backreferences**: patterns referencing earlier capture groups (e.g., `\1`, `\k<name>`)
 * - **Unpinned or nested multi-character lookarounds**: mid-pattern lookaheads/lookbehinds
 * - **Universal patterns**: patterns that accept every HTTP-transport-safe string (e.g., `.*`)
 *   cannot produce a safe non-matching value
 * - **Patterns exceeding internal state, work, or length limits**
 *
 * When generation cannot proceed, the generator logs a warning and returns `null`.
 *
 * Determinism:
 * - Valid generation enumerates matching values in deterministic strict shortlex order across
 *   disjoint length slices indexed by `variationIndex`.
 * - Invalid generation produces deterministic, HTTP-transport-safe non-matching witnesses.
 *
 * @property options configuration options for pattern generation
 * @see PatternGenerationOptions
 */
public class PatternValueGenerator(
    private val options: PatternGenerationOptions = PatternGenerationOptions(),
) {
    internal val cache: BoundedGeneratorCache = BoundedGeneratorCache()

    /**
     * Generates a string that matches the given pattern, respecting length constraints.
     *
     * Uses [PatternGenerationOptions.spaceChars] for `\s` matching and
     * [PatternGenerationOptions.anyPrintableChars] for `.` matching.
     *
     * @param pattern ECMA-262 regular expression pattern
     * @param minLength minimum length constraint from schema (nullable)
     * @param maxLength maximum length constraint from schema (nullable)
     * @param variationIndex zero-based deterministic variation index
     * @return a string matching the pattern within length constraints, or `null` if generation fails
     */
    @Suppress("ReturnCount")
    public fun generateValidValue(
        pattern: String,
        minLength: Int?,
        maxLength: Int?,
        variationIndex: Int,
    ): String? {
        if (!validateLengthArgs(pattern, minLength, maxLength) || !validateVariationIndex(pattern, variationIndex)) {
            return null
        }

        return try {
            val baseView = resolveValidBaseView(pattern, minLength, maxLength) ?: return null
            val slices = buildValidLengthSlices(baseView, minLength)
            if (slices.isEmpty()) {
                return null
            }
            ValidSliceSelector.selectAcrossSlices(pattern, slices, variationIndex.toLong())
        } catch (e: RegexGenerationException) {
            log.warn("Failed to generate valid value for pattern '{}': {}", pattern, e.message)
            null
        } catch (e: IllegalArgumentException) {
            log.warn("Failed to generate valid value for pattern '{}': {}", pattern, e.message)
            null
        } catch (e: IndexOutOfBoundsException) {
            log.warn("Failed to generate valid value for pattern '{}': {}", pattern, e.message)
            null
        }
    }

    /**
     * Generates a deterministic, HTTP-transport-safe string that does NOT match the given pattern.
     *
     * Uses [PatternGenerationOptions.spaceChars] for `\s` matching and
     * [PatternGenerationOptions.anyPrintableChars] for `.` matching.
     *
     * @param pattern ECMA-262 regular expression pattern
     * @param minLength minimum length constraint from schema (nullable)
     * @param maxLength maximum length constraint from schema (nullable)
     * @return a non-matching string, or `null` if no HTTP-transport-safe non-matching string exists
     */
    @Suppress("ReturnCount")
    public fun generateInvalidValue(
        pattern: String,
        minLength: Int?,
        maxLength: Int?,
    ): String? {
        if (!validateLengthArgs(pattern, minLength, maxLength)) {
            return null
        }

        return try {
            val compileCap = computeCompileCap(minLength, maxLength)
            val cacheKey = GeneratorCacheKey(pattern, MatchMode.SUBSTRING, compileCap, options)
            val compiled = getOrCompile(cacheKey)
            val lo = minLength ?: 0
            val hi = maxLength?.coerceAtMost(compileCap) ?: compileCap
            val view = compiled.withLength(minLength, hi)
            try {
                selectSafeInvalidWitness(pattern, compiled, view, lo, hi, compileCap)
            } finally {
                cache.refreshWeight(cacheKey, compiled)
            }
        } catch (e: RegexGenerationException) {
            log.warn("Failed to generate invalid value for pattern '{}': {}", pattern, e.message)
            null
        } catch (e: IllegalArgumentException) {
            log.warn("Failed to generate invalid value for pattern '{}': {}", pattern, e.message)
            null
        } catch (e: IndexOutOfBoundsException) {
            log.warn("Failed to generate invalid value for pattern '{}': {}", pattern, e.message)
            null
        }
    }

    /**
     * Prefers values that the pattern matches in full. OpenAPI patterns are not implicitly anchored, so a pattern whose own
     * match cannot satisfy the length constraints (`^https?://` with `minLength: 10`) falls back to a padded match.
     */
    private fun resolveValidBaseView(pattern: String, minLength: Int?, maxLength: Int?): Deregex? =
        resolveValidBaseView(pattern, minLength, maxLength, MatchMode.FULL)
            ?: resolveValidBaseView(pattern, minLength, maxLength, MatchMode.SUBSTRING)

    private fun resolveValidBaseView(pattern: String, minLength: Int?, maxLength: Int?, matchMode: MatchMode): Deregex? {
        val initialCap = computeCompileCap(minLength, maxLength)
        val initialCompiled = getOrCompile(GeneratorCacheKey(pattern, matchMode, initialCap, options))
        val initialMax = maxLength?.coerceAtMost(initialCap)
        val initialView = initialCompiled.withLength(minLength, initialMax)
        if (initialView.minLength != null) {
            return initialView
        }
        val canWiden = initialCap < MAX_ADAPTER_OUTPUT_LENGTH && (maxLength == null || maxLength > initialCap)
        if (!canWiden) {
            return null
        }
        val widenedCompiled = getOrCompile(GeneratorCacheKey(pattern, matchMode, MAX_ADAPTER_OUTPUT_LENGTH, options))
        val widenedMax = maxLength?.coerceAtMost(MAX_ADAPTER_OUTPUT_LENGTH)
        val widenedView = widenedCompiled.withLength(minLength, widenedMax)
        return widenedView.takeIf { it.minLength != null }
    }

    private fun buildValidLengthSlices(baseView: Deregex, schemaMinLength: Int?): List<Deregex> {
        val lo = baseView.minLength ?: return emptyList()
        val hi = baseView.maxLength ?: return emptyList()
        if (schemaMinLength != null) {
            return listOf(baseView)
        }

        val preferredMin = minOf(options.defaultMinLength, hi).coerceAtLeast(lo)
        val slices = ArrayList<Deregex>(MAX_SLICES)
        addIfNonEmpty(slices, baseView.withLength(preferredMin, hi))

        val shorterMin = maxOf(1, lo)
        if (preferredMin > shorterMin) {
            addIfNonEmpty(slices, baseView.withLength(shorterMin, preferredMin - 1))
        }
        if (lo == 0 && preferredMin > 0) {
            addIfNonEmpty(slices, baseView.withLength(0, 0))
        }
        return slices
    }

    /**
     * Prefers a value that every parameter location carries unchanged, then a value that is safe outside of cookies and
     * path templates, then any value that HTTP can carry.
     */
    @Suppress("LongParameterList", "ReturnCount")
    private fun selectSafeInvalidWitness(
        pattern: String,
        compiled: Deregex,
        view: Deregex,
        lo: Int,
        hi: Int,
        compileCap: Int,
    ): String? {
        val primary = view.generateNonMatchingOrNull()
        if (primary == null) {
            log.warn("Unable to generate non-matching string for pattern '{}' - pattern may match all strings", pattern)
            return null
        }
        if (HttpTransportSafety.isSafeInEveryLocation(primary)) return primary
        val probed = listOf(primary) + probeOtherLengths(pattern, compiled, view, lo, hi)
        val safeWitness = probed.firstOrNull(HttpTransportSafety::isSafeInEveryLocation)
            ?: synthesizeWitness(HttpTransportSafety.buildLocationSafeWitnessPattern(pattern), lo, hi, compileCap)
                ?.takeIf(HttpTransportSafety::isSafeInEveryLocation)
            ?: probed.firstOrNull(HttpTransportSafety::isUniversallyHttpSafe)
            ?: synthesizeWitness(HttpTransportSafety.buildSafeWitnessPattern(pattern), lo, hi, compileCap)
                ?.takeIf(HttpTransportSafety::isUniversallyHttpSafe)
            ?: probed.firstOrNull { it.isNotEmpty() && HttpTransportSafety.isHttpTransportSafe(it) }
        if (safeWitness != null) {
            return safeWitness
        }
        if (lo == 0 && compiled.withLength(0, 0).generateNonMatchingOrNull() != null) {
            return ""
        }

        log.warn("Unable to generate HTTP-transport-safe non-matching string for pattern '{}'", pattern)
        return null
    }

    /**
     * Non-matching values of other lengths, up to the first one that is safe in every location. Ends at the first range
     * that exceeds a work limit, so the values found before stay usable.
     */
    private fun probeOtherLengths(pattern: String, compiled: Deregex, view: Deregex, lo: Int, hi: Int): List<String> {
        val probed = ArrayList<String>()
        try {
            for (lengths in HttpTransportSafety.lengthsToProbe(view, lo, hi)) {
                compiled.withLength(lengths.first, lengths.last).generateNonMatchingOrNull()?.let(probed::add)
                if (probed.lastOrNull()?.let(HttpTransportSafety::isSafeInEveryLocation) == true) break
            }
        } catch (expected: RegexGenerationException) {
            log.debug("Stopped looking for a safer non-matching string for pattern '{}': {}", pattern, expected.message)
        }
        return probed
    }

    private fun synthesizeWitness(safePattern: String?, lo: Int, hi: Int, compileCap: Int): String? {
        if (safePattern == null || hi < 1) {
            return null
        }
        return try {
            getOrCompile(GeneratorCacheKey(safePattern, MatchMode.FULL, compileCap, options))
                .withLength(maxOf(1, lo), hi)
                .generateOrNull()
        } catch (expected: RegexGenerationException) {
            log.debug("Constrained safe-witness synthesis skipped for pattern '{}': {}", safePattern, expected.message)
            null
        }
    }

    private fun getOrCompile(key: GeneratorCacheKey): Deregex {
        cache.get(key)?.let { return it }
        val regexOptions = RegexOptions.ecma262Builder()
            .dialect(RegexDialect.ECMA_262)
            .matchMode(key.matchMode)
            .charUniverse(options.anyPrintableChars?.let(CharUniverse::ofChars) ?: CharUniverse.LATIN_1_PRINTABLE)
            .customSpaceChars(options.spaceChars)
            .maxOutputLength(key.compileCap)
            .build()
        val compiled = Deregex.compile(key.pattern, regexOptions)
        return cache.putIfAbsentOrGet(key, compiled)
    }

    private fun computeCompileCap(minLength: Int?, maxLength: Int?): Int {
        val requestedCeiling = maxOf(minLength ?: 0, maxLength ?: 0)
        return maxOf(RegexOptions.DEFAULT_MAX_OUTPUT_LENGTH, requestedCeiling)
            .coerceAtMost(MAX_ADAPTER_OUTPUT_LENGTH)
    }

    @Suppress("ReturnCount")
    private fun validateLengthArgs(pattern: String, minLength: Int?, maxLength: Int?): Boolean {
        if (minLength != null && minLength < 0) {
            log.warn("Invalid minLength {} for pattern '{}'", minLength, pattern)
            return false
        }
        if (maxLength != null && maxLength < 0) {
            log.warn("Invalid maxLength {} for pattern '{}'", maxLength, pattern)
            return false
        }
        if (minLength != null && maxLength != null && minLength > maxLength) {
            log.warn(
                "Infeasible length constraints for pattern '{}': minLength={} > maxLength={}",
                pattern,
                minLength,
                maxLength,
            )
            return false
        }
        if (minLength != null && minLength > MAX_ADAPTER_OUTPUT_LENGTH) {
            log.warn(
                "minLength {} exceeds maximum supported output length {} for pattern '{}'",
                minLength,
                MAX_ADAPTER_OUTPUT_LENGTH,
                pattern,
            )
            return false
        }
        return true
    }

    private fun validateVariationIndex(pattern: String, variationIndex: Int): Boolean {
        if (variationIndex < 0) {
            log.warn("Invalid variationIndex {} for pattern '{}'", variationIndex, pattern)
            return false
        }
        return true
    }

    private fun addIfNonEmpty(target: MutableList<Deregex>, view: Deregex) {
        if (view.minLength != null) {
            target.add(view)
        }
    }

    private companion object {
        private const val MAX_ADAPTER_OUTPUT_LENGTH: Int = 65_536
        private const val MAX_SLICES: Int = 3

        private val log = LoggerFactory.getLogger(PatternValueGenerator::class.java)
    }
}
