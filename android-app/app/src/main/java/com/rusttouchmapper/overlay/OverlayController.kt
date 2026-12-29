@file:Suppress("UNUSED_PARAMETER")

package com.rusttouchmapper.overlay

import android.content.Context
import java.io.File

class OverlayController(private val context: Context) {
    fun addMarker(label: String, x: Float, y: Float) {}
    fun addMarker(label: String, keyCode: Int, x: Float, y: Float, extra: Any? = null) {}
    fun addMarker(keyCode: Int, label: String, x: Float, y: Float) {}
    fun addMarker(keyCode: Int, label: String, x: Float, y: Float, extra: Any? = null) {}
    fun addMarker(x: Float, y: Float, label: String, keyCode: Int) {}
    fun addMarker(x: Float, y: Float, keyCode: Int, label: String) {}

    fun hide() {}
    fun show() {}
    fun setEditMode(enabled: Boolean) {}

    fun saveProfileToFile(file: File): Boolean = false
    fun saveProfileToFile(path: String): Boolean = false
    fun saveProfileToFile(file: File, name: String): Boolean = false
    fun saveProfileToFile(path: String, name: String): Boolean = false
    fun saveProfileToFile(name: String, file: File): Boolean = false
}
