package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.card.MaterialCardView
import com.smartwardrobe.app.BuildConfig
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.Changelog
import com.smartwardrobe.app.databinding.ActivityChangelogBinding

/**
 * 更新日志：按版本倒序展示每次更新内容。
 */
class ChangelogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChangelogBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityChangelogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        renderNotes()
    }

    private fun renderNotes() {
        val container = binding.containerChangelog
        container.removeAllViews()
        Changelog.NOTES.forEachIndexed { index, note ->
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = if (index == 0) dp(4) else dp(12) }
                radius = dp(18).toFloat()
                strokeWidth = dp(1)
                cardElevation = 0f
                setStrokeColor(MaterialColors.getColor(this@ChangelogActivity, R.attr.colorOutlineVariant, 0))
                setCardBackgroundColor(MaterialColors.getColor(this@ChangelogActivity, R.attr.colorSurface, 0))
            }
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }
            val current = note.version == BuildConfig.VERSION_NAME
            val title = TextView(this).apply {
                text = if (current) {
                    getString(R.string.changelog_version_current, note.version)
                } else {
                    getString(R.string.changelog_version, note.version)
                }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    MaterialColors.getColor(
                        this@ChangelogActivity,
                        if (current) R.attr.colorPrimary else R.attr.colorOnSurface,
                        0
                    )
                )
            }
            val date = TextView(this).apply {
                text = note.date
                textSize = 11f
                setTextColor(MaterialColors.getColor(this@ChangelogActivity, R.attr.colorOutline, 0))
                setPadding(0, dp(2), 0, 0)
            }
            content.addView(title)
            content.addView(date)
            note.items.forEach { entry ->
                val line = TextView(this).apply {
                    text = getString(R.string.changelog_item, entry)
                    textSize = 12f
                    setLineSpacing(dp(2).toFloat(), 1f)
                    setTextColor(
                        MaterialColors.getColor(
                            this@ChangelogActivity,
                            R.attr.colorOnSurfaceVariant,
                            0
                        )
                    )
                    setPadding(0, dp(7), 0, 0)
                }
                content.addView(line)
            }
            card.addView(content)
            container.addView(card)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
