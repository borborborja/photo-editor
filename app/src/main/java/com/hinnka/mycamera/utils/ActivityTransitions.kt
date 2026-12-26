package com.hinnka.mycamera.utils

import android.app.Activity
import android.os.Build

/** Close transient permission and shortcut activities without animating a blank window. */
internal fun Activity.finishWithoutAnimation() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
    finish()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        @Suppress("DEPRECATION") // API 30–33 require this call immediately after finish.
        overridePendingTransition(0, 0)
    }
}
