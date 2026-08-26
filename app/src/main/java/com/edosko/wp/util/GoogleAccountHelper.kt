package com.edosko.wp.util

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.os.Build

object GoogleAccountHelper {

    const val GOOGLE_ACCOUNT_TYPE = "com.google"

    /** Android 8+ may block account listing; use the system account picker instead. */
    fun usesRestrictedAccountListing(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    fun listGoogleAccountEmails(context: Context): List<String> {
        return try {
            AccountManager.get(context)
                .getAccountsByType(GOOGLE_ACCOUNT_TYPE)
                .map { it.name.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun createChooseAccountIntent(selected: Account? = null): Intent {
        return AccountManager.newChooseAccountIntent(
            selected,
            null,
            arrayOf(GOOGLE_ACCOUNT_TYPE),
            false,
            null,
            null,
            null,
            null
        )
    }

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.contains('@') && trimmed.length >= 5 && !trimmed.startsWith("@")
    }
}
