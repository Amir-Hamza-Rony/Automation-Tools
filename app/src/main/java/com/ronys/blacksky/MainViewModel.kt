package com.ronys.blacksky

import androidx.lifecycle.ViewModel
import com.ronys.blacksky.state.BrowserUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainViewModel : ViewModel() {

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    fun updateUrl(url: String) {
        _state.value = _state.value.copy(currentUrl = url)
    }

    fun updateNavigation(canGoBack: Boolean, canGoForward: Boolean) {
        _state.value = _state.value.copy(canGoBack = canGoBack, canGoForward = canGoForward)
    }

    fun setLiteMode(enabled: Boolean) {
        _state.value = _state.value.copy(liteMode = enabled)
    }

    fun setStatusLine(text: String) {
        _state.value = _state.value.copy(statusLine = text)
    }
}
