package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.interop.BirchNativeSlotSpec
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.reflect.KClass

/**
 * Imperative lifecycle delegate for foreign UI mounted inside a `Host` [BirchNode]
 * on the Web DOM renderer.
 */
public interface DomHostDelegate {
    public fun mount(container: HTMLElement, node: BirchNode)
    public fun update(container: HTMLElement, node: BirchNode)
    public fun unmount(container: HTMLElement, node: BirchNode)
}

/**
 * Payload assigned to [BirchNode.spec] on the Web DOM renderer.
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

internal class DomHostPeer(
    el: HTMLElement,
    private val slotRegistry: WebSlotRegistry? = null,
    private val useShadowSlotProjection: Boolean = false,
    postApplyQueue: DomPostApplyQueue? = null,
) : DomPeer(el, postApplyQueue) {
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

    private fun sync(node: BirchNode, changedMask: Int, forceConnectedCheck: Boolean = true) {
        if (disposed || deactivated) return
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
        if (forceConnectedCheck && !isElementConnected(el)) {
            needsSync = true
            postApplyQueue?.enqueueHost(node)
            return
        }
        needsSync = false
        postApplyQueue?.removeHost(node)

        when (val currentSpec = node.spec) {
            is BirchNativeSlotSpec -> {
                unmountDelegate(node)
                syncNativeSlot(currentSpec.name)
            }
            is DomHostSpec -> {
                unmountNativeSlot()
                val active = delegate
                if (active == null || mountedSpecClass != currentSpec::class) {
                    unmountDelegate(node)
                    val created = currentSpec.createDelegate()
                    delegate = created
                    mountedSpecClass = currentSpec::class
                    created.mount(el, node)
                } else {
                    active.update(el, node)
                }
            }
            else -> {
                unmountDelegate(node)
                unmountNativeSlot()
            }
        }
    }

    internal fun ensureMountedIfDeferred(node: BirchNode, allowDisconnected: Boolean = false) {
        if (!disposed && !deactivated && needsSync && (allowDisconnected || isElementConnected(el))) {
            sync(node, BirchPropFlags.ALL, forceConnectedCheck = !allowDisconnected)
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

    private fun unmountDelegate(node: BirchNode) {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(el, node)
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

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (changedMask == BirchPropFlags.CALLBACK) return
        sync(node, changedMask)
    }

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        needsSync = false
        postApplyQueue?.removeHost(node)
        unmountDelegate(node)
        unmountNativeSlot()
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        needsSync = (node.spec is DomHostSpec || node.spec is BirchNativeSlotSpec)
        if (needsSync) postApplyQueue?.enqueueHost(node)
    }

    override fun onRemoved(node: BirchNode) {
        if (disposed) return
        disposed = true
        needsSync = false
        postApplyQueue?.removeHost(node)
        postApplyQueue?.unregisterSpecialNode()
        unmountDelegate(node)
        unmountNativeSlot()
    }
}
