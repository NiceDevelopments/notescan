package com.nicedevelopments.vomblatt.model

import com.nicedevelopments.vomblatt.data.ImportException
import com.nicedevelopments.vomblatt.data.Library
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** MusicXML einlesen: gepackt (.mxl), andere Zeichensätze, unbrauchbare Dateien. */
class ImportTest {
    private fun xml(enc: String) = """<?xml version="1.0" encoding="$enc"?><score-partwise><work><work-title>Übung für Élise</work-title></work><part-list><score-part id="P1"><part-name/></score-part></part-list><part id="P1"><measure number="1"><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes><note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration><type>whole</type></note></measure></part></score-partwise>"""

    private fun title(bytes: ByteArray) = MusicXml.parse(Library.readMusicXml(bytes).byteInputStream(), "?").title

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun encodings() {
        assertEquals("Übung für Élise", title(xml("UTF-8").toByteArray()))
        assertEquals("Übung für Élise", title(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + xml("UTF-8").toByteArray()))
        assertEquals("Übung für Élise", title(xml("UTF-16").toByteArray(Charsets.UTF_16)))
        assertEquals("Übung für Élise", title(xml("ISO-8859-1").toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun packed() {
        val container = """<container><rootfiles><rootfile full-path="noten/stueck.xml"/></rootfiles></container>""".toByteArray()
        assertEquals("Übung für Élise", title(zip("META-INF/container.xml" to container, "anderes.xml" to "<x/>".toByteArray(), "noten/stueck.xml" to xml("UTF-8").toByteArray())))
        // ohne Inhaltsverzeichnis: die erste XML-Datei
        assertEquals("Übung für Élise", title(zip("stueck.musicxml" to xml("UTF-8").toByteArray())))
    }

    @Test
    fun useless() {
        assertThrows(ImportException::class.java) { Library.readMusicXml(zip("bild.jpg" to byteArrayOf(1, 2, 3))) }
        assertThrows(Exception::class.java) { title("kein xml".toByteArray()) }
    }
}
