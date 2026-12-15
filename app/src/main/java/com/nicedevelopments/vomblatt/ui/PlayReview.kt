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

/**
 * Googles Bewertungskarte (In-App Review), freigegeben von Gideon am 13.12.2026 – für alle Apps gleich.
 *
 * - **Nur Googles Karte**, keine Vorfrage, kein eigener Dialog (Google-Richtlinie).
 * - Auslöser: nach dem **3. erfolgreich erkannten Stück** (das Ergebnis wird gerade angezeigt, die Wiedergabe läuft
 *   noch nicht), frühestens **3 Tage nach der Installation**.
 * - Zweites Mal frühestens **90 Tage** nach dem ersten und nur nach weiteren Erkennungen, danach nie wieder.
 * - Der Merker wird beim Auslösen sofort gespeichert (die Karte meldet nicht, ob sie erschien).
 * - Debug-Build: `FakeReviewManager` (zeigt nichts, Log `adb logcat -s PlayReview`).
 *   Prüfen ohne 3 Tage Warten: Datei `files/review_now` im App-Speicher der Testfassung.
 */
object PlayReview {
    private const val TAG = "PlayReview"
    private const val DAY = 24L * 60 * 60 * 1000
    private const val MIN_RECOGNITIONS = 3
    private const val MIN_INSTALLED = 3 * DAY
    private const val AGAIN_AFTER = 90 * DAY

    /** Nach jeder erfolgreichen Erkennung aufrufen (das Stück wird gerade geöffnet). */
    fun afterRecognition(activity: Activity) {
        runCatching {
            val prefs = activity.getSharedPreferences("app", Context.MODE_PRIVATE)
            val count = prefs.getInt("recognized", 0) + 1
            prefs.edit().putInt("recognized", count).apply()
            if (count < MIN_RECOGNITIONS) return
            val now = System.currentTimeMillis()
            val installed = activity.packageManager.getPackageInfo(activity.packageName, 0).firstInstallTime
            val force = BuildConfig.DEBUG && java.io.File(activity.filesDir, "review_now").exists()
            if (!force && now - installed < MIN_INSTALLED) return
            val first = prefs.getLong("reviewAsked1", 0L)
            when {
                first == 0L ->
                    prefs.edit().putLong("reviewAsked1", now).putInt("reviewCount1", count).commit()
                prefs.getLong("reviewAsked2", 0L) == 0L &&
                    (force || now - first >= AGAIN_AFTER) && count > prefs.getInt("reviewCount1", 0) ->
                    prefs.edit().putLong("reviewAsked2", now).commit()
                else -> return
            }
            launch(activity)
        }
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
