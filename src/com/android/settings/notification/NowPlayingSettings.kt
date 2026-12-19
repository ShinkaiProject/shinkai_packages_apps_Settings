/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.notification

import android.app.AlertDialog
import android.app.settings.SettingsEnums
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.android.settings.R
import com.android.settings.core.InstrumentedFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SearchIndexable
class NowPlayingSettings : InstrumentedFragment() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentTab = TAB_IDENTIFY
    private var isIdentifying = false
    private var isSettingUp = false
    private var activeResult: SongHistoryItem? = null
    private var searchQuery = ""
    private var promoDismissed = false
    private var allHistory: List<SongHistoryItem> = emptyList()

    // Root containers
    private lateinit var rootFrame: FrameLayout
    private lateinit var onboardingContainer: LinearLayout
    private lateinit var setupContainer: LinearLayout
    private lateinit var setupSpinner: ScallopedIdentifyButton
    private lateinit var mainContainer: FrameLayout
    private lateinit var identifyContainer: FrameLayout
    private lateinit var identifyIdleLayer: LinearLayout
    private lateinit var identifyResultLayer: FrameLayout
    private lateinit var listContainer: LinearLayout

    // Identify idle/listening views
    private lateinit var identifyButton: ScallopedIdentifyButton
    private lateinit var identifyStatusText: TextView

    // Result views
    private lateinit var resultBgImage: ImageView
    private lateinit var resultContent: LinearLayout
    private lateinit var resultTitleView: TextView
    private lateinit var resultArtistView: TextView
    private lateinit var resultFavButton: ImageView
    private lateinit var resultPlayPill: TextView
    private lateinit var resultCoverImage: ImageView
    private lateinit var resultCoverPlaceholder: ImageView
    private lateinit var resultWaveLeft: AmbientWaveformView
    private lateinit var resultWaveRight: AmbientWaveformView

    // History / Favorites views
    private lateinit var listHeaderTitle: TextView
    private lateinit var searchEditText: EditText
    private lateinit var promoCard: LinearLayout
    private lateinit var promoSubtitle: TextView
    private lateinit var listItemsContainer: LinearLayout

    // Bottom floating pill nav
    private lateinit var bottomNavRow: LinearLayout
    private lateinit var navTabIdentify: ImageView
    private lateinit var navTabHistory: ImageView
    private lateinit var navTabFavorites: ImageView
    private lateinit var quickIdentifyFab: ImageView

    // Saved activity chrome state for clean restoration
    private data class SavedViewState(
        val view: View,
        val padLeft: Int,
        val padTop: Int,
        val padRight: Int,
        val padBottom: Int,
        val bottomMargin: Int,
        val fitsSystemWindows: Boolean,
    )

    private var savedAppBarVisibility: Int? = null
    private var savedActionBarVisibility: Int? = null
    private val savedAncestorStates = mutableListOf<SavedViewState>()
    private var savedStatusBarColor: Int? = null
    private var savedNavBarColor: Int? = null
    private var savedSystemBarAppearance: Int? = null
    private var currentTopInset = 0
    private var currentBottomInset = 0

    // Theme palette
    private var isDarkTheme = false
    private var colorSurface = Color.WHITE
    private var colorSurfaceCard = Color.parseColor("#F1F3F6")
    private var colorSurfacePill = Color.parseColor("#E9ECF1")
    private var colorOnSurface = Color.parseColor("#1B1C1F")
    private var colorOnSurfaceSecondary = Color.parseColor("#5E6168")
    private var colorPrimary = Color.parseColor("#4B5563")
    private var colorPrimaryContainer = Color.parseColor("#DCE3EE")

    private val listeningTimeoutRunnable = Runnable {
        if (isIdentifying) {
            isIdentifying = false
            identifyButton.setIdentifying(false)
            identifyStatusText.setText(R.string.now_playing_no_match)
        }
    }

    private val historyObserver =
        object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                reloadHistoryAndRefresh()
            }
        }

    private val stateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != ACTION_STATE_CHANGED) return
                when (intent.getStringExtra(EXTRA_STATE)) {
                    STATE_LISTENING -> {
                        mainHandler.removeCallbacks(listeningTimeoutRunnable)
                        isIdentifying = true
                        activeResult = null
                        currentTab = TAB_IDENTIFY
                        updateScreenVisibility()
                        identifyButton.setIdentifying(true)
                        identifyStatusText.setText(R.string.now_playing_identifying)
                        mainHandler.postDelayed(listeningTimeoutRunnable, LISTENING_TIMEOUT_MS)
                    }
                    STATE_FOUND -> {
                        mainHandler.removeCallbacks(listeningTimeoutRunnable)
                        isIdentifying = false
                        identifyButton.setIdentifying(false)
                        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                        val rawTitle = intent.getStringExtra(EXTRA_RAW_TITLE).orEmpty().ifBlank { title }
                        val artist = intent.getStringExtra(EXTRA_ARTIST).orEmpty()
                        val album = intent.getStringExtra(EXTRA_ALBUM).orEmpty()
                        val coverArt = intent.getStringExtra(EXTRA_COVER_ART).orEmpty()
                        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
                        val timestamp = intent.getLongExtra(EXTRA_TIMESTAMP, System.currentTimeMillis())
                        if (title.isNotBlank()) {
                            activeResult =
                                SongHistoryItem(
                                    title = title,
                                    rawTitle = rawTitle,
                                    artist = artist,
                                    album = album,
                                    coverArt = coverArt,
                                    url = url,
                                    favorite = false,
                                    timestamp = timestamp,
                                )
                            currentTab = TAB_IDENTIFY
                            bindResultView(activeResult!!)
                            updateScreenVisibility()
                        }
                        reloadHistoryAndRefresh()
                    }
                    STATE_NOT_FOUND -> {
                        mainHandler.removeCallbacks(listeningTimeoutRunnable)
                        isIdentifying = false
                        identifyButton.setIdentifying(false)
                        identifyStatusText.setText(R.string.now_playing_no_match)
                    }
                    STATE_IDLE -> {
                        mainHandler.removeCallbacks(listeningTimeoutRunnable)
                        isIdentifying = false
                        identifyButton.setIdentifying(false)
                        identifyStatusText.setText(R.string.now_playing_tap_prompt)
                    }
                }
            }
        }

    override fun getMetricsCategory(): Int = SettingsEnums.SOUND

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        resolveThemeColors(ctx)

        rootFrame =
            FrameLayout(ctx).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                setBackgroundColor(colorSurface)
            }

        onboardingContainer = buildOnboardingView(ctx)
        setupContainer = buildSetupView(ctx)
        mainContainer = buildMainView(ctx)

        rootFrame.addView(
            onboardingContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        rootFrame.addView(
            setupContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        rootFrame.addView(
            mainContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        rootFrame.setOnApplyWindowInsetsListener { _, insets ->
            val sysBars = insets.getInsets(WindowInsets.Type.systemBars())
            currentTopInset = sysBars.top
            currentBottomInset = sysBars.bottom
            applySystemBarInsets()
            insets
        }

        reloadHistoryAndRefresh()
        updateScreenVisibility()
        return rootFrame
    }

    override fun onStart() {
        super.onStart()
        enterFullScreenChrome()
        val ctx = requireContext()
        ctx.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.NOW_PLAYING_HISTORY),
            false,
            historyObserver,
        )
        val filter = IntentFilter(ACTION_STATE_CHANGED)
        ctx.registerReceiver(stateReceiver, filter, Context.RECEIVER_EXPORTED)
        reloadHistoryAndRefresh()
        updateScreenVisibility()
    }

    override fun onStop() {
        super.onStop()
        restoreActivityChrome()
        mainHandler.removeCallbacks(listeningTimeoutRunnable)
        val ctx = requireContext()
        ctx.contentResolver.unregisterContentObserver(historyObserver)
        try {
            ctx.unregisterReceiver(stateReceiver)
        } catch (_: Exception) {}
    }

    private fun enterFullScreenChrome() {
        val act = activity ?: return
        act.findViewById<View>(R.id.app_bar)?.let { appBar ->
            if (savedAppBarVisibility == null) savedAppBarVisibility = appBar.visibility
            appBar.visibility = View.GONE
        }
        act.findViewById<View>(R.id.action_bar)?.let { actionBar ->
            if (savedActionBarVisibility == null) savedActionBarVisibility = actionBar.visibility
            actionBar.visibility = View.GONE
        }
        clearAncestorInsets()
        rootFrame.post { clearAncestorInsets() }

        val window = act.window ?: return
        if (savedStatusBarColor == null) savedStatusBarColor = window.statusBarColor
        if (savedNavBarColor == null) savedNavBarColor = window.navigationBarColor
        if (savedSystemBarAppearance == null) {
            savedSystemBarAppearance = window.insetsController?.systemBarsAppearance
        }
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        rootFrame.requestApplyInsets()
    }

    private fun clearAncestorInsets() {
        val act = activity ?: return
        val contentRoot = act.findViewById<View>(android.R.id.content)
        var cursor: View? = rootFrame.parent as? View
        while (cursor != null) {
            val v = cursor
            if (savedAncestorStates.none { it.view === v }) {
                val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                savedAncestorStates.add(
                    SavedViewState(
                        view = v,
                        padLeft = v.paddingLeft,
                        padTop = v.paddingTop,
                        padRight = v.paddingRight,
                        padBottom = v.paddingBottom,
                        bottomMargin = lp?.bottomMargin ?: 0,
                        fitsSystemWindows = v.fitsSystemWindows,
                    )
                )
            }
            v.fitsSystemWindows = false
            v.setPadding(0, 0, 0, 0)
            (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.bottomMargin != 0) {
                    lp.bottomMargin = 0
                    v.layoutParams = lp
                }
            }
            v.setOnApplyWindowInsetsListener { _, insets -> insets }
            if (v === contentRoot) break
            cursor = v.parent as? View
        }
    }

    private fun restoreActivityChrome() {
        val act = activity ?: return
        savedAppBarVisibility?.let { vis ->
            act.findViewById<View>(R.id.app_bar)?.visibility = vis
        }
        savedActionBarVisibility?.let { vis ->
            act.findViewById<View>(R.id.action_bar)?.visibility = vis
        }
        for (state in savedAncestorStates) {
            state.view.setOnApplyWindowInsetsListener(null)
            state.view.fitsSystemWindows = state.fitsSystemWindows
            state.view.setPadding(state.padLeft, state.padTop, state.padRight, state.padBottom)
            (state.view.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = state.bottomMargin
                state.view.layoutParams = lp
            }
            state.view.requestApplyInsets()
        }
        savedAncestorStates.clear()
        val window = act.window ?: return
        savedStatusBarColor?.let { window.statusBarColor = it }
        savedNavBarColor?.let { window.navigationBarColor = it }
        savedSystemBarAppearance?.let { appearance ->
            window.insetsController?.setSystemBarsAppearance(
                appearance,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }
    }

    private fun applySystemBarInsets() {
        onboardingContainer.setPadding(
            dp(28),
            currentTopInset + dp(12),
            dp(28),
            currentBottomInset + dp(28),
        )
        identifyIdleLayer.setPadding(0, currentTopInset, 0, 0)
        resultContent.setPadding(
            dp(20),
            currentTopInset + dp(12),
            dp(20),
            currentBottomInset + dp(96),
        )
        listContainer.setPadding(0, currentTopInset, 0, 0)
        (bottomNavRow.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.bottomMargin = currentBottomInset + dp(16)
            bottomNavRow.layoutParams = lp
        }
    }

    private fun updateSystemBarIconContrast(forceDarkBackground: Boolean) {
        val controller = activity?.window?.insetsController ?: return
        val useLightIcons = forceDarkBackground || isDarkTheme
        val mask =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (useLightIcons) 0 else mask, mask)
    }

    private fun resolveThemeColors(ctx: Context) {
        val nightMode = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        isDarkTheme = nightMode == Configuration.UI_MODE_NIGHT_YES

        val tv = TypedValue()
        colorSurface =
            if (ctx.theme.resolveAttribute(android.R.attr.colorBackground, tv, true) && tv.data != 0) {
                tv.data
            } else if (isDarkTheme) {
                Color.parseColor("#131417")
            } else {
                Color.parseColor("#F8F9FB")
            }

        colorOnSurface =
            if (isDarkTheme) Color.parseColor("#ECEEF2") else Color.parseColor("#1A1C1E")
        colorOnSurfaceSecondary =
            if (isDarkTheme) Color.parseColor("#A5AAB3") else Color.parseColor("#5C6068")
        colorSurfaceCard =
            if (isDarkTheme) Color.parseColor("#212328") else Color.parseColor("#EEF0F4")
        colorSurfacePill =
            if (isDarkTheme) Color.parseColor("#282B31") else Color.parseColor("#E6E9EF")

        colorPrimary =
            if (ctx.theme.resolveAttribute(android.R.attr.colorAccent, tv, true) && tv.data != 0) {
                tv.data
            } else if (isDarkTheme) {
                Color.parseColor("#A8C7FA")
            } else {
                Color.parseColor("#3B5998")
            }
        colorPrimaryContainer =
            Color.argb(
                if (isDarkTheme) 70 else 45,
                Color.red(colorPrimary),
                Color.green(colorPrimary),
                Color.blue(colorPrimary),
            )
    }

    private fun dp(value: Int): Int =
        Math.round(value * requireContext().resources.displayMetrics.density)

    private fun isFeatureEnabled(): Boolean =
        Settings.Secure.getInt(
            requireContext().contentResolver,
            Settings.Secure.NOW_PLAYING_ENABLED,
            0,
        ) == 1

    private fun hasSeenOnboarding(): Boolean =
        requireContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_SEEN, false)

    private fun markOnboardingSeen() {
        requireContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_SEEN, true)
            .apply()
    }

    private fun buildSetupView(ctx: Context): LinearLayout {
        val root =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                visibility = View.GONE
            }
        setupSpinner =
            ScallopedIdentifyButton(ctx).apply {
                isClickable = false
                showIcon = false
                val primaryTone =
                    if (isDarkTheme) Color.parseColor("#8A919E") else Color.parseColor("#757980")
                val secondaryTone =
                    if (isDarkTheme) Color.parseColor("#6D7380") else Color.parseColor("#9A9FA8")
                setColors(primaryTone, secondaryTone)
            }
        root.addView(
            setupSpinner,
            LinearLayout.LayoutParams(dp(56), dp(56)).apply { bottomMargin = dp(18) },
        )
        val label =
            TextView(ctx).apply {
                setText(R.string.now_playing_setting_up)
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
            }
        root.addView(label)
        return root
    }

    private fun buildOnboardingView(ctx: Context): LinearLayout {
        val root =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(28), dp(12), dp(28), dp(28))
            }

        val topRow = FrameLayout(ctx)
        val backBtn = createBackButton(ctx, colorOnSurface, colorSurfaceCard) {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        topRow.addView(backBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START))
        root.addView(
            topRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val spacerTop = View(ctx)
        root.addView(spacerTop, LinearLayout.LayoutParams(0, 0, 1f))

        // Hero illustration: magnifying glass with music note (matching video 00:01)
        val heroBadge =
            FrameLayout(ctx).apply {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(colorSurfaceCard)
                    }
            }
        val heroIcon =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_onboarding_hero)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        heroBadge.addView(heroIcon, FrameLayout.LayoutParams(dp(116), dp(116), Gravity.CENTER))
        root.addView(
            heroBadge,
            LinearLayout.LayoutParams(dp(156), dp(156)).apply { bottomMargin = dp(28) },
        )

        val title =
            TextView(ctx).apply {
                setText(R.string.now_playing_onboarding_title)
                setTextColor(colorOnSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
            }
        root.addView(
            title,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(12) },
        )

        val subtitle =
            TextView(ctx).apply {
                setText(R.string.now_playing_onboarding_subtitle)
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
                setLineSpacing(dp(2).toFloat(), 1f)
            }
        root.addView(
            subtitle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val spacerMid = View(ctx)
        root.addView(spacerMid, LinearLayout.LayoutParams(0, 0, 1.4f))

        val infoIcon =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_info)
                setColorFilter(colorOnSurfaceSecondary)
            }
        root.addView(
            infoIcon,
            LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                gravity = Gravity.START
                bottomMargin = dp(8)
            },
        )

        val info =
            TextView(ctx).apply {
                setText(R.string.now_playing_onboarding_info)
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.START
                setLineSpacing(dp(2).toFloat(), 1f)
            }
        root.addView(
            info,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(20) },
        )

        val turnOnButton =
            TextView(ctx).apply {
                setText(R.string.now_playing_onboarding_button)
                setTextColor(if (isDarkTheme) Color.parseColor("#111318") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(28).toFloat()
                        setColor(colorPrimary)
                    }
                setPadding(dp(24), dp(16), dp(24), dp(16))
                setOnClickListener {
                    Settings.Secure.putInt(
                        ctx.contentResolver,
                        Settings.Secure.NOW_PLAYING_ENABLED,
                        1,
                    )
                    markOnboardingSeen()
                    isSettingUp = true
                    updateScreenVisibility()
                    mainHandler.postDelayed(
                        {
                            if (isAdded) {
                                isSettingUp = false
                                updateScreenVisibility()
                            }
                        },
                        SETUP_DURATION_MS,
                    )
                }
            }
        root.addView(
            turnOnButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        return root
    }

    private fun buildMainView(ctx: Context): FrameLayout {
        val frame = FrameLayout(ctx)

        identifyContainer = buildIdentifyContainer(ctx)
        listContainer = buildListContainer(ctx)

        frame.addView(
            identifyContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        frame.addView(
            listContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        bottomNavRow = buildBottomFloatingNav(ctx)
        frame.addView(
            bottomNavRow,
            FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                )
                .apply { bottomMargin = dp(20) },
        )

        return frame
    }

    private fun buildIdentifyContainer(ctx: Context): FrameLayout {
        val container = FrameLayout(ctx)

        // Idle / Identifying layer
        identifyIdleLayer =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }

        val topBar =
            FrameLayout(ctx).apply {
                setPadding(dp(16), dp(12), dp(16), dp(8))
            }
        val backBtn = createBackButton(ctx, colorOnSurface, colorSurfaceCard) {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        topBar.addView(backBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START))
        val gearBtn = createIconButton(ctx, R.drawable.ic_now_playing_settings_gear, colorOnSurface) {
            showSettingsDialog()
        }
        topBar.addView(gearBtn, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END))
        identifyIdleLayer.addView(
            topBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val centerWrap =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
        identifyButton =
            ScallopedIdentifyButton(ctx).apply {
                val primaryTone =
                    if (isDarkTheme) Color.parseColor("#5F6570") else Color.parseColor("#6D7075")
                val secondaryTone =
                    if (isDarkTheme) Color.parseColor("#8A919E") else Color.parseColor("#9A9DA3")
                setColors(primaryTone, secondaryTone)
                setOnClickListener { triggerIdentification() }
            }
        centerWrap.addView(
            identifyButton,
            LinearLayout.LayoutParams(dp(216), dp(216)).apply { bottomMargin = dp(20) },
        )

        identifyStatusText =
            TextView(ctx).apply {
                setText(R.string.now_playing_tap_prompt)
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(dp(24), 0, dp(24), dp(64))
            }
        centerWrap.addView(
            identifyStatusText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        identifyIdleLayer.addView(
            centerWrap,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        // Recognized Result layer (full-bleed blurred album art)
        identifyResultLayer = buildResultLayer(ctx)
        identifyResultLayer.visibility = View.GONE

        container.addView(
            identifyIdleLayer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        container.addView(
            identifyResultLayer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        return container
    }

    private fun buildResultLayer(ctx: Context): FrameLayout {
        val layer = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#1A1717")) }

        resultBgImage =
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setRenderEffect(RenderEffect.createBlurEffect(48f, 48f, Shader.TileMode.CLAMP))
            }
        layer.addView(
            resultBgImage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val scrim =
            View(ctx).apply {
                background =
                    GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(
                            Color.argb(175, 16, 14, 14),
                            Color.argb(120, 16, 14, 14),
                            Color.argb(200, 16, 14, 14),
                        ),
                    )
            }
        layer.addView(
            scrim,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        resultContent =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(96))
            }
        val content = resultContent

        // Top controls: back + gear
        val topBar = FrameLayout(ctx)
        val backBtn =
            createBackButton(ctx, Color.WHITE, Color.argb(65, 255, 255, 255)) {
                activeResult = null
                updateScreenVisibility()
            }
        topBar.addView(backBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START))

        val gearBtn =
            createIconButton(ctx, R.drawable.ic_now_playing_settings_gear, Color.WHITE) {
                showSettingsDialog()
            }
        topBar.addView(gearBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END))
        content.addView(
            topBar,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(20) },
        )

        resultTitleView =
            TextView(ctx).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
            }
        content.addView(
            resultTitleView,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(6) },
        )

        resultArtistView =
            TextView(ctx).apply {
                setTextColor(Color.argb(215, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        content.addView(
            resultArtistView,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(14) },
        )

        // Action row: Favorite heart + Play in Music App pill
        val actionRow =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        resultFavButton =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_favorite_border)
                setColorFilter(Color.WHITE)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener {
                    val item = activeResult ?: return@setOnClickListener
                    val nowFav = NowPlayingMusicAppHelper.toggleFavorite(ctx, item)
                    activeResult = item.copy(favorite = nowFav)
                    updateResultFavIcon(nowFav)
                }
            }
        actionRow.addView(
            resultFavButton,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(10) },
        )

        resultPlayPill =
            TextView(ctx).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(20).toFloat()
                        setColor(Color.argb(85, 255, 255, 255))
                    }
                setOnClickListener {
                    val item = activeResult ?: return@setOnClickListener
                    NowPlayingMusicAppHelper.openSong(ctx, item)
                }
                setOnLongClickListener {
                    val item = activeResult ?: return@setOnLongClickListener true
                    NowPlayingMusicAppHelper.showPlayWithDialog(ctx, item)
                    true
                }
            }
        actionRow.addView(
            resultPlayPill,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        content.addView(
            actionRow,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(24) },
        )

        // Centered Album Art flanked by Waveform bars
        val artRow =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
        resultWaveLeft = AmbientWaveformView(ctx)
        resultWaveRight = AmbientWaveformView(ctx)

        val coverCard =
            FrameLayout(ctx).apply {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(24).toFloat()
                        setColor(Color.argb(75, 255, 255, 255))
                    }
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, dp(24).toFloat())
                        }
                    }
                clipToOutline = true
                elevation = dp(8).toFloat()
                setOnClickListener {
                    val item = activeResult ?: return@setOnClickListener
                    NowPlayingMusicAppHelper.openSong(ctx, item)
                }
            }
        resultCoverImage =
            ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        resultCoverPlaceholder =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_note)
                setColorFilter(Color.WHITE)
            }
        coverCard.addView(
            resultCoverImage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        coverCard.addView(
            resultCoverPlaceholder,
            FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER),
        )

        artRow.addView(
            resultWaveLeft,
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) },
        )
        artRow.addView(coverCard, LinearLayout.LayoutParams(dp(210), dp(210)))
        artRow.addView(
            resultWaveRight,
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(8) },
        )

        content.addView(
            artRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        layer.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        return layer
    }

    private fun buildListContainer(ctx: Context): LinearLayout {
        val root =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
            }

        // Header: back + "History" / "Favorites" + gear
        val header =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(12), dp(16), dp(8))
            }
        val backBtn = createBackButton(ctx, colorOnSurface, colorSurfaceCard) {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        header.addView(
            backBtn,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) },
        )

        listHeaderTitle =
            TextView(ctx).apply {
                setText(R.string.now_playing_history_title)
                setTextColor(colorOnSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(4), 0, dp(8), 0)
            }
        header.addView(
            listHeaderTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        val gearBtn =
            createIconButton(ctx, R.drawable.ic_now_playing_settings_gear, colorOnSurface) {
                showSettingsDialog()
            }
        header.addView(gearBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        // Search pill
        searchEditText =
            EditText(ctx).apply {
                setHint(R.string.now_playing_search_history_hint)
                setHintTextColor(colorOnSurfaceSecondary)
                setTextColor(colorOnSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                isSingleLine = true
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(24).toFloat()
                        setColor(colorSurfaceCard)
                    }
                setPadding(dp(20), dp(12), dp(20), dp(12))
                addTextChangedListener(
                    object : TextWatcher {
                        override fun beforeTextChanged(
                            s: CharSequence?,
                            start: Int,
                            count: Int,
                            after: Int,
                        ) {}

                        override fun onTextChanged(
                            s: CharSequence?,
                            start: Int,
                            before: Int,
                            count: Int,
                        ) {
                            searchQuery = s?.toString()?.trim().orEmpty()
                            renderHistoryList()
                        }

                        override fun afterTextChanged(s: Editable?) {}
                    }
                )
            }
        root.addView(
            searchEditText,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply {
                    marginStart = dp(16)
                    marginEnd = dp(16)
                    topMargin = dp(4)
                    bottomMargin = dp(12)
                },
        )

        val scroll = ScrollView(ctx)
        val scrollInner =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, dp(16), dp(104))
            }

        // Connect a music service promo card (like 00:24-00:26 in video)
        promoCard = buildConnectServiceCard(ctx)
        scrollInner.addView(
            promoCard,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(16) },
        )

        listItemsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scrollInner.addView(
            listItemsContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        scroll.addView(
            scrollInner,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun buildConnectServiceCard(ctx: Context): LinearLayout {
        val card =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(24).toFloat()
                        setColor(colorSurfaceCard)
                    }
                setPadding(dp(18), dp(16), dp(16), dp(16))
                setOnClickListener {
                    NowPlayingMusicAppHelper.showChooseDefaultServiceDialog(ctx) {
                        updatePromoCardText()
                        activeResult?.let { updatePlayPillLabel() }
                    }
                }
            }

        val topRow =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val badge =
            FrameLayout(ctx).apply {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(colorPrimary)
                    }
            }
        val icon =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_note)
                setColorFilter(Color.WHITE)
            }
        badge.addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        topRow.addView(badge, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) })

        val title =
            TextView(ctx).apply {
                setText(R.string.now_playing_connect_service_title)
                setTextColor(colorOnSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
        topRow.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn =
            TextView(ctx).apply {
                text = "\u2715"
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(dp(8), dp(4), dp(4), dp(4))
                setOnClickListener {
                    promoDismissed = true
                    promoCard.visibility = View.GONE
                }
            }
        topRow.addView(closeBtn)
        card.addView(
            topRow,
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(8) },
        )

        promoSubtitle =
            TextView(ctx).apply {
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            }
        card.addView(promoSubtitle)
        updatePromoCardText()
        return card
    }

    private fun updatePromoCardText() {
        val ctx = context ?: return
        val preferred = NowPlayingMusicAppHelper.getPreferredService(ctx)
        if (preferred.isEmpty()) {
            promoSubtitle.setText(R.string.now_playing_connect_service_summary)
        } else {
            val name = NowPlayingMusicAppHelper.getServiceDisplayName(ctx, preferred)
            promoSubtitle.text = ctx.getString(R.string.now_playing_connected_service_summary, name)
        }
    }

    private fun buildBottomFloatingNav(ctx: Context): LinearLayout {
        val row =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

        val pill =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(28).toFloat()
                        setColor(colorSurfacePill)
                    }
                elevation = dp(6).toFloat()
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }

        navTabIdentify = createNavTabIcon(ctx, R.drawable.ic_now_playing_identify_tab) {
            currentTab = TAB_IDENTIFY
            updateScreenVisibility()
        }
        navTabHistory = createNavTabIcon(ctx, R.drawable.ic_now_playing_history_tab) {
            currentTab = TAB_HISTORY
            updateScreenVisibility()
        }
        navTabFavorites = createNavTabIcon(ctx, R.drawable.ic_now_playing_favorite_border) {
            currentTab = TAB_FAVORITES
            updateScreenVisibility()
        }

        pill.addView(navTabIdentify, LinearLayout.LayoutParams(dp(48), dp(44)))
        pill.addView(
            navTabHistory,
            LinearLayout.LayoutParams(dp(48), dp(44)).apply { marginStart = dp(6) },
        )
        pill.addView(
            navTabFavorites,
            LinearLayout.LayoutParams(dp(48), dp(44)).apply { marginStart = dp(6) },
        )
        row.addView(pill)

        quickIdentifyFab =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_note)
                setColorFilter(colorOnSurface)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(colorSurfacePill)
                    }
                elevation = dp(6).toFloat()
                setOnClickListener {
                    currentTab = TAB_IDENTIFY
                    activeResult = null
                    updateScreenVisibility()
                    triggerIdentification()
                }
            }
        row.addView(
            quickIdentifyFab,
            LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginStart = dp(12) },
        )

        return row
    }

    private fun createNavTabIcon(ctx: Context, iconRes: Int, onClick: () -> Unit): ImageView =
        ImageView(ctx).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }

    private fun createBackButton(
        ctx: Context,
        tint: Int,
        bgColor: Int,
        onClick: () -> Unit,
    ): ImageView =
        ImageView(ctx).apply {
            setImageResource(R.drawable.ic_now_playing_arrow_back)
            setColorFilter(tint)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(9), dp(9), dp(9), dp(9))
            if (bgColor != Color.TRANSPARENT) {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(bgColor)
                    }
            }
            setOnClickListener { onClick() }
        }

    private fun createIconButton(
        ctx: Context,
        iconRes: Int,
        tint: Int,
        onClick: (View) -> Unit,
    ): ImageView =
        ImageView(ctx).apply {
            setImageResource(iconRes)
            setColorFilter(tint)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { onClick(it) }
        }

    private fun updateScreenVisibility() {
        val showOnboarding = !isSettingUp && (!isFeatureEnabled() || !hasSeenOnboarding())
        onboardingContainer.visibility = if (showOnboarding) View.VISIBLE else View.GONE
        setupContainer.visibility = if (isSettingUp) View.VISIBLE else View.GONE
        setupSpinner.setIdentifying(isSettingUp)
        mainContainer.visibility = if (!showOnboarding && !isSettingUp) View.VISIBLE else View.GONE
        if (showOnboarding || isSettingUp) {
            updateSystemBarIconContrast(forceDarkBackground = false)
            return
        }

        val showResult = currentTab == TAB_IDENTIFY && activeResult != null
        updateSystemBarIconContrast(forceDarkBackground = showResult)
        identifyContainer.visibility = if (currentTab == TAB_IDENTIFY) View.VISIBLE else View.GONE
        identifyIdleLayer.visibility = if (showResult) View.GONE else View.VISIBLE
        identifyResultLayer.visibility = if (showResult) View.VISIBLE else View.GONE
        listContainer.visibility = if (currentTab != TAB_IDENTIFY) View.VISIBLE else View.GONE

        if (currentTab == TAB_HISTORY) {
            listHeaderTitle.setText(R.string.now_playing_history_title)
            promoCard.visibility = if (promoDismissed) View.GONE else View.VISIBLE
            updatePromoCardText()
            renderHistoryList()
        } else if (currentTab == TAB_FAVORITES) {
            listHeaderTitle.setText(R.string.now_playing_favorites_title)
            promoCard.visibility = View.GONE
            renderHistoryList()
        }

        quickIdentifyFab.visibility =
            if (currentTab != TAB_IDENTIFY || showResult) View.VISIBLE else View.GONE

        updateNavHighlight()
    }

    private fun updateNavHighlight() {
        fun styleTab(view: ImageView, selected: Boolean) {
            if (selected) {
                view.background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(colorPrimary)
                    }
                view.setColorFilter(if (isDarkTheme) Color.parseColor("#111318") else Color.WHITE)
            } else {
                view.background = null
                view.setColorFilter(colorOnSurfaceSecondary)
            }
        }
        styleTab(navTabIdentify, currentTab == TAB_IDENTIFY)
        styleTab(navTabHistory, currentTab == TAB_HISTORY)
        styleTab(navTabFavorites, currentTab == TAB_FAVORITES)
    }

    private fun triggerIdentification() {
        val ctx = context ?: return
        isIdentifying = true
        identifyButton.setIdentifying(true)
        identifyStatusText.setText(R.string.now_playing_identifying)
        mainHandler.removeCallbacks(listeningTimeoutRunnable)
        mainHandler.postDelayed(listeningTimeoutRunnable, LISTENING_TIMEOUT_MS)

        val intent = Intent(ACTION_RECOGNIZE).setPackage(SYSTEMUI_PACKAGE)
        ctx.sendBroadcast(intent)
    }

    private fun bindResultView(item: SongHistoryItem) {
        resultTitleView.text = item.title
        resultArtistView.text = item.artist
        updateResultFavIcon(item.favorite)
        updatePlayPillLabel()

        resultCoverImage.setImageDrawable(null)
        resultBgImage.setImageDrawable(null)
        resultCoverPlaceholder.visibility = View.VISIBLE

        if (item.coverArt.isNotBlank()) {
            NowPlayingMusicAppHelper.loadCoverArt(item.coverArt) { bitmap ->
                if (!isAdded || activeResult?.coverArt != item.coverArt) return@loadCoverArt
                if (bitmap != null) {
                    resultCoverImage.setImageBitmap(bitmap)
                    resultBgImage.setImageBitmap(bitmap)
                    resultCoverPlaceholder.visibility = View.GONE
                }
            }
        }
    }

    private fun updateResultFavIcon(favorite: Boolean) {
        resultFavButton.setImageResource(
            if (favorite) R.drawable.ic_now_playing_favorite_filled
            else R.drawable.ic_now_playing_favorite_border
        )
    }

    private fun updatePlayPillLabel() {
        val ctx = context ?: return
        val preferred = NowPlayingMusicAppHelper.getPreferredService(ctx)
        resultPlayPill.text =
            if (preferred.isEmpty()) {
                ctx.getString(R.string.now_playing_play_with)
            } else {
                ctx.getString(
                    R.string.now_playing_play_in,
                    NowPlayingMusicAppHelper.getServiceDisplayName(ctx, preferred),
                )
            }
    }

    private fun reloadHistoryAndRefresh() {
        val ctx = context ?: return
        allHistory = NowPlayingMusicAppHelper.loadHistory(ctx)
        activeResult?.let { current ->
            val updated =
                allHistory.firstOrNull {
                    it.timestamp == current.timestamp && it.title == current.title
                }
            if (updated != null && updated.favorite != current.favorite) {
                activeResult = updated
                updateResultFavIcon(updated.favorite)
            }
        }
        if (currentTab != TAB_IDENTIFY) {
            renderHistoryList()
        }
    }

    private fun renderHistoryList() {
        val ctx = context ?: return
        listItemsContainer.removeAllViews()

        val filtered =
            allHistory.filter { item ->
                val matchesTab = currentTab != TAB_FAVORITES || item.favorite
                val matchesQuery =
                    searchQuery.isEmpty() ||
                        item.title.contains(searchQuery, ignoreCase = true) ||
                        item.artist.contains(searchQuery, ignoreCase = true) ||
                        item.album.contains(searchQuery, ignoreCase = true)
                matchesTab && matchesQuery
            }

        if (filtered.isEmpty()) {
            val emptyView =
                TextView(ctx).apply {
                    setText(
                        if (currentTab == TAB_FAVORITES) R.string.now_playing_favorites_empty
                        else R.string.now_playing_history_empty
                    )
                    setTextColor(colorOnSurfaceSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    gravity = Gravity.CENTER
                    setPadding(dp(24), dp(48), dp(24), dp(48))
                }
            listItemsContainer.addView(
                emptyView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            return
        }

        val timeFormat = DateFormat.getTimeFormat(ctx)
        val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
        var lastSection: String? = null

        for (item in filtered) {
            val section = formatDayGroup(ctx, item.timestamp, dateFormat)
            if (section != lastSection) {
                lastSection = section
                val header =
                    TextView(ctx).apply {
                        text = section
                        setTextColor(colorOnSurfaceSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setPadding(dp(4), dp(12), dp(4), dp(8))
                    }
                listItemsContainer.addView(header)
            }
            listItemsContainer.addView(buildSongRow(ctx, item, timeFormat))
        }
    }

    private fun formatDayGroup(
        ctx: Context,
        timestamp: Long,
        dateFormat: SimpleDateFormat,
    ): String {
        if (timestamp <= 0L) return ctx.getString(R.string.now_playing_today)
        if (DateUtils.isToday(timestamp)) return ctx.getString(R.string.now_playing_today)
        if (DateUtils.isToday(timestamp + DateUtils.DAY_IN_MILLIS)) {
            return ctx.getString(R.string.now_playing_yesterday)
        }
        return dateFormat.format(Date(timestamp))
    }

    private fun buildSongRow(
        ctx: Context,
        item: SongHistoryItem,
        timeFormat: java.text.DateFormat,
    ): LinearLayout {
        val row =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(10), dp(0), dp(10))
                setOnClickListener { NowPlayingMusicAppHelper.openSong(ctx, item) }
            }

        // 48dp rounded album art thumbnail
        val thumbFrame =
            FrameLayout(ctx).apply {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(12).toFloat()
                        setColor(colorSurfaceCard)
                    }
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                        }
                    }
                clipToOutline = true
            }
        val thumbImage = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val thumbFallback =
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_now_playing_note)
                setColorFilter(colorOnSurfaceSecondary)
            }
        thumbFrame.addView(
            thumbImage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        thumbFrame.addView(
            thumbFallback,
            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER),
        )
        if (item.coverArt.isNotBlank()) {
            NowPlayingMusicAppHelper.loadCoverArt(item.coverArt) { bmp: Bitmap? ->
                if (bmp != null) {
                    thumbImage.setImageBitmap(bmp)
                    thumbFallback.visibility = View.GONE
                }
            }
        }
        row.addView(
            thumbFrame,
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(14) },
        )

        // Title + Artist • Time
        val textCol =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val titleView =
            TextView(ctx).apply {
                text = item.title
                setTextColor(colorOnSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        val timeText = if (item.timestamp > 0L) timeFormat.format(Date(item.timestamp)) else ""
        val subtitleStr =
            if (timeText.isNotEmpty() && item.artist.isNotBlank()) {
                "${item.artist} \u2022 $timeText"
            } else {
                item.artist.ifBlank { timeText }
            }
        val subView =
            TextView(ctx).apply {
                text = subtitleStr
                setTextColor(colorOnSurfaceSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        textCol.addView(titleView)
        textCol.addView(subView)
        row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Overflow menu (Play with Spotify/Apple Music/YT Music, Favorite, Share, Remove)
        val moreBtn =
            createIconButton(ctx, R.drawable.ic_now_playing_more_vert, colorOnSurfaceSecondary) {
                showSongPopupMenu(ctx, it, item)
            }
        row.addView(moreBtn, LinearLayout.LayoutParams(dp(40), dp(40)))

        return row
    }

    private fun showSongPopupMenu(ctx: Context, anchor: View, item: SongHistoryItem) {
        val menu = PopupMenu(ctx, anchor)
        val preferred = NowPlayingMusicAppHelper.getPreferredService(ctx)
        if (preferred.isNotEmpty()) {
            val name = NowPlayingMusicAppHelper.getServiceDisplayName(ctx, preferred)
            menu.menu.add(0, MENU_PLAY_DEFAULT, 0, ctx.getString(R.string.now_playing_play_in, name))
        }
        menu.menu.add(0, MENU_PLAY_WITH, 1, R.string.now_playing_play_with)
        menu.menu.add(
            0,
            MENU_FAVORITE,
            2,
            if (item.favorite) R.string.now_playing_remove_favorite
            else R.string.now_playing_add_favorite,
        )
        menu.menu.add(0, MENU_SHARE, 3, R.string.now_playing_share_song)
        menu.menu.add(0, MENU_REMOVE, 4, R.string.now_playing_remove_item)

        menu.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                MENU_PLAY_DEFAULT -> {
                    NowPlayingMusicAppHelper.openSongInService(ctx, item, preferred)
                    true
                }
                MENU_PLAY_WITH -> {
                    NowPlayingMusicAppHelper.showPlayWithDialog(ctx, item)
                    true
                }
                MENU_FAVORITE -> {
                    NowPlayingMusicAppHelper.toggleFavorite(ctx, item)
                    reloadHistoryAndRefresh()
                    true
                }
                MENU_SHARE -> {
                    NowPlayingMusicAppHelper.shareSong(ctx, item)
                    true
                }
                MENU_REMOVE -> {
                    NowPlayingMusicAppHelper.removeHistoryItem(ctx, item)
                    reloadHistoryAndRefresh()
                    true
                }
                else -> false
            }
        }
        menu.show()
    }

    private fun showSettingsDialog() {
        val ctx = context ?: return
        val resolver = ctx.contentResolver

        val container =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(12), dp(24), dp(8))
            }

        fun addToggleRow(titleRes: Int, settingKey: String, defaultVal: Int, onChange: ((Boolean) -> Unit)? = null) {
            val checked = Settings.Secure.getInt(resolver, settingKey, defaultVal) == 1
            val sw =
                Switch(ctx).apply {
                    setText(titleRes)
                    isChecked = checked
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setPadding(0, dp(10), 0, dp(10))
                    setOnCheckedChangeListener { _, isChecked ->
                        Settings.Secure.putInt(resolver, settingKey, if (isChecked) 1 else 0)
                        onChange?.invoke(isChecked)
                    }
                }
            container.addView(
                sw,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        var dialogRef: AlertDialog? = null
        addToggleRow(R.string.now_playing_main_switch_title, Settings.Secure.NOW_PLAYING_ENABLED, 0) {
            enabled ->
            if (!enabled) {
                dialogRef?.dismiss()
            }
            updateScreenVisibility()
        }
        addToggleRow(
            R.string.now_playing_lockscreen_button_title,
            Settings.Secure.NOW_PLAYING_LOCKSCREEN_BUTTON,
            1,
        )
        addToggleRow(
            R.string.now_playing_auto_detect_title,
            Settings.Secure.NOW_PLAYING_AUTO_DETECT,
            0,
        )

        val playerBtn =
            TextView(ctx).apply {
                val currentName =
                    NowPlayingMusicAppHelper.getServiceDisplayName(
                        ctx,
                        NowPlayingMusicAppHelper.getPreferredService(ctx),
                    )
                text =
                    "${ctx.getString(R.string.now_playing_default_player_title)}: $currentName"
                setTextColor(colorPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(0, dp(14), 0, dp(10))
                setOnClickListener {
                    dialogRef?.dismiss()
                    NowPlayingMusicAppHelper.showChooseDefaultServiceDialog(ctx) {
                        updatePromoCardText()
                        if (activeResult != null) updatePlayPillLabel()
                    }
                }
            }
        container.addView(playerBtn)

        val clearBtn =
            TextView(ctx).apply {
                setText(R.string.now_playing_clear_history_title)
                setTextColor(Color.parseColor("#D93025"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    Settings.Secure.putString(resolver, Settings.Secure.NOW_PLAYING_HISTORY, "")
                    activeResult = null
                    reloadHistoryAndRefresh()
                    dialogRef?.dismiss()
                }
            }
        container.addView(clearBtn)

        dialogRef =
            AlertDialog.Builder(ctx)
                .setTitle(R.string.now_playing_settings_sheet_title)
                .setView(container)
                .setPositiveButton(android.R.string.ok, null)
                .show()
    }

    companion object {
        private const val ACTION_RECOGNIZE = "com.android.systemui.nowplaying.ACTION_RECOGNIZE"
        private const val ACTION_STATE_CHANGED =
            "com.android.systemui.nowplaying.ACTION_STATE_CHANGED"
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"

        private const val EXTRA_STATE = "state"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_RAW_TITLE = "raw_title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_ALBUM = "album"
        private const val EXTRA_COVER_ART = "cover_art"
        private const val EXTRA_URL = "url"
        private const val EXTRA_TIMESTAMP = "timestamp"

        private const val STATE_IDLE = "idle"
        private const val STATE_LISTENING = "listening"
        private const val STATE_FOUND = "found"
        private const val STATE_NOT_FOUND = "not_found"

        private const val TAB_IDENTIFY = 0
        private const val TAB_HISTORY = 1
        private const val TAB_FAVORITES = 2

        private const val MENU_PLAY_DEFAULT = 1
        private const val MENU_PLAY_WITH = 2
        private const val MENU_FAVORITE = 3
        private const val MENU_SHARE = 4
        private const val MENU_REMOVE = 5

        private const val PREFS_NAME = "now_playing_prefs"
        private const val KEY_ONBOARDING_SEEN = "onboarding_seen"
        private const val SETUP_DURATION_MS = 1300L
        private const val LISTENING_TIMEOUT_MS = 14_000L

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER = BaseSearchIndexProvider(R.xml.now_playing_settings)
    }
}
