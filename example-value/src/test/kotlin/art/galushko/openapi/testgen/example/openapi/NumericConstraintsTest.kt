package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.NumberSchema
import io.swagger.v3.oas.models.media.Schema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@DisplayName("NumericConstraints")
class NumericConstraintsTest {

    @Test
    @DisplayName("lowest feasible value is the first multiple at or above minimum")
    fun lowestIsFirstMultipleAboveMinimum() {
        val constraints = NumericConstraints.of(IntegerSchema().minimum(BigDecimal.ONE).multipleOf(BigDecimal.valueOf(5)))

        assertThat(constraints.step).isEqualTo(BigDecimal.valueOf(5))
        assertThat(constraints.lowest).isEqualTo(BigDecimal.valueOf(5))
        assertThat(constraints.highest).isNull()
        assertThat(constraints.lowerBound).hasToString("Bound(value=1, exclusive=false)")
        assertThat(constraints.upperBound).isNull()
    }

    @Test
    @DisplayName("OpenAPI 3.0 exclusive bounds move the feasible edge by one step")
    fun exclusiveBooleanBounds() {
        val schema = IntegerSchema().minimum(BigDecimal.valueOf(5)).exclusiveMinimum(true).maximum(BigDecimal.TEN).exclusiveMaximum(true)

        val constraints = NumericConstraints.of(schema)

        assertThat(constraints.lowest).isEqualTo(BigDecimal.valueOf(6))
        assertThat(constraints.highest).isEqualTo(BigDecimal.valueOf(9))
        assertThat(constraints.withinBounds(BigDecimal.valueOf(5))).isFalse()
        assertThat(constraints.withinBounds(BigDecimal.valueOf(6))).isTrue()
    }

    @Test
    @DisplayName("OpenAPI 3.1 numeric exclusive bounds are honored")
    fun exclusiveNumericBounds() {
        val schema = Schema<Any>().apply {
            types = setOf("number")
            exclusiveMinimumValue = BigDecimal.ZERO
            exclusiveMaximumValue = BigDecimal.ONE
            multipleOf = BigDecimal("0.25")
        }

        val constraints = NumericConstraints.of(schema)

        assertThat(constraints.lowest).isEqualByComparingTo(BigDecimal("0.25"))
        assertThat(constraints.highest).isEqualByComparingTo(BigDecimal("0.75"))
    }

