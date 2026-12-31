package art.galushko.openapi.testgen.example.openapi

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.BinaryNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.DecimalNode
import com.fasterxml.jackson.databind.node.IntNode
import com.fasterxml.jackson.databind.node.LongNode
import com.fasterxml.jackson.databind.node.MissingNode
import com.fasterxml.jackson.databind.node.NullNode
import com.fasterxml.jackson.databind.node.POJONode
import com.fasterxml.jackson.databind.node.TextNode
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.ByteArraySchema
import io.swagger.v3.oas.models.media.DateSchema
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal
import java.math.BigInteger
import java.net.URI
import java.text.SimpleDateFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.Period
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

@Epic("Example Value Generation")
@Feature("Value Normalization")
@DisplayName("ExampleValueNormalizer")
class ExampleValueNormalizerTest {
    private val objectMapper = ObjectMapper()

    @Nested
    @DisplayName("Scalars and Temporal Types")
    inner class ScalarsAndTemporals {

        @Test
        @DisplayName("should return canonical scalars with zero allocation")
        fun shouldReturnCanonicalScalarsUnchanged() {
            val text = "hello"
            val bigDecimal = BigDecimal("12.34")
            val bigInteger = BigInteger("99999999999999999999")

            assertThat(ExampleValueNormalizer.normalize(null)).isNull()
            assertThat(ExampleValueNormalizer.normalize(text)).isSameAs(text)
            assertThat(ExampleValueNormalizer.normalize(true)).isEqualTo(true)
            assertThat(ExampleValueNormalizer.normalize('a')).isEqualTo('a')
            assertThat(ExampleValueNormalizer.normalize(1.toByte())).isEqualTo(1.toByte())
            assertThat(ExampleValueNormalizer.normalize(2.toShort())).isEqualTo(2.toShort())
            assertThat(ExampleValueNormalizer.normalize(42)).isEqualTo(42)
            assertThat(ExampleValueNormalizer.normalize(42L)).isEqualTo(42L)
            assertThat(ExampleValueNormalizer.normalize(1.5f)).isEqualTo(1.5f)
            assertThat(ExampleValueNormalizer.normalize(1.5)).isEqualTo(1.5)
            assertThat(ExampleValueNormalizer.normalize(bigDecimal)).isSameAs(bigDecimal)
            assertThat(ExampleValueNormalizer.normalize(bigInteger)).isSameAs(bigInteger)
        }

        @Test
        @DisplayName("should format all java.time and identifier types deterministically")
        fun shouldFormatTemporalAndIdentifierTypes() {
            val offsetDateTimeNoSeconds = OffsetDateTime.parse("2023-12-25T10:15:00+02:00")
            val zonedDateTime = ZonedDateTime.parse("2023-12-25T10:15:00+02:00[Europe/Kyiv]")
            val instant = Instant.parse("2023-12-25T10:15:30Z")
            val localDate = LocalDate.of(2023, 12, 25)
            val localDateTime = LocalDateTime.of(2023, 12, 25, 10, 15, 0)
            val offsetTime = OffsetTime.parse("10:15:00+02:00")
            val localTime = LocalTime.of(10, 15, 0)
            val uuid = UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
            val uri = URI.create("https://example.com/items?a=1")
            val url = URI.create("https://example.com/resource").toURL()

            assertThat(ExampleValueNormalizer.normalize(offsetDateTimeNoSeconds)).isEqualTo("2023-12-25T10:15:00+02:00")
            assertThat(ExampleValueNormalizer.normalize(zonedDateTime)).isEqualTo("2023-12-25T10:15:00+02:00")
            assertThat(ExampleValueNormalizer.normalize(instant)).isEqualTo("2023-12-25T10:15:30Z")
            assertThat(ExampleValueNormalizer.normalize(localDate)).isEqualTo("2023-12-25")
            assertThat(ExampleValueNormalizer.normalize(localDateTime)).isEqualTo("2023-12-25T10:15:00")
            assertThat(ExampleValueNormalizer.normalize(offsetTime)).isEqualTo("10:15:00+02:00")
            assertThat(ExampleValueNormalizer.normalize(localTime)).isEqualTo("10:15:00")
            assertThat(ExampleValueNormalizer.normalize(Duration.ofMinutes(5))).isEqualTo("PT5M")
            assertThat(ExampleValueNormalizer.normalize(Period.ofDays(3))).isEqualTo("P3D")
            assertThat(ExampleValueNormalizer.normalize(Year.of(2026))).isEqualTo("2026")
            assertThat(ExampleValueNormalizer.normalize(YearMonth.of(2026, 4))).isEqualTo("2026-04")
            assertThat(ExampleValueNormalizer.normalize(MonthDay.of(12, 25))).isEqualTo("--12-25")
            assertThat(ExampleValueNormalizer.normalize(ZoneOffset.ofHours(3))).isEqualTo("+03:00")
            assertThat(ExampleValueNormalizer.normalize(ZoneId.of("Europe/Kyiv"))).isEqualTo("Europe/Kyiv")
            assertThat(ExampleValueNormalizer.normalize(uuid)).isEqualTo("550e8400-e29b-41d4-a716-446655440000")
            assertThat(ExampleValueNormalizer.normalize(uri)).isEqualTo("https://example.com/items?a=1")
            assertThat(ExampleValueNormalizer.normalize(url)).isEqualTo("https://example.com/resource")
        }

        @Test
        @DisplayName("should Base64-encode raw ByteArray values verbatim without guessing")
        fun shouldEncodeByteArrayVerbatim() {
            assertThat(ExampleValueNormalizer.normalize(byteArrayOf(1, 2))).isEqualTo("AQI=")
            assertThat(ExampleValueNormalizer.normalize(byteArrayOf(1, 2), ByteArraySchema())).isEqualTo("AQI=")
            // Raw ASCII bytes of "AQI=" must NOT be guessed as already Base64-encoded
            assertThat(ExampleValueNormalizer.normalize("AQI=".toByteArray(Charsets.UTF_8), ByteArraySchema()))
                .isEqualTo("QVFJPQ==")
        }
    }

