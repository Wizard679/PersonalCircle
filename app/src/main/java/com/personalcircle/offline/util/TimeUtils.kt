package com.personalcircle.offline.util

import android.text.format.DateFormat

object TimeUtils {
    fun format(timestamp: Long): String = DateFormat.format("yyyy-MM-dd HH:mm", timestamp).toString()
}
