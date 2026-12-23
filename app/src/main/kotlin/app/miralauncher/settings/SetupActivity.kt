package app.miralauncher.settings

import android.content.Intent
import app.miralauncher.LongScreenshots
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.dp

/** The first minutes with Mira: bring a backup, or choose the few things that change the most, then what Mira may do. Each step can be skipped. */
class SetupActivity : AppCompatActivity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    private var step = 0
    /** Where the search bar was before. */
    private lateinit var bar: String
    /** A backup brings everything but the permissions, which only the user of this phone can give. */
    private val import = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == RESULT_OK) { bar = App.of(this).prefs[P.searchBar]; go(PAGES.size) } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); showWallpaper()
        supportActionBar?.hide()
        fitSystemBars(findViewById(android.R.id.content))
        step = state?.getInt("step") ?: 0; bar = state?.getString("bar") ?: App.of(this).prefs[P.searchBar]
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() { if (step == 0) finish() else go(step - 1) } })
        go(step)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("step", step); o.putString("bar", bar) }

    private fun words(s: Int, size: Float) = TextView(this).apply { text = str(s); textSize = size; setPadding(dp(24), dp(if (size > 20) 28 else 8), dp(24), dp(4)) }

    private fun go(to: Int) {
        if (to > PAGES.size) return done()
        step = to
        // A page kept from before the screen turned would have nowhere to go.
        supportFragmentManager.findFragmentById(R.id.setup_page)?.let { supportFragmentManager.beginTransaction().remove(it).commitNow() }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(column)
        if (to == 0) {
            column.gravity = Gravity.CENTER_VERTICAL
            column.addView(words(R.string.welcome_title, 30f)); column.addView(words(R.string.welcome_text, 16f))
            column.addView(buttons(R.string.import_backup, { import.launch(Intent(this, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_SETUP, true)) }, R.string.start_fresh) { go(1) })
            return
        }
        val (page, title) = PAGES[to - 1]
        column.addView(words(title, 26f)); column.addView(words(R.string.setup_later, 14f))
        column.addView(FrameLayout(this).apply { id = R.id.setup_page }, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(buttons(R.string.skip_rest, ::done, if (to == PAGES.size) R.string.done else R.string.next) { go(step + 1) })
        supportFragmentManager.beginTransaction().replace(R.id.setup_page, Page().apply { arguments = Bundle().apply { putString("page", page) } }).commitNow()
    }

    private fun buttons(one: Int, first: () -> Unit, two: Int, second: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.END; setPadding(dp(16), dp(12), dp(16), dp(12))
        addView(Button(context, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply { text = str(one); isAllCaps = false; setOnClickListener { first() } })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(Button(context).apply { text = str(two); isAllCaps = false; setOnClickListener { second() } })
    }

    private fun done() {
        val app = App.of(this)
        // The bar put on the first page would otherwise be a second one. If nothing was changed here, it is there on purpose.
        if (app.prefs[P.searchBar].let { it != "WIDGET" && it != bar }) app.store.items.filter { it.type == ItemType.SEARCH_BAR }.forEach(app.store::delete)
        app.changed(); finish()
    }

    companion object { val PAGES = listOf("setup_icons" to R.string.setup_icons, "setup_search" to R.string.search, "setup_drawer" to R.string.action_app_drawer, "setup_permissions" to R.string.page_permissions) }
}
