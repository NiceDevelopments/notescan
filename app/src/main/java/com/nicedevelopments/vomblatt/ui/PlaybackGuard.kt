package com.nicedevelopments.vomblatt.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nicedevelopments.vomblatt.audio.PianoEngine

/**
 * Gutes Benehmen beim Abspielen: andere Musik verstummt, solange gespielt wird; bei einem Anruf, beim Abziehen des
 * Kopfhörers und wenn die App in den Hintergrund geht, hält die Wiedergabe an.
 */
@Composable
fun PlaybackGuard(engine: PianoEngine, playing: Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) engine.pause() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    DisposableEffect(playing) {
        if (!playing) return@DisposableEffect onDispose { }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { change ->
                // kurze Hinweistöne (…CAN_DUCK) senkt Android selbst ab
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) engine.pause()
            }.build()
        am.requestAudioFocus(request)
        val unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { engine.pause() } }
        ContextCompat.registerReceiver(context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(unplugged) }; am.abandonAudioFocusRequest(request) }
    }
}
