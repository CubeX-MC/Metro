package org.cubexmc.metro.lifecycle

import java.io.File
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A key that no language file defines is shown to players as the bare key. */
class LanguageKeyUsageTest {
    @Test
    fun `every message used in code exists in every language`() {
        val call = Regex("""getMessage\(\s*(?:[a-zA-Z]+,\s*)?"([a-z_]+(?:\.[a-z_]+)+)"""")
        val used = File("src/main/java").walk().filter { it.extension == "kt" || it.extension == "java" }
            .flatMap { file -> call.findAll(file.readText()).map { it.groupValues[1] } }
            .toSortedSet()
        assertTrue(used.size > 100, "only found $used")

        val languages = File("src/main/resources/lang").listFiles { file -> file.extension == "yml" }.orEmpty()
        assertEquals(7, languages.size)
        for (file in languages) {
            val yaml = YamlConfiguration.loadConfiguration(file)
            assertEquals(emptyList<String>(), used.filterNot { yaml.contains(it) }, file.name)
        }
    }
}
