package birch.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier as AndroidxModifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import birch.core.BirchApplier
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.LocalBirchRoot
import birch.core.LocalWidgetFactory
import birch.core.WidgetFactory
import birch.core.alignOf
import birch.core.growWeight
import birch.core.lazy.BirchLazyListNode
import birch.core.style.LocalDeviceTheme
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.SizeElement
import birch.core.ui.TextStyle
import birch.core.ui.elements

/**
 * Builds the Birch node tree in a child Compose Runtime composition, then mirrors
 * that tree into Compose UI.
 *
 * The root is rendered as a full-size Box. Its children therefore overlap unless
 * they provide their own placement. Use a Column or another explicit root policy
 * instead if Birch's root is meant to flow children.
 */
@Composable
public fun BirchView(content: @Composable () -> Unit) {
    val factory = remember { AndroidWidgetFactory() }
    val parent = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)

    DisposableEffect(factory, parent) {
        val composition = Composition(BirchApplier(factory.rootNode), parent)

        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides factory.rootNode,
                LocalDeviceTheme provides rememberDeviceTheme(),
            ) {
                currentContent()
            }
        }

        onDispose {
            composition.dispose()
        }
    }

    RenderNode(factory.rootNode)
}

@Composable
internal fun RenderNode(
    node: BirchNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    when (node) {
        is AndroidRootNode -> RootMirror(node)
        is AndroidColumnNode -> ColumnMirror(node, extraModifier)
        is AndroidRowNode -> RowMirror(node, extraModifier)
        is AndroidBoxNode -> BoxMirror(node, extraModifier)
        is AndroidScrollNode -> ScrollColumnMirror(node, extraModifier)
        is AndroidLazyListNode -> LazyListMirror(node, extraModifier)
        is AndroidButtonNode -> ButtonMirror(node, extraModifier)
        is AndroidTextNode -> TextMirror(node, extraModifier)
        is AndroidSpacerNode -> SpacerMirror(node, extraModifier)
    }
}

/**
 * Root policy: fill the host and stack/overlay children in a Box.
 *
 * Scaffold was deliberately removed. Add inset handling explicitly if Birch's
 * root is intended to apply system-bar or Material Scaffold padding.
 */
@Composable
internal fun RootMirror(node: AndroidRootNode) {
    Box(modifier = AndroidxModifier.fillMaxSize()) {
        node.children.forEach { child ->
            key(child) {
                val placement = when {
                    child.growWeight() > 0f -> AndroidxModifier.fillMaxSize()
                    else -> child.alignOf()?.let { AndroidxModifier.align(it.toAlignment2D()) } ?: AndroidxModifier
                }
                RenderNode(child, extraModifier = placement)
            }
        }
    }
}

private fun BirchNode.hasExplicitWidth(): Boolean =
    modifier.elements().filterIsInstance<SizeElement>().any { it.width.isSpecified }

private fun BirchNode.hasExplicitHeight(): Boolean =
    modifier.elements().filterIsInstance<SizeElement>().any { it.height.isSpecified }

private fun ColumnScope.childModifier(
    child: BirchNode,
    alignment: Alignment,
): AndroidxModifier {
    var modifier: AndroidxModifier = AndroidxModifier

    val weight = child.growWeight()
    if (weight > 0f) {
        modifier = modifier.weight(weight)
    }

    if (alignment == Alignment.Fill && !child.hasExplicitWidth()) {
        modifier = modifier.fillMaxWidth()
    }

    return modifier
}

private fun RowScope.childModifier(
    child: BirchNode,
    alignment: Alignment,
): AndroidxModifier {
    var modifier: AndroidxModifier = AndroidxModifier

    val weight = child.growWeight()
    if (weight > 0f) {
        modifier = modifier.weight(weight)
    }

    if (alignment == Alignment.Fill && !child.hasExplicitHeight()) {
        modifier = modifier.fillMaxHeight()
    }

    return modifier
}

private fun ColumnScope.scrollChildModifier(
    child: BirchNode,
    alignment: Alignment,
): AndroidxModifier {
    return if (alignment == Alignment.Fill && !child.hasExplicitWidth()) {
        AndroidxModifier.fillMaxWidth()
    } else {
        AndroidxModifier
    }
}

@Composable
internal fun ColumnMirror(
    node: AndroidColumnNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val alignment = effectiveAlignment(node.arrangement, node.alignment)

    Column(
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxModifier())
            .then(extraModifier),
        verticalArrangement = node.arrangement.toVerticalComposeArrangement(),
        horizontalAlignment = alignment.toComposeHorizontalAlignment(),
    ) {
        node.children.forEach { child ->
            key(child) {
                RenderNode(
                    child,
                    extraModifier = childModifier(child, alignment),
                )
            }
        }
    }
}

