package com.crowleysimon.weather.ui.screens.addlocation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddLocationDownKeyStringResourceTest {
    @Test
    fun downKeyUsesStringResource() {
        val sourceFile = java.io.File(System.getProperty("user.dir")).walkTopDown()
            .firstOrNull { it.name == "AddLocationScreen.kt" && it.path.contains("addlocation") }
            ?: error("AddLocationScreen.kt not found; cwd=${System.getProperty("user.dir")}")
        val source = sourceFile.readText()
        assertTrue(source.contains("R.string.key_down"))
        assertFalse(source.contains("key = \"▼\""))
    }
}
