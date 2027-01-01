package de.lau5er.whatsthere.ui

import androidx.compose.foundation.text.input.TextFieldLineLimits
import de.lau5er.whatsthere.ui.theme.TurquoiseLight
import androidx.compose.material3.Surface
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import de.lau5er.whatsthere.ui.theme.TurquoiseDark
import androidx.compose.material3.TextButton
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// Pieces both main pages (pantry, shopping list) are made of.

@Composable
fun SearchField(
    placeholder: StringResource,
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onClearClick: () -> Unit,
    focusRequester: FocusRequester
) {
    BasicTextField(
        state = rememberSyncedTextFieldState(searchQuery, onQueryChange),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .padding(end = 8.dp)
            .height(40.dp)
            .border(
                width = 1.dp,
                color = OnTurquoise.copy(alpha = 0.7f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = OnTurquoise,
            fontSize = 15.sp
        ),
        cursorBrush = SolidColor(OnTurquoise),
        decorator = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(placeholder),
                            color = OnTurquoise.copy(alpha = 0.7f),
                            fontSize = 15.sp
                        )
                    }
                    innerTextField()
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = onClearClick,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.clear_search),
                            tint = OnTurquoise,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
fun PageHeader(title: StringResource, itemCount: Int, showTagline: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column {
            if (showTagline) {
                Text(
                    text = stringResource(Res.string.app_tagline),
                    color = Turquoise,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            Text(
                text = stringResource(title),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
        }
        Text(
            text = pluralStringResource(Res.plurals.items_count, itemCount, itemCount),
            color = TextMedium,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal
        )
    }
}

@Composable
fun MainBottomBar(
    onAddClick: () -> Unit,
    switchLabel: StringResource,
    switchIcon: ImageVector,
    // null: the other page is shown next to this one
    onSwitchClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .navigationBarsPadding()
            .readableWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onAddClick,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Turquoise,
                contentColor = OnTurquoise
            ),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(Res.string.add), fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }

        if (onSwitchClick != null) OutlinedButton(
            onClick = onSwitchClick,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Turquoise),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Turquoise),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(switchIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(switchLabel), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// No household or list yet: what to do about it.
@Composable
fun SetupHint(text: StringResource, onHouseholdsClick: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(text), color = TextMedium)
    TextButton(onClick = onHouseholdsClick) { Text(stringResource(Res.string.households_and_lists)) }
}

// The heading over a group of items (aisle, storage place).
@Composable
fun GroupHeader(label: StringResource) = Text(
    stringResource(label),
    style = MaterialTheme.typography.titleSmall,
    color = TurquoiseDark,
    modifier = Modifier.padding(top = 4.dp)
)

@Composable
fun SearchMatchText(found: Int, total: Int, query: String) = Text(
    text = stringResource(Res.string.search_match, found, total, query),
    color = TextMedium,
    fontSize = 14.sp,
    modifier = Modifier.padding(bottom = 8.dp)
)

// The card around one pantry or shopping list item.
@Composable
fun ItemCard(content: @Composable () -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
) { content() }

// A small label on an item (store, brand).
@Composable
fun Tag(text: String) = Surface(shape = RoundedCornerShape(4.dp), color = TurquoiseLight) {
    Text(
        text = text,
        color = TurquoiseDark,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
