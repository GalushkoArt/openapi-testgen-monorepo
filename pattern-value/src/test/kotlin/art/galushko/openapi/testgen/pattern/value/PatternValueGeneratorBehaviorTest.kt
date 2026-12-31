package art.galushko.openapi.testgen.pattern.value

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGenerator
import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorOptions
import art.galushko.openapi.testgen.example.providers.PlainStringValueProvider
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Epic("Test Data Generation")
@Feature("Pattern Value Generator Integration & Safety")
class PatternValueGeneratorBehaviorTest {

    @Nested
    @DisplayName("F1: MatchMode-separated weighted LRU cache & concurrency")
    inner class CacheAndConcurrencyTests {

        @Test
        @DisplayName("should separate FULL and SUBSTRING cache entries regardless of call order")
        fun shouldSeparateMatchModesInBothOrders() {
            val validFirst = PatternValueGenerator()
            assertThat(validFirst.generateValidValue("a*", null, null, 0)).isEqualTo("aaa")
            assertThat(validFirst.generateInvalidValue("a*", null, null)).isNull()
            assertThat(validFirst.generateValidValue("^[a-z]+$", null, null, 0)).isEqualTo("aaa")
            assertThat(validFirst.generateInvalidValue("^[a-z]+$", null, null)).isEqualTo("A")
            assertThat(validFirst.generateValidValue("a", 3, null, 0)).isEqualTo("aaa")
            assertThat(validFirst.generateInvalidValue("a", null, null)).isEqualTo("b")

            val invalidFirst = PatternValueGenerator()
            assertThat(invalidFirst.generateInvalidValue("a*", null, null)).isNull()
            assertThat(invalidFirst.generateValidValue("a*", null, null, 0)).isEqualTo("aaa")
            assertThat(invalidFirst.generateInvalidValue("^[a-z]+$", null, null)).isEqualTo("A")
            assertThat(invalidFirst.generateValidValue("^[a-z]+$", null, null, 0)).isEqualTo("aaa")
            assertThat(invalidFirst.generateInvalidValue("a", null, null)).isEqualTo("b")
            assertThat(invalidFirst.generateValidValue("a", 3, null, 0)).isEqualTo("aaa")
        }

        @ParameterizedTest(name = "{0} minLength={1} maxLength={2}")
        @CsvSource(
            "^https?://, 10, , https://aa",
            "^arn:aws:gamesparks:, 20, 21, arn:aws:gamesparks:a",
            "abc, 5, , aaabc",
            "bar$, 6, 6, aaabar",
            "a(?=b), , , aab",
        )
        @DisplayName("should pad an unanchored pattern whose own match cannot satisfy the length constraints")
        fun shouldPadUnanchoredPattern(pattern: String, minLength: Int?, maxLength: Int?, expected: String) {
            val value = PatternValueGenerator().generateValidValue(pattern, minLength, maxLength, 0)

            assertThat(value).isEqualTo(expected)
            assertThat(Regex(pattern).containsMatchIn(expected)).isTrue()
        }

        @Test
        @DisplayName("should still return null when an anchored pattern cannot satisfy the length constraints")
        fun shouldReturnNullForInfeasibleAnchoredPattern() {
            assertThat(PatternValueGenerator().generateValidValue("^[a-z]{3}$", 5, null, 0)).isNull()
        }

        @Test
        @DisplayName("should handle concurrent valid and invalid calls deterministically")
        fun shouldHandleConcurrentCallsDeterministically() {
            val shared = PatternValueGenerator()
            val executor = Executors.newFixedThreadPool(8)
            try {
                val tasks = (0 until 64).map { idx ->
                    Callable {
                        val validUuid = shared.generateValidValue("^[A-Z]{2}-[0-9]{3}$", null, null, idx % 5)
                        val invalidWord = shared.generateInvalidValue("^[a-z0-9_]+$", null, null)
                        val invalidNoSpace = shared.generateInvalidValue("^\\S+$", null, null)
                        Triple(validUuid, invalidWord, invalidNoSpace)
                    }
                }
                val results = executor.invokeAll(tasks).map { it.get() }
                results.forEachIndexed { idx, (valid, invalidWord, invalidNoSpace) ->
                    assertThat(valid).isEqualTo("AA-00${idx % 5}")
                    assertThat(invalidWord).isEqualTo("A")
                    assertThat(invalidNoSpace).isEqualTo("a a")
                }
            } finally {
                executor.shutdownNow()
            }
        }

        @Test
        @DisplayName("should enforce weighted byte eviction, single-entry cap, and complement weight refresh")
        fun shouldEnforceWeightedCacheBoundsAndRefresh() {
            val compiledA = Deregex.compile("^[a-z]{3}$")
            val compiledB = Deregex.compile("^[0-9]{4}$")
            val compiledC = Deregex.compile("^[A-Z]{5}$")
            val weightA = compiledA.estimatedMemoryBytes()
            val weightB = compiledB.estimatedMemoryBytes()
            assertThat(weightA).isGreaterThan(0L)
            assertThat(weightB).isGreaterThan(0L)

            val options = PatternGenerationOptions()
            val keyA = GeneratorCacheKey("^[a-z]{3}$", MatchMode.FULL, 10_000, options)
            val keyB = GeneratorCacheKey("^[0-9]{4}$", MatchMode.FULL, 10_000, options)
            val keyC = GeneratorCacheKey("^[A-Z]{5}$", MatchMode.FULL, 10_000, options)

            // Byte-budget eviction: allow either single entry, but not both together
            val byteLimit = maxOf(weightA, weightB) + 1L
            assertThat(weightA + weightB).isGreaterThan(byteLimit)
            val byteBounded = BoundedGeneratorCache(
                maxEntries = 128,
                maxTotalBytes = byteLimit,
                maxSingleEntryBytes = maxOf(weightA, weightB) * 2L,
            )
            byteBounded.putIfAbsentOrGet(keyA, compiledA)
            assertThat(byteBounded.entryCount()).isEqualTo(1)
            byteBounded.putIfAbsentOrGet(keyB, compiledB)
            assertThat(byteBounded.currentTotalBytes()).isLessThanOrEqualTo(byteLimit)
            assertThat(byteBounded.get(keyA)).isNull()
            assertThat(byteBounded.get(keyB)).isSameAs(compiledB)

            // Single-entry ceiling skips caching oversized entry
            val tinyCap = BoundedGeneratorCache(
                maxEntries = 128,
                maxTotalBytes = 1024L * 1024L,
                maxSingleEntryBytes = weightA - 1L,
            )
            val returned = tinyCap.putIfAbsentOrGet(keyA, compiledA)
            assertThat(returned).isSameAs(compiledA)
            assertThat(tinyCap.entryCount()).isEqualTo(0)
            assertThat(tinyCap.currentTotalBytes()).isEqualTo(0L)

            // Re-account weight after lazy complement materialization
            val refreshCache = BoundedGeneratorCache()
            val subKey = GeneratorCacheKey("^[A-Z]{3}$", MatchMode.SUBSTRING, 10_000, options)
            refreshCache.putIfAbsentOrGet(subKey, compiledC)
            val beforeBytes = refreshCache.currentTotalBytes()
            assertThat(compiledC.generateNonMatchingOrNull()).isEqualTo("aaaaa")
            refreshCache.refreshWeight(subKey, compiledC)
            assertThat(refreshCache.currentTotalBytes()).isGreaterThan(beforeBytes)

            // If refreshed weight exceeds maxSingleEntryBytes, entry is evicted
            val evictOnRefresh = BoundedGeneratorCache(
                maxEntries = 128,
                maxTotalBytes = 1024L * 1024L,
                maxSingleEntryBytes = beforeBytes,
            )
            val freshGen = Deregex.compile("^[A-Z]{5}$")
            evictOnRefresh.putIfAbsentOrGet(keyC, freshGen)
            assertThat(evictOnRefresh.entryCount()).isEqualTo(1)
            assertThat(freshGen.generateNonMatchingOrNull()).isEqualTo("aaaaa")
            evictOnRefresh.refreshWeight(keyC, freshGen)
            assertThat(evictOnRefresh.entryCount()).isEqualTo(0)
            assertThat(evictOnRefresh.currentTotalBytes()).isEqualTo(0L)
        }

        @Test
        @DisplayName("should account for the materialized complement when invalid generation exceeds a work limit")
        fun shouldRefreshCacheWeightWhenInvalidGenerationFails() {
            val generator = PatternValueGenerator()
            val pattern = "^(?:[\\s\\S]{997})*$"

            // The complement compiles, then witness selection at minLength 9000 exceeds the work-step limit
            assertThat(generator.generateInvalidValue(pattern, 9_000, null)).isNull()

            val key = GeneratorCacheKey(
                pattern, MatchMode.SUBSTRING, RegexOptions.DEFAULT_MAX_OUTPUT_LENGTH, PatternGenerationOptions(),
            )
            val cached = requireNotNull(generator.cache.get(key)) { "Compiled pattern must stay cached" }
            assertThat(generator.cache.entryCount()).isEqualTo(1)
            assertThat(generator.cache.currentTotalBytes()).isEqualTo(cached.estimatedMemoryBytes())
        }
    }

