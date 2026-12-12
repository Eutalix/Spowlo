package com.bobbyesp.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import java.awt.Dimension
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

@Composable
fun ChromeWindow(
    onCloseRequest: () -> Unit,
    title: String,
    state: WindowState,
    resizable: Boolean = true,
    minSize: DpSize? = null,
    icon: androidx.compose.ui.graphics.painter.Painter? = null,
    onPreviewKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { false },
    content: @Composable (androidx.compose.ui.awt.ComposeWindow) -> Unit,
) {
    Window(
        onCloseRequest = onCloseRequest,
        title = title,
        icon = icon,
        undecorated = true,
        resizable = false,
        state = state,
        onPreviewKeyEvent = onPreviewKeyEvent,
    ) {
        val window = window
        val chrome = remember { ChromeHitTest() }
        var maximized by remember { mutableStateOf(false) }

        if (minSize != null) {
            val minWidth = minSize.width.value.toInt()
            val minHeight = minSize.height.value.toInt()
            SideEffect { window.minimumSize = Dimension(minWidth, minHeight) }
        }

        fun toggleMaximize() = toggleWindowMaximize(window)

        val toggleMaximizeState = rememberUpdatedState { toggleMaximize() }

        WindowsChrome(
            window = window,
            title = title,
            showMaximize = resizable,
            resizable = resizable && !maximized,
            titleBarTop = if (maximized) MAXIMIZED_TOP_INSET else 0.dp,
            config = chrome,
            onToggleMaximize = { toggleMaximizeState.value.invoke() },
            onMaximizedChanged = { maximized = it },
        )

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = if (maximized) MAXIMIZED_TOP_INSET else 0.dp),
            ) {
                TitleBar(
                    window = window,
                    title = title,
                    showMaximize = resizable,
                    maximized = maximized,
                    icon = icon,
                    onToggleMaximize = ::toggleMaximize,
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    content(window)
                }
            }
        }
    }
}

