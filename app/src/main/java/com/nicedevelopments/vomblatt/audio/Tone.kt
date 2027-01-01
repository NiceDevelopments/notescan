package com.nicedevelopments.vomblatt.audio

/** Ein Anschlag in der Aufzeichnung ([PianoEngine.record]), in Sekunden; [second]: linke Hand oder untere Stimme, [band]: Begleitung. */
class Tone(val midi: Int, val from: Double, val to: Double, val second: Boolean, val band: Boolean)
