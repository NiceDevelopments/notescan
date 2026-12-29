package com.nicedevelopments.vomblatt.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.play.core.review.ReviewManager
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.play.core.review.testing.FakeReviewManager
import com.nicedevelopments.vomblatt.BuildConfig

/** Welche Bewertungsfrage jetzt fällig ist. */
enum class ReviewAsk { NONE, PLAY_CARD, OWN_DIALOG }

/**
 * Die Bitte um eine Bewertung, höchstens zweimal: erst Googles Karte (In-App Review), später der eigene Dialog
 * „App bewerten?“ wie in Harmonica Cheatsheet ([RatingDialog], Gideon 29.12.2026).
 *
 * - Zeitpunkt (Gideon 29.12.2026): nicht mehr gleich nach der Erkennung, sondern wenn jemand ein fotografiertes Stück
 *   mindestens [MIN_LISTENED] gehört hat und darin kaum Takte mit rotem Punkt stehen – am Ende des Stücks oder beim
 *   Zurückgehen in die Bibliothek, nie mitten im Spielen.
 * - Ab [MIN_RECOGNITIONS] erkannten Stücken, frühestens 3 Tage nach der Installation.
 * - Zweites Mal frühestens 90 Tage nach dem ersten und nur nach weiteren Erkennungen, danach nie wieder. Wer schon
 *   über die App auf der Bewertungsseite war, wird nicht noch einmal gefragt.
 * - **Keine Frage nach dem Gefallen:** Vorsortieren verbietet Google, deshalb fragt der Dialog neutral.
 * - Der Merker wird beim Auslösen sofort gespeichert (die Karte meldet nicht, ob sie erschien).
 * - Debug-Build: `FakeReviewManager` (zeigt nichts, Log `adb logcat -s PlayReview`).
 *   Prüfen ohne Warten: Datei `files/review_now` im App-Speicher der Testfassung.
 */
object PlayReview {
    private const val TAG = "PlayReview"
    private const val DAY = 24L * 60 * 60 * 1000
    private const val MIN_RECOGNITIONS = 3
    private const val MIN_INSTALLED = 3 * DAY
    private const val AGAIN_AFTER = 90 * DAY
    const val MIN_LISTENED = 20_000L

    /** Ein Besuch in einem Stück: wie lange es lief und wie viele seiner [bars] Takte nicht aufgehen ([odd]). */
    class Visit(val photo: Boolean) {
        var bars = 0
        var odd = 0
        private var ms = 0L
        private var since = 0L
        fun playing(on: Boolean, now: Long) {
            if (since != 0L) ms += now - since
            since = if (on) now else 0L
        }
        fun listened(now: Long): Long = ms + if (since != 0L) now - since else 0L
    }

    /** Das Stück, das gerade offen ist oder eben geschlossen wurde. */
    var visit: Visit? = null

    /** Der eigene Dialog ist offen. */
    val dialog = androidx.compose.runtime.mutableStateOf(false)

    /** Höchstens jeder zehnte Takt mit rotem Punkt, einer ist immer erlaubt. */
    fun readWell(bars: Int, odd: Int): Boolean = bars > 0 && odd <= maxOf(1, bars / 10)

    /** Reine Entscheidung; Zeiten in Millisekunden, [first]/[second] = wann schon gefragt wurde (0 = nie). */
    fun due(
        recognized: Int, listened: Long, bars: Int, odd: Int, sinceInstall: Long, now: Long,
        first: Long, recognizedAtFirst: Int, second: Long, inStore: Boolean,
    ): ReviewAsk = when {
        recognized < MIN_RECOGNITIONS || listened < MIN_LISTENED || !readWell(bars, odd) || sinceInstall < MIN_INSTALLED -> ReviewAsk.NONE
        first == 0L -> ReviewAsk.PLAY_CARD
        second == 0L && !inStore && now - first >= AGAIN_AFTER && recognized > recognizedAtFirst -> ReviewAsk.OWN_DIALOG
        else -> ReviewAsk.NONE
    }

    /** Nach jeder erfolgreichen Erkennung aufrufen; zählt nur. */
    fun afterRecognition(context: Context) {
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        prefs.edit().putInt("recognized", prefs.getInt("recognized", 0) + 1).apply()
    }

    /** Am Ende eines Stücks und beim Zurückgehen in die Bibliothek aufrufen: fragt, wenn es an der Zeit ist. */
    fun afterListening(activity: androidx.activity.ComponentActivity) {
        runCatching {
            val v = visit ?: return
            if (!v.photo || !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
            val prefs = activity.getSharedPreferences("app", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val installed = activity.packageManager.getPackageInfo(activity.packageName, 0).firstInstallTime
            val force = BuildConfig.DEBUG && java.io.File(activity.filesDir, "review_now").exists()
            val count = prefs.getInt("recognized", 0)
            val first = prefs.getLong("reviewAsked1", 0L)
            val listened = v.listened(android.os.SystemClock.elapsedRealtime())
            val ask = due(
                count, listened, v.bars, v.odd, if (force) MIN_INSTALLED else now - installed, now,
                if (force && first != 0L) 1L else first, prefs.getInt("reviewCount1", 0),
                prefs.getLong("reviewAsked2", 0L), prefs.getBoolean("reviewStore", false),
            )
            if (BuildConfig.DEBUG) Log.d(TAG, "gehört ${listened / 1000} s, ${v.odd} von ${v.bars} Takten gehen nicht auf, $count erkannt: $ask")
            when (ask) {
                ReviewAsk.NONE -> return
                ReviewAsk.PLAY_CARD -> {
                    prefs.edit().putLong("reviewAsked1", now).putInt("reviewCount1", count).commit()
                    launch(activity)
                }
                ReviewAsk.OWN_DIALOG -> {
                    prefs.edit().putLong("reviewAsked2", now).commit()
                    dialog.value = true
                }
            }
        }
    }

    /** Zur Bewertungsseite dieser App; danach fragt die App nicht mehr von sich aus. */
    fun rate(context: Context) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putBoolean("reviewStore", true).apply()
        openStore(context, PACKAGE, reviews = true)
    }

    private fun launch(activity: Activity) {
        runCatching {
            val manager: ReviewManager =
                if (BuildConfig.DEBUG) FakeReviewManager(activity) else ReviewManagerFactory.create(activity)
            manager.requestReviewFlow().addOnCompleteListener { request ->
                if (request.isSuccessful) {
                    runCatching {
                        manager.launchReviewFlow(activity, request.result).addOnCompleteListener {
                            if (BuildConfig.DEBUG) Log.d(TAG, "Bewertungskarte durchlaufen")
                        }
                    }
                } else if (BuildConfig.DEBUG) Log.d(TAG, "Anfrage gescheitert", request.exception)
            }
            if (BuildConfig.DEBUG) Log.d(TAG, "Bewertungskarte angefragt")
        }
    }

    /** Play-Seite einer App öffnen (Play-Store-App, sonst Browser). */
    fun openStore(context: Context, pkg: String, reviews: Boolean = false) {
        val q = "id=$pkg" + if (reviews) "&showAllReviews=true" else ""
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    const val PACKAGE = "com.nicedevelopments.vomblatt"
}