@Composable
private fun TitleBar(
    window: Frame,
    title: String,
    showMaximize: Boolean,
    maximized: Boolean,
    icon: androidx.compose.ui.graphics.painter.Painter?,
    onToggleMaximize: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TITLE_BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(14.dp))
        if (icon != null) {
            androidx.compose.foundation.Image(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        WindowButton(Icons.Rounded.Remove, "Minimize") {
            window.setExtendedState(window.extendedState or Frame.ICONIFIED)
        }
        if (showMaximize) {
            if (maximized) {
                WindowButton(Icons.Rounded.FilterNone, "Restore") { onToggleMaximize() }
            } else {
                WindowButton(Icons.Rounded.CropSquare, "Maximize") { onToggleMaximize() }
            }
        }
        WindowButton(Icons.Rounded.Close, "Close", close = true) {
            window.dispatchEvent(WindowEvent(window, WindowEvent.WINDOW_CLOSING))
        }
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun WindowButton(
    icon: ImageVector,
    description: String,
    close: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        close && hovered -> Color(0xFFC42B1C)
        hovered -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> Color.Transparent
    }
    val tint = if (close && hovered) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(44.dp, 32.dp)
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

private val TITLE_BAR_HEIGHT = 40.dp
private val MAXIMIZED_TOP_INSET = 8.dp
private val RESIZE_BORDER = 5.dp
private val WINDOW_BUTTON_WIDTH = 44.dp

private const val WM_NCHITTEST = 0x0084
private const val WM_NCCALCSIZE = 0x0083
private const val WM_NCLBUTTONDOWN = 0x00A1
private const val WM_NCLBUTTONDBLCLK = 0x00A3
private const val WM_GETMINMAXINFO = 0x0024
private const val WM_SIZE = 0x0005
private const val GWLP_WNDPROC = -4
private const val GWL_STYLE = -16
private const val GA_ROOT = 2
private const val MONITOR_DEFAULTTONEAREST = 2
private const val WS_THICKFRAME = 0x00040000
private const val WS_MAXIMIZEBOX = 0x00010000
private const val WS_MINIMIZEBOX = 0x00020000
private const val SW_MAXIMIZE = 3
private const val SW_RESTORE = 9
private const val SWP_NOSIZE = 0x0001
private const val SWP_NOMOVE = 0x0002
private const val SWP_NOZORDER = 0x0004
private const val SWP_NOACTIVATE = 0x0010
private const val SWP_FRAMECHANGED = 0x0020

private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
private const val DWMWCP_ROUND = 2

private const val HTTRANSPARENT = -1
private const val HTCLIENT = 1
private const val HTCAPTION = 2
private const val HTLEFT = 10
private const val HTRIGHT = 11
private const val HTTOP = 12
private const val HTTOPLEFT = 13
private const val HTTOPRIGHT = 14
private const val HTBOTTOM = 15
private const val HTBOTTOMLEFT = 16
private const val HTBOTTOMRIGHT = 17

class WindowRect() : Structure() {
    @JvmField var left: Int = 0
    @JvmField var top: Int = 0
    @JvmField var right: Int = 0
    @JvmField var bottom: Int = 0

    constructor(pointer: Pointer) : this() {
        useMemory(pointer)
        read()
    }

    companion object {
        @JvmField
        val FIELD_ORDER = arrayOf("left", "top", "right", "bottom")
    }

    override fun getFieldOrder(): List<String> = FIELD_ORDER.toList()
}

class MonitorInfo() : Structure() {
    @JvmField var cbSize: Int = 0
    @JvmField var rcMonitor: WindowRect = WindowRect()
    @JvmField var rcWork: WindowRect = WindowRect()
    @JvmField var dwFlags: Int = 0

    init {
        cbSize = size()
    }

    constructor(pointer: Pointer) : this() {
        useMemory(pointer)
        read()
    }

    override fun getFieldOrder(): List<String> = listOf("cbSize", "rcMonitor", "rcWork", "dwFlags")
}

class MinMaxPoint() : Structure() {
    @JvmField var x: Int = 0
    @JvmField var y: Int = 0

    constructor(pointer: Pointer) : this() {
        useMemory(pointer)
        read()
    }

    override fun getFieldOrder(): List<String> = listOf("x", "y")
}

class MinMaxInfo() : Structure() {
    @JvmField var ptReserved: MinMaxPoint = MinMaxPoint()
    @JvmField var ptMaxSize: MinMaxPoint = MinMaxPoint()
    @JvmField var ptMaxPosition: MinMaxPoint = MinMaxPoint()
    @JvmField var ptMinTrackSize: MinMaxPoint = MinMaxPoint()
    @JvmField var ptMaxTrackSize: MinMaxPoint = MinMaxPoint()

    constructor(pointer: Pointer) : this() {
        useMemory(pointer)
        read()
    }

    override fun getFieldOrder(): List<String> =
        listOf("ptReserved", "ptMaxSize", "ptMaxPosition", "ptMinTrackSize", "ptMaxTrackSize")
}

private interface User32 : Library {
    fun GetWindowRect(hWnd: Pointer, rect: WindowRect): Boolean
    fun GetDoubleClickTime(): Int
    fun IsZoomed(hWnd: Pointer): Boolean
    fun ShowWindow(hWnd: Pointer, command: Int): Boolean
    fun MonitorFromWindow(hWnd: Pointer, flags: Int): Pointer?
    fun GetMonitorInfoW(hMonitor: Pointer, info: MonitorInfo): Boolean
    fun SetWindowLongPtrW(hWnd: Pointer, index: Int, newProc: Pointer): Pointer?
    fun GetWindowLongPtrW(hWnd: Pointer, index: Int): Pointer?
    fun CallWindowProcW(previousProc: Pointer, hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Long
    fun GetWindowLongW(hWnd: Pointer, index: Int): Int
    fun SetWindowLongW(hWnd: Pointer, index: Int, value: Int): Int
    fun GetAncestor(hWnd: Pointer, flags: Int): Pointer?
    fun EnumChildWindows(parent: Pointer, callback: WindowEnumProc, lParam: Long): Boolean
    fun SetWindowPos(
        hWnd: Pointer,
        insertAfter: Pointer?,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        flags: Int,
    ): Boolean

    fun FindWindowW(className: WString?, windowName: WString?): Pointer?
}

private interface Dwmapi : Library {
    fun DwmSetWindowAttribute(hWnd: Pointer, attribute: Int, value: IntByReference, size: Int): Int
}

interface WindowProc : Callback {
    fun callback(hWnd: Pointer, message: Int, wParam: Long, lParam: Long): Long
}

interface WindowEnumProc : Callback {
    fun callback(hWnd: Pointer, lParam: Long): Int
}

private val user32: User32 by lazy { Native.load("user32", User32::class.java) }

private val dwmapi: Dwmapi by lazy { Native.load("dwmapi", Dwmapi::class.java) }

private class ChromeHitTest {
    var titleBarPx = 0
    var captionTopPx = 0
    var borderPx = 0
    var buttonStripPx = 0
    var resizable = false
    var doubleClickMs = 500
    var onToggleMaximize: () -> Unit = {}
    var onMaximizedChanged: (Boolean) -> Unit = {}

    var lastClickTime = 0L
    var lastClickX = 0
    var lastClickY = 0
    var lastWindowX = 0
    var lastWindowY = 0
}

private class ChromeHook(
    val window: Frame,
    val hwnd: Pointer,
    val hitTest: ChromeHitTest,
    val child: Boolean,
) {
    var previousProc: Pointer? = null

    val proc: WindowProc = object : WindowProc {
        override fun callback(hWnd: Pointer, message: Int, wParam: Long, lParam: Long): Long {
            val previous = previousProc ?: return 0L
            val root = user32.GetAncestor(hwnd, GA_ROOT) ?: hwnd
            return try {
                when (message) {
                    WM_NCHITTEST -> hitTest.hitTest(root, lParam, child).toLong()
                    WM_SIZE -> {
                        if (!child) hitTest.onMaximizedChanged(user32.IsZoomed(root))
                        user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                    }
                    WM_GETMINMAXINFO -> {
                        val result = user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                        if (!child) clampMaximizeToWorkArea(root, lParam)
                        result
                    }
                    WM_NCCALCSIZE -> if (wParam != 0L) {
                        0L
                    } else {
                        user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                    }
                    WM_NCLBUTTONDOWN -> if (hitTest.consumeDoubleClick(root, lParam)) {
                        0L
                    } else {
                        user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                    }
                    WM_NCLBUTTONDBLCLK -> if (hitTest.isCaption(root, lParam)) {
                        hitTest.onToggleMaximize()
                        0L
                    } else {
                        user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                    }
                    else -> user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
                }
            } catch (error: Throwable) {
                user32.CallWindowProcW(previous, hWnd, message, wParam, lParam)
            }
        }
    }

    val procPointer: Pointer = CallbackReference.getFunctionPointer(proc)
}

private val chromeHooks = HashMap<Long, ChromeHook>()

private class WindowGeometry(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val windowX: Int,
    val windowY: Int,
)

private fun windowGeometry(hwnd: Pointer, lParam: Long): WindowGeometry? {
    val rect = WindowRect()
    if (!user32.GetWindowRect(hwnd, rect)) return null
    val screenX = (lParam and 0xFFFF).toShort().toInt()
    val screenY = ((lParam ushr 16) and 0xFFFF).toShort().toInt()
    return WindowGeometry(
        x = screenX - rect.left,
        y = screenY - rect.top,
        width = rect.right - rect.left,
        height = rect.bottom - rect.top,
        windowX = rect.left,
        windowY = rect.top,
    )
}

private fun ChromeHitTest.isCaption(root: Pointer, lParam: Long): Boolean {
    val geometry = windowGeometry(root, lParam) ?: return false
    return isCaption(geometry)
}

private fun ChromeHitTest.isCaption(geometry: WindowGeometry): Boolean =
    geometry.y in captionTopPx until captionTopPx + titleBarPx &&
        geometry.x in 0 until geometry.width - buttonStripPx

private fun ChromeHitTest.consumeDoubleClick(root: Pointer, lParam: Long): Boolean {
    val geometry = windowGeometry(root, lParam) ?: return false
    if (!isCaption(geometry)) return false
    val now = System.currentTimeMillis()
    val doubleClick = now - lastClickTime <= doubleClickMs &&
        geometry.windowX == lastWindowX &&
        geometry.windowY == lastWindowY &&
        kotlin.math.abs(geometry.x - lastClickX) <= 4 &&
        kotlin.math.abs(geometry.y - lastClickY) <= 4
    if (doubleClick) {
        lastClickTime = 0L
        onToggleMaximize()
    } else {
        lastClickTime = now
        lastClickX = geometry.x
        lastClickY = geometry.y
        lastWindowX = geometry.windowX
        lastWindowY = geometry.windowY
    }
    return doubleClick
}

private fun ChromeHitTest.edgeCode(geometry: WindowGeometry): Int {
    if (!resizable) return 0
    val left = geometry.x < borderPx
    val right = geometry.x >= geometry.width - borderPx
    val top = geometry.y < borderPx
    val bottom = geometry.y >= geometry.height - borderPx
    return when {
        top && left -> HTTOPLEFT
        top && right -> HTTOPRIGHT
        bottom && left -> HTBOTTOMLEFT
        bottom && right -> HTBOTTOMRIGHT
        left -> HTLEFT
        right -> HTRIGHT
        top -> HTTOP
        bottom -> HTBOTTOM
        else -> 0
    }
}

private fun ChromeHitTest.hitTest(root: Pointer, lParam: Long, child: Boolean): Int {
    val geometry = windowGeometry(root, lParam) ?: return HTCLIENT
    val edge = edgeCode(geometry)
    val caption = isCaption(geometry)
    if (child) {
        return if (edge != 0 || caption) HTTRANSPARENT else HTCLIENT
    }
    if (edge != 0) return edge
    return if (caption) HTCAPTION else HTCLIENT
}

private fun installChromeHook(window: Frame, title: String, hitTest: ChromeHitTest) {
    runCatching { installChromeHookImpl(window, title, hitTest) }
}

private fun installChromeHookImpl(window: Frame, title: String, hitTest: ChromeHitTest) {
    val candidates = buildList {
        runCatching { Native.getWindowPointer(window) }.getOrNull()?.let(::add)
        runCatching { user32.FindWindowW(null, WString(title)) }.getOrNull()?.let(::add)
    }.distinctBy { Pointer.nativeValue(it) }

    for (hwnd in candidates) {
        hookWindow(window, hwnd, hitTest, child = false)
    }
}

private fun hookWindow(window: Frame, hwnd: Pointer, hitTest: ChromeHitTest, child: Boolean) {
    val key = Pointer.nativeValue(hwnd)
    val existing = chromeHooks[key]
    if (existing != null) {
        val live = user32.GetWindowLongPtrW(hwnd, GWLP_WNDPROC)
        if (live != null && Pointer.nativeValue(live) == Pointer.nativeValue(existing.procPointer)) {
            if (!child) hookChildren(window, hwnd, hitTest)
            return
        }
        chromeHooks.remove(key)
    }
    val hook = ChromeHook(window, hwnd, hitTest, child)
    val previous = user32.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, hook.procPointer) ?: return
    hook.previousProc = previous
    chromeHooks[key] = hook
    if (!child) {
        ensureThickFrame(hwnd)
        roundCorners(hwnd)
        hookChildren(window, hwnd, hitTest)
        hitTest.onMaximizedChanged(user32.IsZoomed(hwnd))
    }
}

private fun hookChildren(window: Frame, parent: Pointer, hitTest: ChromeHitTest) {
    val callback = object : WindowEnumProc {
        override fun callback(hWnd: Pointer, lParam: Long): Int {
            hookWindow(window, hWnd, hitTest, child = true)
            return 1
        }
    }
    runCatching { user32.EnumChildWindows(parent, callback, 0L) }
}

private fun ensureThickFrame(hwnd: Pointer) {
    val style = user32.GetWindowLongW(hwnd, GWL_STYLE)
    val target = style or WS_THICKFRAME or WS_MAXIMIZEBOX or WS_MINIMIZEBOX
    if (target == style) return
    user32.SetWindowLongW(hwnd, GWL_STYLE, target)
    user32.SetWindowPos(
        hwnd,
        null,
        0,
        0,
        0,
        0,
        SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED,
    )
}

private fun clampMaximizeToWorkArea(root: Pointer, lParam: Long) {
    runCatching {
        val monitor = user32.MonitorFromWindow(root, MONITOR_DEFAULTTONEAREST) ?: return
        val monitorInfo = MonitorInfo()
        if (!user32.GetMonitorInfoW(monitor, monitorInfo)) return
        val area = monitorInfo.rcMonitor
        val work = monitorInfo.rcWork
        val info = MinMaxInfo(Pointer(lParam))
        info.read()
        info.ptMaxPosition.x = work.left - area.left
        info.ptMaxPosition.y = work.top - area.top
        info.ptMaxSize.x = work.right - work.left
        info.ptMaxSize.y = work.bottom - work.top
        info.write()
    }
}

private fun toggleWindowMaximize(window: Frame) {    val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return
    if (user32.IsZoomed(hwnd)) {
        user32.ShowWindow(hwnd, SW_RESTORE)
    } else {
        user32.ShowWindow(hwnd, SW_MAXIMIZE)
    }
}

private fun roundCorners(hwnd: Pointer) {
    runCatching {
        dwmapi.DwmSetWindowAttribute(
            hwnd,
            DWMWA_WINDOW_CORNER_PREFERENCE,
            IntByReference(DWMWCP_ROUND),
            4,
        )
    }
}

private fun removeChromeHook(window: Frame) {
    val entries = chromeHooks.entries.filter { it.value.window === window }
    for (entry in entries) {
        entry.value.previousProc?.let {
            user32.SetWindowLongPtrW(entry.value.hwnd, GWLP_WNDPROC, it)
        }
        chromeHooks.remove(entry.key)
    }
}

@Composable
private fun WindowsChrome(
    window: Frame,
    title: String,
    showMaximize: Boolean,
    resizable: Boolean,
    titleBarTop: Dp,
    config: ChromeHitTest,
    onToggleMaximize: () -> Unit,
    onMaximizedChanged: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val titleBarPx = with(density) { TITLE_BAR_HEIGHT.roundToPx() }
    val captionTopPx = with(density) { titleBarTop.roundToPx() }
    val borderPx = with(density) { RESIZE_BORDER.roundToPx() }
    val buttonStripPx = with(density) {
        (WINDOW_BUTTON_WIDTH * if (showMaximize) 3 else 2).roundToPx()
    }
    val doubleClickMs = remember { runCatching { user32.GetDoubleClickTime() }.getOrDefault(500) }
    SideEffect {
        config.titleBarPx = titleBarPx
        config.captionTopPx = captionTopPx
        config.borderPx = borderPx
        config.buttonStripPx = buttonStripPx
        config.resizable = resizable
        config.onToggleMaximize = onToggleMaximize
        config.onMaximizedChanged = onMaximizedChanged
        config.doubleClickMs = doubleClickMs
    }
    DisposableEffect(window) {
        installChromeHook(window, title, config)
        val listener = object : WindowAdapter() {
            override fun windowOpened(event: WindowEvent) {
                installChromeHook(window, title, config)
            }
        }
        window.addWindowListener(listener)
        onDispose {
            window.removeWindowListener(listener)
            removeChromeHook(window)
        }
    }
}
