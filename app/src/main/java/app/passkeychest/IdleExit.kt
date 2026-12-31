package app.passkeychest

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.Process
import kotlinx.coroutines.Job

/** Counts what is using the process. [onBusy] and [onIdle] report when that count leaves and returns to zero. */
internal class IdleTracker(private val onBusy: () -> Unit, private val onIdle: () -> Unit) {
    private var holds = 0

    val idle: Boolean @Synchronized get() = holds == 0

    @Synchronized fun acquire() { if (holds++ == 0) onBusy() }

    @Synchronized fun release() {
        check(holds > 0) { "release() without acquire()" }
        if (--holds == 0) onIdle()
    }
}

/**
 * Ends the app's process when it is no longer in use, so nothing it held stays in memory on a
 * phone that is locked or left on another screen. Wiping covers the keys in arrays the app owns;
 * ending the process also removes what can't be wiped: strings, copies inside the platform's
 * crypto classes and whatever the garbage collector left behind.
 *
 * The process ends [IDLE_GRACE_MS] after its last user lets go (a screen of the app, the provider
 * services, a backup operation, an icon fetch or a signal from a site), and [SCREEN_OFF_GRACE_MS] after the screen turns
 * off whatever is still running. Android starts it again for the next sign-in or launch.
 */
object IdleExit {
    /** Long enough for a finished request's result to reach the system and for a rotation to restart the screen. */
    private const val IDLE_GRACE_MS = 2_000L
    /** Long enough for an open prompt to be cancelled and its request to be answered. */
    private const val SCREEN_OFF_GRACE_MS = 1_500L

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val exitIfIdle: Runnable = Runnable { if (tracker.idle) exit() }
    private val tracker: IdleTracker = IdleTracker(
        onBusy = { handler.removeCallbacks(exitIfIdle) },
        onIdle = { handler.postDelayed(exitIfIdle, IDLE_GRACE_MS) },
    )

    /** Call once from [Application.onCreate]. */
    fun install(app: Application) {
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                handler.postDelayed(::exit, SCREEN_OFF_GRACE_MS)
            }
        }
        app.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
    }

    /** Keeps the process alive until the matching [release]. Safe from any thread. */
    fun acquire() = tracker.acquire()

    fun release() = tracker.release()

    /** Keeps the process alive until the job that [start] launches, and its children, have finished. */
    fun keepingProcess(start: () -> Job) {
        acquire()
        start().invokeOnCompletion { release() }
    }

    private fun exit() {
        Process.killProcess(Process.myPid())
    }
}

class ChestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        IdleExit.install(this)
    }
}
