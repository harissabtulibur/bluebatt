package com.harissabtulibur.bluebatt

import android.view.KeyEvent

data class MappedKeyResult(
    val displayLabel: String,
    val appendChar: String?,
    val isBackspace: Boolean = false,
    val isWordBoundary: Boolean = false,
    val isPureModifier: Boolean = false,
    val isCombo: Boolean = false
)

object KeyMapper {

    fun map(event: KeyEvent): MappedKeyResult {
        val keyCode = event.keyCode

        if (isModifierKey(keyCode)) {
            return MappedKeyResult(
                displayLabel = getModifierName(keyCode),
                appendChar = null,
                isPureModifier = true
            )
        }

        val modifiers = mutableListOf<String>()
        if (event.isCtrlPressed) modifiers.add("Ctrl")
        if (event.isAltPressed) modifiers.add("Alt")
        if (event.isShiftPressed) modifiers.add("Shift")
        if (event.isMetaPressed) modifiers.add("Win")

        val keyLabel = mapKeyCodeLabel(keyCode, event)
        val hasModifier = modifiers.isNotEmpty()
        val hasNonShiftModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed

        val displayLabel = if (hasModifier) {
            (modifiers + keyLabel).joinToString(" + ")
        } else {
            keyLabel
        }

        val isBackspace = keyCode == KeyEvent.KEYCODE_DEL && !hasModifier
        val isWordBoundary = !hasNonShiftModifier && (
            keyCode == KeyEvent.KEYCODE_SPACE ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                keyCode == KeyEvent.KEYCODE_TAB
            )

        val appendChar: String? = when {
            isBackspace || isWordBoundary || hasNonShiftModifier -> null
            keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> {
                val letter = ('a' + (keyCode - KeyEvent.KEYCODE_A))
                if (event.isShiftPressed) letter.uppercaseChar().toString() else letter.toString()
            }
            keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                if (event.isShiftPressed) {
                    val unicode = event.unicodeChar
                    if (unicode > 0) unicode.toChar().toString() else keyLabel
                } else {
                    ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
                }
            }
            keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> {
                ('0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)).toString()
            }
            else -> {
                val unicode = event.unicodeChar
                if (unicode > 0 && !Character.isISOControl(unicode) && unicode != ' '.code) {
                    unicode.toChar().toString()
                } else {
                    null
                }
            }
        }

        return MappedKeyResult(
            displayLabel = displayLabel,
            appendChar = appendChar,
            isBackspace = isBackspace,
            isWordBoundary = isWordBoundary,
            isPureModifier = false,
            isCombo = hasModifier || appendChar == null
        )
    }

    private fun isModifierKey(keyCode: Int): Boolean {
        return keyCode == KeyEvent.KEYCODE_SHIFT_LEFT ||
            keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
            keyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
            keyCode == KeyEvent.KEYCODE_CTRL_RIGHT ||
            keyCode == KeyEvent.KEYCODE_ALT_LEFT ||
            keyCode == KeyEvent.KEYCODE_ALT_RIGHT ||
            keyCode == KeyEvent.KEYCODE_META_LEFT ||
            keyCode == KeyEvent.KEYCODE_META_RIGHT ||
            keyCode == KeyEvent.KEYCODE_CAPS_LOCK
    }

    private fun getModifierName(keyCode: Int): String {
        return when (keyCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> "Shift"
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> "Ctrl"
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> "Alt"
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> "Win"
            KeyEvent.KEYCODE_CAPS_LOCK -> "CapsLock"
            else -> "Mod"
        }
    }

