package com.nicedevelopments.vomblatt.recognize

import android.content.res.AssetManager

/** Die Netze der Erkennung liegen unkomprimiert in der APK; der Rechenkern (src/main/cpp, vomblatt_netz.py) liest sie direkt daraus. */
object ModelFiles {
    @Volatile lateinit var assets: AssetManager

    /** Wird aus Python aufgerufen: [Dateinummer, Anfang, Länge] einer Datei in der APK; Python schließt sie. */
    @JvmStatic
    fun open(path: String): LongArray = assets.openFd(path).use {
        longArrayOf(it.parcelFileDescriptor.dup().detachFd().toLong(), it.startOffset, it.declaredLength)
    }
}
