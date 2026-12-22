package com.github.kr328.clash.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Standard Miuix variable-symbol icon; inherits Miuix text/content colors by default. */
@Composable
fun SymbolIcon(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    weight: Float = SymbolWeights.Medium,
) {
    Icon(
        painter = rememberSymbolPainter(symbol = symbol, weight = weight),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}

/** The standard 24dp leading icon used by Miuix preference rows. */
@Composable
fun PreferenceIcon(symbol: VariableSymbol, modifier: Modifier = Modifier) {
    SymbolIcon(
        symbol = symbol,
        contentDescription = null,
        tint = MiuixTheme.colorScheme.primary,
        modifier = modifier.size(24.dp),
    )
}
