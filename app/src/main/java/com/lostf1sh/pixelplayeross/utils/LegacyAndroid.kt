package com.lostf1sh.pixelplayeross.utils

import android.os.Build

/**
 * True on Android 10 and older (API below 30).
 *
 * The app targets Android 11+ and keeps its original code paths there. Everything added to support
 * minSdk 26 (legacy storage, tracing, signature and layout fallbacks) must sit behind this check, so
 * Android 11+ never takes the compatibility path. See [isAndroid10] for the one place that needs the
 * exact version.
 */
val isLegacyAndroid: Boolean
    get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

/** True only on Android 10, where scoped storage asks for consent per file through an exception. */
val isAndroid10: Boolean
    get() = Build.VERSION.SDK_INT == Build.VERSION_CODES.Q
