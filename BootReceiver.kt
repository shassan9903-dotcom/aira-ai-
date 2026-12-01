package com.aira.assistant

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android 14+ boot par mic service khud shuru nahi hone deta, isliye ek tap wali notification dikhate hain. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("aira_boot", "Aira shuru", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).putExtra("autostart", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            2, Notification.Builder(c, "aira_boot").setContentTitle("Aira shuru karein")
                .setContentText("Tap karein, Aira sunna shuru kar degi")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentIntent(pi).setAutoCancel(true).build()
        )
    }
}
