package com.personalcircle.offline.util

import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeUtils {
    fun format(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val difference = now - timestamp
        return when {
            difference in 0 until TimeUnit.MINUTES.toMillis(1) -> "刚刚"
            difference in 0 until TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(difference)} 分钟前"
            difference in 0 until TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(difference)} 小时前"
            DateUtils.isToday(timestamp + TimeUnit.DAYS.toMillis(1)) -> "昨天 ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))}"
            else -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
        }
    }
}
