package com.zennbu.voxellauncher

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Android Surface host with native window retention and a bounded native input queue.
 * A GLFW-specific consumer still has to drain this queue and create its platform window.
 */
@Composable
fun AndroidGameSurface(
    modifier: Modifier = Modifier,
    onSurfaceCreated: (SurfaceHolder) -> Unit,
    onSurfaceChanged: (SurfaceHolder, Int, Int) -> Unit,
    onSurfaceDestroyed: (SurfaceHolder) -> Unit,
    onTouchInput: (action: Int, x: Float, y: Float, pointerId: Int) -> Unit = { _, _, _, _ -> },
    onKeyInput: (keyCode: Int, action: Int, unicodeChar: Int) -> Unit = { _, _, _ -> },
    onGameInput: (AndroidGameInput) -> Unit = {}
) {
    val currentCreated = rememberUpdatedState(onSurfaceCreated)
    val currentChanged = rememberUpdatedState(onSurfaceChanged)
    val currentDestroyed = rememberUpdatedState(onSurfaceDestroyed)
    val currentTouch = rememberUpdatedState(onTouchInput)
    val currentKey = rememberUpdatedState(onKeyInput)
    val currentGameInput = rememberUpdatedState(onGameInput)

    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceView(context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                var surfaceSize = AndroidGameSurfaceSize(0, 0)
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        AndroidGameNativeBridge.attach(holder.surface)
                        currentCreated.value(holder)
                    }
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        surfaceSize = AndroidGameSurfaceSize(width, height)
                        currentChanged.value(holder, width, height)
                    }
                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        surfaceSize = AndroidGameSurfaceSize(0, 0)
                        AndroidGameNativeBridge.detach()
                        currentDestroyed.value(holder)
                    }
                })
                setOnTouchListener { _, event ->
                    currentTouch.value(event.actionMasked, event.x, event.y, event.getPointerId(event.actionIndex))
                    AndroidGameInputMapper.pointer(event, surfaceSize)?.let { input ->
                        currentGameInput.value(input)
                        AndroidGameNativeBridge.pointer(
                            input.action.ordinal, input.x, input.y, input.pointerId, input.button
                        )
                    }
                    true
                }
                setOnGenericMotionListener { _, event ->
                    val scroll = AndroidGameInputMapper.scroll(event)
                    if (scroll != null) {
                        currentGameInput.value(scroll)
                        AndroidGameNativeBridge.scroll(scroll.horizontal, scroll.vertical)
                        true
                    } else false
                }
                setOnKeyListener { _, keyCode, event ->
                    currentKey.value(keyCode, event.action, event.unicodeChar)
                    AndroidGameInputMapper.key(keyCode, event)?.let { input ->
                        currentGameInput.value(input)
                        AndroidGameNativeBridge.key(input.glfwKey, event.action, input.unicodeCodePoint)
                    }
                    true
                }
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) requestFocus()
                }
                requestFocus()
            }
        }
    )
}
