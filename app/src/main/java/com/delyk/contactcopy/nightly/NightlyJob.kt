package com.delyk.contactcopy.nightly

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.content.Intent
import com.delyk.contactcopy.MainActivity
import com.delyk.contactcopy.R
import com.delyk.contactcopy.contacts.MatchStore
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.concurrent.thread

private class Stopped : RuntimeException()

private fun Context.nightlyPrefs() = getSharedPreferences("nightly", Context.MODE_PRIVATE)

/** When the last run was and how it went, or null if there hasn't been one. */
fun lastRun(context: Context): String? = context.nightlyPrefs().getString("last", null)

class NightlyJob : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        stopped = false
        thread {
            try {
                run()
                jobFinished(params, false)
            } catch (e: Stopped) {
                // The system asked for the phone back, and onStopJob has already asked for another go.
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        return true
    }

    private fun run() {
        val prefs = nightlyPrefs()
        val told = prefs.getStringSet("told", emptySet()).orEmpty()
        val (text, waiting, tell) = try {
            val report = runUnattended(
                contentResolver,
                MatchStore(File(filesDir, "matches.json")),
                checkNotNull(savedAccount(this, "source")) { "No From account is chosen." },
                checkNotNull(savedAccount(this, "target")) { "No To account is chosen." },
                accountsOnPhone(this),
            ) { _, _ ->
                // Each contact is remembered as it is written, so stopping between two is safe.
                if (stopped) throw Stopped()
            }
            Triple(summary(report), report.waiting, worthTelling(report.waiting, told))
        } catch (e: Stopped) {
            throw e
        } catch (e: Exception) {
            Triple("Failed: ${e.message}", told, true)
        }
        val time = LocalDateTime.now().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        prefs.edit().putString("last", "$time \u00b7 $text").putStringSet("told", waiting).apply()
        if (tell) notify(text)
    }

    /** Silently does nothing if the user hasn't allowed notifications. */
    private fun notify(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("nightly", "Nightly copy", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NIGHTLY_JOB,
            Notification.Builder(this, "nightly")
                .setSmallIcon(R.drawable.ic_changes)
                .setContentTitle("Nightly copy")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
