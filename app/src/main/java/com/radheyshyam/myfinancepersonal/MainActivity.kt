package com.radheyshyam.myfinancepersonal

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.work.*
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONObject\nimport android.graphics.Bitmap\nimport android.graphics.pdf.PdfRenderer\nimport android.graphics.Matrix\nimport android.os.ParcelFileDescriptor\nimport com.google.mlkit.vision.common.InputImage\nimport com.google.mlkit.vision.text.TextRecognition\nimport com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class MainActivity : ComponentActivity() {
    private var financeWebView: WebView? = null
    private var pendingBackupJson: String = ""
    private val createBackupDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) {
            notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus('Backup cancelled')")
        } else {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(pendingBackupJson.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalStateException("Cannot open selected file")
                notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus('Backup saved successfully / बैकअप सफलतापूर्वक सेव हुआ')")
            } catch (e: Exception) {
                notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus(" + JSONObject.quote(e.localizedMessage ?: "Backup save failed") + ")")
            }
        }
    }
    private val openBackupDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus('Restore cancelled')")
        } else {
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalStateException("Cannot read selected file")
                JSONObject(json)
                notifyWeb("window.restoreFromLocalBackup && window.restoreFromLocalBackup(" + JSONObject.quote(json) + ")")
            } catch (e: Exception) {
                notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus(" + JSONObject.quote(e.localizedMessage ?: "Invalid backup file") + ")")
            }
        }
    }
    private val loanDocumentPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readLoanDocument(uri)
    }
    private val driveScope = Scope("https://www.googleapis.com/auth/drive.appdata")
    private val signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(ApiException::class.java)
            scheduleDailyBackup()
            notifyWeb("window.onDriveConnected && window.onDriveConnected(" + JSONObject.quote(account.email ?: "Google account") + ")")
            if (!SecureBackupStore.read(this).isNullOrBlank()) enqueueBackup()
        } catch (e: ApiException) {
            val detail = "Google sign-in failed (code " + e.statusCode + "): " + (e.status?.statusMessage ?: e.localizedMessage ?: "Unknown Google error")
            notifyWeb("window.onDriveError && window.onDriveError(" + JSONObject.quote(detail) + ")")
        } catch (e: Exception) {
            notifyWeb("window.onDriveError && window.onDriveError(" + JSONObject.quote(e.localizedMessage ?: "Google sign-in failed") + ")")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var hasPin by remember { mutableStateOf(PinStore.hasPin(this@MainActivity)) }
                var unlocked by remember { mutableStateOf(false) }
                var pin by remember { mutableStateOf("") }
                var confirmPin by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("Your finance records stay on this phone.") }
                Surface(Modifier.fillMaxSize()) {
                    if (unlocked) {
                        AndroidView(factory = { context ->
                            WebView(context).apply {
                                financeWebView = this
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = true
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                addJavascriptInterface(FinanceJsBridge(), "FinanceNative")
                                loadUrl("file:///android_asset/index.html")
                            }
                        }, modifier = Modifier.fillMaxSize())
                    } else {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                            Text("Private V5.5 · PIN lock · Google Drive backup", Modifier.padding(top = 8.dp))
                            if (!hasPin) {
                                Text("Create a 4–6 digit PIN for this phone.", Modifier.padding(top = 24.dp))
                                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("Create PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                                OutlinedTextField(confirmPin, { confirmPin = it.filter(Char::isDigit).take(6) }, label = { Text("Confirm PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                                Button(onClick = {
                                    if (pin.length !in 4..6) message = "PIN must contain 4 to 6 digits."
                                    else if (pin != confirmPin) message = "PINs do not match."
                                    else { PinStore.save(this@MainActivity, pin); hasPin = true; unlocked = true; pin = ""; confirmPin = "" }
                                }, enabled = pin.length in 4..6 && confirmPin.length in 4..6, modifier = Modifier.padding(top = 16.dp)) { Text("Create PIN & Open Finance App") }
                            } else {
                                Text("Enter your PIN to open your finance records.", Modifier.padding(top = 24.dp))
                                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("Enter PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                                Button(onClick = {
                                    if (PinStore.verify(this@MainActivity, pin)) { unlocked = true; pin = "" }
                                    else { pin = ""; message = "Incorrect PIN. Please try again." }
                                }, enabled = pin.length in 4..6, modifier = Modifier.padding(top = 16.dp)) { Text("Unlock") }
                            }
                            Text(message, Modifier.padding(top = 16.dp))
                        }
                    }
                }
            }
        }
    }


    private fun checkAppUpdate() {
        Thread {
            try {
                val conn = (URL("https://api.github.com/repos/radheyshyamyogi-cmyk/my-finance-app/releases/latest").openConnection() as HttpURLConnection)
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "MyFinancePersonal-Android")
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                val release = conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                conn.disconnect()
                val latest = release.optString("tag_name").removePrefix("v")
                val current = packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
                fun parts(v: String) = v.split(".").map { it.toIntOrNull() ?: 0 }
                val newer = (parts(latest) + List(3) { 0 }).take(3).zip((parts(current) + List(3) { 0 }).take(3))
                    .firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
                if (!newer) {
                    notifyWeb("window.onAppUpdateStatus && window.onAppUpdateStatus('आपका ऐप नवीनतम संस्करण पर है। / Your app is up to date.')")
                    return@Thread
                }
                val assets = release.optJSONArray("assets") ?: throw IllegalStateException("Update APK not found")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name") == "my-finance-personal.apk") apkUrl = asset.optString("browser_download_url")
                }
                val downloadUrl = apkUrl ?: throw IllegalStateException("Latest APK asset is missing")
                notifyWeb("window.onAppUpdateStatus && window.onAppUpdateStatus(" + JSONObject.quote("New version $latest found. Downloading…") + ")")
                val apkConn = URL(downloadUrl).openConnection() as HttpURLConnection
                apkConn.connectTimeout = 20000
                apkConn.readTimeout = 60000
                val folder = File(cacheDir, "updates").apply { mkdirs() }
                val apk = File(folder, "my-finance-personal.apk")
                apkConn.inputStream.use { input -> apk.outputStream().use { output -> input.copyTo(output) } }
                apkConn.disconnect()
                val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runOnUiThread {
                    notifyWeb("window.onAppUpdateStatus && window.onAppUpdateStatus('Download complete. Opening Android installer…')")
                    startActivity(intent)
                }
            } catch (e: Exception) {
                notifyWeb("window.onAppUpdateStatus && window.onAppUpdateStatus(" + JSONObject.quote("Update check failed: " + (e.localizedMessage ?: "Please try again")) + ")")
            }
        }.start()
    }

    private fun notifyWeb(script: String) { runOnUiThread { financeWebView?.evaluateJavascript(script, null) } }
    private fun googleSignIn() {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail().requestScopes(driveScope).build()
        signInLauncher.launch(GoogleSignIn.getClient(this, options).signInIntent)
    }
    private fun enqueueBackup() {
        val req = OneTimeWorkRequestBuilder<DriveBackupWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(this).enqueueUniqueWork("finance-drive-backup-now", ExistingWorkPolicy.REPLACE, req)
    }
    private fun scheduleDailyBackup() {
        val req = PeriodicWorkRequestBuilder<DriveBackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("finance-drive-daily-backup", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    private fun readLoanDocument(uri: Uri) {
        Thread {
            try {
                val mime = contentResolver.getType(uri) ?: ""
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val output = StringBuilder()
                if (mime == "application/pdf" || uri.toString().lowercase().endsWith(".pdf")) {
                    val pfd = contentResolver.openFileDescriptor(uri, "r") ?: throw IllegalStateException("PDF नहीं खुला")
                    PdfRenderer(pfd).use { renderer ->
                        val count = minOf(renderer.pageCount, 12)
                        for (i in 0 until count) renderer.openPage(i).use { page ->
                            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, Matrix().apply { setScale(2f,2f) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val result = com.google.android.gms.tasks.Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap,0)))
                            output.append(result.text).append("\\n")
                            bitmap.recycle()
                        }
                    }
                } else {
                    val image = InputImage.fromFilePath(this, uri)
                    output.append(com.google.android.gms.tasks.Tasks.await(recognizer.process(image)).text)
                }
                recognizer.close()
                val result = output.toString()
                notifyWeb("window.onLoanDocumentRead && window.onLoanDocumentRead(" + JSONObject.quote(result) + ")")
            } catch (e: Exception) {
                notifyWeb("document.getElementById('loanImportStatus').textContent=" + JSONObject.quote("दस्तावेज़ पढ़ने में त्रुटि: " + (e.localizedMessage ?: "Unknown error")))
            }
        }.start()
    }

    private inner class FinanceJsBridge {
        @JavascriptInterface fun onDataChanged(json: String) {
            try {
                SecureBackupStore.save(this@MainActivity, json)
                if (GoogleSignIn.getLastSignedInAccount(this@MainActivity) != null) enqueueBackup()
            } catch (e: Exception) {
                notifyWeb("window.onDriveError && window.onDriveError(" + JSONObject.quote(e.localizedMessage ?: "Backup queue failed") + ")")
            }
        }
        @JavascriptInterface fun connectDrive() { runOnUiThread { googleSignIn() } }
        @JavascriptInterface fun saveLocalBackup(json: String) {
            try {
                JSONObject(json)
                pendingBackupJson = json
                runOnUiThread { createBackupDocument.launch("My-Finance-Backup-${java.time.LocalDate.now()}.json") }
            } catch (e: Exception) {
                notifyWeb("window.onLocalBackupStatus && window.onLocalBackupStatus(" + JSONObject.quote(e.localizedMessage ?: "Backup preparation failed") + ")")
            }
        }
        @JavascriptInterface fun restoreLocalBackup() {
            runOnUiThread { openBackupDocument.launch(arrayOf("application/json", "text/json", "text/plain")) }
        }
        @JavascriptInterface fun pickLoanDocument() { runOnUiThread { loanDocumentPicker.launch(arrayOf("application/pdf", "image/*")) } }\n        @JavascriptInterface fun checkAppUpdate() { this@MainActivity.checkAppUpdate() }
        @JavascriptInterface fun backupNow(json: String) {
            try {
                SecureBackupStore.save(this@MainActivity, json)
                runOnUiThread {
                    if (GoogleSignIn.getLastSignedInAccount(this@MainActivity) == null) googleSignIn()
                    else { enqueueBackup(); notifyWeb("window.onDriveQueued && window.onDriveQueued()") }
                }
            } catch (e: Exception) {
                notifyWeb("window.onDriveError && window.onDriveError(" + JSONObject.quote(e.localizedMessage ?: "Backup queue failed") + ")")
            }
        }
        @JavascriptInterface fun restoreDriveBackup() {
            Thread {
                try {
                    val account = GoogleSignIn.getLastSignedInAccount(this@MainActivity)?.account ?: throw IllegalStateException("पहले Google Drive account connect करें")
                    val token = GoogleAuthUtil.getToken(this@MainActivity, account, "oauth2:https://www.googleapis.com/auth/drive.appdata")
                    val json = DriveBackup.downloadLatest(token)
                    JSONObject(json)
                    notifyWeb("window.restoreFromDrive && window.restoreFromDrive(" + JSONObject.quote(json) + ")")
                } catch (e: Exception) {
                    notifyWeb("window.onDriveError && window.onDriveError(" + JSONObject.quote(e.localizedMessage ?: "Restore failed") + ")")
                }
            }.start()
        }
    }
}

private object PinStore {
    private const val PREFS = "private_pin_settings"
    private const val SALT = "pin_salt"
    private const val HASH = "pin_hash"
    fun hasPin(activity: android.app.Activity): Boolean = activity.getSharedPreferences(PREFS, android.app.Activity.MODE_PRIVATE).contains(HASH)
    fun save(activity: android.app.Activity, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        activity.getSharedPreferences(PREFS, android.app.Activity.MODE_PRIVATE).edit().putString(SALT, salt.toHex()).putString(HASH, hash.toHex()).apply()
    }
    fun verify(activity: android.app.Activity, pin: String): Boolean {
        val prefs = activity.getSharedPreferences(PREFS, android.app.Activity.MODE_PRIVATE)
        val salt = prefs.getString(SALT, null)?.fromHex() ?: return false
        val expected = prefs.getString(HASH, null)?.fromHex() ?: return false
        return java.security.MessageDigest.isEqual(expected, derive(pin, salt))
    }
    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.fromHex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
