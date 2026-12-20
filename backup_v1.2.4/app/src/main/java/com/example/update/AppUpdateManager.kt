package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class GitHubRelease(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val isPrerelease: Boolean = false
) {
    val normalizedVersion: String
        get() = AppUpdateManager.normalizeVersionLabel(tagName)

    val effectiveVersion: String
        get() = AppUpdateManager.effectiveVersion(this)
}

sealed interface UpdateErrorKind {
    data object InvalidRepo : UpdateErrorKind
    data object RepoNotFound : UpdateErrorKind
    data object NoReleases : UpdateErrorKind
    data object NoApkAsset : UpdateErrorKind
    data object RateLimit : UpdateErrorKind
    data object Network : UpdateErrorKind
    data object Download : UpdateErrorKind
    data object Installer : UpdateErrorKind
}

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubRelease) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val kind: UpdateErrorKind) : UpdateCheckResult
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val version: String) : UpdateUiState
    data class UpdateAvailable(val release: GitHubRelease) : UpdateUiState
    data class Downloading(
        val release: GitHubRelease,
        val bytesRead: Long,
        val totalBytes: Long
    ) : UpdateUiState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
    }
    data class NeedsInstallPermission(val release: GitHubRelease, val apkPath: String) : UpdateUiState
    data class ReadyToInstall(val release: GitHubRelease, val apkPath: String) : UpdateUiState
    data class Error(val kind: UpdateErrorKind, val lastRelease: GitHubRelease? = null) : UpdateUiState
}

object AppUpdateManager {
    const val DEFAULT_REPO_SLUG = "ShenFRusH/Dangeon"

    private const val PREFS_NAME = "ironvow_updater"
    private const val KEY_REPO_SLUG = "github_repo_slug"
    private const val UPDATES_DIR_NAME = "updates"
    private const val APK_FILE_NAME = "ironvow-update.apk"
    private const val PART_FILE_NAME = "ironvow-update.apk.part"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val USER_AGENT = "IronVow-Android-Updater"

    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
    private val VERSION_PART_REGEX = Regex("\\d+")
    private val BUILD_NUMBER_REGEX = Regex("#(\\d+)")

    fun loadRepoSlug(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_REPO_SLUG, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_REPO_SLUG
    }

