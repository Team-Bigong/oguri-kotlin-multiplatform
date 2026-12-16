package com.bigong.oguri

import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.bigong.oguri.app.OguriApp

@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController(configure = { onFocusBehavior = OnFocusBehavior.DoNothing }) {
    OguriApp()
}