@Composable
internal fun RowMirror(
    node: AndroidRowNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val alignment = effectiveAlignment(node.arrangement, node.alignment)

    // Only needed when children will actually stretch, and only when the Row's
    // height isn't already pinned by weight or an explicit size — otherwise
    // IntrinsicSize.Min would override the height the parent assigned.
    val rowWeighted = node.growWeight() > 0f
    val needsIntrinsicBound = alignment == Alignment.Fill &&
        !rowWeighted &&
        !node.hasExplicitHeight() &&
        node.children.any { !it.hasExplicitHeight() }

    androidx.compose.foundation.layout.Row(
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxModifier())
            .then(extraModifier)
            .then(if (needsIntrinsicBound) AndroidxModifier.height(IntrinsicSize.Min) else AndroidxModifier),
        horizontalArrangement = node.arrangement.toHorizontalComposeArrangement(),
        verticalAlignment = alignment.toComposeVerticalAlignment(),
    ) {
        node.children.forEach { child ->
            key(child) {
                RenderNode(
                    child,
                    extraModifier = childModifier(child, alignment),
                )
            }
        }
    }
}

@Composable
internal fun ScrollColumnMirror(
    node: AndroidScrollNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val alignment = effectiveAlignment(node.arrangement, node.alignment)

    // Sizing and parent placement (weight/fill) apply to the scroll viewport
    // BEFORE verticalScroll; padding and safeArea insets apply AFTER
    // verticalScroll so scrolled items pad inside the viewport and can scroll
    // through the padded inset area without being clipped outside it.
    Column(
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxSizeModifier())
            .then(extraModifier)
            .verticalScroll(rememberScrollState())
            .then(node.modifier.toAndroidxInsetModifier()),
        verticalArrangement = node.arrangement.toVerticalComposeArrangement(),
        horizontalAlignment = alignment.toComposeHorizontalAlignment(),
    ) {
        node.children.forEach { child ->
            key(child) {
                RenderNode(
                    child,
                    extraModifier = scrollChildModifier(child, alignment),
                )
            }
        }
    }
}

/** SpacedBy's alignment override wins over the container's own alignment. */
internal fun effectiveAlignment(
    arrangement: Arrangement,
    container: Alignment,
): Alignment =
    (arrangement as? Arrangement.SpacedBy)?.alignment ?: container

@Composable
internal fun BoxMirror(
    node: AndroidBoxNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    Box(
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxModifier())
            .then(extraModifier),
        contentAlignment = node.alignment.toAlignment2D(),
    ) {
        node.children.forEach { child ->
            key(child) {
                val placement = when {
                    // A Box has no main axis, so grow is defined here as fill-parent.
                    child.growWeight() > 0f -> AndroidxModifier.fillMaxSize()

                    else -> child.alignOf()?.let { anchor ->
                        AndroidxModifier.align(anchor.toAlignment2D())
                    } ?: AndroidxModifier
                }

                RenderNode(child, extraModifier = placement)
            }
        }
    }
}

internal fun Alignment.toComposeHorizontalAlignment():
    androidx.compose.ui.Alignment.Horizontal =
    when (this) {
        Alignment.Start,
        Alignment.Fill,
        -> androidx.compose.ui.Alignment.Start

        Alignment.Center ->
            androidx.compose.ui.Alignment.CenterHorizontally

        Alignment.End ->
            androidx.compose.ui.Alignment.End
    }

internal fun Alignment.toComposeVerticalAlignment():
    androidx.compose.ui.Alignment.Vertical =
    when (this) {
        Alignment.Start,
        Alignment.Fill,
        -> androidx.compose.ui.Alignment.Top

        Alignment.Center ->
            androidx.compose.ui.Alignment.CenterVertically

        Alignment.End ->
            androidx.compose.ui.Alignment.Bottom
    }

internal fun Alignment2D.toAlignment2D(): androidx.compose.ui.Alignment =
    when (this) {
        Alignment2D.TopStart -> androidx.compose.ui.Alignment.TopStart
        Alignment2D.TopCenter -> androidx.compose.ui.Alignment.TopCenter
        Alignment2D.TopEnd -> androidx.compose.ui.Alignment.TopEnd
        Alignment2D.CenterStart -> androidx.compose.ui.Alignment.CenterStart
        Alignment2D.Center -> androidx.compose.ui.Alignment.Center
        Alignment2D.CenterEnd -> androidx.compose.ui.Alignment.CenterEnd
        Alignment2D.BottomStart -> androidx.compose.ui.Alignment.BottomStart
        Alignment2D.BottomCenter -> androidx.compose.ui.Alignment.BottomCenter
        Alignment2D.BottomEnd -> androidx.compose.ui.Alignment.BottomEnd
    }

internal fun Arrangement.toVerticalComposeArrangement():
    androidx.compose.foundation.layout.Arrangement.Vertical =
    when (this) {
        is Arrangement.SpacedBy ->
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toCompose())

        is Arrangement.Start ->
            androidx.compose.foundation.layout.Arrangement.Top

        is Arrangement.End ->
            androidx.compose.foundation.layout.Arrangement.Bottom

        is Arrangement.Center ->
            androidx.compose.foundation.layout.Arrangement.Center

        is Arrangement.SpaceBetween ->
            androidx.compose.foundation.layout.Arrangement.SpaceBetween

        is Arrangement.SpaceAround ->
            androidx.compose.foundation.layout.Arrangement.SpaceAround

        is Arrangement.SpaceEvenly ->
            androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }

