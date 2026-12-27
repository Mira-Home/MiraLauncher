package app.miralauncher.model

import android.os.Build
import androidx.annotation.StringRes
import app.miralauncher.R
import app.miralauncher.ui.Zoomer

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

    /** Something that works on some versions only: from [since], and up to [until]. [without] says what there is instead. */
    class Limit(@StringRes val name: Int, val since: Int = OLDEST, val until: Int = Int.MAX_VALUE, @StringRes val without: Int = 0) {
        fun works(sdk: Int = Build.VERSION.SDK_INT) = sdk in since..until
    }

    /** Every one of them, for the page about Android versions. docs/ANDROID_VERSIONS.md says the same; SupportTest compares the two. */
    val limits = listOfNotNull(
        Limit(R.string.wallpaper_colors, since = 27),
        Limit(R.string.action_lock_screen, since = ACCESSIBILITY_LOCK), Limit(R.string.action_screenshot, since = ACCESSIBILITY_LOCK),
        Limit(R.string.limit_night, since = 29, without = R.string.limit_night_without),
        Limit(R.string.limit_ended, since = 30), if (Zoomer.BUILT) Limit(R.string.wallpaper_zoom, since = 30) else null,
        Limit(R.string.limit_status_icons, since = 31, without = R.string.limit_status_icons_without),
        Limit(R.string.limit_widgets, since = 31, without = R.string.limit_widgets_without),
        Limit(R.string.limit_blur, since = 31, without = R.string.limit_blur_without),
        Limit(R.string.limit_bend, since = 33, without = R.string.limit_bend_without),
        Limit(R.string.themed_icons, since = 33), Limit(R.string.limit_language, since = 33, without = R.string.limit_language_without),
        Limit(R.string.limit_archived, since = 35), Limit(R.string.limit_private, since = 35),
        Limit(R.string.close_app, until = 33),
    )

    /** The oldest version Mira runs on. */
    const val OLDEST = 26
    /** Android's versions by the names people know, newest first. */
    val versions = linkedMapOf(37 to "17", 36 to "16", 35 to "15", 34 to "14", 33 to "13", 32 to "12L", 31 to "12", 30 to "11", 29 to "10", 28 to "9", 27 to "8.1", 26 to "8.0")
    fun version(sdk: Int) = versions[sdk] ?: Build.VERSION.RELEASE
}
