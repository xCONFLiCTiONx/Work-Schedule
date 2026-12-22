package com.xconflictionx.workschelule.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class HarriParser {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchAndParse(icsUrl: String): List<Shift> = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeCalendarUrl(icsUrl)
        val request = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "Google-Calendar-Importer")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: Failed to fetch calendar")
            }
            val body = response.body?.string()
                ?: throw IOException("Empty response body from calendar URL")
            parseIcs(body)
        }
    }

    fun normalizeCalendarUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return when {
            trimmed.startsWith("webcals://", ignoreCase = true) ->
                "https://" + trimmed.substring("webcals://".length)
            trimmed.startsWith("webcal://", ignoreCase = true) ->
                "https://" + trimmed.substring("webcal://".length)
            else -> trimmed
        }
    }

    fun parseIcs(content: String): List<Shift> {
        if (!content.contains("BEGIN:VCALENDAR")) {
            throw IOException("Response is not a valid iCalendar file (missing BEGIN:VCALENDAR)")
        }

        val shifts = mutableListOf<Shift>()
        val events = content.split("BEGIN:VEVENT").drop(1)
        val nowMillis = System.currentTimeMillis()

        for (eventBlock in events) {
            var uid = ""
            var summary = ""
            var startTime: LocalDateTime? = null
            var endTime: LocalDateTime? = null

            for (rawLine in eventBlock.lines()) {
                val line = rawLine.trim()
                when {
                    line.startsWith("SUMMARY:") -> {
                        summary = line.substringAfter("SUMMARY:").trim()
                    }
                    line.startsWith("UID:") -> {
                        uid = line.substringAfter("UID:").trim()
                    }
                    line.startsWith("DTSTART") -> {
                        startTime = parseIcsDateTime(line.substringAfter(":"))
                    }
                    line.startsWith("DTEND") -> {
                        endTime = parseIcsDateTime(line.substringAfter(":"))
                    }
                }
            }

            if (startTime != null && endTime != null) {
                if (uid.isEmpty()) {
                    uid = "${startTime.hashCode()}_${summary.hashCode()}"
                }
                val endMillis = endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (endMillis >= nowMillis) {
                    shifts.add(Shift(uid = uid, summary = summary, startTime = startTime, endTime = endTime))
                }
            }
        }

        return shifts.sortedBy { it.startTime }
    }

    private fun parseIcsDateTime(raw: String): LocalDateTime? {
        return try {
            var cleaned = raw.trim()
            if (cleaned.endsWith("Z")) {
                cleaned = cleaned.removeSuffix("Z")
            }
            LocalDateTime.parse(cleaned, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
        } catch (e: Exception) {
            Log.e("HarriParser", "Date parse failed: $raw", e)
            null
        }
    }
}
