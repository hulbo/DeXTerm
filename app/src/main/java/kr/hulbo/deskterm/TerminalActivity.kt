package kr.hulbo.deskterm

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kr.hulbo.deskterm.data.HostProfile
import kr.hulbo.deskterm.data.QuickConnect
import kr.hulbo.deskterm.data.Settings
import kr.hulbo.deskterm.ssh.SessionManager
import kr.hulbo.deskterm.ssh.SshSession
import kr.hulbo.deskterm.view.DesktopMode
import kr.hulbo.deskterm.view.EditModeView
import kr.hulbo.deskterm.view.ExtraKeysView
import kr.hulbo.deskterm.view.TerminalView

/**
 * 터미널 화면. 위에는 세션 탭과 도구 버튼, 가운데는 터미널, 아래는 특수키 줄.
 * 세션은 [SessionManager] 가 들고 있으므로 이 화면을 닫아도 연결은 유지된다.
 */
class TerminalActivity : ComponentActivity(), TerminalView.Host, EditModeView.Listener {

    private lateinit var terminal: TerminalView
    private lateinit var extraKeys: ExtraKeysView
    private lateinit var tabsRow: LinearLayout
    private lateinit var tabsScroll: HorizontalScrollView
    private lateinit var menuAnchor: View
    private lateinit var editMode: EditModeView
    private lateinit var fontLabel: TextView
    private lateinit var pasteButton: View
    private lateinit var keyboardButton: View

    private var current: SshSession? = null
    /** 메뉴로 특수키 줄을 직접 켜고 끈 경우(null = 설정 따름). */
    private var extraKeysOverride: Boolean? = null

    private val main = Handler(Looper.getMainLooper())
    private val saveFont = Runnable { App.settings.fontSize = terminal.fontSize }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContentView(buildLayout())

        onBackPressedDispatcher.addCallback(this) {
            when {
                editMode.isOpen -> closeEditMode()
                terminal.hasSelection -> terminal.clearSelection()
                else -> finish()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SessionManager.revision.collect { refreshTabs() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                App.settings.version.collect { applySettings() }
            }
        }
        selectFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (SessionManager.all().isEmpty()) {
            leave()
            return
        }
        current?.let { if (it !in SessionManager.all()) select(SessionManager.all().last()) }
        terminal.requestFocus()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateToolbar()
        updateExtraKeys()
    }

