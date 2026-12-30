package com.ronys.blacksky.ui.components

import android.widget.TextView

class StatusBanner(private val view: TextView) {

    fun set(text: String) {
        view.text = text
    }
}
