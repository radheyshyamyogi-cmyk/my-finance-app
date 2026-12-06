package com.radheyshyam.myfinancepersonal

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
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
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

private const val OWNER_EMAIL = "radheyshyamyogi@gmail.com"

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var userEmail by remember { mutableStateOf(auth.currentUser?.email) }
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("Your private finance space") }

                val signInOptions = remember {
                    GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestEmail()
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .build()
                }
                val signInClient = remember { GoogleSignIn.getClient(this@MainActivity, signInOptions) }

                val signInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    try {
                        // Always inspect the returned intent, even when Android reports RESULT_CANCELED.
                        // Google Sign-In often includes the real developer/configuration status in ApiException.
                        val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                            .getResult(ApiException::class.java)
                        val idToken = account.idToken
                            if (idToken.isNullOrBlank()) {
                                busy = false
                                message = "Google returned no ID token. Check the Web OAuth client ID in Firebase."
                            } else {
                                val credential = GoogleAuthProvider.getCredential(idToken, null)
                                auth.signInWithCredential(credential).addOnCompleteListener { task ->
                                    busy = false
                                    if (task.isSuccessful) {
                                        val email = task.result.user?.email
                                        if (email.equals(OWNER_EMAIL, ignoreCase = true)) {
                                            userEmail = email
                                            message = "Signed in. Your private finance space is ready."
                                        } else {
                                            auth.signOut()
                                            signInClient.signOut()
                                            message = "This Google account is not allowed for this private app."
                                        }
                                    } else {
                                        message = "Firebase sign-in failed: ${task.exception?.localizedMessage ?: "Unknown authentication error"}"
                                    }
                                }
                            }
                    } catch (e: ApiException) {
                        busy = false
                        message = "Google Sign-In API error: statusCode=${e.statusCode}, statusMessage=${e.statusMessage ?: "none"}, activityResult=${result.resultCode}. Please send this full message."
                    } catch (e: Exception) {
                        busy = false
                        message = "Google sign-in error (${e.javaClass.simpleName}): ${e.localizedMessage ?: "Please retry"} (activityResult=${result.resultCode})"
                    }
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("My Finance Personal", style = MaterialTheme.typography.headlineMedium)
                        Text("Private V5 · Cloud sync", modifier = Modifier.padding(top = 8.dp))
                        if (userEmail == null) {
                            Button(
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    message = "Opening Google sign-in…"
                                    signInLauncher.launch(signInClient.signInIntent)
                                }
                            ) { Text("Continue with Google") }
                        } else {
                            Text("Signed in as $userEmail")
                            Button(onClick = {
                                auth.signOut()
                                signInClient.signOut()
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
}