    // ════════════════════════════════════════════════════════════════════
    //  레이아웃
    // ════════════════════════════════════════════════════════════════════

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun buildLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF121212.toInt())
        }

        // ── 상단: 탭 + 버튼 ──
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF1A1A1A.toInt())
        }
        tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
        }
        tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabsScroll.addView(tabsRow)
        bar.addView(tabsScroll, LinearLayout.LayoutParams(0, dp(42f), 1f))
        pasteButton = toolButton(R.drawable.ic_paste, R.string.paste) { terminal.paste() }
        bar.addView(pasteButton)
        keyboardButton = toolButton(R.drawable.ic_keyboard, R.string.keyboard) { terminal.toggleKeyboard() }
        bar.addView(keyboardButton)
        bar.addView(toolButton(R.drawable.ic_edit, R.string.edit_mode) { onEditModeRequested(terminal.selectedText()) })
        bar.addView(toolButton(R.drawable.ic_text_decrease, R.string.font_smaller) { terminal.zoom(-1) })
        bar.addView(toolButton(R.drawable.ic_text_increase, R.string.font_bigger) { terminal.zoom(1) })
        bar.addView(toolButton(R.drawable.ic_add, R.string.new_session) { onNewSessionRequested() })
        val more = toolButton(R.drawable.ic_more, R.string.more) { }
        more.setOnClickListener { showMainMenu(it) }
        bar.addView(more)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)))

        // ── 가운데: 터미널 ──
        val frame = FrameLayout(this)
        terminal = TerminalView(this).apply {
            host = this@TerminalActivity
            val p = dp(2f)
            setPadding(p, p, p, p)
        }
        frame.addView(terminal, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // 편집 모드(복사·붙여넣기용 화면) — 터미널 위에 겹쳐 띄운다.
        editMode = EditModeView(this).apply {
            listener = this@TerminalActivity
            visibility = View.GONE
        }
        frame.addView(editMode, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // 글자 크기를 바꿀 때 가운데에 잠깐 보이는 표시
        fontLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            background = GradientDrawable().apply {
                setColor(0xCC2E3436.toInt())
                cornerRadius = dp(10f).toFloat()
            }
            visibility = View.GONE
        }
        frame.addView(fontLabel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        menuAnchor = View(this)
        frame.addView(menuAnchor, FrameLayout.LayoutParams(1, 1))
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ── 아래: 특수키 ──
        extraKeys = ExtraKeysView(this)
        extraKeys.terminal = terminal
        root.addView(extraKeys, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // 상태 표시줄·내비게이션 바·키보드 만큼 안쪽으로 — 키보드가 올라오면 터미널 줄 수가 줄어든다.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            // 자판 크기의 화면 키보드가 아래에 붙어 있는지(물리 키보드용 작은 도구 막대·떠 있는 키보드는 제외).
            val imeHeight = ime.bottom - bars.bottom
            val docked = insets.isVisible(WindowInsetsCompat.Type.ime()) &&
                imeHeight > DOCKED_IME_MIN_DP * resources.displayMetrics.density
            if (docked != softKeyboardDocked) {
                softKeyboardDocked = docked
                v.post { updateExtraKeys() }
            }
            WindowInsetsCompat.CONSUMED
        }
        updateToolbar()
        return root
    }

    /** 폭이 좁은 폰 화면에서는 붙여넣기·키보드 버튼을 툴바에서 빼서 탭 자리를 넓힌다(특수키 줄에 같은 버튼이 있다). */
    private fun updateToolbar() {
        if (!::pasteButton.isInitialized) return
        val narrow = resources.configuration.screenWidthDp < 600
        pasteButton.visibility = if (narrow) View.GONE else View.VISIBLE
        keyboardButton.visibility = if (narrow) View.GONE else View.VISIBLE
    }

    private fun toolButton(icon: Int, desc: Int, onClick: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(icon)
            contentDescription = getString(desc)
            tooltipText = getString(desc)
            setBackgroundResource(android.R.drawable.list_selector_background)
            isFocusable = false
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(42f))
            setOnClickListener { onClick() }
        }

    // ════════════════════════════════════════════════════════════════════
    //  세션 / 탭
    // ════════════════════════════════════════════════════════════════════

    private fun selectFromIntent(intent: Intent?) {
        val id = intent?.getIntExtra(EXTRA_SESSION_ID, -1) ?: -1
        val all = SessionManager.all()
        val s = SessionManager.get(id) ?: current?.takeIf { it in all } ?: all.lastOrNull()
        if (s == null) {
            leave()
            return
        }
        select(s)
    }

    private fun select(s: SshSession) {
        if (s !== current && ::editMode.isInitialized && editMode.isOpen) closeEditMode()
        current = s
        terminal.attachSession(s)
        refreshTabs()
        updateTaskTitle()
        terminal.requestFocus()
    }

    private fun leave() {
        if (isTaskRoot) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun refreshTabs() {
        if (!::tabsRow.isInitialized) return
        val all = SessionManager.all()
        val cur = current
        if (cur == null || cur !in all) {
            if (all.isEmpty()) {
                leave()
                return
            }
            select(all.last())
            return
        }
        tabsRow.removeAllViews()
        var selectedView: View? = null
        for (s in all) {
            val v = makeTab(s, s === cur)
            if (s === cur) selectedView = v
            tabsRow.addView(v)
        }
        // 선택된 탭이 보이도록 스크롤(그사이 탭 목록이 다시 그려졌으면 건너뜀).
        selectedView?.let { sv ->
            tabsScroll.post {
                if (sv.parent === tabsRow) {
                    val x = sv.left - dp(24f)
                    val visible = sv.left >= tabsScroll.scrollX && sv.right <= tabsScroll.scrollX + tabsScroll.width
                    if (!visible) tabsScroll.smoothScrollTo(x.coerceAtLeast(0), 0)
                }
            }
        }
        updateTaskTitle()
    }

    private fun makeTab(s: SshSession, selected: Boolean): View {
        val tab = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), 0, dp(2f), 0)
            isFocusable = false
            background = GradientDrawable().apply {
                setColor(if (selected) 0xFF2C2C2C.toInt() else 0x00000000)
                cornerRadii = floatArrayOf(dp(8f).toFloat(), dp(8f).toFloat(), dp(8f).toFloat(), dp(8f).toFloat(), 0f, 0f, 0f, 0f)
            }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    when (s.state) {
                        SshSession.State.CONNECTED -> 0xFF8AE234.toInt()
                        SshSession.State.CONNECTING -> 0xFFFCE94F.toInt()
                        SshSession.State.DISCONNECTED -> 0xFFEF2929.toInt()
                    },
                )
            }
        }
        tab.addView(dot, LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(6f) })
        val title = TextView(this).apply {
            text = s.title
            setTextColor(if (selected) 0xFFFFFFFF.toInt() else 0xFFAAAAAA.toInt())
            textSize = 13f
            maxWidth = dp(220f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        tab.addView(title)
        val close = ImageButton(this).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = getString(R.string.close_session)
            setBackgroundResource(android.R.drawable.list_selector_background)
            isFocusable = false
            setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            setOnClickListener { confirmClose(s) }
        }
        tab.addView(close, LinearLayout.LayoutParams(dp(30f), dp(30f)))
        tab.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38f)).apply {
            marginStart = dp(4f)
            topMargin = dp(4f)
        }
        tab.setOnClickListener { select(s) }
        tab.setOnLongClickListener { showTabMenu(it, s); true }
        // 가운데 버튼 = 닫기, 오른쪽 버튼 = 메뉴 (브라우저 탭처럼)
        tab.setOnGenericMotionListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) {
                when (e.actionButton) {
                    MotionEvent.BUTTON_TERTIARY -> { confirmClose(s); true }
                    MotionEvent.BUTTON_SECONDARY -> { showTabMenu(v, s); true }
                    else -> false
                }
            } else false
        }
        return tab
    }

    private fun showTabMenu(anchor: View, s: SshSession) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.reconnect).isEnabled = s.state == SshSession.State.DISCONNECTED
            menu.add(0, 2, 1, R.string.open_new_window)
            menu.add(0, 3, 2, R.string.close_session)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> s.reconnect()
                    2 -> openInNewWindow(s)
                    3 -> confirmClose(s)
                }
                true
            }
        }.show()
    }

    private fun confirmClose(s: SshSession) {
        if (s.state == SshSession.State.DISCONNECTED) {
            SessionManager.close(s)
            return
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.close_session)
            .setMessage(getString(R.string.close_session_confirm, s.profile.displayName))
            .setPositiveButton(R.string.close) { _, _ -> SessionManager.close(s) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openInNewWindow(s: SshSession) {
        startActivity(
            Intent(this, TerminalActivity::class.java)
                .putExtra(EXTRA_SESSION_ID, s.id)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_TASK,
                ),
        )
    }

    @Suppress("DEPRECATION")
    private fun updateTaskTitle() {
        val t = current?.title ?: getString(R.string.app_name)
        setTaskDescription(ActivityManager.TaskDescription(t))
        title = t
    }

    // ════════════════════════════════════════════════════════════════════
    //  메뉴
    // ════════════════════════════════════════════════════════════════════

    private fun showMainMenu(anchor: View) {
        val s = current
        PopupMenu(this, anchor).apply {
            val m = menu
            m.add(0, M_COPY, 0, R.string.copy).isEnabled = terminal.hasSelection
            m.add(0, M_PASTE, 1, R.string.paste)
            m.add(0, M_SELECT_ALL, 2, R.string.select_all)
            m.add(0, M_EDIT, 2, R.string.edit_mode)
            m.add(1, M_FONT_UP, 3, R.string.font_bigger)
            m.add(1, M_FONT_DOWN, 4, R.string.font_smaller)
            m.add(1, M_EXTRA_KEYS, 5, if (extraKeys.visibility == View.VISIBLE) R.string.hide_extra_keys else R.string.show_extra_keys)
            m.add(2, M_RECONNECT, 6, R.string.reconnect).isEnabled = s?.state == SshSession.State.DISCONNECTED
            m.add(2, M_NEW_WINDOW, 7, R.string.open_new_window)
            m.add(2, M_CLOSE, 8, R.string.close_session)
            m.add(3, M_HOSTS, 9, R.string.host_list)
            m.add(3, M_SETTINGS, 10, R.string.settings)
            setOnMenuItemClickListener { onMenu(it.itemId); true }
        }.show()
    }

    private fun onMenu(id: Int) {
        val s = current
        when (id) {
            M_COPY -> { terminal.copySelection(); terminal.clearSelection() }
            M_PASTE -> terminal.paste()
            M_SELECT_ALL -> terminal.selectAll()
            M_EDIT -> onEditModeRequested(terminal.selectedText())
            M_FONT_UP -> terminal.zoom(1)
            M_FONT_DOWN -> terminal.zoom(-1)
            M_EXTRA_KEYS -> {
                extraKeysOverride = extraKeys.visibility != View.VISIBLE
                updateExtraKeys()
            }
            M_RECONNECT -> s?.reconnect()
            M_NEW_WINDOW -> s?.let { openInNewWindow(it) }
            M_CLOSE -> s?.let { confirmClose(it) }
            M_HOSTS -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            M_SETTINGS -> startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  설정 반영
    // ════════════════════════════════════════════════════════════════════

    private fun applySettings() {
        terminal.applySettings()
        if (App.settings.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateExtraKeys()
    }

    /** 자판 크기의 화면(소프트) 키보드가 지금 화면 아래에 붙어 있는지. */
    private var softKeyboardDocked = false

    private fun updateExtraKeys() {
        val show = extraKeysOverride ?: when (App.settings.extraKeys) {
            Settings.EXTRA_ALWAYS -> true
            Settings.EXTRA_NEVER -> false
            // 자동: 덱스·PC 에서는 숨기고, 휴대폰은 물리 키보드가 없거나 화면 키보드로 칠 때만 보인다.
            else -> DesktopMode.autoShowExtraKeys(
                desktop = DesktopMode.isDesktop(this),
                hardwareKeyboard = terminal.hasHardwareKeyboard(),
                softKeyboardDocked = softKeyboardDocked,
            )
        }
        // 편집 모드에서는 특수키가 터미널로 가므로 숨긴다.
        val editing = ::editMode.isInitialized && editMode.isOpen
        extraKeys.visibility = if (show && !editing) View.VISIBLE else View.GONE
    }

    // ════════════════════════════════════════════════════════════════════
    //  TerminalView.Host
    // ════════════════════════════════════════════════════════════════════

    override fun onNewSessionRequested() {
        val hosts = App.hosts.hosts.value.sortedByDescending { it.lastUsed }
        val labels = ArrayList<String>()
        labels.add(getString(R.string.quick_connect_ellipsis))
        hosts.forEach { labels.add(it.displayName + if (it.name.isNotBlank()) "  (${it.address})" else "") }
        labels.add(getString(R.string.manage_hosts))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.new_session)
            .setItems(labels.toTypedArray()) { _, which ->
                when {
                    which == 0 -> askQuickConnect()
                    which == labels.size - 1 -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    else -> openSession(hosts[which - 1])
                }
            }
            .show()
    }

    private fun askQuickConnect() {
        val input = EditText(this).apply {
            hint = getString(R.string.quick_connect_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(20f), dp(8f), dp(20f), 0)
            addView(input)
        }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.quick_connect)
            .setView(box)
            .setPositiveButton(R.string.connect, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.setOnShowListener {
            val go = {
                val t = QuickConnect.parse(input.text.toString())
                if (t == null) {
                    input.error = getString(R.string.quick_connect_invalid)
                } else {
                    dlg.dismiss()
                    openSession(HostProfile(host = t.host, port = t.port, username = t.user))
                }
            }
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { go() }
            input.setOnEditorActionListener { _, _, _ -> go(); true }
            input.requestFocus()
        }
        dlg.show()
    }

    private fun openSession(p: HostProfile) {
        val s = SessionManager.open(this, p)
        select(s)
    }

    override fun onCloseSessionRequested() {
        current?.let { confirmClose(it) }
    }

    override fun onSwitchTab(delta: Int) {
        val all = SessionManager.all()
        if (all.size < 2) return
        val i = all.indexOf(current).coerceAtLeast(0)
        select(all[(i + delta + all.size) % all.size])
    }

    override fun onShowContextMenu(x: Float, y: Float) {
        menuAnchor.translationX = x
        menuAnchor.translationY = y
        menuAnchor.post {
            PopupMenu(this, menuAnchor).apply {
                menu.add(0, M_COPY, 0, R.string.copy).isEnabled = terminal.hasSelection
                menu.add(0, M_PASTE, 1, R.string.paste)
                menu.add(0, M_SELECT_ALL, 2, R.string.select_all)
                menu.add(0, M_EDIT, 3, R.string.edit_mode)
                setOnMenuItemClickListener { onMenu(it.itemId); true }
            }.show()
        }
    }

    override fun onConfirmPaste(text: String, proceed: () -> Unit) {
        val lines = text.trimEnd().lines()
        val preview = lines.take(8).joinToString("\n") + if (lines.size > 8) "\n…" else ""
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(getString(R.string.paste_confirm_title, lines.size))
            .setMessage(preview)
            .setPositiveButton(R.string.paste) { _, _ -> proceed() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onSessionStateChanged(session: SshSession) = refreshTabs()

    override fun onSessionTitleChanged(session: SshSession) {
        refreshTabs()
    }

    override fun onBell(session: SshSession) {
        if (!App.settings.vibrateOnBell) return
        val v = getSystemService(Vibrator::class.java) ?: return
        runCatching { v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    override fun onFontSizeChanged(sizeSp: Float) {
        main.removeCallbacks(saveFont)
        main.postDelayed(saveFont, 600)
        val s = current
        val size = if (s != null) "  (${s.emulator.cols}×${s.emulator.rows})" else ""
        fontLabel.text = getString(R.string.font_size_now, sizeSp.toInt()) + size
        fontLabel.visibility = View.VISIBLE
        fontLabel.alpha = 1f
        fontLabel.animate().cancel()
        main.removeCallbacks(hideFontLabel)
        main.postDelayed(hideFontLabel, 900)
    }

    private val hideFontLabel = Runnable {
        fontLabel.animate().alpha(0f).setDuration(250).withEndAction { fontLabel.visibility = View.GONE }.start()
    }

    // ════════════════════════════════════════════════════════════════════
    //  편집 모드
    // ════════════════════════════════════════════════════════════════════

    override fun onEditModeRequested(selected: String?) {
        if (current == null) return
        terminal.clearSelection()
        editMode.open(terminal.transcript(), terminal.terminalTypeface(), terminal.fontSize, selected)
        updateExtraKeys()
    }

    private fun closeEditMode() {
        editMode.close()
        updateExtraKeys()
        terminal.requestFocus()
    }

    override fun onEditModeClose() = closeEditMode()

    override fun onEditModeSend(text: String, enter: Boolean) {
        val s = current ?: return
        closeEditMode()
        if (text.isNotEmpty()) s.write(if (s.isPrompting) text else s.emulator.preparePaste(text))
        if (enter) s.write("\r")
        terminal.scrollToBottom()
    }

    override fun showMessage(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // 터미널이 포커스를 잃었더라도 키 입력은 터미널로 간다(탭 키가 포커스 이동에 쓰이지 않게).
        if (event.keyCode != KeyEvent.KEYCODE_BACK && current != null && !terminal.isFocused && currentFocus !is EditText && !editMode.isOpen) {
            terminal.requestFocus()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        val cs = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        data.add(
            KeyboardShortcutGroup(
                getString(R.string.app_name),
                listOf(
                    KeyboardShortcutInfo(getString(R.string.copy), KeyEvent.KEYCODE_C, cs),
                    KeyboardShortcutInfo(getString(R.string.paste), KeyEvent.KEYCODE_V, cs),
                    KeyboardShortcutInfo(getString(R.string.paste), KeyEvent.KEYCODE_INSERT, KeyEvent.META_SHIFT_ON),
                    KeyboardShortcutInfo(getString(R.string.copy), KeyEvent.KEYCODE_INSERT, KeyEvent.META_CTRL_ON),
                    KeyboardShortcutInfo(getString(R.string.select_all), KeyEvent.KEYCODE_A, cs),
                    KeyboardShortcutInfo(getString(R.string.edit_mode), KeyEvent.KEYCODE_E, cs),
                    KeyboardShortcutInfo(getString(R.string.new_session), KeyEvent.KEYCODE_T, cs),
                    KeyboardShortcutInfo(getString(R.string.close_session), KeyEvent.KEYCODE_W, cs),
                    KeyboardShortcutInfo(getString(R.string.next_tab), KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON),
                    KeyboardShortcutInfo(getString(R.string.font_bigger), KeyEvent.KEYCODE_EQUALS, cs),
                    KeyboardShortcutInfo(getString(R.string.font_smaller), KeyEvent.KEYCODE_MINUS, cs),
                    KeyboardShortcutInfo(getString(R.string.scroll_up_page), KeyEvent.KEYCODE_PAGE_UP, KeyEvent.META_SHIFT_ON),
                    KeyboardShortcutInfo(getString(R.string.scroll_down_page), KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.META_SHIFT_ON),
                ),
            ),
        )
    }

    companion object {
        const val EXTRA_SESSION_ID = "session_id"

        private const val M_COPY = 1
        private const val M_PASTE = 2
        private const val M_SELECT_ALL = 3
        private const val M_FONT_UP = 4
        private const val M_FONT_DOWN = 5
        private const val M_EXTRA_KEYS = 6
        private const val M_RECONNECT = 7
        private const val M_NEW_WINDOW = 8
        private const val M_CLOSE = 9
        private const val M_HOSTS = 10
        private const val M_SETTINGS = 11
        private const val M_EDIT = 12

        /** 이보다 높으면(dp) 자판이 보이는 화면 키보드로 본다. 물리 키보드용 도구 막대는 이보다 낮다. */
        private const val DOCKED_IME_MIN_DP = 120

        fun open(context: Context, session: SshSession, newWindow: Boolean = false) {
            val i = Intent(context, TerminalActivity::class.java).putExtra(EXTRA_SESSION_ID, session.id)
            if (newWindow) {
                i.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_TASK,
                )
            } else {
                // 이미 터미널 화면이 있으면 새로 만들지 않고 앞으로 가져와 탭만 바꾼다(onNewIntent).
                i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            context.startActivity(i)
        }
    }
}
