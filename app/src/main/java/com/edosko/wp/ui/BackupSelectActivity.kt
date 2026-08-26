package com.edosko.wp.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.edosko.wp.SessionHolder
import com.edosko.wp.auth.GpsOAuthClient
import com.edosko.wp.auth.TokenStore
import com.edosko.wp.backup.WaBackupClient
import com.edosko.wp.databinding.ActivityBackupSelectBinding
import com.edosko.wp.model.BackupInfo
import com.edosko.wp.util.RecoveryStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupSelectActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBackupSelectBinding
    private val tokenStore by lazy { TokenStore(this) }
    private var backups: List<BackupInfo> = emptyList()
    private var selected: BackupInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBackupSelectBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.recyclerBackups.layoutManager = LinearLayoutManager(this)
        binding.buttonContinue.setOnClickListener {
            val pick = selected ?: return@setOnClickListener
            val state = SessionHolder.recoveryState ?: return@setOnClickListener
            state.backupName = pick.name
            state.backupPhone = pick.phoneNumber
            SessionHolder.recoveryState = state
            RecoveryStateStore.save(this, state)
            startActivity(Intent(this, PrepareRecoveryActivity::class.java))
            finish()
        }

        loadBackups()
    }

    private fun loadBackups() {
        lifecycleScope.launch {
            try {
                val androidId = SessionHolder.androidId.ifBlank {
                    tokenStore.getAndroidId().orEmpty()
                }
                val master = tokenStore.getMasterToken()
                    ?: throw Exception(getString(com.edosko.wp.R.string.err_session_not_found))
                val auth = withContext(Dispatchers.IO) {
                    GpsOAuthClient().getAuthToken(master, androidId)
                }
                backups = withContext(Dispatchers.IO) {
                    WaBackupClient(auth, master, androidId).listBackups()
                }
                if (backups.isEmpty()) throw Exception(getString(com.edosko.wp.R.string.err_no_drive_backup))
                binding.progressLoading.visibility = View.GONE
                binding.recyclerBackups.visibility = View.VISIBLE
                binding.recyclerBackups.adapter = BackupAdapter(backups) { pick ->
                    selected = pick
                    binding.buttonContinue.isEnabled = true
                }
                if (backups.size == 1) {
                    selected = backups.first()
                    binding.buttonContinue.isEnabled = true
                }
            } catch (e: Exception) {
                binding.progressLoading.visibility = View.GONE
                binding.textError.visibility = View.VISIBLE
                binding.textError.text = e.message
            }
        }
    }

    private class BackupAdapter(
        private val items: List<BackupInfo>,
        private val onSelect: (BackupInfo) -> Unit
    ) : RecyclerView.Adapter<BackupAdapter.Holder>() {

        private var selectedIndex = -1

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val phone: TextView = view.findViewById(com.edosko.wp.R.id.textPhone)
            val meta: TextView = view.findViewById(com.edosko.wp.R.id.textMeta)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(com.edosko.wp.R.layout.item_backup_select, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.phone.text = "+${item.phoneNumber}"
            val gb = item.totalSizeBytes / (1024.0 * 1024.0 * 1024.0)
            holder.meta.text = "${item.updateTime.take(19)} — ${"%.2f".format(gb)} GB"
            holder.itemView.alpha = if (position == selectedIndex) 1f else 0.85f
            holder.itemView.setOnClickListener {
                selectedIndex = position
                notifyDataSetChanged()
                onSelect(item)
            }
        }

        override fun getItemCount() = items.size
    }
}
