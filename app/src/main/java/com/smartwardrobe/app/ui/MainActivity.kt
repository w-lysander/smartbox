package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.Manifest
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.smartwardrobe.app.R
import com.smartwardrobe.app.databinding.ActivityMainBinding
import com.smartwardrobe.app.util.LocationHelper
import com.smartwardrobe.app.widget.OutfitWidgetProvider

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var lastTabIndex = -1

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.any { it }
        Toast.makeText(
            this,
            if (granted) "已获得定位权限，可在「我的」使用当前位置"
            else "未获得定位权限，可在「我的」手动搜索通勤城市",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        ensureFragments()

        val startTab = savedInstanceState?.getInt(STATE_TAB, R.id.nav_home) ?: R.id.nav_home
        binding.bottomNav.selectedItemId = startTab
        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }
        // 选中项未变化时不会触发监听，这里主动展示一次，顺便播放进入动画
        showTab(startTab)

        requestLocationIfNeeded()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_TAB, binding.bottomNav.selectedItemId)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        // 回到前台时同步桌面小组件，保证展示的是最近的穿搭记录
        OutfitWidgetProvider.refresh(this)
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.fragmentContainer) { view, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            // 底部预留悬浮 Tab 的高度，避免列表/卡片文字被玻璃底板压住
            val barClearance = (96 * resources.displayMetrics.density).toInt()
            view.setPadding(0, statusBar.top, 0, navBar.bottom + barClearance)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavCard) { view, insets ->
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            params.bottomMargin = (16 * resources.displayMetrics.density).toInt() + navBar.bottom
            view.layoutParams = params
            insets
        }
        // 悬浮底板已处理导航栏，避免 BottomNavigationView 再额外加内边距
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNav) { _, _ ->
            WindowInsetsCompat.CONSUMED
        }
    }

    /**
     * 确保五个 Tab 都已创建。配置变更后 FragmentManager 会恢复已有实例，
     * 只补建缺失的部分，避免 findFragmentByTag 返回 null 导致切换空白。
     */
    private fun ensureFragments() {
        val manager = supportFragmentManager
        if (manager.isStateSaved) return
        val factories: Map<String, () -> Fragment> = linkedMapOf(
            TAG_HOME to { HomeFragment() },
            TAG_WARDROBE to { WardrobeFragment() },
            TAG_TRYON to { TryOnFragment() },
            TAG_HISTORY to { HistoryFragment() },
            TAG_PROFILE to { ProfileFragment() }
        )
        val missing = factories.filterKeys { manager.findFragmentByTag(it) == null }
        if (missing.isEmpty()) return

        val add = manager.beginTransaction()
        missing.forEach { (tag, factory) ->
            add.add(R.id.fragment_container, factory(), tag)
        }
        add.commitNow()

        val hide = manager.beginTransaction()
        missing.keys.forEach { tag ->
            manager.findFragmentByTag(tag)?.let { hide.hide(it) }
        }
        hide.commitNow()
    }

    fun selectTab(itemId: Int) {
        binding.bottomNav.selectedItemId = itemId
    }

    private fun showTab(itemId: Int) {
        val targetTag = tagFor(itemId)
        val manager = supportFragmentManager
        if (manager.isStateSaved) return
        val target = manager.findFragmentByTag(targetTag) ?: return
        val index = TAB_IDS.indexOf(itemId).coerceAtLeast(0)
        val wasVisible = target.isVisible

        val transaction = manager.beginTransaction()
        TAGS.forEach { tag ->
            val fragment = manager.findFragmentByTag(tag) ?: return@forEach
            if (tag == targetTag) transaction.show(fragment) else transaction.hide(fragment)
        }
        transaction.commit()

        val direction = when {
            lastTabIndex < 0 -> 0
            index > lastTabIndex -> 1
            index < lastTabIndex -> -1
            else -> 0
        }
        // 重复点击当前页时不再播放动画，避免闪烁
        if (!(wasVisible && direction == 0)) {
            animateTab(target, direction)
        }
        lastTabIndex = index
        bounceNavIcon(itemId)
    }

    private fun tagFor(itemId: Int): String = when (itemId) {
        R.id.nav_wardrobe -> TAG_WARDROBE
        R.id.nav_tryon -> TAG_TRYON
        R.id.nav_history -> TAG_HISTORY
        R.id.nav_profile -> TAG_PROFILE
        else -> TAG_HOME
    }

    /** 按 Tab 方向做左右滑入，首次进入只做淡入，避免整屏位移。 */
    private fun animateTab(fragment: Fragment, direction: Int) {
        val view = fragment.view ?: return
        val distance = direction * 26f * resources.displayMetrics.density
        view.animate().cancel()
        view.alpha = if (direction == 0) 0f else 1f
        view.translationX = distance
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(if (direction == 0) 220L else 260L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun bounceNavIcon(itemId: Int) {
        val itemView: View = binding.bottomNav.findViewById(itemId) ?: return
        val icon = itemView.firstImageView() ?: itemView
        Reveal.bounce(icon)
    }

    private fun View.firstImageView(): View? {
        if (this is android.widget.ImageView) return this
        if (this !is ViewGroup) return null
        for (index in 0 until childCount) {
            val found = getChildAt(index).firstImageView()
            if (found != null) return found
        }
        return null
    }

    private fun requestLocationIfNeeded() {
        if (LocationHelper.hasPermission(this)) return
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    companion object {
        private const val STATE_TAB = "state_tab"
        private const val TAG_HOME = "home"
        private const val TAG_WARDROBE = "wardrobe"
        private const val TAG_TRYON = "tryon"
        private const val TAG_HISTORY = "history"
        private const val TAG_PROFILE = "profile"
        private val TAGS = listOf(TAG_HOME, TAG_WARDROBE, TAG_TRYON, TAG_HISTORY, TAG_PROFILE)
        private val TAB_IDS = listOf(
            R.id.nav_home,
            R.id.nav_wardrobe,
            R.id.nav_tryon,
            R.id.nav_history,
            R.id.nav_profile
        )
    }
}
