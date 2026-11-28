@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package birch.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import birch.core.BirchComposable
import birch.core.BirchDirectRenderer
import birch.core.LocalBirchDirectRenderer
import birch.core.lazy.LazyItemProvider
import birch.core.lazy.LazyListState
import birch.core.style.DefaultStyleKeys
import birch.core.style.LocalBirchTheme
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.Dp
import birch.core.ui.Modifier as BirchModifier
import birch.core.ui.Orientation
import birch.core.ui.TextStyle
import birch.core.widgets.BoxScope
import birch.interop.BirchNativeSlotSpec

private val LocalButtonContentColor = compositionLocalOf<ComposeColor?> { null }

internal class ComposeHostPayload(
    val locals: Array<ProvidedValue<*>>,
    val content: @Composable @UiComposable () -> Unit,
)

/**
 * Direct `UiApplier` renderer shared across Android, Desktop JVM, iOS, and Web
 * when Birch executes inside [BirchView] with [BirchRenderMode.ComposeDirect].
 */
internal object ComposeDirectRenderer : BirchDirectRenderer {

    @Composable
    @BirchComposable
    override fun Box(
        modifier: BirchModifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    ) {
        BirchBoxLayout(
            modifier = birchBoxModifier(modifier, style),
            alignment = alignment,
        ) {
            BoxScopeInstance.content()
        }
    }

    @Composable
    @BirchComposable
    override fun Column(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        BirchLinearLayout(
            isVertical = true,
            arrangement = arrangement,
            alignment = alignment,
            modifier = birchBoxModifier(modifier, style),
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun Row(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        BirchLinearLayout(
            isVertical = false,
            arrangement = arrangement,
            alignment = alignment,
            modifier = birchBoxModifier(modifier, style),
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun ScrollableColumn(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val scrollModifier = ComposeModifier
            .birchChildLayoutData(modifier)
            .then(visualLayer(modifier, style))
            .then(modifier.toComposeSizeModifier())
            .then(style.paintModifier())
            .verticalScroll(rememberScrollState())
            .then(modifier.toComposeInsetModifier())

        BirchLinearLayout(
            isVertical = true,
            arrangement = arrangement,
            alignment = alignment,
            modifier = scrollModifier,
            isScrollable = true,
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun LazyList(
        orientation: Orientation,
        modifier: BirchModifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    ) {
        ComposeDirectLazyList(
            orientation = orientation,
            modifier = modifier,
            state = state,
            arrangement = arrangement,
            alignment = alignment,
            estimatedItemSize = estimatedItemSize,
            style = style,
            itemProvider = itemProvider,
        )
    }

    @Composable
    @BirchComposable
    override fun Text(
        text: String,
        modifier: BirchModifier,
        textStyle: TextStyle,
        style: StyleSpec,
    ) {
        val buttonContentColor = LocalButtonContentColor.current
        val defaultTextFg = LocalBirchTheme.current.style(DefaultStyleKeys.Text)?.foreground
        val explicitStyleFg = style.foreground?.takeIf { buttonContentColor == null || it != defaultTextFg }
        val resolvedColor = explicitStyleFg?.toComposeColor()
            ?: textStyle.color?.toComposeColor()
            ?: buttonContentColor
            ?: style.foreground?.toComposeColor()
            ?: ComposeColor.Unspecified
        Text(
            text = text,
            modifier = birchBoxModifier(modifier, style),
            style = textStyle.toComposeTextStyle().copy(color = resolvedColor),
        )
    }

    @Composable
    @BirchComposable
    override fun Button(
        onClick: () -> Unit,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val background = backgroundBrush(style)
        val buttonShape = style.cornerRadius?.let {
            RoundedCornerShape(it.toComposeDp())
        } ?: ButtonDefaults.shape
        val customPadding = modifier.contentPaddingOrNull()
        val brushBackground = background?.takeIf { it !is SolidColor }

        val resolvedContentColor = style.foreground?.toComposeColor()
            ?: MaterialTheme.colorScheme.onPrimary

        Button(
            onClick = {
                if (enabled) onClick()
            },
            enabled = enabled,
            modifier = ComposeModifier
                .birchChildLayoutData(modifier)
                .then(visualLayer(modifier, style))
                .then(modifier.toComposeSizeModifier())
                .then(modifier.toComposeSafeAreaModifier())
                .then(
                    if (brushBackground != null) {
                        ComposeModifier.background(brushBackground, buttonShape)
                    } else {
                        ComposeModifier
                    },
                ),
            shape = buttonShape,
            contentPadding = customPadding ?: ButtonDefaults.ContentPadding,
            border = style.borderWidth
                ?.takeIf { it.value > 0f }
                ?.let {
                    BorderStroke(
                        width = it.toComposeDp(),
                        color = style.borderColor?.toComposeColor() ?: ComposeColor.Transparent,
                    )
                },
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    brushBackground != null -> ComposeColor.Transparent
                    background is SolidColor -> background.value
                    else -> MaterialTheme.colorScheme.primary
                },
                contentColor = resolvedContentColor,
            ),
        ) {
            CompositionLocalProvider(LocalButtonContentColor provides resolvedContentColor) {
                content()
            }
        }
    }

    @Composable
    @BirchComposable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                SwitchDefaults.colors(checkedTrackColor = fg)
            } else {
                SwitchDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                CheckboxDefaults.colors(checkedColor = fg)
            } else {
                CheckboxDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                RadioButtonDefaults.colors(selectedColor = fg)
            } else {
                RadioButtonDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun Spacer(modifier: BirchModifier) {
        Spacer(
            modifier = ComposeModifier
                .birchChildLayoutData(modifier)
                .then(modifier.toComposeSizeModifier())
                .then(modifier.toComposeInsetModifier()),
        )
    }

    @Composable
    @BirchComposable
    override fun Host(
        modifier: BirchModifier,
        style: StyleSpec,
        spec: Any?,
    ) {
        when (spec) {
            is ComposeHostPayload -> {
                BirchBoxLayout(
                    modifier = birchBoxModifier(modifier, style, isForeignHost = true),
                    alignment = Alignment2D.TopStart,
                ) {
                    CompositionLocalProvider(
                        LocalBirchDirectRenderer provides null,
                        LocalButtonContentColor provides null,
                        *spec.locals,
                    ) {
                        spec.content()
                    }
                }
            }
            is BirchNativeSlotSpec -> {
                val slotContent = LocalNativeSlots.current[spec.name] ?: return
                BirchBoxLayout(
                    modifier = birchBoxModifier(modifier, style, isForeignHost = true),
                    alignment = Alignment2D.TopStart,
                ) {
                    CompositionLocalProvider(
                        LocalBirchDirectRenderer provides null,
                        LocalButtonContentColor provides null,
                    ) {
                        slotContent()
                    }
                }
            }
        }
    }

    private val BoxScopeInstance: BoxScope = BoxScope()
}
