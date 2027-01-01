package com.delyk.contactcopy.nightly

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.TimeUnit

const val NIGHTLY_JOB = 1

private fun Context.scheduler() = getSystemService(JobScheduler::class.java)

/** Once a day, while charging and idle, which in practice means overnight. */
fun turnOn(context: Context) {
    context.scheduler().schedule(
        JobInfo.Builder(NIGHTLY_JOB, ComponentName(context, NightlyJob::class.java))
            .setPeriodic(TimeUnit.DAYS.toMillis(1))
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setPersisted(true)
            .build(),
    )
}

fun turnOff(context: Context) = context.scheduler().cancel(NIGHTLY_JOB)

fun scheduled(context: Context): JobInfo? = context.scheduler().getPendingJob(NIGHTLY_JOB)
