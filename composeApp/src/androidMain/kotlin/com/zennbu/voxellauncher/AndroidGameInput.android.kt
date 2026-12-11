package com.zennbu.voxellauncher

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/** Platform-neutral description of input received by the Android game surface. */
sealed interface AndroidGameInput {
    data class Pointer(
        val action: PointerAction,
        val pointerId: Int,
        val x: Float,
        val y: Float,
        val normalizedX: Float,
        val normalizedY: Float,
        val button: Int = 0
    ) : AndroidGameInput

    data class Scroll(val horizontal: Float, val vertical: Float) : AndroidGameInput
    data class Key(val glfwKey: Int, val action: KeyAction, val unicodeCodePoint: Int) : AndroidGameInput
}

enum class PointerAction { DOWN, UP, MOVE, CANCEL, HOVER, BUTTON_DOWN, BUTTON_UP }
enum class KeyAction { DOWN, UP }

data class AndroidGameSurfaceSize(val width: Int, val height: Int) {
    init { require(width >= 0 && height >= 0) }
}

/**
 * Converts Android input into GLFW-compatible key/button identifiers. This is
 * an input adapter only; a native GLFW event queue still has to consume events.
 */
object AndroidGameInputMapper {
    fun pointer(event: MotionEvent, size: AndroidGameSurfaceSize): AndroidGameInput.Pointer? {
        if (size.width <= 0 || size.height <= 0) return null
        val index = event.actionIndex.coerceIn(0, (event.pointerCount - 1).coerceAtLeast(0))
        val x = event.getX(index)
        val y = event.getY(index)
        val action = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> PointerAction.DOWN
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> PointerAction.UP
            MotionEvent.ACTION_MOVE -> PointerAction.MOVE
            MotionEvent.ACTION_CANCEL -> PointerAction.CANCEL
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER -> PointerAction.HOVER
            MotionEvent.ACTION_BUTTON_PRESS -> PointerAction.BUTTON_DOWN
            MotionEvent.ACTION_BUTTON_RELEASE -> PointerAction.BUTTON_UP
            else -> return null
        }
        val button = when {
            event.isButtonPressed(MotionEvent.BUTTON_PRIMARY) -> GLFW_MOUSE_BUTTON_LEFT
            event.isButtonPressed(MotionEvent.BUTTON_SECONDARY) -> GLFW_MOUSE_BUTTON_RIGHT
            event.isButtonPressed(MotionEvent.BUTTON_TERTIARY) -> GLFW_MOUSE_BUTTON_MIDDLE
            event.buttonState and MotionEvent.BUTTON_PRIMARY != 0 -> GLFW_MOUSE_BUTTON_LEFT
            event.buttonState and MotionEvent.BUTTON_SECONDARY != 0 -> GLFW_MOUSE_BUTTON_RIGHT
            event.buttonState and MotionEvent.BUTTON_TERTIARY != 0 -> GLFW_MOUSE_BUTTON_MIDDLE
            else -> 0
        }
        return AndroidGameInput.Pointer(
            action = action,
            pointerId = event.getPointerId(index),
            x = x,
            y = y,
            normalizedX = (x / size.width).coerceIn(0f, 1f),
            normalizedY = (y / size.height).coerceIn(0f, 1f),
            button = button
        )
    }

    fun scroll(event: MotionEvent): AndroidGameInput.Scroll? {
        if (event.source and InputDevice.SOURCE_MOUSE != InputDevice.SOURCE_MOUSE &&
            event.source and InputDevice.SOURCE_TOUCHPAD != InputDevice.SOURCE_TOUCHPAD) return null
        val horizontal = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
        val vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        return if (horizontal == 0f && vertical == 0f) null
            else AndroidGameInput.Scroll(horizontal, vertical)
    }

    fun key(keyCode: Int, event: KeyEvent): AndroidGameInput.Key? {
        val mapped = ANDROID_TO_GLFW_KEYS[keyCode] ?: return null
        val action = when (event.action) {
            KeyEvent.ACTION_DOWN -> KeyAction.DOWN
            KeyEvent.ACTION_UP -> KeyAction.UP
            else -> return null
        }
        val codePoint = if (action == KeyAction.DOWN) event.unicodeChar else 0
        return AndroidGameInput.Key(mapped, action, codePoint)
    }

    private const val GLFW_MOUSE_BUTTON_LEFT = 0
    private const val GLFW_MOUSE_BUTTON_RIGHT = 1
    private const val GLFW_MOUSE_BUTTON_MIDDLE = 2

    private val ANDROID_TO_GLFW_KEYS = mapOf(
        KeyEvent.KEYCODE_SPACE to 32,
        KeyEvent.KEYCODE_APOSTROPHE to 39,
        KeyEvent.KEYCODE_COMMA to 44,
        KeyEvent.KEYCODE_MINUS to 45,
        KeyEvent.KEYCODE_PERIOD to 46,
        KeyEvent.KEYCODE_SLASH to 47,
        KeyEvent.KEYCODE_0 to 48, KeyEvent.KEYCODE_1 to 49,
        KeyEvent.KEYCODE_2 to 50, KeyEvent.KEYCODE_3 to 51,
        KeyEvent.KEYCODE_4 to 52, KeyEvent.KEYCODE_5 to 53,
        KeyEvent.KEYCODE_6 to 54, KeyEvent.KEYCODE_7 to 55,
        KeyEvent.KEYCODE_8 to 56, KeyEvent.KEYCODE_9 to 57,
        KeyEvent.KEYCODE_SEMICOLON to 59, KeyEvent.KEYCODE_EQUALS to 61,
        KeyEvent.KEYCODE_A to 65, KeyEvent.KEYCODE_B to 66,
        KeyEvent.KEYCODE_C to 67, KeyEvent.KEYCODE_D to 68,
        KeyEvent.KEYCODE_E to 69, KeyEvent.KEYCODE_F to 70,
        KeyEvent.KEYCODE_G to 71, KeyEvent.KEYCODE_H to 72,
        KeyEvent.KEYCODE_I to 73, KeyEvent.KEYCODE_J to 74,
        KeyEvent.KEYCODE_K to 75, KeyEvent.KEYCODE_L to 76,
        KeyEvent.KEYCODE_M to 77, KeyEvent.KEYCODE_N to 78,
        KeyEvent.KEYCODE_O to 79, KeyEvent.KEYCODE_P to 80,
        KeyEvent.KEYCODE_Q to 81, KeyEvent.KEYCODE_R to 82,
        KeyEvent.KEYCODE_S to 83, KeyEvent.KEYCODE_T to 84,
        KeyEvent.KEYCODE_U to 85, KeyEvent.KEYCODE_V to 86,
        KeyEvent.KEYCODE_W to 87, KeyEvent.KEYCODE_X to 88,
        KeyEvent.KEYCODE_Y to 89, KeyEvent.KEYCODE_Z to 90,
        KeyEvent.KEYCODE_LEFT_BRACKET to 91, KeyEvent.KEYCODE_BACKSLASH to 92,
        KeyEvent.KEYCODE_RIGHT_BRACKET to 93, KeyEvent.KEYCODE_GRAVE to 96,
        KeyEvent.KEYCODE_ESCAPE to 256, KeyEvent.KEYCODE_ENTER to 257,
        KeyEvent.KEYCODE_TAB to 258, KeyEvent.KEYCODE_BACKSPACE to 259,
        KeyEvent.KEYCODE_INSERT to 260, KeyEvent.KEYCODE_FORWARD_DEL to 261,
        KeyEvent.KEYCODE_DPAD_RIGHT to 262, KeyEvent.KEYCODE_DPAD_LEFT to 263,
        KeyEvent.KEYCODE_DPAD_DOWN to 264, KeyEvent.KEYCODE_DPAD_UP to 265,
        KeyEvent.KEYCODE_PAGE_UP to 266, KeyEvent.KEYCODE_PAGE_DOWN to 267,
        KeyEvent.KEYCODE_MOVE_HOME to 268, KeyEvent.KEYCODE_MOVE_END to 269,
        KeyEvent.KEYCODE_CAPS_LOCK to 280, KeyEvent.KEYCODE_SCROLL_LOCK to 281,
        KeyEvent.KEYCODE_NUM_LOCK to 282, KeyEvent.KEYCODE_SYSRQ to 283,
        KeyEvent.KEYCODE_BREAK to 284, KeyEvent.KEYCODE_F1 to 290,
        KeyEvent.KEYCODE_F2 to 291, KeyEvent.KEYCODE_F3 to 292,
        KeyEvent.KEYCODE_F4 to 293, KeyEvent.KEYCODE_F5 to 294,
        KeyEvent.KEYCODE_F6 to 295, KeyEvent.KEYCODE_F7 to 296,
        KeyEvent.KEYCODE_F8 to 297, KeyEvent.KEYCODE_F9 to 298,
        KeyEvent.KEYCODE_F10 to 299, KeyEvent.KEYCODE_F11 to 300,
        KeyEvent.KEYCODE_F12 to 301,
        KeyEvent.KEYCODE_SHIFT_LEFT to 340, KeyEvent.KEYCODE_CTRL_LEFT to 341,
        KeyEvent.KEYCODE_ALT_LEFT to 342, KeyEvent.KEYCODE_META_LEFT to 343,
        KeyEvent.KEYCODE_SHIFT_RIGHT to 344, KeyEvent.KEYCODE_CTRL_RIGHT to 345,
        KeyEvent.KEYCODE_ALT_RIGHT to 346, KeyEvent.KEYCODE_META_RIGHT to 347
    )
}
