package app.miralauncher

import java.io.PrintWriter

/** Experiment: what every window of Mira knows about its input, by reflection. Then hands over what is held back. */
object Stuck {
    private fun field(o: Any, name: String): Any? { var c: Class<*>? = o.javaClass; while (c != null) { try { return c.getDeclaredField(name).apply { isAccessible = true }.get(o) } catch (_: NoSuchFieldException) { c = c.superclass } }; return "?" }
    private fun chain(head: Any?): String { var q = head; val s = StringBuilder(); var n = 0; while (q != null && q != "?" && n++ < 20) { s.append("\n        flags=${field(q, "mFlags")} ${field(q, "mEvent")}"); q = field(q, "mNext") }; return if (n == 0) "none" else "$n$s" }
    /** Messages that lie unread in a socket: only looks, takes none. */
    private fun unread(): String {
        val s = StringBuilder(); val set = java.io.FileDescriptor::class.java.getDeclaredMethod("setInt$", Int::class.java)
        for (f in java.io.File("/proc/self/fd").listFiles().orEmpty()) {
            val to = try { android.system.Os.readlink(f.path) } catch (_: Exception) { continue }; if (!to.startsWith("socket")) continue
            val fd = java.io.FileDescriptor().also { set.invoke(it, f.name.toInt()) }; val b = ByteArray(4096)
            val n = try { android.system.Os.recvfrom(fd, b, 0, b.size, 0x42, null) } catch (e: android.system.ErrnoException) { continue }
            s.append(" fd ${f.name}: $n bytes, type ${b[0]};")
        }
        return s.toString()
    }
    private val unsafe by lazy { Class.forName("sun.misc.Unsafe").let { c -> c to c.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) } }
    private fun memory(at: Long): List<Long> = unsafe.let { (c, u) -> val get = c.getMethod("getLong", Long::class.java); (0 until 420).map { get.invoke(u, at + it * 8) as Long } }.takeIf { it.isNotEmpty() }!!
    private val history = HashMap<Int, ArrayDeque<String>>()
    private fun set(o: Any, name: String, to: Any?) = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, to)
    /** Writes down every time a window goes to collect its movements. */
    fun follow() = try {
        val g = Class.forName("android.view.WindowManagerGlobal"); val i = g.getMethod("getInstance").invoke(null)!!
        for (r in (field(i, "mRoots") as List<*>).toList()) {
            r!!; val id = System.identityHashCode(r); if (id in history) continue
            val h = ArrayDeque<String>(); history[id] = h
            for ((name, flag) in listOf("mConsumedBatchedInputRunnable" to "mConsumeBatchedInputScheduled", "mConsumeBatchedInputImmediatelyRunnable" to "mConsumeBatchedInputImmediatelyScheduled")) {
                val real = field(r, name) as Runnable
                set(r, name, Runnable {
                    val t = android.os.SystemClock.uptimeMillis(); val was = field(r, flag)
                    real.run()
                    h += "$t..${android.os.SystemClock.uptimeMillis()} ${if ("Immediately" in name) "at once" else "frame"} was=$was next=${field(r, "mConsumeBatchedInputScheduled")}/${field(r, "mConsumeBatchedInputImmediatelyScheduled")} stopped=${field(r, "mStopped")} receiver=${System.identityHashCode(field(r, "mInputEventReceiver"))}"
                    if (h.size > 60) h.removeFirst()
                })
            }
        }
    } catch (e: Throwable) { android.util.Log.w("Stuck", e); Unit }
    fun dump(w: PrintWriter) = try {
        android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.LAX)
        w.println("STUCK unread:${unread()}")
        val g = Class.forName("android.view.WindowManagerGlobal"); val i = g.getMethod("getInstance").invoke(null)!!
        for (r in (field(i, "mRoots") as List<*>).toList()) {
            r!!; w.println("STUCK window ${(r.javaClass.getMethod("getTitle").invoke(r))} ${field(r, "mWindow")}")
            for (f in listOf("mStopped", "mAdded", "mPausedForTransition", "mConsumeBatchedInputScheduled", "mConsumeBatchedInputImmediatelyScheduled", "mUnbufferedInputDispatch", "mUnbufferedInputSource", "mProcessInputEventsScheduled", "mPendingInputEventCount", "mTraversalScheduled")) w.print(" $f=${field(r, f)}")
            w.println(); w.println("   focus ${field(field(r, "mAttachInfo")!!, "mHasWindowFocus")}, pending ${chain(field(r, "mPendingInputEventHead"))}")
            var stage = field(r, "mFirstInputStage"); while (stage != null && stage != "?") { val h = field(stage, "mQueueHead"); if (h != null && h != "?") w.println("   ${stage.javaClass.simpleName}: ${chain(h)}"); stage = field(stage, "mNext") }
            history[System.identityHashCode(r)]?.let { h -> w.println("   now ${android.os.SystemClock.uptimeMillis()}, pickups:"); h.toList().takeLast(30).forEach { w.println("      $it") } }
            val receiver = field(r, "mInputEventReceiver")
            if (receiver == null) { w.println("   no receiver"); continue }
            w.println("   receiver $receiver ptr=${field(receiver, "mReceiverPtr")} seqMap=${field(receiver, "mSeqMap")}")
            val again = Class.forName("android.view.InputEventReceiver").getDeclaredMethod("consumeBatchedInputEvents", Long::class.java).apply { isAccessible = true }
            val ptr = field(receiver, "mReceiverPtr") as Long
            val mem: () -> List<Long> = { if (ptr == 0L) emptyList() else try { memory(ptr) } catch (e: Exception) { w.println("   no memory: $e"); emptyList() } }
            val before = mem()
            w.println("   consume now: ${again.invoke(receiver, -1L)}, seqMap after=${field(receiver, "mSeqMap")}")
            if (before.isNotEmpty()) mem().let { after -> if (after.isNotEmpty()) w.println("   memory " + before.indices.joinToString(" ") { k -> if (before[k] == after[k]) (if (before[k] != 0L && k > 300) "$k:%x".format(before[k]) else "") else "[$k:%x>%x]".format(before[k], after[k]) }) }
            w.println("   unread:${unread()}")
        }
        val q = android.os.Looper.getMainLooper(); w.println("STUCK looper"); q.dump(android.util.PrintWriterPrinter(w), "   ")
    } catch (e: Throwable) { w.println("STUCK failed"); e.printStackTrace(w) }
}
