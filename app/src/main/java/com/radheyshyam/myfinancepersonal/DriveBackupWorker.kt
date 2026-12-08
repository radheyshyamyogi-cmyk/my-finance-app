package com.radheyshyam.myfinancepersonal

import android.accounts.Account
import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GooglePlayServicesAvailabilityException
import com.google.android.gms.auth.GoogleAuthUtil.GOOGLE_ACCOUNT_TYPE
import com.google.android.gms.auth.api.signin.GoogleSignIn
import java.io.IOException

class DriveBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        return try {
            val account = GoogleSignIn.getLastSignedInAccount(applicationContext)?.account
                ?: return Result.failure()
            val json = SecureBackupStore.read(applicationContext) ?: return Result.success()
            val token = GoogleAuthUtil.getToken(applicationContext, account, "oauth2:https://www.googleapis.com/auth/drive.appdata")
            DriveBackup.uploadOrReplace(token, json)
            applicationContext.getSharedPreferences("finance_drive_backup", Context.MODE_PRIVATE)
                .edit().putLong("last_success_ms", System.currentTimeMillis()).apply()
            Result.success()
        } catch (e: UserRecoverableAuthException) {
            Result.failure()
        } catch (e: GoogleAuthException) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Result.retry()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
