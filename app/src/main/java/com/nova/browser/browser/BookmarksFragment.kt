package com.nova.browser.browser

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.view.LayoutInflater
import android.view.ViewGroup
import com.nova.browser.MainActivity
import com.nova.browser.R
import com.nova.browser.data.BookmarksStore
import com.nova.browser.databinding.FragmentListBinding
import com.nova.browser.databinding.ItemBookmarkBinding

class BookmarksFragment : Fragment(R.layout.fragment_list) {

    private var _b: FragmentListBinding? = null
    private val b get() = _b!!
    private val main get() = requireActivity() as MainActivity

    private lateinit var adapter: BookmarkAdapter

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { main.showBrowser() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _b = FragmentListBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)

        b.listTitle.setText(R.string.bookmarks)
        b.listAction1.isVisible = false
        b.listAction2.isVisible = false
        b.listEmpty.setText(R.string.no_bookmarks)
        b.listBack.setOnClickListener { main.showBrowser() }

        adapter = BookmarkAdapter(
            onOpen = { bm ->
                main.showBrowser()
                main.browserFragment()?.openUrl(bm.url)
            },
            onDelete = { bm ->
                BookmarksStore.remove(requireContext(), bm.url)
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
        val list = BookmarksStore.list(requireContext())
        adapter.submit(list)
        b.listEmpty.isVisible = list.isEmpty()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

class BookmarkAdapter(
    private val onOpen: (BookmarksStore.Bookmark) -> Unit,
    private val onDelete: (BookmarksStore.Bookmark) -> Unit
) : RecyclerView.Adapter<BookmarkAdapter.VH>() {

    private val items = mutableListOf<BookmarksStore.Bookmark>()

    fun submit(list: List<BookmarksStore.Bookmark>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemBookmarkBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemBookmarkBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val bm = items[position]
        holder.binding.bmTitle.text = bm.title.ifBlank { bm.url }
        holder.binding.bmUrl.text = bm.url
        holder.binding.root.setOnClickListener { onOpen(bm) }
        holder.binding.bmDelete.setOnClickListener { onDelete(bm) }
    }
}
