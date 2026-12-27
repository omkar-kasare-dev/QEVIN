package com.example.qevin.core.call

import android.content.Context
import android.view.View

interface CallVideoViews {
    fun createView(context: Context, local: Boolean): View
    fun releaseView(view: View)
}