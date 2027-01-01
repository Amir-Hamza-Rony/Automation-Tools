package com.ronys.blacksky.ui.components

import com.ronys.blacksky.databinding.ActivityMainBinding

class ControlGrid(
    private val binding: ActivityMainBinding,
    private val onAction: (String) -> Unit
) {
    init {
        binding.actionCopyUid.setOnClickListener { onAction("copy_uid") }
        binding.actionCookie.setOnClickListener { onAction("cookie") }
        binding.actionClear.setOnClickListener { onAction("clear") }
        binding.actionDesktop.setOnClickListener { onAction("desktop") }
        binding.actionNames.setOnClickListener { onAction("names") }
    }
}