    @Test
    @DisplayName("integer schemas with a fractional multipleOf step by the smallest integer multiple")
    fun integerStepForFractionalMultipleOf() {
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("0.5"))).step).isEqualByComparingTo(BigDecimal.ONE)
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("1.5"))).step).isEqualByComparingTo(BigDecimal.valueOf(3))
        assertThat(NumericConstraints.of(NumberSchema().multipleOf(BigDecimal("0.5"))).step).isEqualByComparingTo(BigDecimal("0.5"))
    }

    @Test
    @DisplayName("contains checks bounds and multipleOf together")
    fun containsChecksEverything() {
        val constraints = NumericConstraints.of(IntegerSchema().minimum(BigDecimal.ONE).maximum(BigDecimal.TEN).multipleOf(BigDecimal.valueOf(5)))

        assertThat(constraints.contains(BigDecimal.valueOf(5))).isTrue()
        assertThat(constraints.contains(BigDecimal.valueOf(4))).isFalse()
        assertThat(constraints.contains(BigDecimal.valueOf(15))).isFalse()
    }

    @Test
    @DisplayName("infeasible constraints fail fast with a precise message")
    fun infeasibleConstraintsThrow() {
        val schema = IntegerSchema().minimum(BigDecimal.valueOf(6)).maximum(BigDecimal.valueOf(9)).multipleOf(BigDecimal.valueOf(5))

        assertThatThrownBy { NumericConstraints.of(schema) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Numeric schema has no feasible value: minimum=6, maximum=9, exclusiveMinimum=null, exclusiveMaximum=null, multipleOf=5")
    }

    @Test
    @DisplayName("normalize strips trailing zeros without scientific notation")
    fun normalizeKeepsPlainNumbers() {
        assertThat(NumericConstraints.normalize(BigDecimal("10"))).isEqualTo(BigDecimal("10"))
        assertThat(NumericConstraints.normalize(BigDecimal("1.50"))).isEqualTo(BigDecimal("1.5"))
        assertThat(NumericConstraints.normalize(BigDecimal("100.0")).toPlainString()).isEqualTo("100")
    }

    @Test
    @DisplayName("fractional multipleOf reduction handles factors of 2 and 5")
    fun integerStepReductionHandlesFactorsOfTwoAndFive() {
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("0.125"))).step).isEqualByComparingTo(BigDecimal.ONE)
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("0.2"))).step).isEqualByComparingTo(BigDecimal.ONE)
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("0.04"))).step).isEqualByComparingTo(BigDecimal.ONE)
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("0.35"))).step).isEqualByComparingTo(BigDecimal.valueOf(7))
        assertThat(NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("1e-500"))).step).isEqualByComparingTo(BigDecimal.ONE)
    }

    @Test
    @DisplayName("extreme numeric scales fail fast to protect against resource exhaustion")
    fun extremeScalesFailFast() {
        assertThatThrownBy { NumericConstraints.of(IntegerSchema().multipleOf(BigDecimal("1e-20000"))) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Numeric schema multipleOf scale 20000 exceeds supported limit 10000")
        assertThatThrownBy { NumericConstraints.of(NumberSchema().minimum(BigDecimal("1e-20000"))) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Numeric schema minimum scale 20000 exceeds supported limit 10000")
    }

    @Test
    @DisplayName("checkSupportedScale accepts scales up to the limit in both directions and names the field above it")
    fun checkSupportedScaleNamesTheField() {
        NumericConstraints.checkSupportedScale(null, "example")
        NumericConstraints.checkSupportedScale(BigDecimal("1e-10000"), "example")
        NumericConstraints.checkSupportedScale(BigDecimal("1e10000"), "example")

        assertThatThrownBy { NumericConstraints.checkSupportedScale(BigDecimal("1e10001"), "example") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Numeric schema example scale -10001 exceeds supported limit 10000")
    }

    @Test
    @DisplayName("when both OpenAPI 3.0 and 3.1 bounds are set, the stricter bound wins")
    fun stricterBoundWinsWhenBothFormsArePresent() {
        val schema = IntegerSchema().apply {
            minimum = BigDecimal.TEN
            exclusiveMinimumValue = BigDecimal.ONE
            maximum = BigDecimal.valueOf(20)
            exclusiveMaximumValue = BigDecimal.valueOf(30)
        }
        val constraints = NumericConstraints.of(schema)
        assertThat(constraints.lowest).isEqualTo(BigDecimal.TEN)
        assertThat(constraints.highest).isEqualTo(BigDecimal.valueOf(20))

        val tied = IntegerSchema().apply {
            minimum = BigDecimal.TEN
            exclusiveMinimumValue = BigDecimal.TEN
            maximum = BigDecimal.valueOf(20)
            exclusiveMaximumValue = BigDecimal.valueOf(20)
        }
        val tiedConstraints = NumericConstraints.of(tied)
        assertThat(tiedConstraints.lowest).isEqualTo(BigDecimal.valueOf(11))
        assertThat(tiedConstraints.highest).isEqualTo(BigDecimal.valueOf(19))
    }

    @Test
    @DisplayName("continuous number schemas without multipleOf accept fractional inclusive, exclusive, negative, and minimum-only ranges")
    fun continuousNumberSchemasAcceptFractionalRanges() {
        val unitInterval = NumericConstraints.of(NumberSchema().minimum(BigDecimal("0.1")).maximum(BigDecimal("0.9")))
        assertThat(unitInterval.lowest).isEqualByComparingTo(BigDecimal("0.1"))
        assertThat(unitInterval.highest).isEqualByComparingTo(BigDecimal("0.9"))
        assertThat(unitInterval.isMultiple(BigDecimal("0.15"))).isTrue()
        assertThat(unitInterval.contains(BigDecimal("0.15"))).isTrue()

        val tightInterval = NumericConstraints.of(NumberSchema().minimum(BigDecimal("0.5")).maximum(BigDecimal("0.95")))
        assertThat(tightInterval.lowest).isEqualByComparingTo(BigDecimal("0.5"))
        assertThat(tightInterval.highest).isEqualByComparingTo(BigDecimal("0.95"))

        val exclusiveOpen = NumericConstraints.of(
            NumberSchema().minimum(BigDecimal.ZERO).exclusiveMinimum(true).maximum(BigDecimal("0.5")).exclusiveMaximum(true)
        )
        assertThat(exclusiveOpen.lowest).isGreaterThan(BigDecimal.ZERO)
        assertThat(exclusiveOpen.highest).isLessThan(BigDecimal("0.5"))
        assertThat(exclusiveOpen.lowest).isLessThanOrEqualTo(exclusiveOpen.highest)

        val negativeInterval = NumericConstraints.of(NumberSchema().minimum(BigDecimal("-0.5")).maximum(BigDecimal("-0.1")))
        assertThat(negativeInterval.lowest).isEqualByComparingTo(BigDecimal("-0.5"))
        assertThat(negativeInterval.highest).isEqualByComparingTo(BigDecimal("-0.1"))

        val minOnly = NumericConstraints.of(NumberSchema().minimum(BigDecimal("0.01")))
        assertThat(minOnly.lowest).isEqualByComparingTo(BigDecimal("0.01"))
        assertThat(minOnly.highest).isNull()

        val pointInterval = NumericConstraints.of(NumberSchema().minimum(BigDecimal("0.5")).maximum(BigDecimal("0.5")))
        assertThat(pointInterval.lowest).isEqualByComparingTo(BigDecimal("0.5"))
        assertThat(pointInterval.highest).isEqualByComparingTo(BigDecimal("0.5"))

        assertThatThrownBy {
            NumericConstraints.of(NumberSchema().minimum(BigDecimal("0.5")).exclusiveMinimum(true).maximum(BigDecimal("0.5")))
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    @DisplayName("contains accepts fractions only for a number without multipleOf")
    fun containsAcceptsFractionsOfContinuousNumber() {
        val half = BigDecimal("0.5")

        assertThat(NumericConstraints.of(NumberSchema()).contains(half)).isTrue()
        assertThat(NumericConstraints.of(NumberSchema().multipleOf(BigDecimal.ONE)).contains(half)).isFalse()
        assertThat(NumericConstraints.of(IntegerSchema()).contains(half)).isFalse()
    }

    @Test
    @DisplayName("lowest and highest of an exclusive continuous range are candidates, not the only values contains accepts")
    fun exclusiveContinuousEdgesAreCandidates() {
        val positive = NumericConstraints.of(NumberSchema().apply { exclusiveMinimumValue = BigDecimal.ZERO })
        val negative = NumericConstraints.of(NumberSchema().apply { exclusiveMaximumValue = BigDecimal.ZERO })

        assertThat(positive.lowest).isEqualTo(BigDecimal.ONE)
        assertThat(positive.contains(BigDecimal("0.5"))).isTrue()
        assertThat(positive.contains(BigDecimal.ZERO)).isFalse()
        assertThat(negative.highest).isEqualTo(BigDecimal.ONE.negate())
        assertThat(negative.contains(BigDecimal("-0.5"))).isTrue()
        assertThat(negative.contains(BigDecimal.ZERO)).isFalse()
    }

    @Test
    @DisplayName("a multipleOf of zero or below is ignored, so the step is always positive")
    fun stepIsAlwaysPositive() {
        for (multipleOf in listOf(BigDecimal.ZERO, BigDecimal.valueOf(-5))) {
            assertThat(NumericConstraints.of(IntegerSchema().multipleOf(multipleOf)).step).isEqualTo(BigDecimal.ONE)
            assertThat(NumericConstraints.of(NumberSchema().multipleOf(multipleOf)).step).isEqualTo(BigDecimal.ONE)
        }
    }
}
