package com.nova.browser.browser

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.MainActivity
import com.nova.browser.R
import com.nova.browser.data.HistoryStore
import com.nova.browser.databinding.FragmentListBinding
import com.nova.browser.databinding.ItemHistoryBinding
import java.text.DateFormat
import java.util.Date

class HistoryFragment : Fragment(R.layout.fragment_list) {

    private var _b: FragmentListBinding? = null
    private val b get() = _b!!
    private val main get() = requireActivity() as MainActivity

    private lateinit var adapter: HistoryAdapter

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { main.showBrowser() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _b = FragmentListBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)

        b.listTitle.setText(R.string.history)
        b.listAction1.isVisible = true
        b.listAction2.isVisible = false
        b.listEmpty.setText(R.string.no_history)
        b.listBack.setOnClickListener { main.showBrowser() }

        b.listAction1.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.clear_history_confirm)
                .setPositiveButton(R.string.delete) { _, _ ->
                    HistoryStore.clear(requireContext())
                    refresh()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        adapter = HistoryAdapter(
            onOpen = { e ->
                main.showBrowser()
                main.browserFragment()?.openUrl(e.url)
            },
            onDelete = { e ->
                HistoryStore.remove(requireContext(), e.url, e.time)
                refresh()
            }
        )
        b.listRecycler.layoutManager = LinearLayoutManager(requireContext())
        b.listRecycler.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        back.isEnabled = !isHidden
        refresh()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        back.isEnabled = !hidden
        if (!hidden) refresh()
    }

    private fun refresh() {
        if (_b == null) return
        val list = HistoryStore.list(requireContext())
        adapter.submit(list)
        b.listEmpty.isVisible = list.isEmpty()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

class HistoryAdapter(
    private val onOpen: (HistoryStore.HistoryEntry) -> Unit,
    private val onDelete: (HistoryStore.HistoryEntry) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.VH>() {

    private val items = mutableListOf<HistoryStore.HistoryEntry>()

    fun submit(list: List<HistoryStore.HistoryEntry>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemHistoryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        holder.binding.histTitle.text = e.title.ifBlank { e.url }
        holder.binding.histUrl.text = e.url
        holder.binding.histTime.text = DateFormat.getDateTimeInstance().format(Date(e.time))
        holder.binding.root.setOnClickListener { onOpen(e) }
        holder.binding.histDelete.setOnClickListener { onDelete(e) }
    }
}
