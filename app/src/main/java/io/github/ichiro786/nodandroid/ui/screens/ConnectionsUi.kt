package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.nodShape
import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun ConnectionForm(
    title: String, close: () -> Unit, secure: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    WorkSheet(title, close, secure) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).verticalScroll(rememberScrollState())
            .imePadding().navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun ConnectionSecret(value: String, change: (String) -> Unit, label: String, enabled: Boolean) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        label = { Text(label) }, shape = MaterialTheme.shapes.medium, colors = modelFieldColors())
}

@Composable
internal fun ProtectConnectionForm() {
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val wasSecure = (window?.attributes?.flags ?: 0) and flag != 0
        window?.addFlags(flag)
        onDispose { if (!wasSecure) window?.clearFlags(flag) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionMark(label: String, channel: Boolean = false, accent: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).background(
        when {
            channel -> colors.surfaceContainerHigh
            accent -> colors.tertiaryContainer
            else -> colors.secondaryContainer
        },
        if (channel) nodShape() else if (accent) MaterialShapes.SoftBurst.toShape() else MaterialShapes.Clover4Leaf.toShape(),
    ), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = when {
            channel -> colors.onSurface
            accent -> colors.onTertiaryContainer
            else -> colors.onSecondaryContainer
        })
    }
}
