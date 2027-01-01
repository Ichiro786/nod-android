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
            assertTrue((1 - scale) / 2 in 0.18..0.22)
            for (axis in listOf("X", "Y")) {
                assertEquals(scale, value("scale$axis"), 0.0)
                assertEquals(320.0, value("pivot$axis") + value("translate$axis"), 0.0)
            }
            // Distances from the center of the 400-unit source artwork, including stroke.
            val ring = hypot(185.0 - 200, 201.0 - 200) + 133 + 53 / 2.0
            val dot = hypot(316.0 - 200, 74.0 - 200) + 55
            val viewport = vector.getAttribute("android:viewportWidth").toDouble()
            assertTrue(maxOf(ring, dot) * scale * 108 / viewport < 33)
            val paths = vector.getElementsByTagName("path")
            val fill = paths.item(1).attributes.getNamedItem("android:fillColor").nodeValue
            assertEquals(if (variant == "mono") "#FFFFFF" else "@color/nod_pink", fill)
            assertEquals("@string/nod_dot_path", paths.item(1).attributes.getNamedItem("android:pathData").nodeValue)
        }
    }
}
