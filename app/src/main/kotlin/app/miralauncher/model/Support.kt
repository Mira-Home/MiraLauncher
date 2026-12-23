package app.miralauncher.model

import android.os.Build

/**
 * What only some of the supported Android versions can do. Settings and pickers leave out what this device cannot do.
 * SupportTest checks both sides of every limit.
 */
object Support {
    /** Locking and taking a screenshot through accessibility: Android 9. */
    const val ACCESSIBILITY_LOCK = 28
    /** A dark theme for the whole device: Android 10. */
    val systemNight get() = Build.VERSION.SDK_INT >= 29
    /** The wallpaper says whether dark icons can be read on it: Android 12. */
    val wallpaperContrast get() = Build.VERSION.SDK_INT >= 31
    /** Apps bring a one-colour icon: Android 13. */
    val themedIcons get() = Build.VERSION.SDK_INT >= 33

    /** The wallpaper tells its main colours: Android 8.1. */
    val wallpaperColors get() = Build.VERSION.SDK_INT >= 27

    /** One app may close another: up to Android 13. The only thing here that newer versions took away. */
    val closeApps get() = Build.VERSION.SDK_INT <= 33

    /** The actions to offer in a list. */
    val actions get() = Action.entries.filter { it.works }
}
