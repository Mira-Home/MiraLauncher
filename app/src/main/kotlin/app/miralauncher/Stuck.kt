package app.miralauncher

import java.io.PrintWriter

/** Experiment: what every window of Mira knows about its input, by reflection. Then hands over what is held back. */
object Stuck {
    private fun field(o: Any, name: String): Any? { var c: Class<*>? = o.javaClass; while (c != null) { try { return c.getDeclaredField(name).apply { isAccessible = true }.get(o) } catch (_: NoSuchFieldException) { c = c.superclass } }; return "?" }
    private fun chain(head: Any?): String { var q = head; val s = StringBuilder(); var n = 0; while (q != null && q != "?" && n++ < 20) { s.append("\n        flags=${field(q, "mFlags")} ${field(q, "mEvent")}"); q = field(q, "mNext") }; return if (n == 0) "none" else "$n$s" }
    fun dump(w: PrintWriter) = try {
        val g = Class.forName("android.view.WindowManagerGlobal"); val i = g.getMethod("getInstance").invoke(null)!!
        for (r in (field(i, "mRoots") as List<*>).toList()) {
            r!!; w.println("STUCK window ${(r.javaClass.getMethod("getTitle").invoke(r))} ${field(r, "mWindow")}")
            for (f in listOf("mStopped", "mAdded", "mPausedForTransition", "mConsumeBatchedInputScheduled", "mConsumeBatchedInputImmediatelyScheduled", "mUnbufferedInputDispatch", "mUnbufferedInputSource", "mProcessInputEventsScheduled", "mPendingInputEventCount", "mTraversalScheduled")) w.print(" $f=${field(r, f)}")
            w.println(); w.println("   focus ${field(field(r, "mAttachInfo")!!, "mHasWindowFocus")}, pending ${chain(field(r, "mPendingInputEventHead"))}")
            var stage = field(r, "mFirstInputStage"); while (stage != null && stage != "?") { val h = field(stage, "mQueueHead"); if (h != null && h != "?") w.println("   ${stage.javaClass.simpleName}: ${chain(h)}"); stage = field(stage, "mNext") }
            val receiver = field(r, "mInputEventReceiver")
            if (receiver == null) { w.println("   no receiver"); continue }
            w.println("   receiver $receiver ptr=${field(receiver, "mReceiverPtr")} seqMap=${field(receiver, "mSeqMap")}")
            val again = Class.forName("android.view.InputEventReceiver").getDeclaredMethod("consumeBatchedInputEvents", Long::class.java).apply { isAccessible = true }
            w.println("   consume now: ${again.invoke(receiver, -1L)}, seqMap after=${field(receiver, "mSeqMap")}")
        }
        val q = android.os.Looper.getMainLooper(); w.println("STUCK looper"); q.dump(android.util.PrintWriterPrinter(w), "   ")
    } catch (e: Throwable) { w.println("STUCK failed"); e.printStackTrace(w) }
}
