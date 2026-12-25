package de.lau5er.whatsthere.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// On wide screens (desktop browser, tablet) content stays a readable column in the middle;
// on phones it is the full width as before.
fun Modifier.readableWidth(max: Dp = 840.dp): Modifier = wrapContentWidth().widthIn(max = max).fillMaxWidth()
