package com.hinnka.mycamera.utils

import android.annotation.SuppressLint
import android.util.Half

/** Decodes an IEEE 754 binary16 bit pattern, not the numeric value of a signed short. */
// ResourceTypeDetector.checkHalfFloat walks into the enclosing Float-returning call and
// incorrectly diagnoses Half.toFloat itself as numeric widening. Keep that exception at
// this conversion boundary; callers still get the normal HalfFloat checks.
@SuppressLint("HalfFloat")
internal fun halfBitsToFloat(bits: Short): Float = Half.toFloat(bits)
