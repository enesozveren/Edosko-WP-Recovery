package com.edosko.wp.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.edosko.wp.databinding.ActivityWelcomeBinding
import com.edosko.wp.util.DeviceInfoHelper
import kotlin.math.roundToInt

class WelcomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWelcomeBinding
    private lateinit var startupPermissions: StartupPermissionCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWelcomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        startupPermissions = StartupPermissionCoordinator(this)

        val freeGb = DeviceInfoHelper.getFreeSpaceGb(this)
        val ok = DeviceInfoHelper.hasEnoughStorage(this)
        binding.textStorage.text = if (ok) {
            getString(com.edosko.wp.R.string.storage_ok, freeGb.roundToInt())
        } else {
            getString(com.edosko.wp.R.string.storage_warning, freeGb.roundToInt())
        }
        binding.textStorage.setTextColor(
            getColor(if (ok) com.edosko.wp.R.color.purple_700 else android.R.color.holo_red_dark)
        )

        binding.buttonStart.setOnClickListener {
            if (!ok) {
                Toast.makeText(this, getString(com.edosko.wp.R.string.storage_warning, freeGb.roundToInt()), Toast.LENGTH_LONG).show()
            }
            startActivity(Intent(this, AccountActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        startupPermissions.startIfNeeded()
    }
}
