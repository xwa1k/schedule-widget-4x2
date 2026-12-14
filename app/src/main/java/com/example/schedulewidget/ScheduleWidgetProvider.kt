package com.example.schedulewidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.concurrent.Executors

class ScheduleWidgetProvider : AppWidgetProvider() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) updateWidgetAsync(context, appWidgetManager, id)
    }

    private fun updateWidgetAsync(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_4x2)
        val intent = Intent(context, ScheduleWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(appWidgetId))
        }
        val pi = PendingIntent.getBroadcast(
            context, appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)

        executor.execute {
            try {
                val conn = (URL("http://2.27.206.43:8081/api/schedule").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val daysObj = json.optJSONObject("days")
                val bellsArr = json.optJSONArray("bells")
                val cal = Calendar.getInstance()
                val dayKey = when (cal.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> "mon"
                    Calendar.TUESDAY -> "tue"
                    Calendar.WEDNESDAY -> "wed"
                    Calendar.THURSDAY -> "thu"
                    Calendar.FRIDAY -> "fri"
                    else -> "mon"
                }
                val lessonsArr = daysObj?.optJSONArray(dayKey)
                val curMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

                var status = "РАСПИСАНИЕ"
                var lessonName = "Уроков нет"
                var roomText = "—"
                var timerText = ""

                if (lessonsArr != null && lessonsArr.length() > 0) {
                    val first = lessonsArr.getJSONObject(0)
                    lessonName = first.optString("name", "—")
                    val r0 = first.optString("room", "")
                    roomText = if (r0.isNotEmpty()) "каб. $r0" else "—"
                    timerText = if (bellsArr != null && bellsArr.length() > 0) "1-й урок: ${bellsArr.optString(0)}" else ""

                    var matched = false
                    for (i in 0 until lessonsArr.length()) {
                        val span = bellsArr?.optString(i, "") ?: ""
                        if (!span.contains("-")) continue
                        val parts = span.split("-")
                        val sm = toMinutes(parts[0])
                        val em = toMinutes(parts[1])
                        val item = lessonsArr.getJSONObject(i)
                        if (curMin in sm..em) {
                            status = "ИДЁТ ${i + 1}-Й УРОК"
                            lessonName = item.optString("name", "—")
                            val rm = item.optString("room", "")
                            roomText = if (rm.isNotEmpty()) "каб. $rm" else "—"
                            timerText = "До конца: ${em - curMin} мин"
                            matched = true
                            break
                        }
                        if (curMin < sm) {
                            status = if (i == 0) "СКОРО НАЧАЛО" else "ПЕРЕМЕНА"
                            lessonName = item.optString("name", "—")
                            val rm = item.optString("room", "")
                            roomText = if (rm.isNotEmpty()) "каб. $rm" else "—"
                            timerText = "Старт через ${sm - curMin} мин (${parts[0]})"
                            matched = true
                            break
                        }
                    }
                    if (!matched && bellsArr != null && bellsArr.length() >= lessonsArr.length()) {
                        val lastSpan = bellsArr.optString(lessonsArr.length() - 1, "")
                        if (lastSpan.contains("-") && curMin > toMinutes(lastSpan.split("-")[1])) {
                            status = "УРОКИ ЗАКОНЧИЛИСЬ"
                            lessonName = "Свободен"
                            roomText = "—"
                            timerText = "На сегодня всё"
                        }
                    }
                }

                views.setTextViewText(R.id.tv_header, "9В · ${dayKey.uppercase()}")
                views.setTextViewText(R.id.tv_status, status)
                views.setTextViewText(R.id.tv_lesson, lessonName)
                views.setTextViewText(R.id.tv_room, roomText)
                views.setTextViewText(R.id.tv_timer, timerText)
            } catch (_: Exception) {
                views.setTextViewText(R.id.tv_status, "ОШИБКА СЕТИ")
                views.setTextViewText(R.id.tv_timer, "Нажми для повтора")
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun toMinutes(hhmm: String): Int {
        val p = hhmm.trim().split(":")
        return (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }
}
