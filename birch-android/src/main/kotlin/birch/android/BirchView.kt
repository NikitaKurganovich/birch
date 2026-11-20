package birch.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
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
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.AlignElement
import birch.core.ui.TextStyle
import birch.core.ui.elements

/**
 * Bridge to regular Jetpack Compose UI: composes the Birch tree into a
 * [birch.core.BirchRootNode] via the Compose Runtime (a subcomposition of the current
 * Compose UI tree), then *mirrors* that tree into real Compose UI composables.
 *
 * Birch node properties are snapshot-backed in birch-core, so reads in the
 * mirroring composables below subscribe automatically — updates propagate with no
 * manual invalidation. Theme/side [CompositionLocal]s propagate into the
 * subcomposition from the enclosing Compose UI tree.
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
            ) { currentContent() }
        }
        onDispose { composition.dispose() }
    }

    RenderNode(factory.rootNode)
}

// Concrete node types for the mirror. birch-core's contracts are snapshot-backed;
// the mirror reads the public accessors directly, so these subclasses hold no extra
// state — they only exist to instantiate the abstract contracts.

/** Mirrors the Birch node tree into Compose UI. [extraModifier] is set by BoxMirror
 *  for children carrying a per-child [birch.core.ui.AlignElement] anchor. */
@Composable
internal fun RenderNode(node: BirchNode, extraModifier: Modifier = Modifier) {
    when (node) {
        is AndroidColumnNode -> ColumnMirror(node, extraModifier)
        is AndroidRowNode -> RowMirror(node, extraModifier)
        is AndroidBoxNode -> BoxMirror(node, extraModifier)
        is AndroidScrollNode -> ScrollColumnMirror(node, extraModifier)
        is AndroidButtonNode -> ButtonMirror(node, extraModifier)
        is AndroidTextNode -> TextMirror(node, extraModifier)
        is AndroidSpacerNode -> SpacerMirror(node, extraModifier)
    }
}

@Composable
internal fun ColumnMirror(node: AndroidColumnNode, extraModifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier),
        verticalArrangement = node.arrangement.toVerticalComposeArrangement(),
        horizontalAlignment = effectiveAlignment(node.arrangement, node.alignment)
            .toComposeHorizontalAlignment(),
    ) {
        node.children.forEach { RenderNode(it) }
    }
}

@Composable
internal fun RowMirror(node: AndroidRowNode, extraModifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier),
        horizontalArrangement = node.arrangement.toHorizontalComposeArrangement(),
        verticalAlignment = effectiveAlignment(node.arrangement, node.alignment)
            .toComposeVerticalAlignment(),
    ) {
        node.children.forEach { RenderNode(it) }
    }
}

@Composable
internal fun ScrollColumnMirror(node: AndroidScrollNode, extraModifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = node.arrangement.toVerticalComposeArrangement(),
        horizontalAlignment = effectiveAlignment(node.arrangement, node.alignment)
            .toComposeHorizontalAlignment(),
    ) {
        node.children.forEach { RenderNode(it) }
    }
}

/** SpacedBy's alignment override wins over the container's own alignment. */
internal fun effectiveAlignment(arrangement: Arrangement, container: Alignment): Alignment =
    (arrangement as? Arrangement.SpacedBy)?.alignment ?: container

@Composable
internal fun BoxMirror(node: AndroidBoxNode, extraModifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier),
        contentAlignment = node.alignment.toAlignment2D(),
    ) {
        // Children carrying an AlignElement (BoxScope.align) anchor themselves
        // via the Compose BoxScope receiver.
        node.children.forEach {
            RenderNode(
                it,
                extraModifier = alignOf(it)?.let { anchor -> Modifier.align(anchor.toAlignment2D()) }
                    ?: Modifier,
            )
        }
    }
}

/** Per-child overlay anchor ([birch.core.widgets.BoxScope.align]); null = use the Box's default. */
internal fun alignOf(node: BirchNode): Alignment2D? =
    birchModifierOf(node).elements().filterIsInstance<AlignElement>().firstOrNull()?.alignment

private fun birchModifierOf(node: BirchNode): birch.core.ui.Modifier = when (node) {
    is BirchBoxNode -> node.modifier
    is BirchColumnNode -> node.modifier
    is BirchScrollNode -> node.modifier
    is BirchRowNode -> node.modifier
    is BirchTextNode -> node.modifier
    is BirchButtonNode -> node.modifier
    is BirchSpacerNode -> node.modifier
    else -> birch.core.ui.Modifier
}

/** StyleSpec.opacity as a Compose graphicsLayer alpha (fade support for birch-animation). */
internal fun BirchNode.alphaModifier(): Modifier {
    val alpha = when (this) {
        is BirchBoxNode -> style.opacity
        is BirchColumnNode -> style.opacity
        is BirchScrollNode -> style.opacity
        is BirchRowNode -> style.opacity
        is BirchButtonNode -> style.opacity
        is BirchTextNode -> style.opacity
        is BirchSpacerNode -> style.opacity
        else -> null
    } ?: return Modifier
    if (alpha >= 1f) return Modifier
    return Modifier.graphicsLayer { this.alpha = alpha }
}