    private fun mapKeyCodeLabel(keyCode: Int, event: KeyEvent): String {
        return when (keyCode) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> {
                val ch = ('A' + (keyCode - KeyEvent.KEYCODE_A))
                if (event.isShiftPressed || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) {
                    ch.toString()
                } else {
                    ch.lowercaseChar().toString()
                }
            }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
            }
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> {
                "Num" + ('0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0))
            }
            KeyEvent.KEYCODE_F1 -> "F1"
            KeyEvent.KEYCODE_F2 -> "F2"
            KeyEvent.KEYCODE_F3 -> "F3"
            KeyEvent.KEYCODE_F4 -> "F4"
            KeyEvent.KEYCODE_F5 -> "F5"
            KeyEvent.KEYCODE_F6 -> "F6"
            KeyEvent.KEYCODE_F7 -> "F7"
            KeyEvent.KEYCODE_F8 -> "F8"
            KeyEvent.KEYCODE_F9 -> "F9"
            KeyEvent.KEYCODE_F10 -> "F10"
            KeyEvent.KEYCODE_F11 -> "F11"
            KeyEvent.KEYCODE_F12 -> "F12"
            KeyEvent.KEYCODE_DPAD_LEFT -> "←"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
            KeyEvent.KEYCODE_DPAD_UP -> "↑"
            KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter"
            KeyEvent.KEYCODE_SPACE -> "Space"
            KeyEvent.KEYCODE_DEL -> "Backspace"
            KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
            KeyEvent.KEYCODE_TAB -> "Tab"
            KeyEvent.KEYCODE_ESCAPE -> "Esc"
            KeyEvent.KEYCODE_MOVE_HOME -> "Home"
            KeyEvent.KEYCODE_MOVE_END -> "End"
            KeyEvent.KEYCODE_PAGE_UP -> "Page Up"
            KeyEvent.KEYCODE_PAGE_DOWN -> "Page Down"
            KeyEvent.KEYCODE_INSERT -> "Insert"
            KeyEvent.KEYCODE_SYSRQ -> "PrintScreen"
            KeyEvent.KEYCODE_COMMA -> ","
            KeyEvent.KEYCODE_PERIOD -> "."
            KeyEvent.KEYCODE_MINUS -> "-"
            KeyEvent.KEYCODE_EQUALS -> "="
            KeyEvent.KEYCODE_SLASH -> "/"
            KeyEvent.KEYCODE_BACKSLASH -> "\\"
            KeyEvent.KEYCODE_SEMICOLON -> ";"
            KeyEvent.KEYCODE_APOSTROPHE -> "'"
            KeyEvent.KEYCODE_LEFT_BRACKET -> "["
            KeyEvent.KEYCODE_RIGHT_BRACKET -> "]"
            KeyEvent.KEYCODE_GRAVE -> "`"
            else -> {
                val unicode = event.unicodeChar
                if (unicode > 0 && !Character.isISOControl(unicode)) {
                    unicode.toChar().toString()
                } else {
                    KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
                }
            }
        }
    }
}

/**
 * Per-word buffer: clears automatically on Space / Enter / Tab so only the active word is shown.
 */
class KeystrokeBuffer(private val maxLength: Int = 30) {
    private val currentWord = StringBuilder()
    var lastDisplayLabel: String = ""
        private set

    fun push(mapped: MappedKeyResult): Pair<String, String> {
        if (mapped.isPureModifier) {
            lastDisplayLabel = mapped.displayLabel
            return lastDisplayLabel to currentWord.toString()
        }

        lastDisplayLabel = mapped.displayLabel

        when {
            mapped.isWordBoundary -> {
                // Space / Enter / Tab: clear previous word so next keystroke starts a fresh word
                currentWord.clear()
            }
            mapped.isBackspace -> {
                if (currentWord.isNotEmpty()) {
                    currentWord.deleteCharAt(currentWord.length - 1)
                }
            }
            mapped.appendChar != null -> {
                currentWord.append(mapped.appendChar)
            }
        }

        if (currentWord.length > maxLength) {
            val overflow = currentWord.length - maxLength
            currentWord.delete(0, overflow)
        }

        val primaryDisplay = when {
            mapped.isWordBoundary -> mapped.displayLabel
            mapped.isCombo && mapped.appendChar == null -> mapped.displayLabel
            mapped.displayLabel.contains(" + ") -> mapped.displayLabel
            currentWord.isNotEmpty() -> currentWord.toString()
            else -> mapped.displayLabel
        }

        return primaryDisplay to currentWord.toString()
    }

    fun clear() {
        currentWord.clear()
        lastDisplayLabel = ""
    }
}
