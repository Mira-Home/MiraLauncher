package app.miralauncher.settings

import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.DefaultItemAnimator

/**
 * A list of settings that is built anew whenever one of them shows or hides others, without being drawn anew: a new screen would throw away every
 * row, which is seen as a flash. So the screen stays, and Android compares what it held with what it holds now, for which it has to be told what a
 * row is known by. Those that were there before keep their place and what is drawn of them, and get the new setting put into them.
 */
fun PreferenceFragmentCompat.emptied(): PreferenceScreen {
    preferenceScreen?.let { it.removeAll(); return it }
    preferenceManager.preferenceComparisonCallback = Rows
    // By number, every setting that is built anew would count as another one.
    return preferenceManager.createPreferenceScreen(requireContext()).also { it.setShouldUseGeneratedIds(false); preferenceScreen = it }
}

/** Rows come, go and move, but one that only shows something else is not faded into itself. */
fun calm() = DefaultItemAnimator().apply { supportsChangeAnimations = false }

private object Rows : PreferenceManager.PreferenceComparisonCallback() {
    /** Not by their key: the sizes of two shapes are two settings, but one row, which then shows the other. */
    override fun arePreferenceItemsTheSame(a: Preference, b: Preference) =
        a === b || a is SortRow && b is SortRow && a.id == b.id || a !is SortRow && a.javaClass == b.javaClass && a.layoutResource == b.layoutResource && a.widgetLayoutResource == b.widgetLayoutResource && a.title?.toString() == b.title?.toString()
    /** What a row does when it is tapped belongs to the setting it was made for, so each has to be told about its new one, even if both look the same. */
    override fun arePreferenceContentsTheSame(a: Preference, b: Preference) = false
}
