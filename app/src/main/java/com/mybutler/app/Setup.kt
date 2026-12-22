package com.mybutler.app

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/**
 * A phone setting that alarms depend on.
 * @property problem what is wrong while it is not [done], as Alex says it on the clock
 * @property fix opens the settings page for it
 */
data class SetupCheck(val name: String, val done: Boolean, val problem: String, val detail: String, val fix: Intent)

// The design lists the microphone as a fifth item, but alarms ring without it: it is asked for when Alex is first spoken to.
@SuppressLint("InlinedApi")
fun setupChecks(context: Context): List<SetupCheck> {
    val app = Uri.parse("package:${context.packageName}")
    val notifications = context.getSystemService(NotificationManager::class.java)
    return listOf(
        SetupCheck(
            "정확한 알람", Alarms.canScheduleExact(), "정확한 알람이 꺼져 있어요", "이대로면 알람이 늦게 울릴 수 있어요.",
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app),
        ),
        SetupCheck(
            "알림", notifications.areNotificationsEnabled(), "알림이 꺼져 있어요", "이대로면 알람 화면이 뜨지 않아요.",
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        ),
        SetupCheck(
            "전체 화면 알림", Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent(),
            "전체 화면 알림이 꺼져 있어요", "이대로면 잠긴 화면 위에 알람이 뜨지 않아요.", Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app),
        ),
        SetupCheck(
            "배터리 최적화 제외", context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            "배터리 최적화가 켜져 있어요", "목록에서 Alex를 '최적화하지 않음'으로 바꿔 주세요.", Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        ),
    )
}

/** Not a phone setting: alarms ring without it, so it only shows up on the clock, after everything else. */
val NO_SERVER = SetupCheck("서버 연결", false, "서버에 연결되지 않았어요", "알람은 그대로 울려요. 시황, 브리핑, 대화에 필요해요.", Intent())

fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (exception: ActivityNotFoundException) {
        Log.w("Setup", "No settings page for ${intent.action}", exception)
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
}
