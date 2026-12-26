package com.hinnka.mycamera.gallery

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Permission to browse MediaStore is separate from document grants in the editor. */
internal enum class GalleryMediaAccess {
    None,
    Limited,
    Full;

    companion object {
        fun permissions(): Array<String> =
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
                else -> arrayOf(READ_EXTERNAL_STORAGE)
            }

        fun current(context: Context): GalleryMediaAccess {
            fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return if (granted(READ_EXTERNAL_STORAGE)) Full else None
            }
            val images = granted(READ_MEDIA_IMAGES)
            val video = granted(READ_MEDIA_VIDEO)
            return when {
                images && video -> Full
                images || video -> Limited
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && granted(READ_MEDIA_VISUAL_USER_SELECTED) ->
                    Limited
                else -> None
            }
        }
    }
}

/** A media item can be recreated with fresh metadata while it is selected. Its ID is stable. */
internal fun toggleVisibleSelection(visible: List<MediaData>, selected: List<MediaData>): List<MediaData> {
    if (visible.size != selected.size) return visible
    val current = selected.mapTo(hashSetOf()) { it.id }
    return if (visible.all { it.id in current }) emptyList() else visible
}
