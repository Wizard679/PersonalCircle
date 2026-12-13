package com.personalcircle.offline.util

import android.net.Uri

object LinkUtils {
    private val urlRegex = Regex(
        pattern = "(?i)(?<![a-z0-9+.-])(?:[a-z][a-z0-9+.-]*://|www\\.)[^\\s<>\\\"']+"
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val raw = urlRegex.find(text)?.value?.trimEnd('.', ',', '，', '。', '!', '！', '?', '？', ')', '）') ?: return null
        return if (raw.startsWith("www.", ignoreCase = true)) "https://$raw" else raw
    }

    fun titleFromText(text: String?, fallback: String = "外部链接"): String {
        val title = text.orEmpty().lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !urlRegex.matches(it) }
            ?.replace(urlRegex, "")
            ?.trim()
            .orEmpty()
        return if (title.isBlank()) fallback else title.take(80)
    }

    fun displayHost(url: String): String = runCatching {
        val uri = Uri.parse(url)
        uri.host?.takeIf { it.isNotBlank() } ?: uri.scheme ?: "链接"
    }.getOrDefault("链接")

    fun escapeLike(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    fun safeExtension(name: String): String {
        val extension = name.trim().substringAfterLast('.', "").lowercase()
        return if (extension.length in 1..10 && extension.all { it.isLetterOrDigit() }) extension else "bin"
    }

    fun isSafeArchiveEntry(name: String): Boolean = name.isNotBlank() &&
        !name.startsWith('/') && !name.startsWith('\\') &&
        !name.contains("..") && !name.contains('\\') &&
        (name == "manifest.json" || name.startsWith("media/"))
}
