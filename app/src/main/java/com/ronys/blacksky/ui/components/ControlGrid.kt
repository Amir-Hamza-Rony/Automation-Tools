package com.ronys.blacksky.ui.components

import com.ronys.blacksky.databinding.ActivityMainBinding

class ControlGrid(
    private val binding: ActivityMainBinding,
    private val onAction: (String) -> Unit
) {
    init {
        binding.actionHome.setOnClickListener { onAction("home") }
        binding.actionCopyUid.setOnClickListener { onAction("copy_uid") }
        binding.actionTwoFa.setOnClickListener { onAction("2fa") }
        binding.actionClear.setOnClickListener { onAction("clear") }
        binding.actionNames.setOnClickListener { onAction("names") }
        binding.actionCookie.setOnClickListener { onAction("cookie") }
        binding.actionDesktop.setOnClickListener { onAction("desktop") }
    }
}
