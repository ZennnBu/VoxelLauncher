package com.zennbu.voxellauncher

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Android native-window host for a future GLFW/LWJGL Android backend.
 * It exposes a real Surface and forwards raw input; it does not implement GLFW
 * or make desktop LWJGL binaries Android-compatible by itself.
 */
@Composable
fun AndroidGameSurface(
    modifier: Modifier = Modifier,
    onSurfaceCreated: (SurfaceHolder) -> Unit,
    onSurfaceChanged: (SurfaceHolder, Int, Int) -> Unit,
    onSurfaceDestroyed: (SurfaceHolder) -> Unit,
    onTouchInput: (action: Int, x: Float, y: Float, pointerId: Int) -> Unit = { _, _, _, _ -> },
    onKeyInput: (keyCode: Int, action: Int, unicodeChar: Int) -> Unit = { _, _, _ -> }
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceView(context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = onSurfaceCreated(holder)
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                        onSurfaceChanged(holder, width, height)
                    override fun surfaceDestroyed(holder: SurfaceHolder) = onSurfaceDestroyed(holder)
                })
                setOnTouchListener { _, event ->
                    onTouchInput(event.actionMasked, event.x, event.y, event.getPointerId(event.actionIndex))
                    true
                }
                setOnKeyListener { _, keyCode, event ->
                    onKeyInput(keyCode, event.action, event.unicodeChar)
                    true
                }
            }
        }
    )
}
