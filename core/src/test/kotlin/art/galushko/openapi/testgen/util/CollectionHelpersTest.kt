package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.model.with
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@Epic("Test utils validation")
@Feature("Validation of collection helpers")
class CollectionHelpersTest {
    private val entries = listOf("A" with 1, "b" with 2, "a" with 3, "c" with 4)

    @Test
    @DisplayName("remove drops all entries with one of the keys and compares the case only when asked")
    fun removeKeys() {
        assertThat(entries.remove(listOf("a", "B"))).containsExactly("A" with 1, "b" with 2, "c" with 4)
        assertThat(entries.remove(listOf("a", "B"), ignoringCase = true)).containsExactly("c" with 4)
        assertThat(entries.remove(emptyList())).isEqualTo(entries)
    }

    @Test
    @DisplayName("addOrReplace moves replaced entries to the end")
    fun addOrReplacePairs() {
        assertThat(entries.addOrReplace("a" with 5)).containsExactly("A" with 1, "b" with 2, "c" with 4, "a" with 5)
        assertThat(entries.addOrReplace("a" with 5, ignoringCase = true)).containsExactly("b" with 2, "c" with 4, "a" with 5)
        assertThat(entries.addOrReplace(listOf("B" with 6, "a" with 5)))
            .containsExactly("A" with 1, "b" with 2, "c" with 4, "B" with 6, "a" with 5)
        assertThat(entries.addOrReplace(listOf("B" with 6, "a" with 5), ignoringCase = true))
            .containsExactly("c" with 4, "B" with 6, "a" with 5)
    }

    @Test
    @DisplayName("addOrReplace keeps the position of a replaced map entry and does not change the original map")
    fun addOrReplaceMapEntries() {
        val original = mapOf("a" to 1, "b" to 2)

        assertThat(original.addOrReplace(listOf("a" to 3, "c" to 4)).entries.map { it.key to it.value })
            .containsExactly("a" to 3, "b" to 2, "c" to 4)
        assertThat(original).isEqualTo(mapOf("a" to 1, "b" to 2))
    }
}
