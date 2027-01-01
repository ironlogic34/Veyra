package com.ironlogic.veyra.stream

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.data.Trace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Big file copies that carry on when you leave the app. They run one after another, and a
 * foreground service with a notification keeps Android from stopping them.
 */
object Transfers {
    /** Key and name of the copy that is running, and how far it is. */
    var current by mutableStateOf<String?>(null)
        private set
    var title by mutableStateOf("")
        private set
    var percent by mutableIntStateOf(0)
        private set

    private val jobs = mutableStateMapOf<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val oneAtATime = Mutex()

    val busy: Boolean get() = jobs.isNotEmpty()
    fun has(key: String): Boolean = key in jobs

    /** False when this copy is already running or waiting. [done] is called on the main thread. */
    fun <T> start(
        context: Context,
        key: String,
        name: String,
        work: suspend (progress: (Int) -> Unit) -> T,
        done: (Result<T>) -> Unit,
    ): Boolean {
        if (key in jobs) return false
        val app = context.applicationContext
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            var result: Result<T> = Result.failure(CancellationException("Cancelled"))
            try {
                oneAtATime.withLock {
                    current = key
                    title = name
                    percent = 0
                    result = runCatching { withContext(Dispatchers.IO) { work { percent = it } } }
                }
            } finally {
                jobs.remove(key)
                if (current == key) current = null
                result.exceptionOrNull()?.let { Trace.add("Copy failed: ${it.javaClass.simpleName}") }
                done(result)
            }
        }
        jobs[key] = job
        job.start()
        runCatching {
            val intent = Intent(app, TransferService::class.java)
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(intent) else app.startService(intent)
        }.onFailure { Trace.add("Copy service: ${it.message}") }
        return true
    }

    fun cancel(key: String) {
        jobs[key]?.cancel()
    }

    fun cancelAll() {
        jobs.values.toList().forEach { it.cancel() }
    }

    /** Copies everything, reporting percent when [size] is known, and stops when cancelled. */
    suspend fun pipe(input: InputStream, out: OutputStream, size: Long, progress: (Int) -> Unit): Long {
        val buffer = ByteArray(256 * 1024)
        var done = 0L
        var shown = -1
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            done += n
            val now = if (size > 0) (done * 100 / size).toInt() else 0
            if (now != shown) {
                shown = now
                progress(now)
            }
        }
        return done
    }
}

class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private var latestStart = 0
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStart = startId
        if (intent?.action == CANCEL) Transfers.cancelAll()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "File copies", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ID, notice())
            }
        }.isSuccess
        if (!started) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        holdAwake()
        if (watching?.isActive != true) {
            watching = scope.launch {
                while (Transfers.busy) {
                    runCatching { manager.notify(ID, notice()) }
                    delay(700)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(latestStart)
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 limits how long this kind of service may run in a day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Transfers.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        runCatching { wake?.release() }
        runCatching { wifi?.release() }
        super.onDestroy()
    }

    private fun holdAwake() {
        if (wake?.isHeld == true) return
        runCatching {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "veyra:copy")
                .apply { acquire(60 * 60 * 1000L) }
            @Suppress("DEPRECATION")
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "veyra:copy")
                .apply { acquire() }
        }
    }

    private fun notice(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val cancel = PendingIntent.getService(
            this, 0, Intent(this, TransferService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("DEPRECATION")
        return builder
            .setSmallIcon(android.R.drawable.stat_sys_download)
            // No file names here: the notification is visible on the lock screen.
            .setContentTitle("Veyra is copying a file")
            .setContentText("${Transfers.percent}%")
            .setProgress(100, Transfers.percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    private companion object {
        const val CHANNEL = "veyra_transfers"
        const val CANCEL = "com.ironlogic.veyra.CANCEL_COPY"
        const val ID = 42
    }
}
