package com.globeiptv.feature.settings

import androidx.lifecycle.ViewModel
import com.globeiptv.core.security.AdultPinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class AdultPinViewModel @Inject constructor(
    private val pinManager: AdultPinManager,
) : ViewModel() {

    val isUnlocked: StateFlow<Boolean> = pinManager.isAdultUnlocked

    private val _enteredDigits = MutableStateFlow("")
    val enteredDigits: StateFlow<String> = _enteredDigits.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    val isPinConfigured: Boolean
        get() = pinManager.isPinConfigured()

    fun appendDigit(digit: Char) {
        if (!digit.isDigit() || _enteredDigits.value.length >= 4) return
        _error.value = null
        val next = _enteredDigits.value + digit
        _enteredDigits.value = next
        if (next.length == 4) submitPin(next)
    }

    fun backspace() {
        _error.value = null
        _enteredDigits.value = _enteredDigits.value.dropLast(1)
    }

    fun clear() {
        _error.value = null
        _enteredDigits.value = ""
    }

    fun lock() {
        pinManager.lock()
        _enteredDigits.value = ""
    }

    private fun submitPin(pin: String) {
        if (!pinManager.isPinConfigured()) {
            pinManager.setPin(pin)
            _enteredDigits.value = ""
        } else if (pinManager.unlock(pin)) {
            _enteredDigits.value = ""
        } else {
            _error.value = "Incorrect PIN"
            _enteredDigits.value = ""
        }
    }
}
