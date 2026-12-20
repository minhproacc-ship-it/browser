package com.nova.browser.browser

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.MainActivity
import com.nova.browser.R
import com.nova.browser.databinding.FragmentTabsBinding
import com.nova.browser.databinding.ItemTabBinding

/** Man hinh tong quan tab (grid). */
class TabsFragment : Fragment(R.layout.fragment_tabs) {

    private var _b: FragmentTabsBinding? = null
    private val b get() = _b!!
    private val main get() = requireActivity() as MainActivity

    private lateinit var adapter: TabAdapter

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { main.showBrowser() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _b = FragmentTabsBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)

        b.tabsBack.setOnClickListener { main.showBrowser() }
        b.tabsNew.setOnClickListener { main.openInNewTab() }
        b.tabsNewPrivate.setOnClickListener { main.openInNewTab(private = true) }
        b.tabsCloseAll.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.tabs_close_all_confirm)
                .setPositiveButton(R.string.delete) { _, _ ->
                    for (t in main.tabsManager.tabs.toList()) main.tabsManager.closeTab(t.id)
                    refresh()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        adapter = TabAdapter(
            onClick = { id -> main.switchToTab(id) },
            onClose = { id -> main.tabsManager.closeTab(id); refresh() }
        )
        b.tabsList.layoutManager = GridLayoutManager(requireContext(), 2)
        b.tabsList.adapter = adapter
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
        val tabs = main.tabsManager.tabs
        adapter.submit(tabs)
        b.tabsTitle.text = getString(R.string.tabs_title, tabs.size)
        b.tabsEmpty.isVisible = tabs.isEmpty()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

class TabAdapter(
    private val onClick: (Int) -> Unit,
    private val onClose: (Int) -> Unit
) : RecyclerView.Adapter<TabAdapter.VH>() {

    private val items = mutableListOf<TabSession>()

    fun submit(list: List<TabSession>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemTabBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemTabBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val t = items[position]
        val binding = holder.binding
        if (t.thumbnail != null) {
            binding.tabThumb.setImageBitmap(t.thumbnail)
            binding.tabThumb.imageTintList = null
        } else {
            binding.tabThumb.setImageResource(R.drawable.ic_globe)
        }
        binding.tabTitle.text = if (t.url == TabsManager.HOME_URL) {
            binding.root.context.getString(R.string.home_hint)
        } else {
            t.title.ifBlank { t.url }
        }
        binding.tabUrl.text = if (t.url == TabsManager.HOME_URL) "" else t.url.removePrefix("https://")
        binding.tabPrivate.isVisible = t.private
        binding.root.setOnClickListener { onClick(t.id) }
        binding.tabClose.setOnClickListener { onClose(t.id) }
    }
}
