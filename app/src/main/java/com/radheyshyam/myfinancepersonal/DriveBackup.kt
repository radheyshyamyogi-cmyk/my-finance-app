package com.radheyshyam.myfinancepersonal

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Stores one encrypted-by-Google-account-private app-data backup file in Drive. */
object DriveBackup {
    private const val FILE_NAME = "my-finance-personal-backup.json"

    fun uploadOrReplace(accessToken: String, content: String) {
        val existingId = findFileId(accessToken)
        val boundary = "FinanceBackup-${UUID.randomUUID()}"
        val metadata = if (existingId == null) {
            """{"name":"$FILE_NAME","mimeType":"application/json","parents":["appDataFolder"]}"""
        } else {
            """{"name":"$FILE_NAME","mimeType":"application/json"}"""
        }
        val endpoint = if (existingId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=multipart&fields=id,name"
        }
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = if (existingId == null) "POST" else "PATCH"
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            doOutput = true
        }
        connection.outputStream.use { output ->
            output.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n".toByteArray())
            output.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$content\r\n".toByteArray())
            output.write("--$boundary--".toByteArray())
        }
        checkSuccess(connection)
        connection.disconnect()
    }

    fun downloadLatest(accessToken: String): String {
        val id = findFileId(accessToken) ?: throw IllegalStateException("No Google Drive backup found yet.")
        val connection = (URL("https://www.googleapis.com/drive/v3/files/$id?alt=media").openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        val response = checkSuccess(connection)
        connection.disconnect()
        return response
    }

    private fun findFileId(accessToken: String): String? {
        val q = "name='$FILE_NAME' and trashed=false"
        val encoded = java.net.URLEncoder.encode(q, "UTF-8")
        val connection = (URL("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$encoded&fields=files(id,name)&pageSize=10").openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        val body = checkSuccess(connection)
        connection.disconnect()
        val files = JSONObject(body).optJSONArray("files")
        return if (files == null || files.length() == 0) null else files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
    }

    private fun checkSuccess(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("Drive API HTTP $code: $body")
        return body
    }
}
