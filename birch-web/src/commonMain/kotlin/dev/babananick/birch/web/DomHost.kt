package dev.babananick.birch.web

import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.interop.BirchNativeSlotSpec
import kotlinx.browser.document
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

/**
 * Holds host-provided DOM slot factories and imperative slot overrides for a mounted Web screen.
 */
internal class WebSlotRegistry(
    initialFactories: Map<String, () -> HTMLElement> = emptyMap(),
    capturedLightDom: Map<String, HTMLElement> = emptyMap(),
) {
    private val factories = initialFactories.toMutableMap()
    private val imperativeElements = capturedLightDom.toMutableMap()
    private val listeners = mutableMapOf<String, MutableList<() -> Unit>>()

    fun resolveElement(name: String): HTMLElement? =
        imperativeElements[name] ?: factories[name]?.invoke()

    fun setSlotElement(name: String, element: HTMLElement?) {
        if (element == null) {
            imperativeElements.remove(name)
        } else {
            imperativeElements[name] = element
        }
        listeners[name]?.toList()?.forEach { it() }
    }

    fun addListener(name: String, listener: () -> Unit): () -> Unit {
        val list = listeners.getOrPut(name) { mutableListOf() }
        list.add(listener)
        return { list.remove(listener) }
    }

    fun clear() {
        imperativeElements.clear()
        factories.clear()
        listeners.clear()
    }
}

internal class DomHostNode(
    private val peer: DomPeer,
    private val slotRegistry: WebSlotRegistry? = null,
    private val useShadowSlotProjection: Boolean = false,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchHostNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private var delegate: DomHostDelegate? = null
    private var mountedSpecClass: KClass<out DomHostSpec>? = null
    private var activeSlotName: String? = null
    private var activeSlotUnsubscribe: (() -> Unit)? = null
    private var mountedSlotChild: HTMLElement? = null
    private var disposed: Boolean = false
    private var deactivated: Boolean = false
    private var needsSync: Boolean = false

    init {
        postApplyQueue?.registerSpecialNode()
    }

    private fun sync(forceConnectedCheck: Boolean = true) {
        if (disposed || deactivated) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        if (forceConnectedCheck && !isElementConnected(el)) {
            needsSync = true
            postApplyQueue?.enqueueHost(this)
            return
        }
        needsSync = false
        postApplyQueue?.removeHost(this)

        when (val currentSpec = spec) {
            is BirchNativeSlotSpec -> {
                unmountDelegate()
                syncNativeSlot(currentSpec.name)
            }
            is DomHostSpec -> {
                unmountNativeSlot()
                val active = delegate
                if (active == null || mountedSpecClass != currentSpec::class) {
                    unmountDelegate()
                    val created = currentSpec.createDelegate()
                    delegate = created
                    mountedSpecClass = currentSpec::class
                    created.mount(el, this)
                } else {
                    active.update(el, this)
                }
            }
            else -> {
                unmountDelegate()
                unmountNativeSlot()
            }
        }
    }

    internal fun ensureMountedIfDeferred(allowDisconnected: Boolean = false) {
        if (!disposed && !deactivated && needsSync && (allowDisconnected || isElementConnected(el))) {
            sync(forceConnectedCheck = !allowDisconnected)
        }
    }

    private fun syncNativeSlot(slotName: String) {
        if (activeSlotName != slotName) {
            unmountNativeSlot()
            activeSlotName = slotName
            el.classList.add("birch-slot")
            activeSlotUnsubscribe = slotRegistry?.addListener(slotName) {
                if (!disposed && activeSlotName == slotName) {
                    refreshSlotContent(slotName)
                }
            }
        }
        refreshSlotContent(slotName)
    }

    private fun refreshSlotContent(slotName: String) {
        val desired = slotRegistry?.resolveElement(slotName)
            ?: if (useShadowSlotProjection) {
                val existing = mountedSlotChild
                if (existing != null && existing.tagName.equals("SLOT", ignoreCase = true) &&
                    existing.getAttribute("name") == slotName
                ) {
                    existing
                } else {
                    (document.createElement("slot") as HTMLElement).apply {
                        setAttribute("name", slotName)
                    }
                }
            } else {
                null
            }

        if (mountedSlotChild === desired && desired?.parentNode === el) {
            return
        }
        mountedSlotChild?.let { prev ->
            if (prev.parentNode === el) {
                el.removeChild(prev)
            }
        }
        mountedSlotChild = desired
        if (desired != null) {
            el.appendChild(desired)
        }
    }

    private fun unmountDelegate() {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(el, this)
    }

    private fun unmountNativeSlot() {
        activeSlotUnsubscribe?.invoke()
        activeSlotUnsubscribe = null
        mountedSlotChild?.let { prev ->
            if (prev.parentNode === el) {
                el.removeChild(prev)
            }
        }
        mountedSlotChild = null
        activeSlotName = null
        el.classList.remove("birch-slot")
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        needsSync = false
        postApplyQueue?.removeHost(this)
        postApplyQueue?.unregisterSpecialNode()
        unmountDelegate()
        unmountNativeSlot()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        deactivated = true
        needsSync = false
        postApplyQueue?.removeHost(this)
        unmountDelegate()
        unmountNativeSlot()
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        needsSync = (spec is DomHostSpec || spec is BirchNativeSlotSpec)
        if (needsSync) postApplyQueue?.enqueueHost(this)
        super.onReuse()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}