    @Nested
    @DisplayName("java.util.Date and java.sql.Date")
    inner class DateNormalization {

        @ParameterizedTest(name = "tz={0}, date={1}")
        @CsvSource(
            "UTC, 2023-12-25",
            "America/New_York, 2023-12-25",
            "Europe/Kyiv, 2023-12-25",
            "Asia/Kolkata, 2023-12-25",
            "America/Havana, 2023-03-12",
            "Asia/Beirut, 2023-03-26",
            "UTC, 0001-01-01",
            "America/New_York, 0001-01-01",
            "Europe/Kyiv, 0001-01-01",
            "UTC, 10000-01-01",
        )
        @DisplayName("should round-trip both UTC-parsed and default-timezone-parsed Date values for DateSchema")
        fun shouldRoundTripDateAcrossTimeZones(zoneId: String, expectedDate: String) {
            val previous = TimeZone.getDefault()
            try {
                TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
                val parts = expectedDate.split("-")
                val localParsed = Calendar.Builder()
                    .setDate(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
                    .build()
                    .time
                val utcParsed = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }.parse(expectedDate)

                assertThat(ExampleValueNormalizer.normalize(localParsed, DateSchema())).isEqualTo(expectedDate)
                assertThat(ExampleValueNormalizer.normalize(utcParsed, DateSchema())).isEqualTo(expectedDate)
                assertThat(ExampleValueNormalizer.normalize(utcParsed, StringSchema().format("date")))
                    .isEqualTo(expectedDate)
            } finally {
                TimeZone.setDefault(previous)
            }
        }

        @Test
        @DisplayName("should fall back to UTC date formatting for non-midnight Date on DateSchema")
        fun shouldFallbackToUtcForNonMidnightDateOnDateSchema() {
            val nonMidnight = Date.from(Instant.parse("2023-12-25T15:45:00Z"))

            assertThat(ExampleValueNormalizer.normalize(nonMidnight, DateSchema())).isEqualTo("2023-12-25")
        }

        @Test
        @DisplayName("should format generic Date and java.sql.Date safely as ISO_INSTANT without DateSchema")
        fun shouldFormatGenericDateAndSqlDate() {
            val instantMillis = Instant.parse("2023-12-25T00:00:00Z").toEpochMilli()
            val utilDate = Date(instantMillis)
            val sqlDate = java.sql.Date(instantMillis)

            assertThat(ExampleValueNormalizer.normalize(utilDate)).isEqualTo("2023-12-25T00:00:00Z")
            assertThat(ExampleValueNormalizer.normalize(sqlDate)).isEqualTo("2023-12-25T00:00:00Z")
            assertThat(ExampleValueNormalizer.normalize(sqlDate, DateSchema())).isEqualTo("2023-12-25")
        }
    }

