package com.edosko.wp.ui

import android.accounts.AccountManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.edosko.wp.SessionHolder
import com.edosko.wp.databinding.ActivityAccountBinding
import com.edosko.wp.util.DeviceInfoHelper
import com.edosko.wp.util.GoogleAccountHelper

class AccountActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountBinding
    private var selectedEmail: String? = null
    private var discoveredAccounts: List<String> = emptyList()
    private var pickerFailed = false
    private var manualRequested = false

    private val chooseAccountLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val name = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim().orEmpty()
        val type = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE)
        if (name.isNotEmpty() && (type == null || type == GoogleAccountHelper.GOOGLE_ACCOUNT_TYPE)) {
            applySelectedEmail(name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccountBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.textDeviceInfo.text = DeviceInfoHelper.buildDeviceInfo()
        binding.textAndroidId.text = DeviceInfoHelper.getAndroidId(this)
        SessionHolder.androidId = DeviceInfoHelper.getAndroidId(this)

        discoveredAccounts = GoogleAccountHelper.listGoogleAccountEmails(this)
        updateAccountUi()

        binding.buttonPickAccount.setOnClickListener { openAccountPicker() }
        binding.buttonPickFromList.setOnClickListener { showAccountListDialog() }
        binding.buttonShowManual.setOnClickListener {
            manualRequested = true
            updateAccountUi()
            binding.editManualEmail.requestFocus()
        }

        binding.editManualEmail.doAfterTextChanged {
            if (!it.isNullOrBlank()) {
                selectedEmail = null
                updateAccountUi()
            }
        }

        binding.buttonContinue.setOnClickListener {
            val manual = binding.editManualEmail.text?.toString()?.trim().orEmpty()
            val email = when {
                manual.isNotEmpty() -> manual
                !selectedEmail.isNullOrBlank() -> selectedEmail!!
                discoveredAccounts.size == 1 -> discoveredAccounts.first()
                else -> ""
            }

            if (!GoogleAccountHelper.isValidEmail(email)) {
                Toast.makeText(this, com.edosko.wp.R.string.account_invalid, Toast.LENGTH_LONG).show()
                if (shouldOfferSystemPicker()) openAccountPicker()
                return@setOnClickListener
            }

            SessionHolder.email = email
            startActivity(Intent(this, GoogleAuthActivity::class.java))
        }
    }

    private fun shouldOfferSystemPicker(): Boolean =
        GoogleAccountHelper.usesRestrictedAccountListing() || discoveredAccounts.isEmpty()

    private fun openAccountPicker() {
        try {
            chooseAccountLauncher.launch(GoogleAccountHelper.createChooseAccountIntent())
        } catch (e: Exception) {
            pickerFailed = true
            Toast.makeText(
                this,
                getString(com.edosko.wp.R.string.account_picker_failed, e.message ?: "?"),
                Toast.LENGTH_LONG
            ).show()
            updateAccountUi()
        }
    }

    private fun showAccountListDialog() {
        if (discoveredAccounts.isEmpty()) {
            openAccountPicker()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(com.edosko.wp.R.string.account_pick_button)
            .setItems(discoveredAccounts.toTypedArray()) { _, which ->
                applySelectedEmail(discoveredAccounts[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applySelectedEmail(email: String) {
        selectedEmail = email.trim()
        binding.editManualEmail.setText("")
        manualRequested = false
        pickerFailed = false
        updateAccountUi()
    }

    private fun shouldShowManualSection(): Boolean {
        if (manualRequested || pickerFailed) return true
        if (!GoogleAccountHelper.usesRestrictedAccountListing() && discoveredAccounts.isEmpty()) {
            return true
        }
        return false
    }

    private fun updateAccountUi() {
        val manual = binding.editManualEmail.text?.toString()?.trim().orEmpty()
        val displayEmail = when {
            manual.isNotEmpty() -> manual
            !selectedEmail.isNullOrBlank() -> selectedEmail
            discoveredAccounts.size == 1 -> discoveredAccounts.first().also { selectedEmail = it }
            else -> null
        }

        binding.textSelectedAccount.text = if (displayEmail.isNullOrBlank()) {
            getString(com.edosko.wp.R.string.account_not_selected)
        } else {
            getString(com.edosko.wp.R.string.account_selected, displayEmail)
        }

        val hasList = discoveredAccounts.isNotEmpty()
        binding.buttonPickFromList.visibility = if (hasList) View.VISIBLE else View.GONE
        if (hasList) {
            binding.buttonPickFromList.text = getString(
                com.edosko.wp.R.string.account_pick_from_list,
                discoveredAccounts.size
            )
        }

        val showManual = shouldShowManualSection()
        binding.manualEmailSection.visibility = if (showManual) View.VISIBLE else View.GONE

        val showManualLink = GoogleAccountHelper.usesRestrictedAccountListing() &&
            !showManual &&
            displayEmail.isNullOrBlank()
        binding.buttonShowManual.visibility = if (showManualLink) View.VISIBLE else View.GONE

        binding.textAccountHelp.visibility = when {
            !displayEmail.isNullOrBlank() -> View.GONE
            hasList && discoveredAccounts.size > 1 -> View.VISIBLE
            else -> View.GONE
        }
        if (binding.textAccountHelp.visibility == View.VISIBLE) {
            binding.textAccountHelp.text = getString(com.edosko.wp.R.string.account_help_pick_one)
        }

        binding.buttonContinue.isEnabled = true
    }
}
