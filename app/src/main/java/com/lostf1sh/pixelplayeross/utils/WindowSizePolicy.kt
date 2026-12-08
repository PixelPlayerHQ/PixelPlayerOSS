package com.lostf1sh.pixelplayeross.utils

import android.content.res.Configuration

/** Smallest screen width at which Android treats a display as a tablet or unfolded foldable. */
const val LargeScreenSmallestWidthDp = 600

/**
 * True for tablets and unfolded foldables, false for phones in any orientation.
 *
 * Uses the smallest width rather than the current width on purpose: a phone in landscape is
 * wider than the medium breakpoint but must not be treated as a large screen.
 */
fun Configuration.isLargeScreen(): Boolean = smallestScreenWidthDp >= LargeScreenSmallestWidthDp
