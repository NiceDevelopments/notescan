package com.nicedevelopments.vomblatt.model

/** Zeitangaben in den Tests: 24 = ein Viertel. */
internal val Int.t: Int get() = this * (TPQ / 24)
