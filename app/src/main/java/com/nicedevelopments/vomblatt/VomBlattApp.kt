package com.nicedevelopments.vomblatt

import android.app.Application
import com.nicedevelopments.vomblatt.audio.PianoEngine
import com.nicedevelopments.vomblatt.data.Library
import com.nicedevelopments.vomblatt.recognize.Recognizer

class VomBlattApp : Application() {
    val library by lazy { Library(this) }
    val engine by lazy { PianoEngine(this) }
    val recognizer by lazy { Recognizer.create(this) }
    val reader by lazy { com.nicedevelopments.vomblatt.recognize.PageReader(recognizer) }
    val pro by lazy { com.nicedevelopments.vomblatt.pro.ProBilling(this) }

    /** Zählt hoch, wenn sich die Bibliothek im Hintergrund geändert hat. */
    val libraryVersion = kotlinx.coroutines.flow.MutableStateFlow(0)

    override fun onCreate() {
        super.onCreate()
        pro.start()
        Thread {
            if (Demo.seedIfNeeded(this)) libraryVersion.value++
            // aufgenommene Fotos liegen nach der Erkennung beim Stück; was hier älter als ein Tag ist, braucht niemand mehr
            val old = System.currentTimeMillis() - 24 * 3600_000L
            java.io.File(cacheDir, "capture").listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        }.start()
    }
}
