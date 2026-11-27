package birch.web

import birch.core.BirchHostNode
import birch.core.BirchNode
import org.w3c.dom.HTMLElement
import kotlin.reflect.KClass

/**
 * Imperative lifecycle delegate for foreign UI mounted inside a [BirchHostNode]
 * on the Web DOM renderer.
 */
public interface DomHostDelegate {
    public fun mount(container: HTMLElement, node: BirchHostNode)
    public fun update(container: HTMLElement, node: BirchHostNode)
    public fun unmount(container: HTMLElement, node: BirchHostNode)
}

/**
 * Payload assigned to [BirchHostNode.spec] on the Web DOM renderer.
 * Provides a factory for the [DomHostDelegate] managing the embedded content.
 */
public interface DomHostSpec {
    public fun createDelegate(): DomHostDelegate
}

internal class DomHostNode(private val peer: DomPeer) : BirchHostNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private var delegate: DomHostDelegate? = null
    private var mountedSpecClass: KClass<out DomHostSpec>? = null
    private var disposed: Boolean = false

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(modifier)

        val currentSpec = spec as? DomHostSpec
        if (currentSpec == null) {
            unmountActive()
            return
        }

        val active = delegate
        if (active == null || mountedSpecClass != currentSpec::class) {
            unmountActive()
            val created = currentSpec.createDelegate()
            delegate = created
            mountedSpecClass = currentSpec::class
            created.mount(el, this)
        } else {
            active.update(el, this)
        }
    }

    private fun unmountActive() {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(el, this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        unmountActive()
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!disposed && spec is DomHostSpec) {
            sync()
        }
    }

    override fun onRelease() {
        disposed = true
        unmountActive()
        super.onRelease()
    }

    override fun onRemoved() {
        disposed = true
        unmountActive()
        super.onRemoved()
    }
}