internal fun Arrangement.toHorizontalComposeArrangement():
    androidx.compose.foundation.layout.Arrangement.Horizontal =
    when (this) {
        is Arrangement.SpacedBy ->
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toCompose())

        is Arrangement.Start ->
            androidx.compose.foundation.layout.Arrangement.Start

        is Arrangement.End ->
            androidx.compose.foundation.layout.Arrangement.End

        is Arrangement.Center ->
            androidx.compose.foundation.layout.Arrangement.Center

        is Arrangement.SpaceBetween ->
            androidx.compose.foundation.layout.Arrangement.SpaceBetween

        is Arrangement.SpaceAround ->
            androidx.compose.foundation.layout.Arrangement.SpaceAround

        is Arrangement.SpaceEvenly ->
            androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }

@Composable
internal fun ButtonMirror(
    node: AndroidButtonNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val spec = node.style
    val background = backgroundBrush(spec)
    val buttonShape = spec.cornerRadius?.let {
        RoundedCornerShape(it.toCompose())
    } ?: ButtonDefaults.shape
    val customPadding = node.modifier.contentPaddingOrNull()
    val isBrushBackground = background != null && background !is SolidColor

    androidx.compose.material3.Button(
        onClick = {
            if (node.enabled) node.onClick()
        },
        enabled = node.enabled,
        modifier = node.visualLayer()
            .then(if (isBrushBackground) AndroidxModifier.background(background!!, buttonShape) else AndroidxModifier)
            .then(node.modifier.toAndroidxModifier(includePadding = false))
            .then(extraModifier),
        shape = buttonShape,
        contentPadding = customPadding ?: ButtonDefaults.ContentPadding,
        border = spec.borderWidth
            ?.takeIf { it.value > 0f }
            ?.let {
                BorderStroke(
                    width = it.toCompose(),
                    color = spec.borderColor?.toCompose() ?: Color.Transparent,
                )
            },
        colors = ButtonDefaults.buttonColors(
            containerColor = when {
                isBrushBackground -> Color.Transparent
                background is SolidColor -> background.value
                else -> MaterialTheme.colorScheme.primary
            },
            contentColor = spec.foreground?.toCompose()
                ?: MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        node.children.forEach { child ->
            key(child) {
                // Material Button controls the layout of its content.
                RenderNode(child)
            }
        }
    }
}

@Composable
internal fun TextMirror(
    node: AndroidTextNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val spec: StyleSpec = node.style
    val textStyle: TextStyle = node.textStyle

    androidx.compose.material3.Text(
        text = node.text,
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxModifier())
            .then(extraModifier),
        style = textStyle.toComposeTextStyle().copy(
            color = spec.foreground?.toCompose()
                ?: textStyle.color?.toCompose()
                ?: Color.Unspecified,
        ),
    )
}

@Composable
internal fun SpacerMirror(
    node: AndroidSpacerNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    androidx.compose.foundation.layout.Spacer(
        modifier = node
            .visualLayer()
            .then(node.style.paintModifier())
            .then(node.modifier.toAndroidxModifier())
            .then(extraModifier),
    )
}

internal class AndroidRootNode : BirchRootNode()
internal class AndroidBoxNode : BirchBoxNode()
internal class AndroidColumnNode : BirchColumnNode()
internal class AndroidRowNode : BirchRowNode()
internal class AndroidScrollNode : BirchScrollNode()
internal class AndroidTextNode : BirchTextNode()
internal class AndroidButtonNode : BirchButtonNode()
internal class AndroidSpacerNode : BirchSpacerNode()

internal class AndroidWidgetFactory : WidgetFactory {
    val rootNode = AndroidRootNode()

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = AndroidBoxNode()
    override fun column(): BirchColumnNode = AndroidColumnNode()
    override fun row(): BirchRowNode = AndroidRowNode()
    override fun scrollColumn(): BirchScrollNode = AndroidScrollNode()
    override fun lazyList(): BirchLazyListNode = AndroidLazyListNode()
    override fun text(): BirchTextNode = AndroidTextNode()
    override fun button(): BirchButtonNode = AndroidButtonNode()
    override fun spacer(): BirchSpacerNode = AndroidSpacerNode()
}

/**
 * Hosts the shared Birch UI in this activity. Wraps in MaterialTheme so the
 * Material-backed widgets (Button) resolve their fallback colors. Apply
 * `enableEdgeToEdge()` beforehand if the root should draw under system bars.
 */
public fun ComponentActivity.setBirchContent(content: @Composable () -> Unit) {
    setContent {
        MaterialTheme {
            BirchView(content)
        }
    }
}
