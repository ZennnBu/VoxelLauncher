package com.zennbu.voxellauncher

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import git.artdeell.dnbootstrap.glfw.GLFW
import git.artdeell.dnbootstrap.glfw.GLFWClipboard
import git.artdeell.dnbootstrap.glfw.GLFWCursor
import git.artdeell.dnbootstrap.glfw.KeyCodes

/**
 * Hosts the pinned Android GLFW surface and forwards Android input into
 * GLFW's native input queue instead of the launcher's former test queue.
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

                // Set non-null callbacks before GLFW's native init callback can fire.
                GLFW.setInitCallback { }
                GLFW.setGrabListener { }
                GLFW.setPositionCallback { _, _ -> }
                GLFW.setCursorCallback { _: GLFWCursor? -> }
                GLFW.setClipboardImpl(object : GLFWClipboard {
                    override fun getClipboardString(): String = ""
                    override fun setClipboardString(str: String) = Unit
                })
                GLFW.setGamepadEnableHandler { }

                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        GLFW.nativeSurfaceCreated(holder.surface)
                        currentCreated.value(holder)
                    }

                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        surfaceSize = AndroidGameSurfaceSize(width, height)
                        GLFW.nativeSurfaceUpdated()
                        currentChanged.value(holder, width, height)
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        surfaceSize = AndroidGameSurfaceSize(0, 0)
                        GLFW.nativeSurfaceDestroyed()
                        currentDestroyed.value(holder)
                    }
                })

                setOnTouchListener { _, event ->
                    currentTouch.value(event.actionMasked, event.x, event.y, event.getPointerId(event.actionIndex))
                    AndroidGameInputMapper.pointer(event, surfaceSize)?.let { input ->
                        currentGameInput.value(input)
                        GLFW.sendMousePosition0(input.x.toDouble(), input.y.toDouble())
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                                GLFW.sendMouseEvent(0, KeyCodes.GLFW_PRESS, 0)
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL ->
                                GLFW.sendMouseEvent(0, KeyCodes.GLFW_RELEASE, 0)
                        }
                    }
                    true
                }

                setOnGenericMotionListener { _, event ->
                    val scroll = AndroidGameInputMapper.scroll(event)
                    if (scroll != null) {
                        currentGameInput.value(scroll)
                        GLFW.sendScrollEvent(scroll.horizontal.toDouble(), scroll.vertical.toDouble())
                        true
                    } else false
                }

                setOnKeyListener { _, keyCode, event ->
                    currentKey.value(keyCode, event.action, event.unicodeChar)
                    when (event.action) {
                        KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP -> {
                            val state = if (event.action == KeyEvent.ACTION_UP) {
                                KeyCodes.GLFW_RELEASE
                            } else {
                                KeyCodes.GLFW_PRESS
                            }
                            val handled = GLFW.sendRawKeyEvent(
                                keyCode, state, event.metaState, event.unicodeChar.toChar()
                            )
                            if (!handled && state == KeyCodes.GLFW_PRESS && event.unicodeChar != 0) {
                                GLFW.sendBulkUnicodeEvent(event.unicodeChar.toChar().toString(), event.metaState)
                            }
                        }
                        KeyEvent.ACTION_MULTIPLE -> {
                            val typed = event.characters
                            if (!typed.isNullOrEmpty()) {
                                GLFW.sendBulkUnicodeEvent(typed, event.metaState)
                            }
                        }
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
