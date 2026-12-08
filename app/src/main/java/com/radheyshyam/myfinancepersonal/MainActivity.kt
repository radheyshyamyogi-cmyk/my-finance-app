package com.radheyshyam.myfinancepersonal

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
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
import androidx.compose.ui.viewinterop.AndroidView
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var hasPin by remember { mutableStateOf(PinStore.hasPin(this@MainActivity)) }
                var unlocked by remember { mutableStateOf(false) }
                var pin by remember { mutableStateOf("") }
                var confirmPin by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("Your finance records stay on this phone.") }

                Surface(modifier = Modifier.fillMaxSize()) {
                    if (unlocked) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                WebView(context).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = true
                                    webChromeClient = WebChromeClient()
                                    webViewClient = WebViewClient()
                                    loadUrl("file:///android_asset/index.html")
                                }
                            }
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                            Text("Private V5.4 · PIN lock · Full finance manager", modifier = Modifier.padding(top = 8.dp))
                            if (!hasPin) {
                                Text("Create a 4–6 digit PIN for this phone.", modifier = Modifier.padding(top = 24.dp))
                                OutlinedTextField(
                                    value = pin,
                                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Create PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                )
                                OutlinedTextField(
                                    value = confirmPin,
                                    onValueChange = { confirmPin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Confirm PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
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
                                        }
                                    },
                                    enabled = pin.length in 4..6 && confirmPin.length in 4..6,
                                    modifier = Modifier.padding(top = 16.dp)
                                ) { Text("Create PIN & Open Finance App") }
                            } else {
                                Text("Enter your PIN to open your finance records.", modifier = Modifier.padding(top = 24.dp))
                                OutlinedTextField(
                                    value = pin,
                                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Enter PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                )
                                Button(
                                    onClick = {
                                        if (PinStore.verify(this@MainActivity, pin)) {
                                            unlocked = true
                                            pin = ""
                                        } else {
                                            pin = ""
                                            message = "Incorrect PIN. Please try again."
                                        }
                                    },
                                    enabled = pin.length in 4..6,
                                    modifier = Modifier.padding(top = 16.dp)
                                ) { Text("Unlock") }
                            }
                            Text(message, modifier = Modifier.padding(top = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

private object PinStore {
    private const val PREFS = "private_pin_settings"
    private const val SALT = "pin_salt"
    private const val HASH = "pin_hash"

    fun hasPin(activity: android.app.Activity): Boolean =
        activity.getSharedPreferences(PREFS, android.app.Activity.MODE_PRIVATE).contains(HASH)

    fun save(activity: android.app.Activity, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        activity.getSharedPreferences(PREFS, android.app.Activity.MODE_PRIVATE).edit()
            .putString(SALT, salt.toHex())
            .putString(HASH, hash.toHex())
            .apply()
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
