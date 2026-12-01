package com.example.data.drive

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsConsent(val result: AuthorizationResult) : DriveAuthOutcome
    data class Error(val message: String) : DriveAuthOutcome
}

data class DriveFolderInfo(
    val folderId: String,
    val webViewLink: String
)

data class DriveUploadResult(
    val fileId: String,
    val folderId: String,
    val folderWebViewLink: String,
    val fileWebViewLink: String,
    val thumbnailUrl: String,
    val fileSizeBytes: Long
)

data class DriveRemoteFile(
    val fileId: String,
    val folderId: String,
    val name: String,
    val mimeType: String,
    val webViewLink: String,
    val thumbnailUrl: String,
    val sizeBytes: Long
)

class GoogleDriveService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun requestDriveAuthorization(activity: Activity): DriveAuthOutcome {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(activity).authorize(request).await()
            if (result.hasResolution()) {
                DriveAuthOutcome.NeedsConsent(result)
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    DriveAuthOutcome.Authorized(token)
                } else {
                    DriveAuthOutcome.Error("Google Drive access token unavailable.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Drive authorization error: ${e.message}", e)
            DriveAuthOutcome.Error(e.localizedMessage ?: "Unable to authorize Google Drive")
        }
    }

    suspend fun ensureRootFolder(accessToken: String): Result<DriveFolderInfo> = withContext(Dispatchers.IO) {
        try {
            // Always anchor uploads and retrieval inside the configured shared public Drive folder
            val url =
                "https://www.googleapis.com/drive/v3/files/$SHARED_ROOT_FOLDER_ID?fields=id,name,webViewLink&supportsAllDrives=true"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val id = json.optString("id").ifBlank { SHARED_ROOT_FOLDER_ID }
                    val link = json.optString("webViewLink").ifBlank { SHARED_ROOT_FOLDER_URL }
                    return@withContext Result.success(DriveFolderInfo(id, link))
                }
            }
            Result.success(DriveFolderInfo(SHARED_ROOT_FOLDER_ID, SHARED_ROOT_FOLDER_URL))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Using default shared Drive root folder: ${e.message}")
            Result.success(DriveFolderInfo(SHARED_ROOT_FOLDER_ID, SHARED_ROOT_FOLDER_URL))
        }
    }

    suspend fun findExistingTaskFolder(
        accessToken: String,
        parentFolderId: String = SHARED_ROOT_FOLDER_ID,
        taskFolderName: String
    ): DriveFolderInfo? = withContext(Dispatchers.IO) {
        try {
            val sanitized = sanitizeFolderName(taskFolderName)
            findFolderByName(accessToken, sanitized, parentFolderId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed looking up task folder on Drive: ${e.message}")
            null
        }
    }

    suspend fun ensureTaskFolder(
        accessToken: String,
        parentFolderId: String = SHARED_ROOT_FOLDER_ID,
        taskFolderName: String
    ): Result<DriveFolderInfo> = withContext(Dispatchers.IO) {
        try {
            val effectiveParent = parentFolderId.ifBlank { SHARED_ROOT_FOLDER_ID }
            val sanitized = sanitizeFolderName(taskFolderName)
            val existing = findFolderByName(accessToken, sanitized, effectiveParent)
            if (existing != null) return@withContext Result.success(existing)
            val created = createFolder(accessToken, sanitized, effectiveParent)
            created.onSuccess { folder ->
                // Ensure link-reader permission so any team member can browse & retrieve task media
                runCatching { grantTeamLinkReadPermission(accessToken, folder.folderId) }
            }
            created
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed ensuring task folder on Drive", e)
            Result.failure(e)
        }
    }

    suspend fun listMediaInFolder(
        accessToken: String,
        folderId: String = SHARED_ROOT_FOLDER_ID
    ): Result<List<DriveRemoteFile>> = withContext(Dispatchers.IO) {
        try {
            val targetId = folderId.ifBlank { SHARED_ROOT_FOLDER_ID }
            val query =
                "'$targetId' in parents and trashed = false and (mimeType contains 'image/' or mimeType contains 'video/')"
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val encodedOrder = URLEncoder.encode("modifiedTime desc", "UTF-8")
            val url =
                "https://www.googleapis.com/drive/v3/files?q=$encodedQuery&orderBy=$encodedOrder&pageSize=50&supportsAllDrives=true&includeItemsFromAllDrives=true&fields=files(id,name,mimeType,webViewLink,thumbnailLink,size)"

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Drive list failed (${response.code}): $body")
                    )
                }
                val filesArray = JSONObject(body).optJSONArray("files") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until filesArray.length()) {
                        val obj = filesArray.getJSONObject(i)
                        val fileId = obj.optString("id")
                        if (fileId.isBlank()) continue
                        val name = obj.optString("name").ifBlank { "drive_media_$fileId" }
                        val mime = obj.optString("mimeType").ifBlank { "image/jpeg" }
                        val webLink = obj.optString("webViewLink")
                            .ifBlank { "https://drive.google.com/file/d/$fileId/view" }
                        val thumb = buildImagePreviewUrl(fileId)
                        val size = obj.optString("size").toLongOrNull() ?: 0L
                        add(
                            DriveRemoteFile(
                                fileId = fileId,
                                folderId = targetId,
                                name = name,
                                mimeType = mime,
                                webViewLink = webLink,
                                thumbnailUrl = thumb,
                                sizeBytes = size
                            )
                        )
                    }
                }
                Result.success(items)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed listing Drive folder media", e)
            Result.failure(e)
        }
    }

    suspend fun uploadMediaToTaskFolder(
        context: Context,
        accessToken: String,
        existingRootFolderId: String?,
        existingTaskFolderId: String?,
        taskFolderName: String,
        mediaUri: Uri,
        mimeType: String
    ): Result<DriveUploadResult> = withContext(Dispatchers.IO) {
        try {
            val rootFolderId = SHARED_ROOT_FOLDER_ID

            val taskFolder = if (!existingTaskFolderId.isNullOrBlank()) {
                DriveFolderInfo(
                    folderId = existingTaskFolderId,
                    webViewLink = "https://drive.google.com/drive/folders/$existingTaskFolderId"
                )
            } else {
                ensureTaskFolder(accessToken, rootFolderId, taskFolderName).getOrThrow()
            }

            val fileName = resolveFileName(context, mediaUri, mimeType)
            val fileBytes = context.contentResolver.openInputStream(mediaUri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    total += read
                    if (total > MAX_UPLOAD_BYTES) {
                        throw IllegalArgumentException("Media exceeds 25 MB mobile upload limit")
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalStateException("Cannot read selected media file")

            val boundary = "sprintdock_${System.currentTimeMillis()}"
            val metadataJson = JSONObject().apply {
                put("name", fileName)
                put("parents", JSONArray(listOf(taskFolder.folderId)))
            }.toString()

            val bodyStream = ByteArrayOutputStream().apply {
                write("--$boundary\r\n".toByteArray())
                write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
                write(metadataJson.toByteArray(Charsets.UTF_8))
                write("\r\n--$boundary\r\n".toByteArray())
                write("Content-Type: $mimeType\r\n\r\n".toByteArray())
                write(fileBytes)
                write("\r\n--$boundary--\r\n".toByteArray())
            }

            val requestBody = bodyStream.toByteArray()
                .toRequestBody("multipart/related; boundary=$boundary".toMediaType())

            val uploadUrl =
                "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true&fields=id,name,webViewLink,thumbnailLink,size"
            val request = Request.Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $accessToken")
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Drive upload failed (${response.code}): $responseText")
                }
                val json = JSONObject(responseText)
                val fileId = json.getString("id")
                val webViewLink = json.optString("webViewLink")
                    .ifBlank { "https://drive.google.com/file/d/$fileId/view" }

                // Grant link-reader permission so any team member on the shared task list can retrieve it
                runCatching { grantTeamLinkReadPermission(accessToken, fileId) }

                val directThumbnail = buildImagePreviewUrl(fileId)
                Result.success(
                    DriveUploadResult(
                        fileId = fileId,
                        folderId = taskFolder.folderId,
                        folderWebViewLink = taskFolder.webViewLink,
                        fileWebViewLink = webViewLink,
                        thumbnailUrl = directThumbnail,
                        fileSizeBytes = fileBytes.size.toLong()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Drive media upload failed", e)
            Result.failure(e)
        }
    }

    private fun sanitizeFolderName(raw: String): String {
        return raw
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
            .trim()
            .take(70)
            .ifEmpty { "SprintDock_Task" }
    }

    private fun findFolderByName(
        accessToken: String,
        name: String,
        parentId: String?
    ): DriveFolderInfo? {
        val escaped = name.replace("'", "\\'")
        val parentClause = if (!parentId.isNullOrBlank()) " and '$parentId' in parents" else ""
        val query =
            "name = '$escaped' and mimeType = '$FOLDER_MIME_TYPE' and trashed = false$parentClause"
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url =
            "https://www.googleapis.com/drive/v3/files?q=$encodedQuery&supportsAllDrives=true&includeItemsFromAllDrives=true&fields=files(id,name,webViewLink)&pageSize=1"

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val files = JSONObject(body).optJSONArray("files") ?: return null
            if (files.length() == 0) return null
            val item = files.getJSONObject(0)
            val id = item.getString("id")
            val link = item.optString("webViewLink")
                .ifBlank { "https://drive.google.com/drive/folders/$id" }
            return DriveFolderInfo(id, link)
        }
    }

    private fun createFolder(
        accessToken: String,
        name: String,
        parentId: String?
    ): Result<DriveFolderInfo> {
        val json = JSONObject().apply {
            put("name", name)
            put("mimeType", FOLDER_MIME_TYPE)
            if (!parentId.isNullOrBlank()) {
                put("parents", JSONArray(listOf(parentId)))
            }
        }
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?supportsAllDrives=true&fields=id,webViewLink")
            .header("Authorization", "Bearer $accessToken")
            .post(json.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(IllegalStateException("Create folder failed (${response.code}): $body"))
            }
            val parsed = JSONObject(body)
            val id = parsed.getString("id")
            val link = parsed.optString("webViewLink")
                .ifBlank { "https://drive.google.com/drive/folders/$id" }
            return Result.success(DriveFolderInfo(id, link))
        }
    }

    private fun grantTeamLinkReadPermission(accessToken: String, fileId: String) {
        val body = JSONObject().apply {
            put("role", "reader")
            put("type", "anyone")
        }.toString()
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId/permissions?supportsAllDrives=true")
            .header("Authorization", "Bearer $accessToken")
            .post(body.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        client.newCall(request).execute().close()
    }

    fun resolveFileName(context: Context, uri: Uri, mimeType: String): String {
        if (uri.scheme == "file") {
            val seg = uri.lastPathSegment
            if (!seg.isNullOrBlank()) return seg.take(180)
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name.take(180)
                        }
                    }
                }
        }
        val ext = when {
            mimeType.startsWith("video/") -> "mp4"
            mimeType.equals("image/png", ignoreCase = true) -> "png"
            else -> "jpg"
        }
        return "sprintdock_${System.currentTimeMillis()}.$ext"
    }

    companion object {
        private const val TAG = "GoogleDriveService"
        const val SHARED_ROOT_FOLDER_ID = "15gPZ9n4HZM1oF2raLQjPiejQKBuDki7R"
        const val SHARED_ROOT_FOLDER_URL =
            "https://drive.google.com/drive/folders/15gPZ9n4HZM1oF2raLQjPiejQKBuDki7R?usp=sharing"
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
        private const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        private const val MAX_UPLOAD_BYTES = 25L * 1024L * 1024L

        fun buildImagePreviewUrl(fileId: String): String =
            "https://drive.google.com/thumbnail?id=$fileId&sz=w1000"

        fun buildDriveMediaDownloadUrl(fileId: String): String =
            "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
    }
}
