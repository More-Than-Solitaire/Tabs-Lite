package com.gbros.tabslite.ui.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.filter.SearchText
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.delay

/** How far a chip reaches past its text on each side; [SPACE_SCALE] makes room for it */
private val CHIP_PADDING = 4.dp

/** How much wider a space beside a chip is, so neighboring chips don't touch; letter spacing would end up partly inside the next chip */
private const val SPACE_SCALE = 3f

/** How long to wait to give up the focus once the bar closes, in ms; Material's own field waits as long for the closing animation */
private const val CLEAR_FOCUS_DELAY_MS = 100L

/**
 * The search bar's text field: [SearchBarDefaults.InputField] with a chip behind each part of the text that has search syntax, like
 * `artist:"Pink Floyd"`. The text itself is what was typed, so editing, pasting and screen readers work as in any field.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchField(
    state: TextFieldState,
    onSearch: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    placeholder: @Composable () -> Unit,
    leadingIcon: @Composable () -> Unit,
    trailingIcon: @Composable () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val focused by interactionSource.collectIsFocusedAsState()
    val usingKeys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val scrollState = rememberScrollState()
    val chips = rememberSearchChips(scrollState)
    val colors = SearchBarDefaults.inputFieldColors()
    val description = stringResource(R.string.app_action_description_search)
    val suggestionsBelow = stringResource(R.string.search_suggestions_below)
    val decorator = TextFieldDefaults.decorator(
        state = state,
        enabled = true,
        lineLimits = TextFieldLineLimits.SingleLine,
        outputTransformation = chips,
        interactionSource = interactionSource,
        placeholder = placeholder,
        leadingIcon = { Box(Modifier.offset(x = 4.dp)) { leadingIcon() } },
        trailingIcon = { Box(Modifier.offset(x = (-4).dp)) { trailingIcon() } },
        colors = colors,
        contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(),
        // the search bar draws the background; the ring shows someone using a keyboard where the focus is
        container = { if (usingKeys) Box(Modifier.indication(interactionSource, ripple(focusRingShape = SearchBarDefaults.inputFieldShape))) },
    )
    BasicTextField(
        state = state,
        modifier = modifier
            .sizeIn(minWidth = 360.dp, maxWidth = 720.dp, minHeight = SearchBarDefaults.InputFieldHeight)
            .onFocusChanged { if (it.isFocused) onExpandedChange(true) }
            .semantics {
                contentDescription = description
                if (expanded) stateDescription = suggestionsBelow
            },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = LocalTextStyle.current.copy(color = if (focused) colors.focusedTextColor else colors.unfocusedTextColor),
        cursorBrush = SolidColor(colors.cursorColor),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { onSearch(state.text.toString()) },
        interactionSource = interactionSource,
        onTextLayout = { layout -> chips.layout = layout },
        outputTransformation = chips,
        scrollState = scrollState,
        decorator = { field -> decorator.Decoration { Box(Modifier.drawBehind { chips.draw(this) }, propagateMinConstraints = true) { field() } } },
    )

    val focusManager = LocalFocusManager.current
    val currentlyFocused by rememberUpdatedState(focused)
    LaunchedEffect(expanded) {
        if (!expanded && currentlyFocused) {
            delay(CLEAR_FOCUS_DELAY_MS)
            focusManager.clearFocus()
        }
    }
}

/** The chips of a search field that scrolls with [scrollState], in the theme's colors */
@Composable
private fun rememberSearchChips(scrollState: ScrollState): SearchChips {
    val scheme = MaterialTheme.colorScheme
    return remember(scrollState, scheme) {
        SearchChips(scrollState, scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.errorContainer, scheme.onErrorContainer)
    }
}

/** Styles the parts of a search field's text that have syntax, and draws a chip behind each */
@Stable
private class SearchChips(
    /** How far the field is scrolled, as the chips are drawn outside of what scrolls */
    private val scrollState: ScrollState,
    /** Behind a part that songs must match */
    private val container: Color,
    /** Its text */
    private val content: Color,
    /** Behind a part that leaves songs out */
    private val excludeContainer: Color,
    /** Its text */
    private val excludeContent: Color,
) : OutputTransformation {
    /** Gives the field's text as it's laid out, or null before it is */
    var layout: () -> TextLayoutResult? by mutableStateOf({ null })

    override fun TextFieldBuffer.transformOutput() {
        // a set, as the space between two chips would be widened twice
        val spaces = mutableSetOf<Int>()
        for (part in SearchText.parts(toString())) {
            if (!part.hasSyntax) continue
            addStyle(SpanStyle(color = if (part.exclude) excludeContent else content), part.start, part.end)
            if (part.scope != null || part.exclude) addStyle(SpanStyle(fontWeight = FontWeight.Bold), part.start, part.valueStart)
            spaces += listOf(part.start - 1, part.end)
        }
        for (space in spaces) {
            if (space in 0..<length) addStyle(SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = SPACE_SCALE)), space, space + 1)
        }
    }

    /** Draws the chips where the text is, cut off at the ends of the field */
    fun draw(scope: DrawScope) = with(scope) {
        val laidOut = layout() ?: return@with
        val padding = CHIP_PADDING.toPx()
        clipRect(left = -padding, right = size.width + padding, top = -padding, bottom = size.height + padding) {
            // the text that was laid out, which may be older than the field's
            for (part in SearchText.parts(laidOut.layoutInput.text.text)) {
                if (!part.hasSyntax) continue
                val bounds = laidOut.getPathForRange(part.start, part.end).getBounds().translate(-scrollState.value.toFloat(), 0f).inflate(padding)
                drawRoundRect(if (part.exclude) excludeContainer else container, bounds.topLeft, bounds.size, CornerRadius(8.dp.toPx()))
            }
        }
    }
}

/** Preview of [SearchField] with every kind of chip */
@Composable @Preview(widthDp = 600)
private fun SearchFieldPreview() {
    AppTheme {
        Surface {
            SearchField(
                state = rememberTextFieldState("wonder artist:\"Pink Floyd\" title:wall -live"), onSearch = {}, expanded = true, onExpandedChange = {},
                placeholder = {}, leadingIcon = {}, trailingIcon = {}, interactionSource = remember { MutableInteractionSource() },
            )
        }
    }
}
