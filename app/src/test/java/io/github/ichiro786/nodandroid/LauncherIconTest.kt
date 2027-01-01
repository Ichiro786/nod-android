package io.github.ichiro786.nodandroid

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class LauncherIconTest {
    @Test fun ringAndDotFitInsideThe66DpSafeCircle() {
        val drawable = File("src/main/res/drawable").takeIf { it.isDirectory }
            ?: File("app/src/main/res/drawable")
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (variant in listOf("light", "dark", "mono")) {
            val vector = parser.parse(File(drawable, "nod_mark_$variant.xml")).documentElement
            val group = vector.getElementsByTagName("group").item(0).attributes
            fun value(key: String) = group.getNamedItem("android:$key").nodeValue.toDouble()
            val scale = value("scaleX")
            val viewport = vector.getAttribute("android:viewportWidth").toDouble()
            // Source artwork including stroke: ring center (185, 201), dot center (316, 74).
            val bounds = mapOf("X" to (185 - 159.5 to 316 + 55.0), "Y" to (74 - 55.0 to 201 + 159.5))
            for ((axis, range) in bounds) {
                assertEquals(scale, value("scale$axis"), 0.0)
                assertEquals((range.first + range.second) / 2, value("pivot$axis"), 0.01)
                assertEquals(320.0, value("pivot$axis") + value("translate$axis"), 0.01)
                // Launchers show the middle 72dp of the 108dp layer.
                val margin = (72 - (range.second - range.first) * scale * 108 / viewport) / 2 / 72
                assertTrue("$variant $axis $margin", margin in 0.18..0.22)
            }
            val ring = hypot(185 - value("pivotX"), 201 - value("pivotY")) + 159.5
            val dot = hypot(316 - value("pivotX"), 74 - value("pivotY")) + 55
            assertTrue(maxOf(ring, dot) * scale * 108 / viewport < 33)
            val paths = vector.getElementsByTagName("path")
            val fill = paths.item(1).attributes.getNamedItem("android:fillColor").nodeValue
            assertEquals(if (variant == "mono") "#FFFFFF" else "@color/nod_pink", fill)
            // The ring is one full uncut circle in every variant; the dot overlaps it at the
            // top right. No arc gap/notch where the dot sits, mono included.
            assertEquals("@string/nod_ring_path", paths.item(0).attributes.getNamedItem("android:pathData").nodeValue)
            assertEquals("@string/nod_dot_path", paths.item(1).attributes.getNamedItem("android:pathData").nodeValue)
        }
        // The notification/status mark is the same full ring and overlapping dot.
        val status = parser.parse(File(drawable, "nod_status.xml")).documentElement
        val statusPaths = status.getElementsByTagName("path")
        assertEquals("@string/nod_ring_path", statusPaths.item(0).attributes.getNamedItem("android:pathData").nodeValue)
        assertEquals("@string/nod_dot_path", statusPaths.item(1).attributes.getNamedItem("android:pathData").nodeValue)
    }
}