// --- placement mapping (birch types -> Compose types) -------------------------

/** Approximation note: Compose's Column/Row have no cross-axis stretch value; Fill
 *  maps to the Compose default (children keep the full cross constraint), which
 *  matches Birch's stretch for typical content. */
internal fun Alignment.toComposeHorizontalAlignment(): androidx.compose.ui.Alignment.Horizontal =
    when (this) {
        Alignment.Start, Alignment.Fill -> androidx.compose.ui.Alignment.Start
        Alignment.Center -> androidx.compose.ui.Alignment.CenterHorizontally
        Alignment.End -> androidx.compose.ui.Alignment.End
    }

internal fun Alignment.toComposeVerticalAlignment(): androidx.compose.ui.Alignment.Vertical =
    when (this) {
        Alignment.Start, Alignment.Fill -> androidx.compose.ui.Alignment.Top
        Alignment.Center -> androidx.compose.ui.Alignment.CenterVertically
        Alignment.End -> androidx.compose.ui.Alignment.Bottom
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

internal fun Arrangement.toVerticalComposeArrangement(): androidx.compose.foundation.layout.Arrangement.Vertical =
    when (this) {
        is Arrangement.SpacedBy -> androidx.compose.foundation.layout.Arrangement.spacedBy(space.toCompose())
        is Arrangement.Start -> androidx.compose.foundation.layout.Arrangement.Top
        is Arrangement.End -> androidx.compose.foundation.layout.Arrangement.Bottom
        is Arrangement.Center -> androidx.compose.foundation.layout.Arrangement.Center
        is Arrangement.SpaceBetween -> androidx.compose.foundation.layout.Arrangement.SpaceBetween
        is Arrangement.SpaceAround -> androidx.compose.foundation.layout.Arrangement.SpaceAround
        is Arrangement.SpaceEvenly -> androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }

internal fun Arrangement.toHorizontalComposeArrangement(): androidx.compose.foundation.layout.Arrangement.Horizontal =
    when (this) {
        is Arrangement.SpacedBy -> androidx.compose.foundation.layout.Arrangement.spacedBy(space.toCompose())
        is Arrangement.Start -> androidx.compose.foundation.layout.Arrangement.Start
        is Arrangement.End -> androidx.compose.foundation.layout.Arrangement.End
        is Arrangement.Center -> androidx.compose.foundation.layout.Arrangement.Center
        is Arrangement.SpaceBetween -> androidx.compose.foundation.layout.Arrangement.SpaceBetween
        is Arrangement.SpaceAround -> androidx.compose.foundation.layout.Arrangement.SpaceAround
        is Arrangement.SpaceEvenly -> androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }

@Composable
internal fun ButtonMirror(node: AndroidButtonNode, extraModifier: Modifier = Modifier) {
    val spec = node.style
    val background = backgroundBrush(spec)
    androidx.compose.material3.Button(
        onClick = { if (node.enabled) node.onClick() },
        enabled = node.enabled,
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier),
        shape = spec.cornerRadius?.let {
            androidx.compose.foundation.shape.RoundedCornerShape(it.toCompose())
        } ?: androidx.compose.material3.ButtonDefaults.shape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = (background as? androidx.compose.ui.graphics.SolidColor)?.value
                ?: androidx.compose.material3.MaterialTheme.colorScheme.primary,
            contentColor = spec.foreground?.toCompose()
                ?: androidx.compose.material3.MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        node.children.forEach { RenderNode(it) }
    }
}

@Composable
internal fun TextMirror(node: AndroidTextNode, extraModifier: Modifier = Modifier) {
    val spec: StyleSpec = node.style
    val ts: TextStyle = node.textStyle
    androidx.compose.material3.Text(
        text = node.text,
        modifier = node.modifier.toComposeModifier()
            .then(node.alphaModifier())
            .then(extraModifier),
        style = ts.toComposeTextStyle().copy(
            color = spec.foreground?.toCompose()
                ?: ts.color?.toCompose()
                ?: androidx.compose.ui.graphics.Color.Unspecified,
        ),
    )
}

@Composable
internal fun SpacerMirror(node: AndroidSpacerNode, extraModifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Spacer(
        modifier = node.modifier.toComposeModifier().then(extraModifier),
    )
}

// Trivial concrete nodes: all state lives in birch-core's snapshot-backed contracts.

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
    override fun text(): BirchTextNode = AndroidTextNode()
    override fun button(): BirchButtonNode = AndroidButtonNode()
    override fun spacer(): BirchSpacerNode = AndroidSpacerNode()
}
