package com.nova.browser.browser

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.MainActivity
import com.nova.browser.R
import com.nova.browser.databinding.FragmentListBinding
import com.nova.browser.databinding.ItemScriptBinding
import com.nova.browser.userscript.Userscript
import com.nova.browser.userscript.UserscriptEngine

/**
 * Quan ly userscripts: bat/tat, cai tu tep .js, go cai.
 */
class ScriptsFragment : Fragment(R.layout.fragment_list) {

    private var _b: FragmentListBinding? = null
    private val b get() = _b!!
    private val main get() = requireActivity() as MainActivity

    private lateinit var adapter: ScriptAdapter

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { main.showBrowser() }
    }

    private val pickScript = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val name = UserscriptEngine.install(uri)
                Toast.makeText(requireContext(), getString(R.string.install_success, name), Toast.LENGTH_SHORT).show()
                refresh()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), getString(R.string.install_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _b = FragmentListBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)

        b.listTitle.setText(R.string.scripts_title)
        b.listAction1.isVisible = false
        b.listAction2.isVisible = true
        b.listEmpty.setText(R.string.no_scripts)
        b.listBack.setOnClickListener { main.showBrowser() }

        b.listAction2.setOnClickListener {
            pickScript.launch(
                arrayOf(
                    "application/javascript",
                    "text/javascript",
                    "text/plain",
                    "application/octet-stream"
                )
            )
        }

        adapter = ScriptAdapter(
            onToggle = { s, enabled ->
                UserscriptEngine.setEnabled(s.id, enabled)
                Toast.makeText(requireContext(), R.string.reload_to_apply, Toast.LENGTH_SHORT).show()
            },
            onUninstall = { s -> confirmUninstall(s) }
        )
        b.listRecycler.layoutManager = LinearLayoutManager(requireContext())
        b.listRecycler.adapter = adapter
    }

    private fun confirmUninstall(s: Userscript) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.uninstall_confirm, s.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                UserscriptEngine.uninstall(s.id)
                refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
        val list = UserscriptEngine.scripts.toList()
        adapter.submit(list)
        b.listEmpty.isVisible = list.isEmpty()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

class ScriptAdapter(
    private val onToggle: (Userscript, Boolean) -> Unit,
    private val onUninstall: (Userscript) -> Unit
) : RecyclerView.Adapter<ScriptAdapter.VH>() {

    private val items = mutableListOf<Userscript>()

    fun submit(list: List<Userscript>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemScriptBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemScriptBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        val binding = holder.binding
        binding.scriptName.text = s.name
        val typeLabel = binding.root.context.getString(if (s.builtin) R.string.script_builtin else R.string.script_custom)
        binding.scriptMeta.text = "v${s.version} • ${s.runAt} • $typeLabel"
        binding.scriptDesc.text = s.description
        binding.scriptSwitch.setOnCheckedChangeListener(null)
        binding.scriptSwitch.isChecked = s.enabled
        binding.scriptSwitch.setOnCheckedChangeListener { _, checked -> onToggle(s, checked) }
        binding.scriptDelete.isVisible = !s.builtin
        binding.scriptDelete.setOnClickListener { onUninstall(s) }
    }
}
