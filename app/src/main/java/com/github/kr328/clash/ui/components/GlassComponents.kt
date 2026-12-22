package com.github.kr328.clash.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.R
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/**
 * Shared page host for the glass chrome.
 *
 * The scaffold's topBar is a sibling of the recorded content box, never inside
 * Modifier.layerBackdrop. Sampling a backdrop that includes the bar itself can
 * crash the renderer when the bar collapses.
 */
@Composable
fun GlassPage(
    title: String,
    backdrop: LayerBackdrop,
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
    largeTitle: String = title,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    floatingActionButtonBottomPadding: Dp = 0.dp,
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            GlassTopAppBar(
                title = title,
                largeTitle = largeTitle,
                subtitle = subtitle,
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                navigationIcon = navigationIcon,
                actions = actions,
                bottomContent = bottomContent,
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // The capture layer contains only page content. Glass bars, buttons
            // and the floating navigation are composed as siblings below.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(MiuixTheme.colorScheme.background),
            ) {
                content(innerPadding)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = floatingActionButtonBottomPadding + 6.dp,
                    ),
            ) {
                floatingActionButton()
            }
        }
    }
}

@Composable
fun GlassBackButton(onClick: () -> Unit) {
    GlassIconButton(onClick = onClick) {
        SymbolIcon(
            symbol = MiuixIcons.Symbol.Back,
            contentDescription = stringResource(R.string.back),
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
fun GlassIconAction(
    onClick: () -> Unit,
    icon: VariableSymbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    GlassIconButton(onClick = onClick, modifier = modifier) {
        SymbolIcon(
            symbol = icon,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * GlassIconButton for controls inside recorded scroll content. Sampling is
 * deliberately disabled there so the button never captures itself; the glass
 * button still keeps its shape, press feedback and opaque fallback fill.
 */
@Composable
fun GlassIconButtonNoBackdrop(
    onClick: () -> Unit,
    icon: VariableSymbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        inheritTopBarMaterial = false,
    ) {
        SymbolIcon(
            symbol = icon,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * A wide glass action. GlassIconButton intentionally stays square, so the
 * application-owned wrapper uses the public glassPanel modifier with an opaque
 * fallback for devices without RuntimeShader support.
 */
@Composable
fun GlassActionButton(
    text: String,
    onClick: () -> Unit,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    icon: VariableSymbol? = null,
    enabled: Boolean = true,
    primary: Boolean = true,
    loading: Boolean = false,
) {
    val glassShape = remember { GlassShape(50.dp) }
    val rounded = remember { RoundedCornerShape(50) }
    val fallbackColor = if (primary) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh
    val contentColor = if (primary) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
    val fallback = Modifier.clip(rounded).background(fallbackColor.copy(alpha = if (enabled) 1f else 0.45f))

    val surfaceModifier = if (enabled) {
        modifier.glassPanel(
            backdrop = backdrop,
            shape = glassShape,
            style = GlassDefaults.Style,
            material = if (primary) GlassFloatingActionButtonDefaults.material() else GlassTopAppBarDefaults.buttonMaterial(),
            stroke = GlassTopAppBarDefaults.buttonStroke(),
            shadow = GlassShadows.Regular,
            shading = false,
            fallback = fallback,
        )
    } else {
        modifier.then(fallback)
    }

    Box(
        modifier = surfaceModifier
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                MiuixCircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = contentColor,
                        backgroundColor = Color.Transparent,
                    ),
                )
            } else if (icon != null) {
                SymbolIcon(
                    symbol = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (loading || icon != null) Spacer(modifier = Modifier.width(8.dp))
            MiuixText(
                text = text,
                style = MiuixTheme.textStyles.button.copy(
                    color = contentColor,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
    }
}
