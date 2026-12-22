package org.quoinlauncher.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.ListView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.quoinlauncher.App
import org.quoinlauncher.R
import org.quoinlauncher.icons.IconPack
import org.quoinlauncher.model.Action
import org.quoinlauncher.model.Launchable
import org.quoinlauncher.model.Support
import org.quoinlauncher.str
import org.quoinlauncher.ui.dp

/** Chooses either something to open (action, app or shortcut) or an icon. */
class PickerActivity : AppCompatActivity() {
    private val app by lazy { App.of(this) }

    private val image = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try {
            val b = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, i, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(maxOf(1, maxOf(i.size.width, i.size.height) / 512))
            } else contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: throw IOException("not an image")
            finishIcon(b)
        } catch (_: IOException) { android.widget.Toast.makeText(this, str(R.string.image_unreadable), android.widget.Toast.LENGTH_SHORT).show() }
    }

    @Suppress("DEPRECATION")
    private val shortcut = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val i = r.data?.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT)
        if (r.resultCode == RESULT_OK && i != null) done(Launchable.Launch(i, r.data?.getStringExtra(Intent.EXTRA_SHORTCUT_NAME) ?: str(R.string.shortcut)))
        else if (r.resultCode == RESULT_OK) app.apps.launcherApps.getPinItemRequest(r.data)?.let { q ->
            q.shortcutInfo?.let { s -> if (q.isValid && q.accept()) done(Launchable.Shortcut(s.`package`, s.id, app.apps.profileOf(s.userHandle), (s.shortLabel ?: s.id).toString())) }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content))
        if (intent.getStringExtra(EXTRA_MODE) == ICON) iconSources() else targets()
    }

    private fun list(names: List<String>, f: (Int) -> Unit) = setContentView(ListView(this).apply {
        adapter = ArrayAdapter(this@PickerActivity, android.R.layout.simple_list_item_1, names); setOnItemClickListener { _, _, i, _ -> f(i) }
    })

    private fun targets() {
        title = str(R.string.choose_action)
        val actions = Support.actions
        list(listOf(str(R.string.none), str(R.string.open_app), str(R.string.open_shortcut)) + actions.map { str(it.label) }) { i ->
            when (i) {
                0 -> done(null)
                1 -> { title = str(R.string.choose_app); val a = app.apps.all; list(a.map { it.label }) { done(a[it].target) } }
                2 -> shortcuts()
                else -> actions[i - 3].let { a -> if (a == Action.GO_TO_PAGE) pageNumber() else done(Launchable.Do(a)) }
            }
        }
    }

    private fun pageNumber() {
        val f = android.widget.EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; hint = str(R.string.page_number) }
        AlertDialog.Builder(this).setView(f).setPositiveButton(android.R.string.ok) { _, _ -> done(Launchable.Do(Action.GO_TO_PAGE, f.text.toString().toIntOrNull() ?: 0)) }.show()
    }

    private fun shortcuts() {
        title = str(R.string.choose_shortcut)
        val makers = packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0).sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        val ready = app.apps.launcherApps.profiles.flatMap { u -> app.apps.profileOf(u).let { p -> app.apps.shortcuts(null, p).map { Launchable.Shortcut(it.`package`, it.id, p, (it.shortLabel ?: it.id).toString()) } } }
        val from = app.apps.all.associate { it.component.packageName to it.label }
        list(makers.map { str(R.string.with_ellipsis, it.loadLabel(packageManager)) } + ready.map { str(R.string.name_pair, from[it.pkg] ?: it.pkg, it.label) }) { i ->
            if (i >= makers.size) done(ready[i - makers.size])
            else try { shortcut.launch(Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(makers[i].activityInfo.packageName, makers[i].activityInfo.name)) }
            catch (_: SecurityException) { android.widget.Toast.makeText(this, str(R.string.app_disallows), android.widget.Toast.LENGTH_SHORT).show() }
            catch (_: android.content.ActivityNotFoundException) { }
        }
    }

    private fun done(t: Launchable?) { setResult(RESULT_OK, Intent().putExtra(RESULT_TARGET, t?.serialize().orEmpty())); finish() }

    private fun iconSources() {
        title = str(R.string.choose_icon)
        val packs = IconPack.installed(this).entries.toList()
        list(listOf(str(R.string.default_icon), str(R.string.image_from_device), str(R.string.icon_of_app)) + packs.map { it.value }) { i ->
            when (i) {
                0 -> { setResult(RESULT_OK, Intent()); finish() }
                1 -> image.launch("image/*")
                2 -> { val a = app.apps.all; grid(a.size, { app.icons.of(a[it]) }) { finishIcon(app.icons.of(a[it])) } }
                else -> IconPack.load(this, packs[i - 3].key)?.let { pack -> title = packs[i - 3].value; val n = pack.names()
                    grid(n.size, { pack.drawable(n[it])?.let(::bitmap) }) { x -> pack.drawable(n[x])?.let { finishIcon(bitmap(it)) } } }
            }
        }
    }

    private fun bitmap(d: android.graphics.drawable.Drawable): Bitmap {
        val s = app.icons.size
        return androidx.core.graphics.createBitmap(s, s).also { d.setBounds(0, 0, s, s); d.draw(android.graphics.Canvas(it)) }
    }

    private fun grid(n: Int, icon: (Int) -> Bitmap?, pick: (Int) -> Unit) = setContentView(GridView(this).apply {
        numColumns = GridView.AUTO_FIT; columnWidth = dp(72)
        adapter = object : ArrayAdapter<Int>(this@PickerActivity, 0, (0 until n).toList()) {
            override fun getView(i: Int, old: android.view.View?, parent: ViewGroup) = ((old as? ImageView) ?: ImageView(context).apply { layoutParams = android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72)); setPadding(dp(10), dp(10), dp(10), dp(10)) }).apply { setImageBitmap(icon(i)) }
        }
        setOnItemClickListener { _, _, i, _ -> pick(i) }
    })

    /** Kept small, as it is passed between activities and stored in the layout database. */
    private fun finishIcon(b: Bitmap) {
        val s = minOf(192f / maxOf(b.width, b.height), 1f)
        val small = Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
        val o = ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.PNG, 100, o)
        setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_ICON, o.toByteArray())); finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"; const val TARGET = "target"; const val ICON = "icon"
        const val RESULT_TARGET = "target"; const val RESULT_ICON = "icon"

        fun describe(c: Context, t: Launchable?): String = when (t) {
            null -> c.str(R.string.none)
            is Launchable.Do -> if (t.action == Action.GO_TO_PAGE && t.arg > 0) c.str(R.string.action_go_to_page_n, t.arg) else c.str(t.action.label)
            is Launchable.App -> App.of(c).apps.find(t)?.label ?: c.str(R.string.not_installed_suffix, t.component.packageName)
            is Launchable.Shortcut -> t.label
            is Launchable.Launch -> t.label.ifEmpty { c.str(R.string.shortcut) }
        }
    }
}
