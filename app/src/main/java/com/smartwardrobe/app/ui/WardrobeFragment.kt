package com.smartwardrobe.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.WardrobeCatalog
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WardrobeTagger
import com.smartwardrobe.app.databinding.FragmentWardrobeBinding
import com.smartwardrobe.app.model.ClothingItem
import kotlinx.coroutines.launch

class WardrobeFragment : Fragment() {

    private var _binding: FragmentWardrobeBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: WardrobeRepository
    private lateinit var prefs: Prefs
    private lateinit var adapter: ClothingAdapter
    private var filter = "全部"
    private var tagging = false
    private var knownCategories: List<String> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWardrobeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repository = WardrobeRepository.get(requireContext())
        prefs = Prefs(requireContext())
        adapter = ClothingAdapter(
            onClick = { item -> openEditor(item) },
            onToggleFavorite = { item ->
                repository.update(item.copy(favorite = !item.favorite))
                refresh()
            }
        )
        binding.rvItems.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvItems.adapter = adapter
        binding.rvItems.itemAnimator = DefaultItemAnimator().apply {
            addDuration = 180L
            removeDuration = 160L
            moveDuration = 180L
            changeDuration = 160L
        }

        buildFilterChips()
        knownCategories = WardrobeCatalog.categories(prefs)
        binding.etSearch.doAfterTextChanged { refresh() }
        binding.fabAdd.setOnClickListener { openEditor(null) }
        binding.btnEmptyAdd.setOnClickListener { openEditor(null) }
        binding.btnAdvice.setOnClickListener {
            startActivity(Intent(requireContext(), ShoppingAdviceActivity::class.java))
        }
        binding.btnDiy.setOnClickListener {
            startActivity(Intent(requireContext(), DiyOutfitActivity::class.java))
        }
        binding.fabAutoTag.setOnClickListener { confirmAutoTag() }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden && _binding != null) {
            syncFilterChips()
            refresh()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            syncFilterChips()
            refresh()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun buildFilterChips() {
        val options = listOf("全部", "收藏") + WardrobeCatalog.categories(prefs)
        options.forEach { option ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipGroupFilter, false) as Chip
            chip.text = option
            chip.isChecked = option == filter
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    filter = option
                    refresh()
                }
            }
            binding.chipGroupFilter.addView(chip)
        }
    }

    /** 一键整理可能新建分类，重建筛选条让新分类立刻可用。 */
    private fun rebuildFilterChips() {
        binding.chipGroupFilter.removeAllViews()
        val options = listOf("全部", "收藏") + WardrobeCatalog.categories(prefs)
        if (filter !in options) filter = "全部"
        knownCategories = WardrobeCatalog.categories(prefs)
        buildFilterChips()
    }

    /** 在编辑页识别出新分类后，回到衣橱时同步筛选条。 */
    private fun syncFilterChips() {
        if (WardrobeCatalog.categories(prefs) != knownCategories) rebuildFilterChips()
    }

    private fun confirmAutoTag() {
        if (tagging) return
        val total = repository.all().size
        if (total == 0) {
            Toast.makeText(requireContext(), R.string.auto_tag_empty, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.auto_tag_title)
            .setMessage(getString(R.string.auto_tag_message, total, engineLabel()))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.auto_tag_start) { _, _ -> runAutoTag(total) }
            .show()
    }

    private fun engineLabel(): String = when {
        LocalLlm.isActive() -> getString(R.string.auto_tag_engine_local)
        prefs.aiEnabled && prefs.aiConfig().isReady -> getString(R.string.auto_tag_engine_cloud)
        else -> getString(R.string.auto_tag_engine_rule)
    }

    private fun runAutoTag(total: Int) {
        if (tagging) return
        tagging = true

        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
        }
        val bar = LinearProgressIndicator(requireContext()).apply { isIndeterminate = true }
        val label = TextView(requireContext()).apply {
            text = getString(R.string.auto_tag_progress, 0, total)
            gravity = Gravity.START
            setPadding(0, padding / 2, 0, 0)
        }
        container.addView(bar)
        container.addView(label)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.auto_tag_running)
            .setView(container)
            .setCancelable(false)
            .create()
        dialog.show()

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                WardrobeTagger.run(prefs, repository) { done, all ->
                    val root = _binding?.root ?: return@run
                    root.post {
                        if (_binding != null) {
                            label.text = getString(R.string.auto_tag_progress, done, all)
                        }
                    }
                }
            }
            runCatching { dialog.dismiss() }
            tagging = false
            if (_binding == null) return@launch
            result.onSuccess { summary ->
                rebuildFilterChips()
                refresh()
                val created = buildString {
                    if (summary.newCategories.isNotEmpty()) {
                        append(getString(R.string.auto_tag_new_categories, summary.newCategories.joinToString("、")))
                    }
                    if (summary.newTags.isNotEmpty()) {
                        if (isNotEmpty()) append("；")
                        append(getString(R.string.auto_tag_new_tags, summary.newTags.joinToString("、")))
                    }
                }
                val message = if (created.isEmpty()) {
                    getString(R.string.auto_tag_done, summary.updated)
                } else {
                    getString(R.string.auto_tag_done, summary.updated) + "\n" + created
                }
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                Toast.makeText(
                    requireContext(),
                    getString(R.string.auto_tag_failed, error.message ?: "未知错误"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun refresh() {
        val all = repository.all()
        val query = binding.etSearch.text?.toString()?.trim().orEmpty()

        var shown = when (filter) {
            "全部" -> all
            "收藏" -> all.filter { it.favorite }
            else -> all.filter { it.category == filter }
        }
        if (query.isNotEmpty()) {
            shown = shown.filter { item ->
                item.name.contains(query, ignoreCase = true) ||
                        item.category.contains(query, ignoreCase = true) ||
                        item.colorName.contains(query, ignoreCase = true) ||
                        item.tags.any { it.contains(query, ignoreCase = true) }
            }
        }

        adapter.submitList(shown)
        binding.tvCount.text = "共 ${all.size} 件"

        val empty = shown.isEmpty()
        binding.layoutEmpty.isVisible = empty
        binding.rvItems.isVisible = !empty
        if (empty) {
            if (all.isEmpty()) {
                binding.tvEmptyTitle.text = getString(R.string.empty_wardrobe_title)
                binding.tvEmptyDesc.text = getString(R.string.empty_wardrobe_desc)
                binding.btnEmptyAdd.isVisible = true
            } else {
                binding.tvEmptyTitle.text = "没有找到匹配的衣物"
                binding.tvEmptyDesc.text = "换个关键词或分类试试"
                binding.btnEmptyAdd.isVisible = false
            }
        }
    }

    private fun openEditor(item: ClothingItem?) {
        val intent = Intent(requireContext(), AddItemActivity::class.java)
        item?.let { intent.putExtra(AddItemActivity.EXTRA_ID, it.id) }
        startActivity(intent)
    }
}
