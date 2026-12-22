package com.smartwardrobe.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.OutfitRecord
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.databinding.FragmentHistoryBinding

class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private lateinit var historyRepository: HistoryRepository
    private lateinit var wardrobeRepository: WardrobeRepository
    private lateinit var adapter: HistoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        historyRepository = HistoryRepository.get(requireContext())
        wardrobeRepository = WardrobeRepository.get(requireContext())

        adapter = HistoryAdapter(
            onClick = { row -> openPreview(row.record) },
            onDelete = { row -> confirmDelete(row.record) },
            onEdit = { row -> openEdit(row.record) }
        )
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistory.adapter = adapter
        binding.rvHistory.itemAnimator = DefaultItemAnimator().apply {
            addDuration = 180L
            removeDuration = 160L
            moveDuration = 180L
            changeDuration = 160L
        }
        binding.btnClear.setOnClickListener { confirmClear() }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden && _binding != null) refresh()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) refresh()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun refresh() {
        val records = historyRepository.all()
        val rows = records.map { record ->
            HistoryRow(record, record.itemIds().mapNotNull { wardrobeRepository.find(it) })
        }
        adapter.submitList(rows)

        val empty = records.isEmpty()
        binding.tvCount.text = "${records.size} 套"
        binding.btnClear.isVisible = !empty
        binding.layoutEmpty.isVisible = empty
        binding.rvHistory.isVisible = !empty
    }

    private fun openPreview(record: OutfitRecord) {
        val intent = Intent(requireContext(), OutfitPreviewActivity::class.java).apply {
            putExtra(OutfitPreviewActivity.EXTRA_OUTER, record.outerId)
            putExtra(OutfitPreviewActivity.EXTRA_TOP, record.topId)
            putExtra(OutfitPreviewActivity.EXTRA_BOTTOM, record.bottomId)
            putExtra(OutfitPreviewActivity.EXTRA_SHOES, record.shoesId)
            putExtra(OutfitPreviewActivity.EXTRA_ACCESSORY, record.accessoryId)
            putStringArrayListExtra(
                OutfitPreviewActivity.EXTRA_EXTRA_IDS,
                ArrayList(record.extraIds)
            )
            putExtra(OutfitPreviewActivity.EXTRA_ADVICE, record.advice)
            putExtra(OutfitPreviewActivity.EXTRA_HIGHLIGHT, record.highlight)
            putExtra(OutfitPreviewActivity.EXTRA_HOLIDAY, record.holiday)
        }
        startActivity(intent)
    }

    private fun openEdit(record: OutfitRecord) {
        val intent = Intent(requireContext(), DiyOutfitActivity::class.java).apply {
            putExtra(DiyOutfitActivity.EXTRA_RECORD_ID, record.id)
        }
        startActivity(intent)
    }

    private fun confirmDelete(record: OutfitRecord) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete)
            .setMessage("删除这条穿搭记录？")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                historyRepository.remove(record.id)
                refresh()
            }
            .show()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.clear_history_title)
            .setMessage(R.string.clear_history_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                historyRepository.clear()
                refresh()
            }
            .show()
    }
}
