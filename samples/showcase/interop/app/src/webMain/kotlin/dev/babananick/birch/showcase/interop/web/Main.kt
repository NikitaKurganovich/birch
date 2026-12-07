package dev.babananick.birch.showcase.interop.web

import dev.babananick.birch.core.BirchRoot
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserAreaScreen
import dev.babananick.birch.samples.interop.UserProfileDto
import dev.babananick.birch.showcase.interop.InteropShowcaseApp
import dev.babananick.birch.web.BirchSizing
import dev.babananick.birch.web.BirchStyleIsolation
import dev.babananick.birch.web.BirchWebMountOptions
import dev.babananick.birch.web.mountWeb
import dev.babananick.birch.web.startBirchWebIn
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.events.Event

public fun main() {
    var displayName = "Ada Lovelace"
    val email = "ada@analytical.org"
    var planName = "Pro"
    var isDark = false
    var isSaving = false
    var nativeClicks = 0
    var logSeq = 0

    val modeNativeBtn = document.getElementById("mode-native-btn") as? HTMLButtonElement ?: return
    val modeCmpBtn = document.getElementById("mode-cmp-btn") as? HTMLButtonElement ?: return
    val nativeControls = document.getElementById("native-controls") as? HTMLElement ?: return
    val nativeView = document.getElementById("native-interop-view") as? HTMLElement ?: return
    val cmpView = document.getElementById("cmp-interop-view") as? HTMLElement ?: return
    val cmpRoot = document.getElementById("cmp-interop-root") as? HTMLElement ?: return

    val primaryHeading = document.getElementById("primary-panel-title") as? HTMLElement
    primaryHeading?.textContent = primaryNativeWebPanelHeading

    val eventLog = document.getElementById("event-log") as? HTMLElement ?: return
    val nameInput = document.getElementById("name-input") as? HTMLInputElement ?: return
    val planSelect = document.getElementById("plan-select") as? HTMLSelectElement ?: return
    val darkToggle = document.getElementById("dark-toggle") as? HTMLInputElement ?: return
    val savingToggle = document.getElementById("saving-toggle") as? HTMLInputElement ?: return
    val dispatchBackBtn = document.getElementById("dispatch-back-btn") as? HTMLButtonElement ?: return

    val wcEl = document.getElementById("wc-user-area") as? HTMLElement ?: return
    val wcRange = document.getElementById("wc-range") as? HTMLInputElement ?: return
    val wcRangeValue = document.getElementById("wc-range-value") as? HTMLElement ?: return
    val wcSlotBtn = document.getElementById("wc-slot-btn") as? HTMLButtonElement ?: return
    val imperativeContainer = document.getElementById("imperative-host") as? HTMLElement ?: return

    fun appendLog(msg: String) {
        logSeq += 1
        val li = document.createElement("li") as HTMLElement
        li.textContent = "[#$logSeq] $msg"
        eventLog.insertBefore(li, eventLog.firstChild)
    }

    fun makeProps(): UserAreaProps = UserAreaProps(
        profile = UserProfileDto(
            id = "user-42",
            displayName = displayName,
            email = email,
            planName = planName,
            isDark = isDark,
        ),
        isSaving = isSaving,
        nativeClicks = nativeClicks,
    )

    lateinit var primaryHandle: PrimaryWebHostHandle
    lateinit var syncAllFn: () -> Unit
    val imperativeHandle = UserAreaScreen.mountWeb(
        container = imperativeContainer,
        initialProps = makeProps(),
        events = object : UserAreaEvents {
            override fun onEditProfileClick() = appendLog("Imperative host: onEditProfileClick()")
            override fun onOpenBilling() = appendLog("Imperative host: onOpenBilling()")
            override fun onToggleTheme(dark: Boolean) {
                isDark = dark
                darkToggle.checked = dark
                appendLog("Imperative host: onToggleTheme($dark)")
                syncAllFn()
            }
            override fun onLogout() = appendLog("Imperative host: onLogout()")
        },
        options = BirchWebMountOptions(
            styleIsolation = BirchStyleIsolation.ShadowDom,
            sizing = BirchSizing.FillContainer,
        ),
    )

    fun syncAll() {
        if (isDark) {
            document.body?.classList?.add("dark")
        } else {
            document.body?.classList?.remove("dark")
        }
        val mode = if (isDark) DeviceTheme.Dark else DeviceTheme.Light
        val next = makeProps()
        primaryHandle.update(next)
        primaryHandle.setDeviceTheme(mode)
        imperativeHandle.update(next)
        imperativeHandle.setDeviceTheme(mode)
    }
    syncAllFn = ::syncAll

    primaryHandle = mountPrimaryNativeWebHost(
        container = wcEl,
        initialProps = makeProps(),
        events = object : UserAreaEvents {
            override fun onEditProfileClick() = appendLog("Primary host: onEditProfileClick()")
            override fun onOpenBilling() = appendLog("Primary host: onOpenBilling()")
            override fun onToggleTheme(dark: Boolean) {
                isDark = dark
                darkToggle.checked = dark
                appendLog("Primary host: onToggleTheme($dark)")
                syncAll()
            }
            override fun onLogout() = appendLog("Primary host: onLogout()")
        },
    )

    // Imperative theme token customization & slot projection for panel 2
    imperativeHandle.setThemeToken("accent", "#0f766e")
    imperativeHandle.setThemeToken("radius", "14px")
    val imperativeSlotCard = (document.createElement("div") as HTMLElement).apply {
        className = "native-slot-card"
        val title = (document.createElement("div") as HTMLElement).apply {
            className = "native-slot-title"
            textContent = "Imperative Native DOM Widget inside Birch"
        }
        val row = (document.createElement("div") as HTMLElement).apply {
            className = "native-slot-row"
        }
        val label = (document.createElement("span") as HTMLElement).apply {
            textContent = "Mounted via handle.setSlot(...)"
        }
        val btn = (document.createElement("button") as HTMLButtonElement).apply {
            type = "button"
            className = "host-btn"
            textContent = "Native Imperative +1"
            addEventListener("click") { _: Event ->
                nativeClicks += 1
                appendLog("Imperative slot clicked (nativeClicks=$nativeClicks)")
                syncAll()
            }
        }
        row.appendChild(label)
        row.appendChild(btn)
        appendChild(title)
        appendChild(row)
    }
    imperativeHandle.setSlot("native-widget", imperativeSlotCard)

    nameInput.addEventListener("input") { _: Event ->
        displayName = nameInput.value
        syncAll()
    }
    planSelect.addEventListener("change") { _: Event ->
        planName = planSelect.value
        syncAll()
    }
    darkToggle.addEventListener("change") { _: Event ->
        isDark = darkToggle.checked
        syncAll()
    }
    savingToggle.addEventListener("change") { _: Event ->
        isSaving = savingToggle.checked
        syncAll()
    }
    dispatchBackBtn.addEventListener("click") { _: Event ->
        val consumedPrimary = primaryHandle.dispatchBack()
        val consumedImp = imperativeHandle.dispatchBack()
        appendLog("dispatchBack() -> primary=$consumedPrimary, imperative=$consumedImp")
    }
    wcRange.addEventListener("input") { _: Event ->
        wcRangeValue.textContent = wcRange.value
    }
    wcSlotBtn.addEventListener("click") { _: Event ->
        nativeClicks += 1
        appendLog("Primary Light DOM slot clicked (nativeClicks=$nativeClicks)")
        syncAll()
    }

    var cmpRootHandle: BirchRoot? = null
    fun setMode(showCmp: Boolean) {
        if (showCmp) {
            modeNativeBtn.classList.remove("mode-btn-active")
            modeCmpBtn.classList.add("mode-btn-active")
            nativeControls.setAttribute("hidden", "")
            nativeView.setAttribute("hidden", "")
            cmpView.removeAttribute("hidden")
            if (cmpRootHandle == null) {
                cmpRootHandle = startBirchWebIn(
                    hostElement = cmpRoot,
                    defaultStyles = true,
                    injectGlobalBodyStyles = false,
                    embedded = true,
                ) {
                    Column(modifier = Modifier.grow(1f), arrangement = Arrangement.spacedBy(12.dp)) {
                        InteropShowcaseApp()
                        DevOverlay()
                    }
                }
            }
        } else {
            modeCmpBtn.classList.remove("mode-btn-active")
            modeNativeBtn.classList.add("mode-btn-active")
            cmpView.setAttribute("hidden", "")
            nativeControls.removeAttribute("hidden")
            nativeView.removeAttribute("hidden")
            cmpRootHandle?.dispose()
            cmpRootHandle = null
        }
    }

    modeNativeBtn.addEventListener("click") { _: Event ->
        setMode(false)
    }
    modeCmpBtn.addEventListener("click") { _: Event ->
        setMode(true)
    }

    syncAll()
    if (window.location.hash == "#cmp") {
        setMode(true)
    } else {
        setMode(false)
    }
}