    @Nested
    @DisplayName("F2: Constrained widening, clamping, slicing, unknown scan, and Unicode properties")
    inner class BoundedViewAndWideningTests {

        private val generator = PatternValueGenerator()

        @Test
        @DisplayName("should widen on constrained view emptiness without requiring braces")
        fun shouldWidenOnConstrainedViewEmptiness() {
            assertThat(generator.generateValidValue("^(?:b|a{15000})$", 2, null, 0))
                .isEqualTo("a".repeat(15_000))

            assertThat(generator.generateValidValue("^(?:b{15000})?$", 1, null, 0))
                .isEqualTo("b".repeat(15_000))

            val literal12k = "a".repeat(12_000)
            assertThat(generator.generateValidValue("^$literal12k$", null, null, 0))
                .isEqualTo(literal12k)
        }

        @Test
        @DisplayName("should reach a large variation index when counting all values takes too much work")
        fun shouldReachLargeVariationIndexWithoutCount() {
            // 1,100 values have 3 characters. Of those with 4, there are 1,200 for each first digit and 110 for each second digit
            assertThat(generator.generateValidValue("^\\d{1,19}(,\\d{1,19}){0,99}$", null, null, 5_000))
                .isEqualTo("3280")
        }

        @Test
        @DisplayName("should clamp maxLength above compileCap without throwing")
        fun shouldClampLargeMaxLengthInValidAndInvalidGeneration() {
            assertThat(generator.generateValidValue("^a{15000}$", null, 100_000, 0))
                .isEqualTo("a".repeat(15_000))

            assertThat(generator.generateInvalidValue("^[A-Z]{3}$", null, 100_000))
                .isEqualTo("aaa")
        }

        @Test
        @DisplayName("should handle empty views and invalid length/variation arguments cleanly")
        fun shouldGuardEmptyViewsAndInvalidArgs() {
            assertThat(generator.generateValidValue("a^", null, null, 0)).isNull()
            assertThat(generator.generateValidValue("^[a-z]{3}$", 5, 10, 0)).isNull()
            assertThat(generator.generateValidValue("^[a-z]+$", -1, null, 0)).isNull()
            assertThat(generator.generateValidValue("^[a-z]+$", null, -1, 0)).isNull()
            assertThat(generator.generateValidValue("^[a-z]+$", 5, 2, 0)).isNull()
            assertThat(generator.generateValidValue("^[a-z]+$", null, null, -1)).isNull()
            assertThat(generator.generateValidValue("^[a-z]+$", 70_000, null, 0)).isNull()

            assertThat(generator.generateInvalidValue("^[a-z]+$", -1, null)).isNull()
            assertThat(generator.generateInvalidValue("^[a-z]+$", null, -1)).isNull()
            assertThat(generator.generateInvalidValue("^[a-z]+$", 5, 2)).isNull()
            assertThat(generator.generateInvalidValue("^[a-z]+$", 70_000, null)).isNull()
        }

        @Test
        @DisplayName("should traverse unknown-cardinality slices up to scan limit without silent wrap")
        fun shouldTraverseUnknownSliceAndRespectScanCap() {
            val prunedPattern = "^(?:[ab]*a[ab]{20}|a[ab]*)$"
            val first = generator.generateValidValue(prunedPattern, 21, 21, 0)
            val second = generator.generateValidValue(prunedPattern, 21, 21, 1)
            val third = generator.generateValidValue(prunedPattern, 21, 21, 2)

            assertThat(first).isEqualTo("a".repeat(21))
            assertThat(second).isEqualTo("a".repeat(20) + "b")
            assertThat(third).isEqualTo("a".repeat(19) + "ba")

            // Above MAX_UNKNOWN_SLICE_SCAN (4096), returns null rather than silently wrapping
            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 5_000)).isNull()
        }

        @Test
        @DisplayName("should support Unicode property classes in valid and invalid generation")
        fun shouldSupportUnicodePropertyClasses() {
            val tagPattern = "^[\\p{L}\\p{N}_-]*$"
            val valid = generator.generateValidValue(tagPattern, null, null, 0)
            val invalid = generator.generateInvalidValue(tagPattern, null, null)

            assertThat(valid).isEqualTo("aaa")
            assertThat(invalid).isEqualTo("!")
            assertThat(Regex(tagPattern).matches(valid!!)).isTrue()
            assertThat(Regex(tagPattern).matches(invalid!!)).isFalse()
        }

        @Test
        @DisplayName("should honor SchemaExampleValueGenerator custom maxStringLength below and above 10_000")
        fun shouldHonorCustomMaxStringLengthCaps() {
            val provider = PatternValueProvider(generator)

            val highCapGen = SchemaExampleValueGenerator(
                valueProviders = listOf(provider, PlainStringValueProvider()),
                options = SchemaExampleValueGeneratorOptions(maxStringLength = 20_000),
            )
            val largeSchema = StringSchema().pattern("^a{15000}$").minLength(1)
            assertThat(highCapGen.getExampleValue("large", largeSchema, OpenAPI()))
                .isEqualTo("a".repeat(15_000))

            val defaultCapGen = SchemaExampleValueGenerator(
                valueProviders = listOf(provider, PlainStringValueProvider()),
                options = SchemaExampleValueGeneratorOptions(maxStringLength = 10_000),
            )
            assertThatThrownBy { defaultCapGen.getExampleValue("large", largeSchema, OpenAPI()) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("unrepresentable")

            val lowCapGen = SchemaExampleValueGenerator(
                valueProviders = listOf(provider, PlainStringValueProvider()),
                options = SchemaExampleValueGeneratorOptions(maxStringLength = 50),
            )
            val mediumSchema = StringSchema().pattern("^[a-z]{100}$")
            assertThatThrownBy { lowCapGen.getExampleValue("medium", mediumSchema, OpenAPI()) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("unrepresentable")
        }

        @Test
        @DisplayName("should produce distinct deterministic values for uniqueItems=true arrays")
        fun shouldProduceDistinctDeterministicValuesForUniqueItemsArrays() {
            val exampleGen = SchemaExampleValueGenerator(
                valueProviders = listOf(PatternValueProvider(generator), PlainStringValueProvider()),
            )
            val finiteArray = ArraySchema()
                .items(StringSchema().pattern("^(yes|no)?$"))
                .uniqueItems(true)
                .minItems(3)
            assertThat(exampleGen.getExampleArrayValues("flags", finiteArray, OpenAPI()))
                .containsExactly("yes", "no", "")

            val wrappedArray = ArraySchema()
                .items(StringSchema().pattern("^(yes|no)?$"))
                .uniqueItems(true)
                .minItems(4)
            assertThat(exampleGen.getExampleArrayValues("flagsWrapped", wrappedArray, OpenAPI()))
                .containsExactly("yes", "no", "", "yes")

            val distinctArray = ArraySchema()
                .items(StringSchema().pattern("^[a-z]{3}$"))
                .uniqueItems(true)
                .minItems(5)
            assertThat(exampleGen.getExampleArrayValues("codes", distinctArray, OpenAPI()))
                .containsExactly("aaa", "aab", "aac", "aad", "aae")
        }
    }

    @Nested
    @DisplayName("F3: HTTP transport safety for negative witnesses")
    inner class HttpTransportSafetyTests {

        private val generator = PatternValueGenerator()

        @Test
        @DisplayName("should avoid edge-trimmed whitespace for ^\\S+$ when length permits and fall back cleanly")
        fun shouldGenerateNonTrimmedWitnessForNonWhitespacePattern() {
            val unbounded = generator.generateInvalidValue("^\\S+$", null, null)
            assertThat(unbounded).isEqualTo("a a")
            assertThat(Regex("^\\S+$").matches(unbounded!!)).isFalse()

            val customTabGen = PatternValueGenerator(PatternGenerationOptions(spaceChars = "\t"))
            val tabWitness = customTabGen.generateInvalidValue("^\\S+$", null, null)
            assertThat(tabWitness).isEqualTo("a\ta")
            assertThat(Regex("^\\S+$").matches(tabWitness!!)).isFalse()

            // When maxLength=2 forbids an interior space, falls back cleanly to transport-safe " "
            val constrained = generator.generateInvalidValue("^\\S+$", null, 2)
            assertThat(constrained).isEqualTo(" ")
        }

        @Test
        @DisplayName("should avoid URI dot segments for ^[^.]+$ when safe alternatives exist")
        fun shouldAvoidDotSegmentsForNoDotPattern() {
            val witness = generator.generateInvalidValue("^[^.]+$", null, null)
            assertThat(witness).isEqualTo("a.")
            assertThat(Regex("^[^.]+$").matches(witness!!)).isFalse()

            // When maxLength=1 forbids length 2, falls back cleanly to "."
            assertThat(generator.generateInvalidValue("^[^.]+$", null, 1)).isEqualTo(".")
        }

        @Test
        @DisplayName("should handle non-Latin-1 patterns cleanly and prefer ASCII/Latin-1 when available")
        fun shouldHandleNonLatin1AndAsciiOnlyPatterns() {
            // Only non-Latin-1 'Ā' fails ^[^Ā]*$; returns transport-safe 'Ā' (header layer skips >0xFF)
            assertThat(generator.generateInvalidValue("^[^\\u0100]*$", null, null)).isEqualTo("\u0100")

            // ^[^Ā]$ allows ASCII length-2 witness "aa" instead of non-Latin-1 'Ā'
            assertThat(generator.generateInvalidValue("^[^\\u0100]$", null, null)).isEqualTo("aa")

            // ^[ -~]*$ prefers Latin-1 'à' (survives ISO-8859-1 headers without mangling)
            assertThat(generator.generateInvalidValue("^[ -~]*$", null, null)).isEqualTo("à")
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(
            delimiter = '|',
            value = [
                // The first value that breaks each of these contains a quote or a semicolon, which cookies cannot carry
                "^[A-Za-z0-9!]*$ | $",
                "^[A-Za-z0-9][\\w!@#.-]+$ | a",
                "^[^;<]+$ | <",
            ]
        )
        @DisplayName("should prefer a witness that cookies and paths carry unchanged")
        fun shouldPreferWitnessSafeInEveryLocation(pattern: String, expected: String) {
            assertThat(generator.generateInvalidValue(pattern, null, null)).isEqualTo(expected)
        }

        @Test
        @DisplayName("should fall back to a witness with special characters when only they break the pattern")
        fun shouldFallBackToLocationSpecificWitness() {
            assertThat(generator.generateInvalidValue("^[^;]*$", null, null)).isEqualTo(";")
            assertThat(generator.generateInvalidValue("^[^\\{]*$", null, null)).isEqualTo("{")
        }

        @Test
        @DisplayName("should handle length-bounded dot patterns without emitting CR/LF controls")
        fun shouldHandleDotPatternsSafely() {
            assertThat(generator.generateInvalidValue("^.{1,3}$", null, null)).isEqualTo("aaaa")
            assertThat(generator.generateInvalidValue("^.{1,3}$", null, 3)).isEqualTo("")
            assertThat(generator.generateInvalidValue("^.*$", null, null)).isNull()
            assertThat(generator.generateInvalidValue("^.{0,2}$", null, 2)).isNull()
        }
    }

    @Nested
    @DisplayName("WS4: Direct generation fast path, slice rollover, wrap-around, and PRUNED_WALK")
    inner class DirectSliceSelectionAndRegressionTests {

        private val generator = PatternValueGenerator()

        @Test
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        @DisplayName("should generate exact deterministic values quickly for AWS AppRunner, Rekognition, and Plattform-I40 patterns")
        fun shouldGenerateExactValuesForLargeQuantifierRealWorldPatterns() {
            val appRunnerIamRoleArn =
                "arn:(aws|aws-us-gov|aws-cn|aws-iso|aws-iso-b):iam::[0-9]{12}:(role|role\\/service-role)\\/[\\w+=,.@\\-/]{1,1000}"
            assertThat(generator.generateValidValue(appRunnerIamRoleArn, 29, 1_024, 0))
                .isEqualTo("arn:aws:iam::000000000000:role/a")
            assertThat(generator.generateValidValue(appRunnerIamRoleArn, 29, 1_024, 1))
                .isEqualTo("arn:aws:iam::000000000000:role/b")
            assertThat(generator.generateValidValue(appRunnerIamRoleArn, 29, 1_024, 2))
                .isEqualTo("arn:aws:iam::000000000000:role/c")

            val appRunnerGenericArn =
                "arn:aws(-[\\w]+)*:[a-z0-9-\\\\.]{0,63}:[a-z0-9-\\\\.]{0,63}:[0-9]{12}:(\\w|\\/|-){1,1011}"
            assertThat(generator.generateValidValue(appRunnerGenericArn, 1, 1_011, 0))
                .isEqualTo("arn:aws:::000000000000:a")
            assertThat(generator.generateValidValue(appRunnerGenericArn, 1, 1_011, 1))
                .isEqualTo("arn:aws:::000000000000:b")

            val rekognitionProjectVersionArn =
                "(^arn:[a-z\\d-]+:rekognition:[a-z\\d-]+:\\d{12}:project\\/[a-zA-Z0-9_.\\-]{1,255}\\/version\\/[a-zA-Z0-9_.\\-]{1,255}\\/[0-9]+$)"
            assertThat(generator.generateValidValue(rekognitionProjectVersionArn, 20, 2_048, 0))
                .isEqualTo("arn:a:rekognition:a:000000000000:project/a/version/a/0")
            assertThat(generator.generateValidValue(rekognitionProjectVersionArn, 20, 2_048, 1))
                .isEqualTo("arn:a:rekognition:a:000000000000:project/a/version/a/1")

            val plattformI40MimeType =
                "^([!#\$%&'*+\\-.^_`|~0-9a-zA-Z])+/([!#\$%&'*+\\-.^_`|~0-9a-zA-Z])+" +
                    "([ \\t]*;[ \\t]*([!#\$%&'*+\\-.^_`|~0-9a-zA-Z])+=(([!#\$%&'*+\\-.^_`|~0-9a-zA-Z])+|" +
                    "\"(([\\t !#-\\[\\]-~]|[\\x80-\\xff])|\\\\([\\t !-~]|[\\x80-\\xff]))*\"))*\$"
            assertThat(generator.generateValidValue(plattformI40MimeType, null, null, 0))
                .isEqualTo("a/a")
            assertThat(generator.generateValidValue(plattformI40MimeType, null, null, 1))
                .isEqualTo("a/b")

            val plattformI40Bcp47 =
                "^(([a-zA-Z]{2,3}(-[a-zA-Z]{3}(-[a-zA-Z]{3}){0,2})?|[a-zA-Z]{4}|[a-zA-Z]{5,8})" +
                    "(-[a-zA-Z]{4})?(-([a-zA-Z]{2}|[0-9]{3}))?(-(([a-zA-Z0-9]){5,8}|[0-9]([a-zA-Z0-9]){3}))*" +
                    "(-[0-9A-WY-Za-wy-z](-([a-zA-Z0-9]){2,8})+)*(-[xX](-([a-zA-Z0-9]){1,8})+)?|" +
                    "[xX](-([a-zA-Z0-9]){1,8})+|" +
                    "((en-GB-oed|i-ami|i-bnn|i-default|i-enochian|i-hak|i-klingon|i-lux|i-mingo|i-navajo|" +
                    "i-pwn|i-tao|i-tay|i-tsu|sgn-BE-FR|sgn-BE-NL|sgn-CH-DE)|" +
                    "(art-lojban|cel-gaulish|no-bok|no-nyn|zh-guoyu|zh-hakka|zh-min|zh-min-nan|zh-xiang)))\$"
            assertThat(generator.generateValidValue(plattformI40Bcp47, null, null, 0))
                .isEqualTo("aaa")
            assertThat(generator.generateValidValue(plattformI40Bcp47, null, null, 1))
                .isEqualTo("aab")
        }

        @Test
        @DisplayName("should roll over cleanly when slice 0 of size N is exhausted at variationIndex == N and wrap across all slices")
        fun shouldRollOverAtSliceBoundaryAndWrapAcrossMultipleSlices() {
            // defaultMinLength = 3 -> slice 0 (len 3..3) has N = 2 values ["aaa", "bbb"], slice 1 (len 1..2) has ["x", "y"]
            val twoSlicePattern = "^(?:aaa|bbb|x|y)$"
            assertThat((0..7).map { idx -> generator.generateValidValue(twoSlicePattern, null, null, idx) })
                .containsExactly("aaa", "bbb", "x", "y", "aaa", "bbb", "x", "y")

            // 3 slices: slice 0 (len 3..3) = ["aaa", "bbb"], slice 1 (len 1..2) = ["x", "y"], slice 2 (len 0..0) = [""]
            val threeSlicePattern = "^(?:aaa|bbb|x|y)?$"
            assertThat((0..9).map { idx -> generator.generateValidValue(threeSlicePattern, null, null, idx) })
                .containsExactly("aaa", "bbb", "x", "y", "", "aaa", "bbb", "x", "y", "")

            // Large variationIndex >= MAX_UNKNOWN_SLICE_SCAN wraps consistently across exact slices
            assertThat(generator.generateValidValue(threeSlicePattern, null, null, 5_002))
                .isEqualTo("x")
        }

        @Test
        @DisplayName("should preserve PRUNED_WALK semantics for remaining == 0, 0 < remaining < 4096, >= 4096, and multi-slice rollover")
        fun shouldPreservePrunedWalkSemanticsAcrossScanCapAndSlices() {
            val prunedPattern = "^(?:[ab]*a[ab]{20}|a[ab]*)$"

            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 0))
                .isEqualTo("a".repeat(21))
            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 1))
                .isEqualTo("a".repeat(20) + "b")
            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 4_095))
                .isEqualTo("a".repeat(9) + "b".repeat(12))
            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 4_096))
                .isNull()
            assertThat(generator.generateValidValue(prunedPattern, 21, 21, 5_000))
                .isNull()

            // Multi-slice PRUNED_WALK rollover & wrap-around: maxLength = 2 -> slice 0 (len 2) = ["aa", "ab"], slice 1 (len 1) = ["a"]
            assertThat((0..5).map { idx -> generator.generateValidValue(prunedPattern, null, 2, idx) })
                .containsExactly("aa", "ab", "a", "aa", "ab", "a")
        }
    }
}
