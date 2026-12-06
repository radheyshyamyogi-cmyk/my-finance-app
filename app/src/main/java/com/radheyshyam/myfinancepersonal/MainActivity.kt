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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

private const val OWNER_EMAIL = "radheyshyamyogi@gmail.com"
private const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var userEmail by remember { mutableStateOf(auth.currentUser?.email) }
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("Your private finance space") }
                var driveAction by remember { mutableStateOf("backup") }

                val signInLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    try {
                        val account = com.google.android.gms.auth.api.signin.GoogleSignIn
                            .getSignedInAccountFromIntent(result.data)
                            .getResult(com.google.android.gms.common.api.ApiException::class.java)
                        val idToken = account.idToken
                        if (idToken.isNullOrBlank()) {
                            busy = false
                            message = "Google returned no ID token. Check Firebase Web OAuth client."
                        } else {
                            auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
                                .addOnCompleteListener { task ->
                                    busy = false
                                    if (task.isSuccessful) {
                                        val email = task.result.user?.email
                                        if (email.equals(OWNER_EMAIL, ignoreCase = true)) {
                                            userEmail = email
                                            message = "Signed in. Your private finance space is ready."
                                        } else {
                                            auth.signOut()
                                            userEmail = null
                                            message = "This Google account is not allowed for this private app."
                                        }
                                    } else {
                                        message = "Firebase sign-in failed: ${task.exception?.localizedMessage ?: "Unknown error"}"
                                    }
                                }
                        }
                    } catch (e: Exception) {
                        busy = false
                        message = "Google sign-in failed: ${e.localizedMessage ?: "Please retry"}"
                    }
                }

                val driveConsentLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    try {
                        val authorization = AuthorizationResult.fromIntent(result.data)
                        val token = authorization?.accessToken
                        if (result.resultCode != Activity.RESULT_OK || token.isNullOrBlank()) {
                            busy = false
                            message = "Google Drive permission was cancelled. Please try again."
                        } else {
                            performDriveAction(driveAction, token) {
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
                    message = "Requesting secure Google Drive access…"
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
                                    message = "Could not open Drive permission: ${e.localizedMessage}"
                                }
                            } else {
                                val token = authorization.accessToken
                                if (token.isNullOrBlank()) {
                                    busy = false
                                    message = "Google did not return Drive access. Please retry."
                                } else {
                                    performDriveAction(action, token) {
                                        busy = false
                                        message = it
                                    }
                                }
                            }
                        }
                        .addOnFailureListener { error ->
                            busy = false
                            message = "Google Drive access failed: ${error.localizedMessage ?: "Please retry"}"
                        }
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                        Text("Private V5 · Google Drive backup", modifier = Modifier.padding(top = 8.dp))
                        if (userEmail == null) {
                            Button(enabled = !busy, onClick = {
                                busy = true
                                message = "Opening Google sign-in…"
                                val options = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                                    com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
                                ).requestEmail()
                                    .requestIdToken(getString(R.string.default_web_client_id))
                                    .build()
                                signInLauncher.launch(
                                    com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this@MainActivity, options).signInIntent
                                )
                            }) { Text("Continue with Google") }
                        } else {
                            Text("Signed in as $userEmail")
                            Button(enabled = !busy, onClick = { requestDriveAccess("backup") }) {
                                Text("Backup to Google Drive")
                            }
                            Button(enabled = !busy, onClick = { requestDriveAccess("restore") }) {
                                Text("Restore from Google Drive")
                            }
                            Button(enabled = !busy, onClick = {
                                auth.signOut()
                                userEmail = null
                                message = "Signed out"
                            }) { Text("Sign out") }
                        }
                        if (busy) CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                        Text(message, modifier = Modifier.padding(top = 16.dp))
                    }
                }
            }
        }
    }

    private fun performDriveAction(action: String, accessToken: String, done: (String) -> Unit) {
        val user = auth.currentUser
        if (user == null || !user.email.equals(OWNER_EMAIL, ignoreCase = true)) {
            done("Please sign in with the owner's Google account first.")
            return
        }
        val financeDoc = firestore.collection("users").document(user.uid)
            .collection("financeData").document("current")

        if (action == "backup") {
            financeDoc.get()
                .addOnSuccessListener { snapshot ->
                    val financeData = snapshot.data
                    if (financeData.isNullOrEmpty()) {
                        done("No finance data is saved in the cloud yet. The backup button is ready; connect/import the finance records module before creating a full backup.")
                        return@addOnSuccessListener
                    }
                    val json = JSONObject(financeData)
                        .put("backupVersion", 1)
                        .put("backupTime", System.currentTimeMillis())
                        .put("ownerUid", user.uid)
                        .toString()
                    io.execute {
                        try {
                            DriveBackup.uploadOrReplace(accessToken, json)
                            runOnUiThread { done("Backup saved in your Google Drive private app-data area.") }
                        } catch (e: Exception) {
                            runOnUiThread { done("Backup failed: ${e.localizedMessage ?: "Drive error"}") }
                        }
                    }
                }
                .addOnFailureListener { done("Could not read finance data: ${it.localizedMessage}") }
        } else {
            io.execute {
                try {
                    val json = JSONObject(DriveBackup.downloadLatest(accessToken))
                    if (json.optString("ownerUid") != user.uid) {
                        throw IllegalStateException("This backup belongs to a different Google account.")
                    }
                    json.remove("backupVersion")
                    json.remove("backupTime")
                    json.remove("ownerUid")
                    financeDoc.set(json.toMapSafe())
                        .addOnSuccessListener { done("Backup restored to your private cloud finance record.") }
                        .addOnFailureListener { done("Restore failed: ${it.localizedMessage}") }
                } catch (e: Exception) {
                    runOnUiThread { done("Restore failed: ${e.localizedMessage ?: "No valid backup found"}") }
                }
            }
        }
    }
}

private fun JSONObject.toMapSafe(): Map<String, Any?> {
    val result = mutableMapOf<String, Any?>()
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        result[key] = when (val value = get(key)) {
            JSONObject.NULL -> null
            is JSONObject -> value.toMapSafe()
            is JSONArray -> value.toListSafe()
            else -> value
        }
    }
    return result
}

private fun JSONArray.toListSafe(): List<Any?> =
    (0 until length()).map { index ->
        when (val value = get(index)) {
            JSONObject.NULL -> null
            is JSONObject -> value.toMapSafe()
            is JSONArray -> value.toListSafe()
            else -> value
        }
    }
