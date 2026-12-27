package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.ChordEye
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/**
 * Akkordsymbole im Bild. akkorde.png: Ausschnitte der eigenen Prüfblätter (tools/make_flat_test.py) als Foto, scharf und unscharf; akkorde.txt:
 * gedrucktes Symbol und der Kasten l, t, r, b, wie ihn die Texterkennung auf dem Pixel geliefert hat.
 */
class ChordLookTest {
    private val eye = ChordEye(File("src/main/assets/chords.bin").readBytes())

    @Test fun zeichen_hinter_dem_buchstaben() {
        val img = ImageIO.read(javaClass.getResourceAsStream("/chords/akkorde.png")!!)
        val lines = javaClass.getResourceAsStream("/chords/akkorde.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(lines.size >= 40)
        for (z in lines) {
            val p = z.split(' '); val (l, t, r, b) = p.drop(1).map { it.toFloat() }
            val k = eye.look(img.width, img.height, l, t, r, b) { x, y, w, h -> IntArray(w * h) { img.raster.getSample(x + it % w, y + it / w, 0) } }!!
            assertEquals(z, p[0][0], k.root)
            assertTrue("$z: $k", if (p[0].getOrNull(1) == 'b') k.flat > 0.5f else k.flat < 0.5f)
        }
    }

    @Test fun leeres_papier() = assertNull(eye.look(200, 100, 40f, 40f, 60f, 60f) { _, _, w, h -> IntArray(w * h) { 200 } })
}