    @Nested
    @DisplayName("JsonNode and Containers")
    inner class JsonNodesAndContainers {

        @Test
        @DisplayName("should normalize all JsonNode variants and preserve nulls inside containers")
        fun shouldNormalizeJsonNodesAndPreserveContainerNulls() {
            assertThat(ExampleValueNormalizer.normalize(NullNode.instance)).isNull()
            assertThat(ExampleValueNormalizer.normalize(MissingNode.getInstance())).isNull()
            assertThat(ExampleValueNormalizer.normalize(TextNode("hello"))).isEqualTo("hello")
            assertThat(ExampleValueNormalizer.normalize(BooleanNode.TRUE)).isEqualTo(true)
            assertThat(ExampleValueNormalizer.normalize(IntNode(7))).isEqualTo(7)
            assertThat(ExampleValueNormalizer.normalize(LongNode(9_000_000_000L))).isEqualTo(9_000_000_000L)
            assertThat(ExampleValueNormalizer.normalize(DecimalNode(BigDecimal("3.14")))).isEqualTo(BigDecimal("3.14"))
            assertThat(ExampleValueNormalizer.normalize(BinaryNode(byteArrayOf(1, 2)))).isEqualTo("AQI=")
            assertThat(ExampleValueNormalizer.normalize(POJONode(null))).isNull()
            assertThat(ExampleValueNormalizer.normalize(POJONode(OffsetDateTime.parse("2023-12-25T10:15:00Z"))))
                .isEqualTo("2023-12-25T10:15:00Z")

            val objectNode = objectMapper.readTree("""{"a":1,"b":null,"nested":[1,null,"x"]}""")
            val normalizedObj = ExampleValueNormalizer.normalize(objectNode)
            val expected = linkedMapOf<String, Any?>(
                "a" to 1,
                "b" to null,
                "nested" to listOf(1, null, "x"),
            )
            assertThat(normalizedObj).isEqualTo(expected)
            assertThat(normalizedObj).isInstanceOf(LinkedHashMap::class.java)
            @Suppress("UNCHECKED_CAST")
            assertThat((normalizedObj as Map<String, Any?>).containsKey("b")).isTrue()
        }

        @Test
        @DisplayName("should preserve exact references on already-normalized containers and preserve explicit nulls")
        fun shouldKeepAlreadyNormalizedContainersZeroAllocation() {
            val cleanList = listOf("a", 1, null, true)
            val cleanMap = linkedMapOf<String, Any?>("a" to 1, "b" to null)

            assertThat(ExampleValueNormalizer.normalize(cleanList)).isSameAs(cleanList)
            assertThat(ExampleValueNormalizer.normalize(cleanMap)).isSameAs(cleanMap)
        }

        @Test
        @DisplayName("should normalize nested containers, Sets, Arrays, and propagate child schemas")
        fun shouldNormalizeNestedContainersWithChildSchemas() {
            val utcMidnight = Date.from(Instant.parse("2023-12-25T00:00:00Z"))
            val schema = ObjectSchema().apply {
                addProperty("deliveryDate", DateSchema())
                addProperty("dates", ArraySchema().items(DateSchema()))
                additionalProperties = DateSchema()
            }
            val rawMap = linkedMapOf<Any?, Any?>(
                "deliveryDate" to utcMidnight,
                "dates" to listOf(utcMidnight, null),
                "extraDate" to utcMidnight,
                "nullField" to NullNode.instance,
            )

            val normalized = ExampleValueNormalizer.normalize(rawMap, schema)

            assertThat(normalized).isEqualTo(
                linkedMapOf<String, Any?>(
                    "deliveryDate" to "2023-12-25",
                    "dates" to listOf("2023-12-25", null),
                    "extraDate" to "2023-12-25",
                    "nullField" to null,
                )
            )

            val setNormalized = ExampleValueNormalizer.normalize(
                linkedSetOf(OffsetDateTime.parse("2023-12-25T10:15:00Z")),
            )
            assertThat(setNormalized).isEqualTo(listOf("2023-12-25T10:15:00Z"))

            val arrayNormalized = ExampleValueNormalizer.normalize(
                arrayOf<Any?>(OffsetDateTime.parse("2023-12-25T10:15:00Z"), null),
            )
            assertThat(arrayNormalized).isEqualTo(listOf("2023-12-25T10:15:00Z", null))

            val customObject = Any()
            assertThat(ExampleValueNormalizer.normalize(customObject)).isSameAs(customObject)
        }

        @Test
        @DisplayName("should normalize Map keys when keys are non-canonical")
        fun shouldNormalizeNonCanonicalMapKeys() {
            val map = linkedMapOf<Any, Any?>("unchanged" to 1, TextNode("converted") to OffsetDateTime.parse("2023-12-25T10:00:00Z"))

            assertThat(ExampleValueNormalizer.normalize(map)).isEqualTo(
                linkedMapOf<String, Any?>(
                    "unchanged" to 1,
                    "converted" to "2023-12-25T10:00:00Z",
                )
            )
        }
    }

