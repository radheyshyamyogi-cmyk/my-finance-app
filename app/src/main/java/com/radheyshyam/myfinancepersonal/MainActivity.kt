package com.radheyshyam.myfinancepersonal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

private const val OWNER_EMAIL = "radheyshyamyogi@gmail.com"

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val credentialManager by lazy { CredentialManager.create(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var userEmail by remember { mutableStateOf(auth.currentUser?.email) }
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("Your private finance space") }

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
                                    lifecycleScope.launch {
                                        try {
                                            val googleOption = GetGoogleIdOption.Builder()
                                                .setFilterByAuthorizedAccounts(false)
                                                .setServerClientId(getString(R.string.default_web_client_id))
                                                .setAutoSelectEnabled(false)
                                                .build()
                                            val request = GetCredentialRequest.Builder()
                                                .addCredentialOption(googleOption)
                                                .build()
                                            val result = credentialManager.getCredential(this@MainActivity, request)
                                            val googleCredential = GoogleIdTokenCredential.createFrom(result.credential.data)
                                            val firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.idToken, null)
                                            val signedIn = auth.signInWithCredential(firebaseCredential).awaitResult()
                                            val email = signedIn.user?.email
                                            if (email.equals(OWNER_EMAIL, ignoreCase = true)) {
                                                userEmail = email
                                                message = "Signed in. Your finance data will sync securely."
                                            } else {
                                                auth.signOut()
                                                message = "This Google account is not allowed for this private app."
                                            }
                                        } catch (e: Exception) {
                                            message = "Google sign-in failed (" + e.javaClass.simpleName + "): " + (e.localizedMessage ?: "Please check Google OAuth setup.")
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                            ) { Text("Continue with Google") }
                        } else {
                            Text("Signed in as $userEmail")
                            Button(onClick = {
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
}
