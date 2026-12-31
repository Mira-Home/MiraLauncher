package androidx.preference

import android.annotation.SuppressLint

/**
 * The rows of a page of settings, which can take on a new order at once. Android's own do that in their next turn, and a fast finger that drags one of
 * them is somewhere else by then. This is in Android's package, as only what is in there may ask for it.
 */
@SuppressLint("RestrictedApi")
class PromptAdapter(all: PreferenceGroup) : PreferenceGroupAdapter(all) {
    private var held = false
    /** Whatever [change] does to the order is seen when this is over. */
    fun now(change: () -> Unit) { held = true; try { change() } finally { held = false }; updatePreferences() }
    override fun onPreferenceHierarchyChange(p: Preference) { if (!held) super.onPreferenceHierarchyChange(p) }
}