    @Nested
    @DisplayName("Cycle Detection, Depth Cap, and Shared DAG Bounds")
    inner class SafetyGuards {

        @Test
        @DisplayName("should fail fast on cyclic List, Map, and POJONode references")
        fun shouldFailFastOnCycles() {
            val cyclicList = mutableListOf<Any?>()
            cyclicList.add(cyclicList)
            assertThatThrownBy { ExampleValueNormalizer.normalize(cyclicList) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Cyclic reference detected while normalizing example value")

            val cyclicMap = linkedMapOf<String, Any?>()
            cyclicMap["self"] = cyclicMap
            assertThatThrownBy { ExampleValueNormalizer.normalize(cyclicMap) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Cyclic reference detected while normalizing example value")

            val pojoHolder = arrayOfNulls<Any>(1)
            val pojoNode = POJONode(pojoHolder)
            pojoHolder[0] = pojoNode
            assertThatThrownBy { ExampleValueNormalizer.normalize(pojoNode) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Cyclic reference detected while normalizing example value")
        }

        @Test
        @DisplayName("should allow acyclic shared references while rejecting exponential DAG expansion")
        fun shouldAllowSmallDagAndRejectHugeSharedDag() {
            val sharedLeaf = listOf(OffsetDateTime.parse("2023-12-25T10:15:00Z"))
            val smallDag = listOf(sharedLeaf, sharedLeaf)
            assertThat(ExampleValueNormalizer.normalize(smallDag)).isEqualTo(
                listOf(listOf("2023-12-25T10:15:00Z"), listOf("2023-12-25T10:15:00Z"))
            )

            var dag: List<Any> = listOf("leaf")
            repeat(20) {
                dag = listOf(dag, dag)
            }
            assertThatThrownBy { ExampleValueNormalizer.normalize(dag) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Example value exceeds maximum normalization node limit of 100000")
        }

        @Test
        @DisplayName("should enforce maximum nesting depth of 64")
        fun shouldEnforceMaxNestingDepth() {
            var nested: Any = "leaf"
            repeat(64) {
                nested = listOf(nested)
            }
            assertThat(ExampleValueNormalizer.normalize(nested)).isSameAs(nested)

            val tooDeep = listOf(nested, "trigger")
            var overLimit: Any = "leaf"
            repeat(66) {
                overLimit = listOf(overLimit)
            }
            assertThat(tooDeep).hasSize(2)
            assertThatThrownBy { ExampleValueNormalizer.normalize(overLimit) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Example value exceeds maximum normalization nesting depth of 64")
        }

        @Test
        @DisplayName("isNullLike should detect null-wrapping POJONode and guard against cycles and excessive depth")
        fun isNullLikeShouldHandlePojoNodesSafely() {
            assertThat(ExampleValueNormalizer.isNullLike(null)).isTrue()
            assertThat(ExampleValueNormalizer.isNullLike(NullNode.instance)).isTrue()
            assertThat(ExampleValueNormalizer.isNullLike(MissingNode.getInstance())).isTrue()
            assertThat(ExampleValueNormalizer.isNullLike(POJONode(null))).isTrue()
            assertThat(ExampleValueNormalizer.isNullLike(POJONode(NullNode.instance))).isTrue()
            assertThat(ExampleValueNormalizer.isNullLike(POJONode("value"))).isFalse()

            var deepPojo: Any = NullNode.instance
            repeat(65) {
                deepPojo = POJONode(deepPojo)
            }
            assertThatThrownBy { ExampleValueNormalizer.isNullLike(deepPojo) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage("Example value exceeds maximum normalization nesting depth of 64")
        }
    }
}
