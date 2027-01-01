package com.ronys.blacksky.ui.components

import com.ronys.blacksky.databinding.ActivityMainBinding

class ControlGrid(
    private val binding: ActivityMainBinding,
    private val onAction: (String) -> Unit
) {
    init {
        binding.actionFb.setOnClickListener { onAction("fb") }
        binding.actionCopyUid.setOnClickListener { onAction("copy_uid") }
        binding.actionCookie.setOnClickListener { onAction("cookie") }
        binding.actionTwoFa.setOnClickListener { onAction("2fa") }
        binding.actionClear.setOnClickListener { onAction("clear") }
        binding.actionMenu.setOnClickListener { onAction("menu") }
        binding.actionDesktop.setOnClickListener { onAction("desktop") }
        binding.actionNames.setOnClickListener { onAction("names") }
        binding.actionPassword.setOnClickListener { onAction("password") }
        binding.actionGetNumber.setOnClickListener { onAction("get_number") }
    }
}
