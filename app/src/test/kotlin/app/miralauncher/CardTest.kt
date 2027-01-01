package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.*
import app.miralauncher.service.BadgeService
import app.miralauncher.service.Notice
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.CardsView
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.OwnFeed
import app.miralauncher.ui.SearchBar
import app.miralauncher.ui.SearchOverlay
import app.miralauncher.ui.drawerColumns
import com.google.android.libraries.launcherclient.ILauncherOverlay
import com.google.android.libraries.launcherclient.ILauncherOverlayCallback
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Cards, Mira's own feed page, and the guided setup. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class CardTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private fun target(pkg: String) = Launchable.parse("app:${key(pkg)}")!!

    @Test fun aCardKnowsWhenToShow() {
        val day = Card(shown = Card.HOURS, from = 8 * 60, to = 17 * 60); val night = day.copy(from = 22 * 60, to = 6 * 60)
        assertTrue(day.due(Card.Now(8 * 60, false, false))); assertFalse(day.due(Card.Now(17 * 60, false, false)))
        assertTrue(night.due(Card.Now(23 * 60, false, false))); assertTrue("past midnight", night.due(Card.Now(60, false, false))); assertFalse(night.due(Card.Now(12 * 60, false, false)))
        assertTrue(Card(shown = Card.HEADPHONES).due(Card.Now(0, true, false))); assertFalse(Card(shown = Card.HEADPHONES).due(Card.Now(0, false, true))); assertTrue(Card(shown = Card.CHARGING).due(Card.Now(0, false, true))); assertTrue(Card().due(Card.Now(0, false, false)))
    }

    /** Hours that run past midnight belong to the day on which they began. */
    @Test fun aCardKnowsItsDays() {
        val work = Card(days = setOf(1, 5)); assertTrue(work.due(Card.Now(0, day = 1))); assertFalse(work.due(Card.Now(0, day = 6))); assertTrue(Card().due(Card.Now(0, day = 6)))
        val late = Card(shown = Card.HOURS, from = 22 * 60, to = 6 * 60, days = setOf(5, 7))
        for ((day, hour, on) in listOf(Triple(5, 23, true), Triple(6, 3, true), Triple(5, 3, false), Triple(6, 23, false), Triple(1, 3, true), Triple(7, 3, false))) assertEquals("$day $hour", on, late.due(Card.Now(hour * 60, day = day)))
    }

    @Test fun cardsAreKept() {
        val all = listOf(Card("Train, \"home\"", target("t.a"), listOf(target("t.b"), Launchable.Do(Action.APP_DRAWER)), Card.HOURS, 60, 120), Card(days = setOf(2, 7), place = "x"), Card())
        assertEquals(all, Card.read(Card.write(all))); assertEquals("", Card.write(emptyList())); assertEquals(emptyList<Card>(), Card.read("nonsense"))
    }

    private fun phone() {
        install("t.music" to "Music", "t.pod" to "Podcasts", "t.map" to "Maps")
        p[P.cards] = Card.write(listOf(Card("On the way", target("t.map"), listOf(target("t.music"), target("t.pod"), Launchable.Do(Action.APP_DRAWER))), Card("Plugged in", target("t.pod"), shown = Card.HEADPHONES)))
    }

    @Test fun cardsShowInDrawerAndSearch() {
        phone()
        launcher { a -> a.openDrawer(); settle(); assertFalse("off until asked for", "On the way" in a.texts()) }
        p[P.cardPlaces] = setOf("DRAWER", "SEARCH")
        launcher { a ->
            a.openDrawer(); settle(); a.picture("cards-drawer"); assertTrue("On the way" in a.texts()); assertFalse("no headphones", "Plugged in" in a.texts())
            a.press("On the way"); assertEquals("the app was opened", 1, app.store.usage[key("t.map")]?.count)
            a.closeDrawer(); settle(); a.openSearch(); settle(); assertTrue("On the way" in a.texts())
        }
    }

    @Test fun whatIsPlayingShows() {
        phone(); p[P.cards] = ""; p[P.cardPlaces] = setOf("DRAWER"); p[P.cardMediaButtons] = setOf("SHARE", "SEARCH")
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, BadgeService::class.java).flattenToString())
        val c = MediaSession(app, "test").controller
        shadowOf(c).apply {
            setPackageName("t.music"); setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "A song").putString(MediaMetadata.METADATA_KEY_ARTIST, "A band").build())
        }
        shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(c)
        fun names(a: android.app.Activity) = a.shown().mapNotNull { it.contentDescription?.toString() }
        launcher { a -> a.openDrawer(); settle(); a.picture("media"); assertTrue("${a.texts()}", a.texts().containsAll(listOf("A song", "A band"))); assertTrue(names(a).containsAll(listOf(R.string.pause, R.string.next_track, R.string.previous_track, R.string.share).map(a::getString))) }
        p[P.cardMediaCompact] = true
        launcher { a -> a.openDrawer(); settle(); a.picture("media-small"); assertFalse(a.getString(R.string.previous_track) in names(a)) }
        p[P.cardMediaSkip] = setOf(key("t.music"))
        launcher { a -> a.openDrawer(); settle(); assertFalse("left out", "A song" in a.texts()) }
    }

    /** Some players tell every second how far they are, and one can end just as its card is made. */
    @Test fun aCardIsMadeAnewOnlyForWhatItShows() {
        phone(); p[P.cards] = ""; p[P.cardPlaces] = setOf("DRAWER")
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, BadgeService::class.java).flattenToString())
        val c = MediaSession(app, "test").controller; val s = shadowOf(c)
        fun plays(state: Int, at: Long) = PlaybackState.Builder().setState(state, at, 1f).build().also { s.setPlaybackState(it) }
        s.setPackageName("t.music"); plays(PlaybackState.STATE_PLAYING, 0); s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "A song").build())
        shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(c)
        launcher { a ->
            a.openDrawer(); settle(); fun card() = a.window.decorView.all().filterIsInstance<CardsView>().first().getChildAt(0)
            val was = card(); assertNotNull(was)
            for (at in 1..3) s.executeOnPlaybackStateChanged(plays(PlaybackState.STATE_PLAYING, at * 1000L)); settle(); assertSame("further into the song", was, card())
            s.executeOnPlaybackStateChanged(plays(PlaybackState.STATE_PAUSED, 4000)); settle(); assertNotSame("paused", was, card())
            s.setMetadata(null); s.executeOnPlaybackStateChanged(plays(PlaybackState.STATE_PLAYING, 0)); settle(); assertNull("nothing to show", card())
        }
    }

    private fun plays(pkg: String, long: Long, actions: Long, state: Int = PlaybackState.STATE_PLAYING): android.media.session.MediaController {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, BadgeService::class.java).flattenToString())
        return MediaSession(app, "test").controller.also { c ->
            shadowOf(c).apply {
                setPackageName(pkg); setPlaybackState(PlaybackState.Builder().setState(state, 65_000, 1f, android.os.SystemClock.elapsedRealtime()).setActions(actions).build())
                setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "A song").putString(MediaMetadata.METADATA_KEY_ARTIST, "A band").putLong(MediaMetadata.METADATA_KEY_DURATION, long).build())
            }
            shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(c)
        }
    }
    private fun android.app.Activity.bar() = shown().filterIsInstance<android.widget.SeekBar>().singleOrNull()
    private fun android.app.Activity.named(name: Int) = shown().firstOrNull { it.contentDescription == getString(name) }

    @Test fun theBarShowsHowFarTheTrackIs() {
        phone(); p[P.cards] = ""; p[P.cardPlaces] = setOf("DRAWER"); val c = plays("t.music", 245_000, PlaybackState.ACTION_SEEK_TO)
        launcher { a ->
            a.openDrawer(); settle(); a.picture("media-bar"); val bar = a.bar()!!
            assertEquals(245, bar.max); assertTrue("${bar.progress}", bar.progress in 65..70); assertTrue("${a.texts()}", "04:05" in a.texts()); assertTrue(bar.isEnabled)
            val was = bar.progress; shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5)); assertEquals("goes on by itself", was + 5, bar.progress)
            shadowOf(c).executeOnPlaybackStateChanged(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 200_000, 1f, android.os.SystemClock.elapsedRealtime()).setActions(0).build().also { shadowOf(c).setPlaybackState(it) }); settle()
            assertSame("the same card", bar, a.bar()); assertTrue("${bar.progress}", bar.progress in 200..202); assertFalse("this player cannot be moved", bar.isEnabled)
            a.closeDrawer(); settle(); val off = bar.progress; shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5)); assertEquals("nobody sees it", off, bar.progress)
        }
    }

    @Test fun pausedStaysWhereItIsAndARadioHasNoBar() {
        phone(); p[P.cards] = ""; p[P.cardPlaces] = setOf("DRAWER"); val c = plays("t.music", 245_000, PlaybackState.ACTION_SEEK_TO, PlaybackState.STATE_PAUSED)
        launcher { a -> a.openDrawer(); settle(); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5)); assertEquals(65, a.bar()!!.progress) }
        shadowOf(c).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Live").putLong(MediaMetadata.METADATA_KEY_DURATION, -1).build())
        launcher { a -> a.openDrawer(); settle(); assertTrue("Live" in a.texts()); assertNull(a.bar()) }
    }

    /** Also on the feed page, which another look for the home screen would close. */
    @Test fun theArrowMakesTheCardSmallerAndLargerAgain() {
        phone(); p[P.cards] = ""; p[P.feed] = OwnFeed.ID; p[P.cardMediaButtons] = setOf("SHARE", "SEARCH"); plays("t.music", 245_000, PlaybackState.ACTION_SEEK_TO)
        launcher { a ->
            a.openFeed(); settle(); val feed = a.shown().filterIsInstance<OwnFeed>().single(); assertNotNull(a.bar()); a.picture("media-feed")
            a.named(R.string.player_smaller)!!.performClick(); settle(); a.picture("media-feed-small")
            assertTrue(p[P.cardMediaCompact]); assertNull(a.bar()); assertEquals("still open", 1f, feed.progress); assertSame(feed, a.shown().filterIsInstance<OwnFeed>().single()); assertNull("no room", a.named(R.string.share))
            a.named(R.string.player_larger)!!.performClick(); settle(); assertFalse(p[P.cardMediaCompact]); assertNotNull(a.bar()); assertNotNull(a.named(R.string.share))
        }
    }

    @Test fun draggingTheBarDoesNotSwipeThePageAway() {
        phone(); p[P.cards] = ""; p[P.feed] = OwnFeed.ID; plays("t.music", 245_000, PlaybackState.ACTION_SEEK_TO, PlaybackState.STATE_PAUSED)
        launcher { a ->
            a.openFeed(); settle(); val feed = a.shown().filterIsInstance<OwnFeed>().single(); val bar = a.bar()!!
            val at = IntArray(2).also(bar::getLocationInWindow); val y = at[1] + bar.height / 2f; val t = android.os.SystemClock.uptimeMillis()
            fun finger(what: Int, x: Float, ms: Long) = a.window.decorView.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + ms, what, x, y, 0))
            finger(android.view.MotionEvent.ACTION_DOWN, at[0] + bar.width * .9f, 0)
            for (i in 1..8) finger(android.view.MotionEvent.ACTION_MOVE, at[0] + bar.width * (.9f - .1f * i), i * 30L)
            assertEquals("the page stays", 1f, feed.progress); assertTrue("${bar.progress}", bar.progress < 50)
            finger(android.view.MotionEvent.ACTION_UP, at[0] + bar.width * .1f, 300); assertEquals(1f, feed.progress)
        }
    }

    @Test fun theSearchButtonAsksThePlayerFirst() {
        phone(); p[P.cards] = ""; p[P.cardPlaces] = setOf("DRAWER"); p[P.cardMediaButtons] = setOf("SEARCH"); plays("t.music", 0, 0)
        launcher { a ->
            a.openDrawer(); settle(); a.named(R.string.search)!!.performClick(); settle()
            assertEquals("this one cannot be asked", android.content.Intent.ACTION_VIEW, shadowOf(a).nextStartedActivity.action)
            val name = ComponentName("t.music", "t.music.Find"); shadowOf(app.packageManager).run { addActivityIfNotPresent(name).exported = true; addIntentFilterForActivity(name, android.content.IntentFilter(android.content.Intent.ACTION_SEARCH)) }
            a.openDrawer(); settle(); a.named(R.string.search)!!.performClick(); settle()
            shadowOf(a).nextStartedActivity.let { assertEquals(name, it.component); assertEquals("A song – A band", it.getStringExtra("query")) }
        }
    }

    @Test fun theOwnFeedOpensAndCloses() {
        phone(); p[P.feed] = OwnFeed.ID; app.store.recordLaunch(key("t.music"))
        launcher { a ->
            a.openFeed(); settle(); a.picture("feed"); val feed = a.shown().filterIsInstance<OwnFeed>().single()
            assertEquals(1f, feed.progress); assertTrue("On the way" in a.texts())
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); assertEquals(0f, feed.progress); assertFalse("On the way" in a.texts())
            feed.start(); feed.scroll(.6f); feed.end(); settle(); assertEquals("half way is far enough", 1f, feed.progress)
            feed.scroll(.1f); feed.end(); settle(); assertEquals(0f, feed.progress)
        }
    }

    /** Only what is chosen is on Mira's own feed page. If that is nothing, it leads to where it is chosen. */
    @Test fun theOwnFeedShowsWhatIsChosen() {
        phone(); p[P.feed] = OwnFeed.ID; app.store.recordLaunch(key("t.pod"))
        org.robolectric.util.ReflectionHelpers.setStaticField(BadgeService::class.java, "notices", mapOf("t.map#-1" to listOf(Notice("k", "Turn left", null, true))))
        val more = app.getString(R.string.feed_shows)
        fun on(vararg parts: String): List<String> {
            p[P.feedParts] = parts.toSet(); var said = emptyList<String>()
            launcher { a -> a.openFeed(); settle(); val feed = a.shown().filterIsInstance<OwnFeed>().single(); val texts = feed.all().filter { it.isShown }.mapNotNull { (it as? android.widget.TextView)?.text?.toString() }
                said = listOfNotNull("CLOCK".takeIf { feed.all().any { it is android.widget.TextClock } }, "CARDS".takeIf { "On the way" in texts }, "APPS".takeIf { feed.all().any { it is IconView } && app.getString(R.string.frequent_apps) in texts }, "NOTICES".takeIf { "Turn left" in texts }, more.takeIf { it in texts })
                if (more in said) { feed.all().first { (it as? android.widget.TextView)?.text == more && it.isShown }.performClick(); assertEquals("home_feed", shadowOf(a).nextStartedActivity.getStringExtra(SettingsScreen.EXTRA_PAGE)) }
            }
            return said
        }
        try {
            val all = P.feedParts.default.toList(); assertEquals(all, on(*all.toTypedArray()))
            for (x in all) assertEquals(listOf(x), on(x)); for (x in all) assertEquals(all - x, on(*(all - x).toTypedArray()))
            assertEquals("nothing chosen", listOf(more), on()); p[P.cards] = ""; assertEquals("cards, but there are none", listOf(more), on("CARDS"))
        } finally { org.robolectric.util.ReflectionHelpers.setStaticField(BadgeService::class.java, "notices", emptyMap<String, List<Notice>>()) }
    }

    @Test fun theDateInTheSearchBarIsWrittenAsChosen() {
        phone(); p[P.searchBarButtons] = setOf("DATE"); p[P.dateFormat] = "MMMMd"; p[P.searchBar] = "DOCK_ABOVE"
        launcher { a -> val d = a.root.all().filterIsInstance<SearchBar>().single().all().filterIsInstance<android.widget.TextClock>().single(); assertEquals("MMMM d", d.format24Hour.toString()) }
    }

    @Test fun theOwnFeedCanHaveASearchBar() {
        phone(); p[P.feed] = OwnFeed.ID; p[P.feedParts] = setOf("SEARCH")
        launcher { a -> a.openFeed(); settle(); assertEquals(1, a.shown().filterIsInstance<OwnFeed>().single().all().count { it is SearchBar }) }
    }

    @Test fun theOwnFeedHasRowsOfShortcutsAndAColorOfItsOwn() {
        phone(); p[P.feed] = OwnFeed.ID; p[P.feedParts] = setOf("APPS", "SHORTCUTS"); p[P.feedColor] = 0xFF203040.toInt(); p[P.feedShortcutRows] = 2
        app.store.recordLaunch(key("t.music")); for (i in 1..12) app.store.recordLaunch(Launchable.Shortcut("t.pod", "s$i", -1, "Show $i").serialize())
        launcher { a ->
            a.openFeed(); settle(); a.picture("feed-shortcuts"); val feed = a.shown().filterIsInstance<OwnFeed>().single()
            assertEquals(1 + minOf(12, 2 * p.drawerColumns(a)), feed.all().count { it is IconView }); assertEquals(0xFF203040.toInt(), a.look.feed)
        }
    }

    /** Pushed aside or left where it is, and the search opens by itself each time the page comes, but not again when it closes. */
    @Test fun theOwnFeedSlidesOverAndOpensTheSearch() {
        phone(); p[P.feed] = OwnFeed.ID
        launcher { a -> a.openFeed(); settle(); assertTrue(a.root.all().first { it is GestureLayer }.translationX != 0f); assertFalse(a.shown().any { it is SearchOverlay }) }
        p[P.feedOver] = true; p[P.feedKeyboard] = true
        launcher { a ->
            a.openFeed(); settle(); assertEquals(0f, a.root.all().first { it is GestureLayer }.translationX); assertTrue(a.shown().any { it is SearchOverlay })
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); assertFalse(a.shown().any { it is SearchOverlay }); assertEquals(1f, a.shown().filterIsInstance<OwnFeed>().single().progress)
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); a.openFeed(); settle(); assertTrue(a.shown().any { it is SearchOverlay })
        }
    }

    /** Another app's feed is one more swipe away from Mira's own page. Back leads to that page first, the home button all the way. */
    @Test fun anotherFeedComesAfterTheOwnOne() {
        phone(); val feed = OtherFeed(); val at = ComponentName("t.feed", "t.feed.Page"); val pm = shadowOf(app.packageManager)
        install("t.feed" to "News")
        pm.addOrUpdateService(android.content.pm.ServiceInfo().apply { packageName = at.packageName; name = at.className; applicationInfo = app.packageManager.getApplicationInfo("t.feed", 0); metaData = android.os.Bundle().apply { putInt("service.api.version", 9) } })
        pm.addIntentFilterForService(at, android.content.IntentFilter("com.android.launcher3.WINDOW_OVERLAY").apply { addDataScheme("app") })
        shadowOf(app).setComponentNameAndServiceForBindService(at, feed); p[P.feed] = OwnFeed.ID; p[P.feedNext] = "t.feed"; p[P.feedTheme] = "DARK"
        launcher { a ->
            settle(); a.openFeed(); settle(); val own = a.root.all().filterIsInstance<OwnFeed>().single(); assertEquals(0f, own.translationX); assertEquals("told to be dark", true, feed.dark)
            val t = android.os.SystemClock.uptimeMillis(); val w = a.root.width
            fun touch(action: Int, x: Float) = android.view.MotionEvent.obtain(t, t + 50, action, x, 400f, 0).let { a.root.dispatchTouchEvent(it); it.recycle() }
            touch(0, w * .1f); touch(2, w * .3f); touch(2, w * .8f); settle(); assertTrue("${feed.at}", feed.at > .5f); assertTrue(own.translationX > 0f); touch(1, w * .8f); settle(); assertEquals(1f, feed.at)
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); assertEquals(0f, feed.at); assertEquals(1f, own.progress)
        }
    }
    private class OtherFeed : ILauncherOverlay.Stub() {
        private var to: ILauncherOverlayCallback? = null
        var at = 0f; var dark: Boolean? = null
        private fun go(x: Float) { at = x; to?.overlayScrollChanged(x) }
        private fun hello(c: ILauncherOverlayCallback) { to = c; c.overlayStatusChanged(1) }
        override fun startScroll() = Unit
        override fun onScroll(x: Float) = go(x)
        override fun endScroll() = go(if (at > .5f) 1f else 0f)
        override fun windowAttached(p: android.view.WindowManager.LayoutParams, c: ILauncherOverlayCallback, flags: Int) = hello(c)
        @Suppress("DEPRECATION")
        override fun windowAttached2(b: android.os.Bundle, c: ILauncherOverlayCallback) { dark = b.getParcelable<android.content.res.Configuration>("configuration")!!.isNight; hello(c) }
        private val android.content.res.Configuration.isNight get() = uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        override fun windowDetached(changing: Boolean) { to = null }
        override fun closeOverlay(flags: Int) = go(0f)
        override fun openOverlay(flags: Int) = go(1f)
        override fun onPause() = Unit
        override fun onResume() = Unit
        override fun requestVoiceDetection(start: Boolean) = Unit
        override fun getVoiceSearchLanguage() = ""
        override fun isVoiceDetectionRunning() = false
        override fun hasOverlayContent() = true
        override fun unusedMethod() = Unit
        override fun setActivityState(flags: Int) = Unit
        override fun startSearch(data: ByteArray, b: android.os.Bundle) = false
    }

    /** A folder that fills the screen can lie on a card, and near the lower end of the screen. */
    @Test fun aFullScreenFolderOnACard() {
        phone(); val f = Item(type = ItemType.FOLDER, title = "Trip", x = 0f, y = 0f).also(app.store::save); for ((r, n) in listOf("t.pod", "t.map").withIndex()) app.store.save(Item(title = n, customTitle = true, target = target(n), container = f.id, rank = r))
        p[P.folderStyle] = "IMMERSIVE"
        fun open(name: String): Pair<Int, Boolean> { var at = 0 to false
            launcher { a -> a.openFolder(app.store.items.first { it.id == f.id }, null); settle(); val w = a.shown().filterIsInstance<FolderWindow>().single()
                a.picture(name); at = w.panel.bottom to (w.panel.background != null) }
            return at }
        val (middle, bare) = open("folder-full"); assertFalse(bare); p[P.folderCard] = true; assertTrue(open("folder-card").second)
        p[P.folderLow] = true; assertTrue(open("folder-low").first > middle)
    }

    @Test fun anArrowShowsThatOneCanSwipeUp() {
        phone(); p[P.swipeArrow] = true
        launcher { a -> a.picture("swipe-arrow"); a.shown().single { it.contentDescription == app.getString(R.string.action_app_drawer) }.performClick(); settle(); assertTrue(a.shown().any { it is AppDrawer }) }
    }

    @Test fun anEmptyCardIsNotShown() {
        install("t.a" to "One"); p[P.cardPlaces] = setOf("DRAWER")
        fun cards(vararg c: Card): Int { p[P.cards] = Card.write(c.toList()); var n = -1; launcher { a -> a.openDrawer(); settle(); n = a.window.decorView.all().filterIsInstance<CardsView>().first().childCount }; return n }
        assertEquals(0, cards(Card())); assertEquals(0, cards(Card(" "))); assertEquals("those with something on them", 2, cards(Card("Words"), Card(), Card(buttons = listOf(target("t.a")))))
    }

    @Test fun cardsAreMadeInSettings() {
        install("t.a" to "One")
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "cards")).use { s -> s.onActivity { a ->
            settle(); fun screen() = (a.supportFragmentManager.fragments.last() as androidx.preference.PreferenceFragmentCompat).preferenceScreen
            fun every(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) every(it) else listOf(it) }
            fun tap(name: String) { every(screen()).first { it.title == name }.performClick(); settle() }
            val one = app.getString(R.string.card_n, 1)
            tap(app.getString(R.string.new_card)); assertEquals(1, Card.read(p[P.cards]).size); assertEquals("its own page", one, a.title); a.picture("card-page")
            a.supportFragmentManager.popBackStack(); settle(); assertEquals(app.getString(R.string.card_empty), every(screen()).first { it.title == one }.summary); tap(one)
            p[P.cards] = Card.write(listOf(Card("", target("t.a"), listOf(target("t.a"))), Card("Music", null, emptyList(), shown = Card.HEADPHONES)))
            a.supportFragmentManager.popBackStack(); settle(); a.picture("cards-settings")
            val lines = every(screen()); assertEquals("a line for each", 1, lines.count { it.title == one })
            assertEquals("One · " + app.getString(R.string.card_always), lines.first { it.title == one }.summary)
            tap("Music"); assertEquals("Music", a.title); tap(app.getString(R.string.remove_card))
            assertEquals("back to the list, with the other left", listOf(""), Card.read(p[P.cards]).map { it.title }); assertTrue(every(screen()).none { it.title == "Music" }); assertEquals(app.getString(R.string.page_cards), a.title)
        } }
    }

    @Test fun folderSettingsShowAFolder() {
        install("t.a" to "One", "t.b" to "Two", "t.c" to "Three", "t.d" to "Four", "t.e" to "Five")
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "folders")).use { s -> s.onActivity { a ->
            settle(); a.picture("page-folders")
            fun folder() = a.findViewById<IconView>(R.id.sample_folder)
            assertEquals(4, folder().folder!!.size); assertTrue(folder().isShown && folder().width > 0)
            p[P.folderIconShape] = "HEXAGON"; settle(); assertEquals("follows the settings", "HEXAGON", folder().folderLook!!.shape)
            p[P.folderIconShape] = "NONE"; settle(); a.picture("page-folders-none")
        } }
    }

    @Test fun theRealThingIsOneTapAway() {
        install("t.a" to "One")
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer")).use { s -> s.onActivity { a ->
            settle(); a.press(R.string.full_preview)
            val i = shadowOf(a).nextStartedActivity; assertEquals("drawer", i.getStringExtra(LauncherActivity.EXTRA_PREVIEW)); assertTrue(a.isFinishing)
        } }
        p[P.onboarded] = true
        for (page in listOf("drawer", "home")) ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, page).putExtra(LauncherActivity.EXTRA_AT, 3)).use { s -> s.onActivity { a ->
            settle(); a.picture("preview-$page"); assertEquals(page == "drawer", a.shown().any { it is AppDrawer })
            if (page == "home") a.press(R.string.back_to_settings) else a.onBackPressedDispatcher.onBackPressed(); settle()
            val i = shadowOf(a).nextStartedActivity; assertEquals(page, i.getStringExtra(SettingsScreen.EXTRA_PAGE)); assertEquals(3, i.getIntExtra(SettingsScreen.EXTRA_AT, 0))
            assertNull("the button is gone", a.findViewById(R.id.way_back))
        } }
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "dock").putExtra(SettingsScreen.EXTRA_AT, 3)).use { s -> s.onActivity { a ->
            settle(); assertEquals(app.getString(R.string.page_dock), a.title)
            val m = a.shown().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first().layoutManager as androidx.recyclerview.widget.LinearLayoutManager; assertEquals("the same row is first", 3, m.findFirstVisibleItemPosition()); a.onBackPressedDispatcher.onBackPressed(); settle(); assertEquals("the list of pages is behind it", app.getString(R.string.settings_name), a.title)
        } }
    }

    @Test fun previewsShowTheUsersOwn() {
        install("t.a" to "One", "t.b" to "Two", "t.c" to "Three")
        app.store.save(Item(container = Box.DOCK, x = 1f, title = "Phone", customTitle = true, target = target("t.b")))
        p[P.dockColor] = 0x66FF0000; p[P.dockRadius] = 20
        for (page in listOf("dock", "drawer", "home", "packs")) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { a ->
            settle(); a.picture("sample-$page")
            fun icons() = a.shown().filterIsInstance<IconView>().map { it.label }
            when (page) {
                "dock" -> {
                    assertEquals(listOf("Phone"), icons())
                    fun height() = a.findViewById<android.view.View>(R.id.sample_dock).height
                    val was = height(); p[P.dockCell.iconScale] = 200; p[P.dockCell.matchDesktop] = false; settle(); assertTrue("at once", height() > was)
                }
                "packs" -> assertEquals(listOf("One", "Three", "Two"), icons().sorted())
                else -> assertTrue("$page: ${icons()}", "One" in icons())
            }
        } }
    }

    /** A tap anywhere on a pack chooses it, on its icons too. */
    @Test fun aPackIsChosenByATapOnItsIcons() {
        install("t.a" to "One", "t.b" to "Two", "t.c" to "Three"); p[P.iconPack] = "some.pack"
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "packs")).use { s -> s.onActivity { a ->
            settle(); val root = a.window.decorView; val icon = a.shown().filterIsInstance<IconView>().first()
            val at = IntArray(2).also(icon::getLocationInWindow); val began = android.os.SystemClock.uptimeMillis()
            for (what in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                android.view.MotionEvent.obtain(began, android.os.SystemClock.uptimeMillis(), what, at[0] + icon.width / 2f, at[1] + icon.height / 2f, 0).let { root.dispatchTouchEvent(it); it.recycle() }
                shadowOf(android.os.Looper.getMainLooper()).idleFor(120, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            settle(); assertEquals("", p[P.iconPack])
            // Nor does a keyboard stop at them.
            assertTrue(ArrayList<android.view.View>().also { root.addFocusables(it, android.view.View.FOCUS_DOWN, android.view.View.FOCUSABLES_ALL) }.none { it is IconView })
        } }
    }

    @Test fun setupStepByStep() {
        install("t.a" to "One", "t.b" to "Two", "t.c" to "Three")
        app.store.save(Item(type = ItemType.SEARCH_BAR, w = 5f))
        ActivityScenario.launch(SetupActivity::class.java).use { s -> s.onActivity { a ->
            settle(); a.picture("setup-0"); a.press(R.string.start_fresh)
            for ((i, page) in SetupActivity.PAGES.withIndex()) {
                assertTrue("$i: ${a.texts()}", a.getString(page.second) in a.texts()); a.picture("setup-${i + 1}")
                if (i == 1) p[P.searchBar] = "DOCK_BELOW"
                a.press(if (i == SetupActivity.PAGES.lastIndex) R.string.done else R.string.next)
            }
            assertTrue(a.isFinishing); assertTrue("one search bar is enough", app.store.items.none { it.type == ItemType.SEARCH_BAR })
        } }
    }

    @Test fun theFirstStartOpensTheSetup() {
        install("t.a" to "One")
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { a -> settle(); assertEquals(SetupActivity::class.java.name, generateSequence { shadowOf(a).nextStartedActivity }.last().component?.className) } }
        assertTrue(p[P.onboarded])
    }
}
