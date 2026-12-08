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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

private const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val ownerPhone = BuildConfig.OWNER_PHONE_NUMBER
                var signedIn by remember {
                    mutableStateOf(auth.currentUser?.phoneNumber == ownerPhone && ownerPhone.isNotBlank())
                }
                var phone by remember { mutableStateOf(ownerPhone) }
                var otp by remember { mutableStateOf("") }
                var verificationId by remember { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("Your data stays on this phone unless you choose Google Drive backup.") }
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
                            runDriveAction(token, driveAction) { resultText ->
                                busy = false
                                message = resultText
                            }
                        }
                    } catch (e: Exception) {
                        busy = false
                        message = "Drive authorization failed: ${e.localizedMessage ?: "Please retry"}"
                    }
                }

                fun requestDriveBackup(action: String) {
                    driveAction = action
                    busy = true
                    message = "Choose a Google account and allow private app-data backup…"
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
                                    runDriveAction(token, action) { resultText ->
                                        busy = false
                                        message = resultText
                                    }
                                }
                            }
                        }
                        .addOnFailureListener {
                            busy = false
                            message = "Google Drive access failed: ${it.localizedMessage ?: "Please retry"}"
                        }
                }

                fun finishPhoneSignIn(credential: com.google.firebase.auth.PhoneAuthCredential) {
                    auth.signInWithCredential(credential).addOnCompleteListener { task ->
                        busy = false
                        if (task.isSuccessful && task.result.user?.phoneNumber == ownerPhone) {
                            signedIn = true
                            message = "Mobile verification successful. Your local finance space is ready."
                        } else {
                            auth.signOut()
                            signedIn = false
                            message = if (task.isSuccessful) "This mobile number is not authorized for this private app."
                            else "OTP verification failed: ${task.exception?.localizedMessage ?: "Please retry"}"
                        }
                    }
                }

                fun sendOtp() {
                    if (ownerPhone.isBlank() || phone.trim() != ownerPhone) {
                        message = "Only the owner's registered mobile number can sign in."
                        return
                    }
                    busy = true
                    message = "Sending OTP by SMS…"
                    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                        override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                            finishPhoneSignIn(credential)
                        }
                        override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                            busy = false
                            message = "OTP could not be sent: ${e.localizedMessage ?: "Check Firebase Phone Authentication settings"}"
                        }
                        override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
                            verificationId = id
                            busy = false
                            message = "OTP sent. Enter the SMS code to continue."
                        }
                    }
                    val options = PhoneAuthOptions.newBuilder(auth)
                        .setPhoneNumber(ownerPhone)
                        .setTimeout(60L, TimeUnit.SECONDS)
                        .setActivity(this@MainActivity)
                        .setCallbacks(callbacks)
                        .build()
                    PhoneAuthProvider.verifyPhoneNumber(options)
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                        Text("Private V5 · Mobile OTP · Local storage", modifier = Modifier.padding(top = 8.dp))
                        if (!signedIn) {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text("Registered mobile number") },
                                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                                enabled = !busy
                            )
                            if (verificationId == null) {
                                Button(
                                    onClick = { sendOtp() },
                                    enabled = !busy,
                                    modifier = Modifier.padding(top = 12.dp)
                                ) { Text("Send OTP") }
                            } else {
                                OutlinedTextField(
                                    value = otp,
                                    onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Enter 6-digit OTP") },
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                                    enabled = !busy
                                )
                                Button(
                                    onClick = {
                                        val id = verificationId
                                        if (id != null && otp.length == 6) {
                                            busy = true
                                            finishPhoneSignIn(PhoneAuthProvider.getCredential(id, otp))
                                        } else message = "Please enter the 6-digit OTP."
                                    },
                                    enabled = !busy && otp.length == 6,
                                    modifier = Modifier.padding(top = 12.dp)
                                ) { Text("Verify OTP") }
                                Button(
                                    onClick = { verificationId = null; otp = ""; sendOtp() },
                                    enabled = !busy
                                ) { Text("Resend OTP") }
                            }
                        } else {
                            Text("Signed in with your registered mobile number.")
                            Text("Local storage: enabled on this phone", modifier = Modifier.padding(top = 12.dp))
                            Button(
                                onClick = { requestDriveBackup("backup") },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
                            ) { Text("Optional: Backup to Google Drive") }
                            Button(
                                onClick = { requestDriveBackup("restore") },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Restore from Google Drive") }
                            Button(
                                onClick = {
                                    auth.signOut()
                                    signedIn = false
                                    verificationId = null
                                    otp = ""
                                    message = "Signed out."
                                },
                                enabled = !busy
                            ) { Text("Sign out") }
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
                        .put("ownerPhone", BuildConfig.OWNER_PHONE_NUMBER)
                        .put("financeData", LocalFinanceStore.read(this))
                        .toString()
                    DriveBackup.uploadOrReplace(accessToken, payload)
                    runOnUiThread { done("Google Drive backup saved. Local copy remains on this phone.") }
                } else {
                    val payload = JSONObject(DriveBackup.downloadLatest(accessToken))
                    if (payload.optString("ownerPhone") != BuildConfig.OWNER_PHONE_NUMBER) {
                        throw IllegalStateException("This backup does not belong to the registered mobile account.")
                    }
                    val financeData = payload.optJSONObject("financeData") ?: JSONObject()
                    LocalFinanceStore.write(this, financeData)
                    runOnUiThread { done("Backup restored to this phone's local storage.") }
                }
            } catch (e: Exception) {
                runOnUiThread { done("Backup failed: ${e.localizedMessage ?: "Drive error"}") }
            }
        }
    }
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
