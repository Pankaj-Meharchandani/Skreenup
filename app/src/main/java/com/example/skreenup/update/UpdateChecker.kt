package com.example.skreenup.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

@Serializable
data class GitHubRelease(
    val tag_name: String,
    val html_url: String,
    val body: String? = null
)

/**
 * Returns true only when [candidate] represents a newer numeric version than [current].
 * Release tags may include a leading `v`, while Android version names do not.
 */
fun isNewerVersion(candidate: String, current: String): Boolean {
    val candidateParts = parseVersion(candidate) ?: return false
    val currentParts = parseVersion(current) ?: return false
    val partCount = maxOf(candidateParts.size, currentParts.size)

    for (index in 0 until partCount) {
        val candidatePart = candidateParts.getOrElse(index) { 0 }
        val currentPart = currentParts.getOrElse(index) { 0 }
        if (candidatePart != currentPart) return candidatePart > currentPart
    }

    return false
}

private fun parseVersion(version: String): List<Int>? {
    val normalized = version.trim().removePrefix("v").removePrefix("V")
        .substringBefore('-')
        .substringBefore('+')
    val parts = normalized.split('.')

    return parts.takeIf { it.isNotEmpty() && it.all(String::isNotEmpty) }
        ?.map { it.toIntOrNull() ?: return null }
}

class UpdateChecker {
    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private val releaseUrl = "https://api.github.com/repos/Pankaj-Meharchandani/Skreenup/releases/latest"

    suspend fun checkForUpdate(): GitHubRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(releaseUrl)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                json.decodeFromString<GitHubRelease>(body)
            }
        } catch (e: Exception) {
            null
        }
    }
}
