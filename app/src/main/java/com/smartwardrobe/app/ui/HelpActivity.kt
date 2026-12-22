package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.smartwardrobe.app.BuildConfig
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.UpdateChecker
import com.smartwardrobe.app.databinding.ActivityHelpBinding

/**
 * 帮助与反馈：常见问题、反馈入口与设备信息复制。
 */
class HelpActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHelpBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityHelpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.tvVersion.text = getString(R.string.help_version, BuildConfig.VERSION_NAME)
        binding.btnFeedback.setOnClickListener { open(UpdateChecker.ISSUES_URL) }
        binding.btnRepo.setOnClickListener { open(UpdateChecker.RELEASES_URL) }
        binding.btnCopyInfo.setOnClickListener { copyFeedbackInfo() }
    }

    private fun open(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(this, R.string.help_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyFeedbackInfo() {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val info = buildString {
            append("拾衣版本：").append(BuildConfig.VERSION_NAME)
            append("\n设备：").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append("\n系统：Android ").append(Build.VERSION.RELEASE)
            append("\n架构：").append(abi)
        }
        val manager = getSystemService(ClipboardManager::class.java) ?: return
        manager.setPrimaryClip(ClipData.newPlainText("拾衣反馈信息", info))
        Toast.makeText(this, R.string.help_feedback_copied, Toast.LENGTH_SHORT).show()
    }
}
