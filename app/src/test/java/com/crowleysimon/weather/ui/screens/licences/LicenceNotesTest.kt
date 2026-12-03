package com.crowleysimon.weather.ui.screens.licences

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenceNotesTest {
    @Test
    fun `every declared library is covered by exactly one licence entry`() {
        val toml = File("../gradle/libs.versions.toml").readText()
        val libraryPattern = Regex(
            "^[\\w.-]+\\s*=\\s*\\{\\s*group\\s*=\\s*\"([^\"]+)\",\\s*name\\s*=\\s*\"([^\"]+)\"",
            RegexOption.MULTILINE,
        )
        val declared = libraryPattern.findAll(toml)
            .map { "${it.groupValues[1]}:${it.groupValues[2]}" }
            .filterNot { it.startsWith("com.crowleysimon.") }
            .toSet()
        assertTrue("no libraries parsed from libs.versions.toml", declared.isNotEmpty())

        val covered = mutableMapOf<String, Int>()
        LICENCE_ENTRIES.flatMap { it.coordinates }.forEach { coordinate ->
            covered[coordinate] = (covered[coordinate] ?: 0) + 1
        }

        val missing = declared - covered.keys
        assertTrue("libraries missing from the licence screen: $missing", missing.isEmpty())
        val duplicates = covered.filterValues { it > 1 }.keys
        assertTrue("libraries listed more than once: $duplicates", duplicates.isEmpty())
    }

    @Test
    fun `every library entry is well formed`() {
        assertTrue(LICENCE_ENTRIES.isNotEmpty())
        LICENCE_ENTRIES.forEach { entry ->
            assertTrue("an entry has no name", entry.name.isNotBlank())
            assertTrue("${entry.name} needs an https url", entry.url.startsWith("https://"))
            assertTrue(
                "${entry.name} needs coordinates or bundled assets",
                entry.coordinates.isNotEmpty() || entry.bundledAssets.isNotEmpty(),
            )
        }
    }

    @Test
    fun `meteocons icons are declared and every icon is covered`() {
        val meteocons = LICENCE_ENTRIES.single { it.name == "Meteocons" }
        assertEquals(LicenceKind.MIT, meteocons.licence)

        val drawables = File("src/main/res/drawable").listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".xml") }
            .map { it.name.removeSuffix(".xml") }
        val declared = LICENCE_ENTRIES.flatMap { it.bundledAssets }

        val uncovered = drawables.filter { name ->
            name.startsWith("ic_weather_") && declared.none { name.startsWith(it) }
        }
        assertTrue("weather icons missing from the licence screen: $uncovered", uncovered.isEmpty())
        declared.forEach { prefix ->
            assertTrue("$prefix matches no bundled asset", drawables.any { it.startsWith(prefix) })
        }
    }

    @Test
    fun `every licence asset ships the canonical text`() {
        val expectations = mapOf(
            LicenceKind.APACHE_2 to listOf("Apache License", "Version 2.0, January 2004"),
            LicenceKind.MIT to listOf("Permission is hereby granted"),
            LicenceKind.EPL_1 to listOf("Eclipse Public License - v 1.0"),
        )
        expectations.forEach { (kind, phrases) ->
            val file = File("src/main/assets/${kind.assetPath}")
            assertTrue("missing asset ${kind.assetPath}", file.isFile)
            val text = file.readText()
            phrases.forEach { phrase ->
                assertTrue("${kind.assetPath} is missing: $phrase", text.contains(phrase))
            }
        }
    }
}
