package com.example.slideremote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/** ペアリングの確認やファイル選びで画面を離れても、キーボードの登録が消えないようにする */
class KeepService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("keep", "接続中", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(this, "keep")
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("スライドリモコンを使っています")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: RuntimeException) {
            stopSelf() // 許可がないなど。画面を表示している間だけ使える
        }
        return START_NOT_STICKY
    }

    /** 最近のアプリから消されたら終わる */
    override fun onTaskRemoved(rootIntent: Intent?) {
        (application as SlideRemoteApp).shutdown()
    }
}
