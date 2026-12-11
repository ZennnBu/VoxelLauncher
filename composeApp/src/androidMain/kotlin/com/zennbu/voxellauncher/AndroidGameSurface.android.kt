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
 * Android native-window host for a future GLFW/LWJGL Android backend.
 * It exposes a real Surface and maps Android input to GLFW-compatible events;
 * a native GLFW event queue is still required to make these game inputs work.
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
                        currentCreated.value(holder)
                    }
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        surfaceSize = AndroidGameSurfaceSize(width, height)
                        currentChanged.value(holder, width, height)
                    }
                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        surfaceSize = AndroidGameSurfaceSize(0, 0)
                        currentDestroyed.value(holder)
                    }
                })
                setOnTouchListener { _, event ->
                    currentTouch.value(event.actionMasked, event.x, event.y, event.getPointerId(event.actionIndex))
                    AndroidGameInputMapper.pointer(event, surfaceSize)?.let { currentGameInput.value(it) }
                    true
                }
                setOnGenericMotionListener { _, event ->
                    val scroll = AndroidGameInputMapper.scroll(event)
                    if (scroll != null) {
                        currentGameInput.value(scroll)
                        true
                    } else false
                }
                setOnKeyListener { _, keyCode, event ->
                    currentKey.value(keyCode, event.action, event.unicodeChar)
                    AndroidGameInputMapper.key(keyCode, event)?.let { currentGameInput.value(it) }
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
