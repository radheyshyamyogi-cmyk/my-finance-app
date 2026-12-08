package com.radheyshyam.myfinancepersonal

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

class MainActivity : ComponentActivity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var hasPin by remember { mutableStateOf(PinStore.hasPin(this@MainActivity)) }
                var unlocked by remember { mutableStateOf(false) }
                var pin by remember { mutableStateOf("") }
                var confirmPin by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("Your finance data stays on this phone. Google Drive backup is optional.") }
                var driveAction by remember { mutableStateOf("backup") }

                val driveConsentLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    try {
                        val authorization = Identity.getAuthorizationClient(this@MainActivity)
                            .getAuthorizationResultFromIntent(result.data)
                        val token = authorization?.accessToken
                        if (result.resultCode != Activity.RESULT_OK || token.isNullOrBlank()) {
                            busy = false
                            message = "Google Drive permission was cancelled."
                        } else {
                            runDriveAction(token, driveAction) {
                                busy = false
                                message = it
                            }
                        }
                    } catch (e: Exception) {
                        busy = false
                        message = "Drive authorization failed: ${e.localizedMessage ?: "Please retry"}"
                    }
                }

                fun requestDriveAccess(action: String) {
                    driveAction = action
                    busy = true
                    message = "Choose your Google account and allow private app-data access…"
                    val request = AuthorizationRequest.builder()
                        .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
                        .build()
                    Identity.getAuthorizationClient(this@MainActivity).authorize(request)
                        .addOnSuccessListener { authorization ->
                            if (authorization.hasResolution()) {
                                try {
                                    driveConsentLauncher.launch(
                                        IntentSenderRequest.Builder(authorization.pendingIntent!!.intentSender).build()
                                    )
                                } catch (e: Exception) {
                                    busy = false
                                    message = "Could not open Google permission: ${e.localizedMessage}"
                                }
                            } else {
                                val token = authorization.accessToken
                                if (token.isNullOrBlank()) {
                                    busy = false
                                    message = "Google did not return Drive access."
                                } else {
                                    runDriveAction(token, action) {
                                        busy = false
                                        message = it
                                    }
                                }
                            }
                        }
                        .addOnFailureListener {
                            busy = false
                            message = "Google Drive access failed: ${it.localizedMessage ?: "Please retry"}"
                        }
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                        Text("Private V5 · PIN lock · Local storage", modifier = Modifier.padding(top = 8.dp))

                        if (!hasPin) {
                            Text("Create a 4–6 digit PIN for this phone.", modifier = Modifier.padding(top = 24.dp))
                            OutlinedTextField(
                                value = pin,
                                onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                label = { Text("Create PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                            )
                            OutlinedTextField(
                                value = confirmPin,
                                onValueChange = { confirmPin = it.filter(Char::isDigit).take(6) },
                                label = { Text("Confirm PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                            )
                            Button(
                                onClick = {
                                    if (pin.length !in 4..6) message = "PIN must contain 4 to 6 digits."
                                    else if (pin != confirmPin) message = "PINs do not match."
                                    else {
                                        PinStore.save(this@MainActivity, pin)
                                        hasPin = true
                                        unlocked = true
                                        pin = ""
                                        confirmPin = ""
                                        message = "PIN created. Your local finance space is unlocked."
                                    }
                                },
                                enabled = !busy && pin.length in 4..6 && confirmPin.length in 4..6,
                                modifier = Modifier.padding(top = 16.dp)
                            ) { Text("Create PIN") }
                        } else if (!unlocked) {
                            Text("Enter your PIN to open your private finance space.", modifier = Modifier.padding(top = 24.dp))
                            OutlinedTextField(
                                value = pin,
                                onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                label = { Text("Enter PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                            )
                            Button(
                                onClick = {
                                    if (PinStore.verify(this@MainActivity, pin)) {
                                        unlocked = true
                                        pin = ""
                                        message = "Unlocked. Your finance data is stored locally."
                                    } else {
                                        pin = ""
                                        message = "Incorrect PIN. Please try again."
                                    }
                                },
                                enabled = !busy && pin.length in 4..6,
                                modifier = Modifier.padding(top = 16.dp)
                            ) { Text("Unlock") }
                        } else {
                            Text("Local storage: available on this phone.", modifier = Modifier.padding(top = 18.dp))
                            Button(
                                onClick = { requestDriveAccess("backup") },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
                            ) { Text("Optional: Backup to Google Drive") }
                            Button(
                                onClick = { requestDriveAccess("restore") },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Restore from Google Drive") }
                            Button(
                                onClick = {
                                    unlocked = false
                                    pin = ""
                                    message = "App locked."
                                },
                                enabled = !busy
                            ) { Text("Lock app") }
                        }

                        if (busy) CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                        Text(message, modifier = Modifier.padding(top = 16.dp))
                    }
                }
            }
        }
    }

    private fun runDriveAction(accessToken: String, action: String, done: (String) -> Unit) {
        io.execute {
            try {
                if (action == "backup") {
                    val payload = JSONObject()
                        .put("backupVersion", 1)
                        .put("backupTime", System.currentTimeMillis())
                        .put("financeData", LocalFinanceStore.read(this))
                        .toString()
                    DriveBackup.uploadOrReplace(accessToken, payload)
                    runOnUiThread { done("Google Drive backup saved. Your local copy remains on this phone.") }
                } else {
                    val payload = JSONObject(DriveBackup.downloadLatest(accessToken))
                    val financeData = payload.optJSONObject("financeData") ?: JSONObject()
                    LocalFinanceStore.write(this, financeData)
                    runOnUiThread { done("Backup restored to this phone's local storage.") }
                }
            } catch (e: Exception) {
                runOnUiThread { done("Drive operation failed: ${e.localizedMessage ?: "Please retry"}") }
            }
        }
    }
}

private object PinStore {
    private const val PREFS = "private_pin_settings"
    private const val SALT = "pin_salt"
    private const val HASH = "pin_hash"

    fun hasPin(activity: Activity): Boolean =
        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).contains(HASH)

    fun save(activity: Activity, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
            .putString(SALT, salt.toHex())
            .putString(HASH, hash.toHex())
            .apply()
    }

    fun verify(activity: Activity, pin: String): Boolean {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val salt = prefs.getString(SALT, null)?.fromHex() ?: return false
        val expected = prefs.getString(HASH, null)?.fromHex() ?: return false
        val actual = derive(pin, salt)
        return java.security.MessageDigest.isEqual(expected, actual)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.fromHex(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

private object LocalFinanceStore {
    private const val FILE_NAME = "finance-data.json"

    fun read(activity: Activity): JSONObject {
        val file = java.io.File(activity.filesDir, FILE_NAME)
        return if (file.exists()) JSONObject(file.readText()) else JSONObject()
    }

    fun write(activity: Activity, data: JSONObject) {
        val file = java.io.File(activity.filesDir, FILE_NAME)
        file.writeText(data.toString())
    }
}