    fun saveRepoSlug(context: Context, slug: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_REPO_SLUG, slug).apply()
    }

    /**
     * Accepts "owner/repo" or full GitHub URLs like "https://github.com/owner/repo(.git)/".
     * Returns normalized "owner/repo" or null if invalid.
     */
    fun normalizeRepoSlug(raw: String): String? {
        var cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
        if (cleaned.endsWith(".git")) {
            cleaned = cleaned.removeSuffix(".git")
        }
        val parts = cleaned.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        val slug = "${parts[0]}/${parts[1]}"
        return if (REPO_SLUG_REGEX.matches(slug)) slug else null
    }

    fun normalizeVersionLabel(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    /**
     * Returns the comparable version string for a release. If the tag itself has no numeric
     * segments (e.g. a legacy "latest-debug" tag), falls back to extracting "#<build>" from title.
     */
    fun effectiveVersion(release: GitHubRelease): String {
        val tagNorm = normalizeVersionLabel(release.tagName)
        if (VERSION_PART_REGEX.containsMatchIn(tagNorm)) return tagNorm
        val buildNum = BUILD_NUMBER_REGEX.find(release.title)?.groupValues?.getOrNull(1)
        if (!buildNum.isNullOrBlank()) return "1.0.$buildNum"
        return tagNorm
    }

    /**
     * Compares version strings numerically by segments (e.g. "v1.10.0" > "1.2").
     * Returns > 0 if candidate is newer than current, 0 if equal, < 0 if older.
     */
    fun compareVersions(candidate: String, current: String): Int {
        val candNorm = normalizeVersionLabel(candidate)
        val currNorm = normalizeVersionLabel(current)
        val candBase = candNorm.substringBefore('+')
        val currBase = currNorm.substringBefore('+')
        val candCore = candBase.substringBefore('-')
        val currCore = currBase.substringBefore('-')
        val candNums = VERSION_PART_REGEX.findAll(candCore).mapNotNull { it.value.toIntOrNull() }.toList()
        val currNums = VERSION_PART_REGEX.findAll(currCore).mapNotNull { it.value.toIntOrNull() }.toList()
        if (candNums.isEmpty() && currNums.isEmpty()) {
            return candNorm.compareTo(currNorm, ignoreCase = true)
        }
        if (candNums.isEmpty()) return -1
        if (currNums.isEmpty()) return 1
        val maxLen = maxOf(candNums.size, currNums.size)
        for (i in 0 until maxLen) {
            val a = candNums.getOrElse(i) { 0 }
            val b = currNums.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        val candPre = candBase.contains('-')
        val currPre = currBase.contains('-')
        return when {
            !candPre && currPre -> 1
            candPre && !currPre -> -1
            else -> 0
        }
    }

    /**
     * Parses a single release JSON object returned by GitHub's Releases API.
     */
    fun parseReleaseJson(jsonBody: String): GitHubRelease? {
        return try {
            parseReleaseObject(JSONObject(jsonBody))
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses the JSON array returned by GitHub's /releases endpoint (including prereleases,
     * excluding drafts) and picks the highest-versioned release.
     */
    fun parseLatestReleaseFromListJson(jsonBody: String): GitHubRelease? {
        return try {
            val arr = JSONArray(jsonBody)
            var best: GitHubRelease? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val rel = parseReleaseObject(obj) ?: continue
                val currentBest = best
                if (currentBest == null) {
                    best = rel
                } else {
                    val cmp = compareVersions(effectiveVersion(rel), effectiveVersion(currentBest))
                    if (cmp > 0 || (cmp == 0 && !rel.isPrerelease && currentBest.isPrerelease)) {
                        best = rel
                    }
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }

    private fun parseReleaseObject(obj: JSONObject): GitHubRelease? {
        val tag = obj.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val title = obj.optString("name").trim().ifEmpty { tag }
        val body = obj.optString("body").trim()
        val htmlUrl = obj.optString("html_url").trim()
        val isPrerelease = obj.optBoolean("prerelease", false)
        val assets = obj.optJSONArray("assets")

        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val url = asset.optString("browser_download_url").trim()
                if (name.lowercase(Locale.US).endsWith(".apk") && url.startsWith("https://")) {
                    apkName = name
                    apkUrl = url
                    apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                    break
                }
            }
        }

        return GitHubRelease(
            tagName = tag,
            title = title,
            notes = body,
            htmlUrl = htmlUrl,
            apkName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            isPrerelease = isPrerelease
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 МБ"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f МБ", mb)
    }

    suspend fun checkLatestRelease(rawRepo: String, currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val slug = normalizeRepoSlug(rawRepo)
                ?: return@withContext UpdateCheckResult.Error(UpdateErrorKind.InvalidRepo)
            // /releases returns HTTP 404 only when the repo is missing or private, and HTTP 200
            // with [] (or a list including prereleases) when the public repo exists.
            val endpoint = "https://api.github.com/repos/$slug/releases?per_page=15"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                    setRequestProperty("User-Agent", USER_AGENT)
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                when {
                    code == HttpURLConnection.HTTP_NOT_FOUND ->
                        return@withContext UpdateCheckResult.Error(UpdateErrorKind.RepoNotFound)
                    code == 403 || code == 429 ->
                        return@withContext UpdateCheckResult.Error(UpdateErrorKind.RateLimit)
                    code !in 200..299 ->
                        return@withContext UpdateCheckResult.Error(UpdateErrorKind.Network)
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val release = parseLatestReleaseFromListJson(body)
                    ?: return@withContext UpdateCheckResult.Error(UpdateErrorKind.NoReleases)
                if (compareVersions(effectiveVersion(release), currentVersion) > 0) {
                    if (release.apkDownloadUrl.isNullOrBlank()) {
                        UpdateCheckResult.Error(UpdateErrorKind.NoApkAsset)
                    } else {
                        UpdateCheckResult.UpdateAvailable(release)
                    }
                } else {
                    UpdateCheckResult.UpToDate(currentVersion)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                UpdateCheckResult.Error(UpdateErrorKind.Network)
            } finally {
                conn?.disconnect()
            }
        }

    suspend fun downloadApk(
        context: Context,
        release: GitHubRelease,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val urlString = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing APK URL"))

        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        val targetFile = File(updatesDir, APK_FILE_NAME)
        val partFile = File(updatesDir, PART_FILE_NAME)
        if (targetFile.exists()) targetFile.delete()
        if (partFile.exists()) partFile.delete()

        var conn: HttpURLConnection? = null
        try {
            conn = openFollowingRedirects(urlString)
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val headerLen = conn.contentLengthLong
            val expectedTotal = when {
                headerLen > 0L -> headerLen
                release.apkSizeBytes > 0L -> release.apkSizeBytes
                else -> -1L
            }

            var totalRead = 0L
            var lastEmitMs = 0L
            val buffer = ByteArray(16 * 1024)
            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 80L) {
                            lastEmitMs = now
                            onProgress(totalRead, expectedTotal)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(totalRead, expectedTotal)

            if (totalRead <= 0L) {
                partFile.delete()
                return@withContext Result.failure(IllegalStateException("Empty APK"))
            }
            if (release.apkSizeBytes > 0L && totalRead != release.apkSizeBytes) {
                partFile.delete()
                return@withContext Result.failure(IllegalStateException("Size mismatch"))
            }
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            Result.success(targetFile)
        } catch (ce: CancellationException) {
            partFile.delete()
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingRedirects(initialUrl: String, maxHops: Int = 5): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", USER_AGENT)
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308
            ) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                val resolved = URL(URL(currentUrl), loc).toString()
                if (!resolved.startsWith("https://")) {
                    throw IllegalStateException("Insecure redirect blocked")
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
