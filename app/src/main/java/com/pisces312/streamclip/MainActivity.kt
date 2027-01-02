package com.pisces312.streamclip

import android.app.ActivityOptions
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.flavor.EditionImpl
import com.pisces312.streamclip.util.CrashHandler
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.OssComponent
import com.pisces312.streamclip.util.OssComponents
import com.google.android.material.tabs.TabLayout
import com.pisces312.streamclip.util.MainNavigation
import com.pisces312.streamclip.util.Workspace
import com.google.android.material.color.MaterialColors
import com.pisces312.streamclip.adapter.MainPagerAdapter
import com.pisces312.streamclip.databinding.ActivityMainBinding
import com.pisces312.streamclip.ui.BatchTaskActivity
import com.pisces312.streamclip.ui.ProcessingHistoryActivity
import com.pisces312.streamclip.util.TabOrderManager
import androidx.viewpager2.widget.ViewPager2
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pisces312.streamclip.model.TaskStatus
import com.pisces312.streamclip.service.TaskQueueManager
import kotlinx.coroutines.launch

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentTabOrder: List<String> = emptyList()
    private var pageOrder: List<String> = emptyList()
    private var visibleWorkspace: Workspace? = null
    private var lastWorkspace = Workspace.VIDEO
    private lateinit var pagerAdapter: MainPagerAdapter
    private var syncingNavigation = false
    private val lastTabs = mutableMapOf<Workspace, String>()
    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            // Refresh navigation only after horizontal swipes settle.
            if (binding.viewPager.scrollState == ViewPager2.SCROLL_STATE_IDLE) {
                pageOrder.getOrNull(position)?.let(::renderNavigation)
            }
        }

        override fun onPageScrollStateChanged(state: Int) {
            if (state == ViewPager2.SCROLL_STATE_IDLE) {
                pageOrder.getOrNull(binding.viewPager.currentItem)?.let(::renderNavigation)
            }
        }
    }

    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
        // StreamClip 专属作品集（与 fdroiddata recipe 的 Donate 字段保持一致）
        private const val AFDIAN_URL = "https://afdian.com/album/5b7505a8f06111f18dd0525400c8052f"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 初始化日志收集器和崩溃处理器
        LogCollector.init(this)
        CrashHandler(this).install()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkPermissions()
        savedInstanceState?.let { state ->
            Workspace.entries.forEach { group ->
                state.getString("lastTab_" + group.name)?.let { lastTabs[group] = it }
            }
            lastWorkspace = Workspace.entries.firstOrNull { it.name == state.getString("lastWorkspace") } ?: Workspace.VIDEO
        }
        setupNavigationListeners()
        setupViewPager(savedInstanceState?.getString("selectedTab"))
        setupVersionDisplay()
        binding.btnHistory.setOnClickListener {
            startActivity(Intent(this, ProcessingHistoryActivity::class.java))
        }
        binding.btnTaskQueue.setOnClickListener {
            val options = ActivityOptions.makeCustomAnimation(this, 0, 0)
            startActivity(Intent(this, BatchTaskActivity::class.java), options.toBundle())
        }
        binding.studioBack.setOnClickListener {
            selectWorkspace(lastWorkspace)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TaskQueueManager.taskFlow.collect { tasks ->
                    val count = tasks.count { it.status == TaskStatus.RUNNING || it.status == TaskStatus.PENDING }
                    binding.studioQueueBadge.isVisible = count > 0
                    binding.studioQueueBadge.text = if (count > 99) "99+" else count.toString()
                    binding.btnTaskQueue.contentDescription = if (count == 0) {
                        getString(R.string.batch_tasks)
                    } else {
                        getString(R.string.studio_queue_active, count)
                    }
                }
            }
        }

        // 检查是否有崩溃日志
        checkCrashLog()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selectedTab", pageOrder.getOrNull(binding.viewPager.currentItem))
        outState.putString("lastWorkspace", lastWorkspace.name)
        lastTabs.forEach { (group, id) -> outState.putString("lastTab_" + group.name, id) }
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        savedInstanceState.getString("selectedTab")?.let(::selectTab)
    }

    override fun onResume() {
        super.onResume()
        val newOrder = TabOrderManager.getOrder(this)
        if (newOrder != currentTabOrder) {
            setupViewPager()
        }
    }

    private fun setupNavigationListeners() {
        binding.viewPager.registerOnPageChangeCallback(pageCallback)
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (!syncingNavigation) (tab.tag as? String)?.let(::selectTab)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (!syncingNavigation) selectWorkspace(workspaceForMenu(item.itemId))
            true
        }
        binding.bottomNavigation.setOnItemReselectedListener { item ->
            if (!syncingNavigation) selectWorkspace(workspaceForMenu(item.itemId))
        }
        binding.btnSettings.setOnClickListener { selectTab("settings") }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (visibleWorkspace == Workspace.SETTINGS) {
                    selectWorkspace(lastWorkspace)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    private fun workspaceForMenu(id: Int): Workspace = when (id) {
        R.id.nav_audio -> Workspace.AUDIO
        R.id.nav_tools -> Workspace.TOOLS
        else -> Workspace.VIDEO
    }

    private fun selectWorkspace(group: Workspace) {
        val tabs = MainNavigation.tabs(pageOrder, group)
        selectTab(lastTabs[group]?.takeIf { it in tabs } ?: tabs.firstOrNull() ?: return)
    }

    private fun selectTab(id: String) {
        val index = pageOrder.indexOf(id)
        if (index < 0) return
        if (binding.viewPager.currentItem != index) {
            currentFocus?.clearFocus()
            binding.viewPager.setCurrentItem(index, false)
        }
        renderNavigation(id)
    }

    private fun setupViewPager(restoredTab: String? = null) {
        val previous = restoredTab ?: pageOrder.getOrNull(binding.viewPager.currentItem)
        currentTabOrder = TabOrderManager.getOrder(this)
        pageOrder = MainNavigation.groupedOrder(currentTabOrder)
        visibleWorkspace = null
        // Keep this small set of tool pages attached for the editing session,
        // rather than destroying media choices and parameter controls on swipe.
        binding.viewPager.offscreenPageLimit = (pageOrder.size - 1).coerceAtLeast(1)
        if (::pagerAdapter.isInitialized) {
            pagerAdapter.updateOrder(pageOrder)
        } else {
            pagerAdapter = MainPagerAdapter(this, pageOrder)
            binding.viewPager.adapter = pagerAdapter
        }
        selectTab(previous?.takeIf { it in pageOrder } ?: pageOrder.first())
    }

    private fun renderNavigation(id: String) {
        val group = MainNavigation.workspace(id)
        val tabs = MainNavigation.tabs(pageOrder, group)
        lastTabs[group] = id
        if (group != Workspace.SETTINGS) lastWorkspace = group
        syncingNavigation = true
        try {
            if (visibleWorkspace != group) {
                visibleWorkspace = group
                binding.tabLayout.removeAllTabs()
                val fixed = tabs.size <= 4 && resources.configuration.screenWidthDp >= 320
                binding.tabLayout.tabMode = if (fixed) TabLayout.MODE_FIXED else TabLayout.MODE_SCROLLABLE
                binding.tabLayout.tabGravity = if (fixed) TabLayout.GRAVITY_FILL else TabLayout.GRAVITY_START
                tabs.forEach { tabId ->
                    val tab = binding.tabLayout.newTab().setText(getShortTabText(tabId))
                        .setContentDescription(getTabText(tabId)).setTag(tabId)
                    binding.tabLayout.addTab(tab, false)
                    tab.view.setOnLongClickListener {
                        startActivity(Intent(this, com.pisces312.streamclip.ui.TabOrderActivity::class.java))
                        true
                    }
                }
            }
            val selected = tabs.indexOf(id)
            if (selected >= 0 && binding.tabLayout.selectedTabPosition != selected) binding.tabLayout.getTabAt(selected)?.select()
            binding.tvTabIndicator.text = "${selected + 1}/${tabs.size}"
            val settings = group == Workspace.SETTINGS
            binding.studioLogo.isVisible = !settings
            binding.studioBack.isVisible = settings
            binding.studioHeaderTitle.text = getString(if (settings) R.string.title_menu else R.string.studio_title)
            binding.btnHistory.isVisible = !settings
            binding.studioQueueContainer.isVisible = !settings
            binding.btnSettings.isVisible = !settings
            binding.tabLayout.isVisible = !settings
            binding.bottomNavigation.isVisible = !settings
            val menuId = when (group) {
                Workspace.VIDEO -> R.id.nav_video
                Workspace.AUDIO -> R.id.nav_audio
                Workspace.TOOLS -> R.id.nav_tools
                Workspace.SETTINGS -> null
            }
            menuId?.let { binding.bottomNavigation.selectedItemId = it }
        } finally {
            syncingNavigation = false
        }
    }

    private fun setupVersionDisplay() {
        binding.tvVersion.text = "v${BuildConfig.VERSION_NAME}"
    }

    private fun getShortTabText(tabId: String): String = when (tabId) {
        "trim" -> getString(R.string.studio_tab_trim)
        "trim2" -> getString(R.string.studio_tab_trim2)
        "merge" -> getString(R.string.studio_tab_merge)
        "compress" -> getString(R.string.studio_tab_compress)
        "extract" -> getString(R.string.studio_tab_extract)
        "audio_compress" -> getString(R.string.studio_tab_audio_compress)
        "audio_editor" -> getString(R.string.studio_tab_audio_editor)
        "metadata" -> getString(R.string.studio_tab_metadata)
        "custom" -> getString(R.string.studio_tab_custom)
        else -> getTabText(tabId)
    }

    private fun getTabText(tabId: String): String = when (tabId) {
        "settings" -> getString(R.string.title_menu)
        "trim" -> getString(R.string.title_trim)
        "trim2" -> getString(R.string.title_trim2)
        "merge" -> getString(R.string.title_merge)
        "extract" -> getString(R.string.title_extract)
        "compress" -> getString(R.string.title_compress)
        "audio_compress" -> getString(R.string.title_audio_compress)
        "audio_editor" -> getString(R.string.title_audio_editor)
        "custom" -> getString(R.string.title_custom)
        "metadata" -> getString(R.string.title_metadata)
        else -> ""
    }

    private fun checkCrashLog() {
        if (LogCollector.hasCrashLog(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.crash_detected)
                .setMessage(R.string.view_crash_log)
                .setPositiveButton(R.string.yes) { _, _ ->
                    startActivity(Intent(this, LogActivity::class.java))
                }
                .setNegativeButton(R.string.no) { _, _ ->
                    LogCollector.clearCrashLog(this)
                }
                .setCancelable(false)
                .show()
        }
    }

    private fun handleMenuItem(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_settings -> {
                selectTab("settings")
                true
            }
            R.id.action_logs -> {
                startActivity(Intent(this, LogActivity::class.java))
                true
            }
            R.id.action_help -> {
                showGuideDialog()
                true
            }
            R.id.action_about -> {
                showAboutDialog()
                true
            }
            R.id.action_tab_order -> {
                val intent = Intent(this, com.pisces312.streamclip.ui.TabOrderActivity::class.java)
                startActivity(intent)
                true
            }
            else -> false
        }
    }


    internal fun showGuideDialog() {
        val message = buildString {
            appendLine(getString(R.string.guide_h264_recommend))
            appendLine(getString(R.string.guide_h264_archive))
            appendLine(getString(R.string.guide_h264_balanced))
            appendLine(getString(R.string.guide_h264_quick))
            appendLine()
            appendLine(getString(R.string.guide_hevc_recommend))
            appendLine(getString(R.string.guide_hevc_high))
            appendLine(getString(R.string.guide_hevc_size))
            appendLine(getString(R.string.guide_hevc_space))
            appendLine()
            appendLine(getString(R.string.guide_hw_recommend))
            appendLine(getString(R.string.guide_hw_1080p))
            appendLine(getString(R.string.guide_hw_720p))
            appendLine(getString(R.string.guide_hw_speed))
            appendLine()
            appendLine(getString(R.string.guide_general_title))
            appendLine(getString(R.string.guide_general_compat))
            appendLine(getString(R.string.guide_general_size))
            appendLine(getString(R.string.guide_general_speed))
            appendLine()
            appendLine(getString(R.string.guide_merge_tip_title))
            appendLine(getString(R.string.guide_merge_tip))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.guide_title)
            .setMessage(message)
            .setPositiveButton(R.string.guide_ok, null)
            .show()
    }

    internal fun showDonateDialog() {
        val scrollView = android.widget.ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        val donateTitle = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = getString(R.string.donate_desc)
            textSize = 16f
            setPadding(0, 0, 0, 16)
        }
        layout.addView(donateTitle)

        // === 爱发电（优先展示，与 F-Droid 的 Donate 链接一致）===
        val afdianTitle = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = getString(R.string.donate_afdian_title)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, 4)
        }
        layout.addView(afdianTitle)

        val afdianDesc = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = getString(R.string.donate_afdian_desc)
            textSize = 13f
            setPadding(0, 0, 0, 4)
        }
        layout.addView(afdianDesc)

        val afdianLink = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = AFDIAN_URL
            textSize = 14f
            setTextIsSelectable(true)
            setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
            paint.isUnderlineText = true
            setPadding(0, 0, 0, 24)
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AFDIAN_URL)))
            }
        }
        layout.addView(afdianLink)

        // QR Code images from assets
        val qrContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 16)
        }

        fun loadQrImage(assetName: String): android.widget.ImageView {
            return android.widget.ImageView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(400, 400).apply {
                    marginEnd = 16
                }
                try {
                    assets.open(assetName).use { stream ->
                        setImageBitmap(android.graphics.BitmapFactory.decodeStream(stream))
                    }
                } catch (_: Exception) {
                    // ignore
                }
                setOnClickListener {
                    AlertDialog.Builder(context)
                        .setView(android.widget.ImageView(context).apply {
                            try {
                                assets.open(assetName).use { stream ->
                                    setImageBitmap(android.graphics.BitmapFactory.decodeStream(stream))
                                }
                            } catch (_: Exception) {}
                        })
                        .setPositiveButton(R.string.about_close, null)
                        .show()
                }
            }
        }

        qrContainer.addView(loadQrImage("donate-alipay.png"))
        qrContainer.addView(loadQrImage("donate-wechat.png"))
        layout.addView(qrContainer)

        val qrHint = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = getString(R.string.donate_qrcode_desc)
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(0, 16, 0, 0)
        }
        layout.addView(qrHint)

        scrollView.addView(layout)

        AlertDialog.Builder(this)
            .setView(scrollView)
            .setPositiveButton(R.string.about_close, null)
            .show()
    }

    internal fun showAboutDialog() {
        val versionName = BuildConfig.VERSION_NAME
        val changelog = try {
            assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
        val historyText = if (changelog != null) {
            parseChangelogHistory(changelog)
        } else {
            "v1.3.0 - 初始版本\nv1.3.1 - 修复GPS元数据，添加自定义命令\nv1.3.2 - 添加音频压缩，标签排序\nv1.4.0 - 添加二进制FFmpeg支持"
        }

        val scrollView = android.widget.ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        // === 1. GitHub 链接 ===
        val githubLink = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = "GitHub: https://github.com/pisces312/StreamClip"
            setTextIsSelectable(true)
            setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
            paint.isUnderlineText = true
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/pisces312/StreamClip")))
            }
        }
        layout.addView(githubLink)

        // === 2. 版本信息 ===
        val versionView = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = buildString {
                appendLine()
                appendLine(getString(R.string.app_name_with_version, versionName))
            }
            setTextIsSelectable(true)
        }
        layout.addView(versionView)

        // === 2.5 开源合规说明 ===
        val licenseSummaryView = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = getString(R.string.about_license_summary)
            setTextIsSelectable(true)
            textSize = 12f
        }
        layout.addView(licenseSummaryView)

        // === 3. 更新日志 ===
        val historyView = androidx.appcompat.widget.AppCompatTextView(this).apply {
            text = buildString {
                appendLine()
                appendLine(historyText)
            }
            setTextIsSelectable(true)
        }
        layout.addView(historyView)

        scrollView.addView(layout)

        AlertDialog.Builder(this)
            .setTitle(R.string.title_about)
            .setView(scrollView)
            .setPositiveButton(R.string.about_close, null)
            .setNeutralButton(R.string.about_licenses) { _, _ ->
                showLicensesDialog()
            }
            .show()
    }

    private fun parseChangelogHistory(changelog: String): String {
        val lines = changelog.lines()
        val result = mutableListOf<String>()
        var inVersionSection = false
        var currentVersion = ""
        var currentSummary = mutableListOf<String>()

        for (line in lines) {
            val trimmed = line.trim()
            when {
                // Match version header like "## [2.1.0] - 2026-05-13" or "## [Unreleased]"
                trimmed.startsWith("## [") -> {
                    // Save previous version if exists
                    if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
                        result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
                    }
                    // Parse new version
                    val versionMatch = Regex("""## \[(.+?)\]""").find(trimmed)
                    currentVersion = versionMatch?.groupValues?.get(1) ?: ""
                    currentSummary = mutableListOf()
                    inVersionSection = currentVersion != "Unreleased"
                }
                // Match category headers like "### 新增", "### 修复", etc.
                trimmed.startsWith("### ") && inVersionSection -> {
                    // Category header, skip
                }
                // Match list items under a version
                trimmed.startsWith("- ") && inVersionSection && currentVersion.isNotEmpty() -> {
                    val item = trimmed.removePrefix("- ").trim()
                    // Extract bold text as summary, or first sentence
                    val boldMatch = Regex("""\*\*(.+?)\*\*""").find(item)
                    val summary = if (boldMatch != null) {
                        boldMatch.groupValues[1]
                    } else {
                        item.take(40) + if (item.length > 40) "…" else ""
                    }
                    if (summary.isNotEmpty() && !currentSummary.contains(summary)) {
                        currentSummary.add(summary)
                    }
                }
                trimmed.isEmpty() -> {
                    // Empty line, continue
                }
                else -> {
                    // Other content, ignore
                }
            }
        }
        // Save last version
        if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
            result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
        }
        return result.joinToString("\n")
    }

    private fun showLicensesDialog() {
        val components = OssComponents.all()
        val labels = components.map { it.label }.toTypedArray()
        // gpl flavor 末位追加纯链接项：GPL 合规声明（apache flavor 无此入口）
        val complianceUrl = EditionImpl.complianceDocUrl
        val items = if (complianceUrl != null) labels + getString(R.string.gpl_compliance) else labels

        AlertDialog.Builder(this)
            .setTitle(R.string.about_licenses)
            .setItems(items) { _, which ->
                if (complianceUrl != null && which == components.size) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(complianceUrl)))
                } else {
                    showLicenseDetailDialog(components[which])
                }
            }
            .setPositiveButton(R.string.about_close, null)
            .show()
    }

    private fun showLicenseDetailDialog(component: OssComponent) {
        val text = try {
            resources.openRawResource(component.licenseRes).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            getString(R.string.about_license_not_found)
        }

        val scrollView = android.widget.ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        val linkColor = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)

        // 构建信息（Maven 坐标 / 提交号 / configure 开关）
        component.coordinate?.let { coordinate ->
            layout.addView(androidx.appcompat.widget.AppCompatTextView(this).apply {
                this.text = coordinate
                setTextIsSelectable(true)
                setPadding(0, 0, 0, 16)
            })
        }

        // 许可证类型
        layout.addView(androidx.appcompat.widget.AppCompatTextView(this).apply {
            this.text = component.license
            setTextIsSelectable(true)
            setPadding(0, 0, 0, 16)
        })

        // 源码地址
        layout.addView(androidx.appcompat.widget.AppCompatTextView(this).apply {
            this.text = component.url
            setTextIsSelectable(true)
            setTextColor(linkColor)
            paint.isUnderlineText = true
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(component.url)))
            }
            setPadding(0, 0, 0, 24)
        })

        // 许可证全文
        if (text.isNotEmpty()) {
            layout.addView(androidx.appcompat.widget.AppCompatTextView(this).apply {
                this.text = text
                setTextIsSelectable(true)
            })
        }

        scrollView.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("${component.name} ${component.version}")
            .setView(scrollView)
            .setPositiveButton(R.string.about_close, null)
            .show()
    }



    private fun checkPermissions() {
        // Android 11+: request MANAGE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.permission_required)
                    .setMessage(R.string.permission_storage_desc)
                    .setPositiveButton(R.string.go_to_settings) { _, _ ->
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName"))
                        startActivity(intent)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .setCancelable(false)
                    .show()
            }
        }

        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO)
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toTypedArray(), PERMISSION_REQUEST_CODE)
        }
    }
}
