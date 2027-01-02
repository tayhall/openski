package com.openski.android

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.NumberFormat
import java.time.format.TextStyle
import java.util.Locale

/** Launcher. Training first: onboarding, today's drill, the piste path and progress. Sensors live under Boots. */
class HomeActivity : Activity() {
    private lateinit var store: ProgressStore
    private lateinit var body: FrameLayout
    private val navLabels = listOf("Today", "Path", "Progress", "Boots")
    private val navItems = mutableListOf<TextView>()
    private var tab = 0
    private var demoProgress = false
    private var practiceAttempts = emptyList<Attempt>()
    private var practiceError: String? = null
    private var lastRun: Pair<HistoryRow, Boolean>? = null
    private var season: SeasonStats? = null
    private var seasonRead = false
    private var practiceLoading = true
    private val practiceIo = java.util.concurrent.Executors.newSingleThreadExecutor()
    // Its own thread: splitting a long ski day must not hold up the practice history.
    private val seasonIo = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var onboardingStep = 0
    private var pickedGoal: Goal? = null
    private var pickedExperience: Experience? = null
    private var sensors: SensorSessionService? = null
    private var bound = false
    private var loadingBoots = false
    private var snapshot: PreparationSnapshot? = null
    private var copyRequested = 0L
    private var notice = ""
    private var hubNotice: TextView? = null
    private val hubHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val bootLines = mutableMapOf<String, TextView>()
    private var connectButton: android.widget.Button? = null
    private var zeroButton: android.widget.Button? = null
    private var skiButton: android.widget.Button? = null
    private var setupButton: android.widget.Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Snow.configureWindow(this)
        store = ProgressStore(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
        demoProgress = savedInstanceState?.getBoolean("demo_progress") ?: false
        onboardingStep = savedInstanceState?.getInt("onboarding") ?: 0
        pickedGoal = savedInstanceState?.getString("goal")?.let { name -> Goal.entries.firstOrNull { it.name == name } }
        pickedExperience = savedInstanceState?.getString("experience")?.let { name -> Experience.entries.firstOrNull { it.name == name } }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Snow.SNOW) }
        body = FrameLayout(this)
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildNav())
        SkiUi.applyInsets(root)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        reload()
        reloadSeason()
    }

    private var hasLoaded = false
    private var renderedTab = -1

    /** Only the first load replaces the tab with "Loading"; later refreshes update in place and keep scroll position. */
    private fun reload() {
        practiceLoading = !hasLoaded
        practiceError = null
        render()
        practiceIo.execute {
            val loaded = runCatching {
                val attempts = store.attempts()
                val latest = LocalSessionStore(this).use { db ->
                    listOf(false, true).mapNotNull { source -> HistoryStore(db).page(HistoryKind.RUNS, source, limit = 1).firstOrNull()?.let { it to source } }.maxByOrNull { it.first.time }
                }
                attempts to latest
            }
            runOnUiThread {
                if (!isDestroyed) {
                    loaded.onSuccess { practiceAttempts = it.first; lastRun = it.second; practiceError = null; hasLoaded = true }
                        .onFailure { practiceError = "Could not load practice history. Your saved history has been kept." }
                    practiceLoading = false
                    render()
                }
            }
        }
    }

    private fun reloadSeason() {
        seasonIo.execute {
            val skiing = runCatching { LocalSessionStore(this).use(SeasonSource::load) }.getOrNull()
            runOnUiThread {
                if (!isDestroyed) { season = skiing; seasonRead = true; if (tab == 2 && store.onboarded) render() }
            }
        }
    }

    override fun onDestroy() { practiceIo.shutdown(); seasonIo.shutdown(); super.onDestroy() }

    /** Back steps toward Today (or the previous onboarding step) before it leaves the app. */
    private fun stepBack(): Boolean = when {
        !store.onboarded && onboardingStep > 0 -> { onboardingStep -= 1; render(); true }
        store.onboarded && tab != 0 -> { tab = 0; render(); true }
        else -> false
    }

    private val backCallback = if (Build.VERSION.SDK_INT >= 33) android.window.OnBackInvokedCallback { stepBack() } else null
    private var backRegistered = false

    private fun syncBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        val wanted = if (store.onboarded) tab != 0 else onboardingStep > 0
        if (wanted == backRegistered) return
        val cb = backCallback ?: return
        if (wanted) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
        backRegistered = wanted
    }

    // Below API 33 there is no back callback, so Back arrives as a key event.
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        (keyCode == android.view.KeyEvent.KEYCODE_BACK && Build.VERSION.SDK_INT < 33 && stepBack()) || super.onKeyDown(keyCode, event)

    private fun practice(demo: Boolean = false) = Progress(practiceAttempts, store.experience.startsOn, demo = demo)

    private fun LinearLayout.sourcePicker() {
        add(t(if (demoProgress) "Demo · simulated attempts" else "My practice · measured boot exercises", Snow.Type.STRONG), bottom = 8)
        add(Snow.button(this@HomeActivity, if (demoProgress) "Show My practice" else "Explore Demo", Snow.ButtonKind.SECONDARY) {
            demoProgress = !demoProgress; render()
        }, bottom = 12)
        add(t("Demo results are separate from measured bests, streaks and unlocks. Earlier demo results are still in Demo.", Snow.Type.CAPTION, Snow.INK_SOFT), bottom = 12)
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putBoolean("demo_progress", demoProgress)
        state.putInt("tab", tab); state.putInt("onboarding", onboardingStep)
        pickedGoal?.let { state.putString("goal", it.name) }
        pickedExperience?.let { state.putString("experience", it.name) }
        super.onSaveInstanceState(state)
    }

    private fun render() {
        val nav = (body.parent as LinearLayout).getChildAt(1)
        nav.visibility = if (store.onboarded) View.VISIBLE else View.GONE
        val keepY = if (renderedTab == tab) (body.getChildAt(0) as? ScrollView)?.scrollY ?: 0 else 0
        body.removeAllViews()
        val content = if (!store.onboarded) onboarding() else if (tab != 3 && (practiceLoading || practiceError != null)) page {
            add(t(if (practiceLoading) "Loading practice…" else practiceError!!, Snow.Type.BODY), bottom = 12)
            if (!practiceLoading) add(Snow.button(this@HomeActivity, "Try again", Snow.ButtonKind.SECONDARY) { reload() })
        } else when (tab) {
            0 -> today(); 1 -> path(); 2 -> progress(); else -> boots()
        }
        body.addView(content)
        renderedTab = tab
        if (keepY > 0 && content is ScrollView) content.post { content.scrollTo(0, keepY) }
        syncBackCallback()
        navItems.forEachIndexed { index, item ->
            val selected = index == tab
            item.setTextColor(if (selected) Snow.PAPER else Snow.INK_SOFT)
            item.setTypeface(resources.getFont(if (selected) R.font.barlow_condensed_bold else R.font.barlow_condensed_semibold))
            item.background = if (selected) Snow.rounded(this, Snow.INK, 20) else null
            item.isSelected = selected
        }
    }

    private fun buildNav() = LinearLayout(this).apply {
        setBackgroundColor(Snow.PAPER)
        setPadding(Snow.dp(this@HomeActivity, 8), Snow.dp(this@HomeActivity, 6), Snow.dp(this@HomeActivity, 8), Snow.dp(this@HomeActivity, 6))
        navLabels.forEachIndexed { index, label ->
            val item = android.widget.Button(this@HomeActivity).apply {
                isAllCaps = false; backgroundTintList = null; stateListAnimator = null
                text = label; textSize = 17f; gravity = Gravity.CENTER; includeFontPadding = false
                minimumWidth = 0; setPadding(0, Snow.dp(this@HomeActivity, 12), 0, Snow.dp(this@HomeActivity, 12))
                minHeight = Snow.dp(this@HomeActivity, 48); isClickable = true; isFocusable = true
                setOnClickListener { tab = index; render() }
            }
            navItems.add(item)
            addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Snow.dp(this@HomeActivity, 3); marginEnd = Snow.dp(this@HomeActivity, 3) })
        }
    }

    private fun page(content: LinearLayout.() -> Unit): ScrollView {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Snow.dp(this@HomeActivity, 20), Snow.dp(this@HomeActivity, 20), Snow.dp(this@HomeActivity, 20), Snow.dp(this@HomeActivity, 28))
            content()
        }
        return ScrollView(this).apply { isFillViewport = true; addView(column) }
    }


    private fun t(text: String, type: Snow.Type = Snow.Type.BODY, tint: Int = Snow.INK) = Snow.text(this, text, type, tint)
    private fun openDrill(drill: Drill) = startActivity(Intent(this, DrillActivity::class.java).putExtra("drill", drill.id))
    private fun openBoots() = startActivity(Intent(this, BootSetupActivity::class.java).reuseIfOpen())
    private fun openRaw(page: Int) = startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, page))
    private fun openBench() = startActivity(Intent(this, BenchActivity::class.java))

    // Onboarding ----------------------------------------------------------------------------------------

    private fun onboarding() = page {
        add(t("OpenSki", Snow.Type.TITLE, Snow.ORANGE_TEXT), bottom = 24)
        when (onboardingStep) {
            0 -> {
                add(t("What do you want to ski better?", Snow.Type.HERO), bottom = 8)
                add(t("Pick one. You can change it later.", Snow.Type.BODY, Snow.INK_SOFT), bottom = 20)
                Goal.entries.forEach { goal ->
                    add(choice(goal.piste, goal.title, goal.blurb, pickedGoal == goal) { pickedGoal = goal; render() }, bottom = 12)
                }
                add(Snow.button(this@HomeActivity, "Continue") {
                    if (pickedGoal != null) { onboardingStep = 1; render() }
                }.apply { isEnabled = pickedGoal != null }, top = 8)
            }
            1 -> {
                add(t("Where are you now?", Snow.Type.HERO), bottom = 8)
                add(t("This sets where your path starts.", Snow.Type.BODY, Snow.INK_SOFT), bottom = 20)
                Experience.entries.forEach { level ->
                    add(choice(level.startsOn, level.title, level.blurb, pickedExperience == level) { pickedExperience = level; render() }, bottom = 12)
                }
                add(Snow.button(this@HomeActivity, "Continue") {
                    if (pickedExperience != null) { onboardingStep = 2; render() }
                }.apply { isEnabled = pickedExperience != null }, top = 8)
                add(Snow.button(this@HomeActivity, "Back", Snow.ButtonKind.QUIET) { onboardingStep = 0; render() }, top = 4)
            }
            else -> {
                add(t("Your boots", Snow.Type.HERO), bottom = 8)
                add(t("Drills score how you roll from boot to boot. Start with demo boots now and pair real sensors when you are ready.", Snow.Type.BODY, Snow.INK_SOFT), bottom = 24)
                add(Snow.button(this@HomeActivity, "Start with demo boots") { finishOnboarding(false) }, bottom = 12)
                add(Snow.button(this@HomeActivity, "Set up boots first", Snow.ButtonKind.SECONDARY) { finishOnboarding(true) })
                add(t("Demo boots are simulated and always labelled. They are for learning the drills, not a measurement of your skiing.", Snow.Type.CAPTION, Snow.INK_SOFT), top = 16)
            }
        }
    }

    private fun finishOnboarding(pair: Boolean) {
        store.goal = pickedGoal ?: Goal.CARVING
        store.experience = pickedExperience ?: Experience.NEW
        tab = 0; render()
        if (pair) startActivity(Intent(this, BootSetupActivity::class.java).reuseIfOpen())
    }

    private fun choice(piste: Piste, title: String, blurb: String, selected: Boolean, onPick: () -> Unit) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true; isFocusable = true
            contentDescription = "$title. $blurb"
            isSelected = selected
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.RadioButton"
                    info.isCheckable = true; info.isChecked = selected
                }
            }
            val inset = Snow.dp(this@HomeActivity, 18)
            setPadding(inset, inset, inset, inset)
            background = Snow.rounded(this@HomeActivity, if (selected) Snow.GLACIER else Snow.PAPER, 24, if (selected) Snow.INK else Snow.EDGE, if (selected) 2 else 1)
            addView(PisteMarker(this@HomeActivity, piste, 30).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
            addView(LinearLayout(this@HomeActivity).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                orientation = LinearLayout.VERTICAL
                addView(t(title, Snow.Type.TITLE))
                addView(t(blurb, Snow.Type.BODY, Snow.INK_SOFT).apply { setPadding(0, Snow.dp(this@HomeActivity, 3), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Snow.dp(this@HomeActivity, 16) })
            setOnClickListener { onPick() }
        }

    // Today ---------------------------------------------------------------------------------------------

    private fun historyButton() = Snow.button(this, "History", Snow.ButtonKind.QUIET) {
        startActivity(Intent(this, HistoryActivity::class.java).putExtra("demo", demoProgress))
    }.apply { minWidth = 0 }

    /** A tappable summary of the latest saved record, so it reads as content rather than a button. */
    private fun recentCard(title: String, whenMs: Long, onOpen: () -> Unit) = Snow.card(this, 16, Snow.PAPER, 20).apply {
        addView(t(title, Snow.Type.STRONG))
        add(t(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(whenMs)),
            Snow.Type.CAPTION, Snow.INK_SOFT), top = 2)
        isClickable = true; isFocusable = true
        contentDescription = "$title, ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(whenMs))}"
        setOnClickListener { onOpen() }
    }

    private fun today() = page {
        val header = LinearLayout(this@HomeActivity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(t("OpenSki", Snow.Type.TITLE, Snow.ORANGE_TEXT), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(historyButton(), LinearLayout.LayoutParams(-2, -2))
        add(header, bottom = 4)
        practiceAttempts.filter { it.status == PracticeStatus.ACTIVE }.maxByOrNull { it.timeMs }?.let { active ->
            add(Snow.button(this@HomeActivity, "Return to active practice · ${if (active.demo) "Demo" else "My practice"}") {
                startActivity(Intent(this@HomeActivity, DrillActivity::class.java).putExtra("drill", active.drillId).putExtra("resume_active", true))
            }, bottom = 12)
        }
        val latestPractice = practiceAttempts.filter { it.status != PracticeStatus.ACTIVE }.maxByOrNull { it.timeMs }
        lastRun?.takeIf { it.first.time > (latestPractice?.timeMs ?: Long.MIN_VALUE) }?.let { (run, demo) ->
            add(recentCard("Last run · ${if (demo) "Demo" else "My practice"} · ${run.detail}", run.time) {
                startActivity(Intent(this@HomeActivity, SessionDetailActivity::class.java).putExtra("session_id", run.id))
            }, bottom = 12)
        }
        latestPractice?.takeIf { it.timeMs >= (lastRun?.first?.time ?: Long.MIN_VALUE) }?.let { recent ->
            add(recentCard("Last practice · ${if (recent.demo) "Demo" else "My practice"} · ${recent.resultLabel}", recent.timeMs) {
                startActivity(Intent(this@HomeActivity, PracticeResultActivity::class.java).putExtra("attempt_id", recent.id))
            }, bottom = 12)
        }
        val progress = practice()
        val goal = store.goal ?: Goal.CARVING
        val now = System.currentTimeMillis()
        val streak = progress.streak(now)
        add(t("${NumberFormat.getInstance().format(progress.vert)} practice points", Snow.Type.TITLE), bottom = 20)
        add(RecoveryCard(this@HomeActivity, pendingOnly = true), bottom = 16)

        // One primary per screen: the ski day until boots are paired (the phone alone can do it), then the run.
        val bootless = pairedBoots().isEmpty()
        fun skiDayCard() {
            val dayStatus = DayTrackingService.status
            val dayCard = Snow.card(this@HomeActivity, 22, radius = 28)
            dayCard.addView(Snow.titleWithChip(this@HomeActivity, "Ski day", Snow.Type.DISPLAY))
            dayCard.add(t(if (dayStatus.tracking) "Tracking today's runs and lifts. Open the day to see them or stop tracking."
                else "Track the whole day from the phone's GPS: runs, lifts and rests, named from a downloaded resort map. Boots optional. Experimental.",
                Snow.Type.BODY, Snow.INK_SOFT), top = 6)
            dayCard.add(Snow.button(this@HomeActivity, if (dayStatus.tracking) "Open today's ski day" else "Open ski day",
                if (bootless) Snow.ButtonKind.PRIMARY else Snow.ButtonKind.SECONDARY) {
                startActivity(Intent(this@HomeActivity, SkiDayActivity::class.java))
            }, top = 16)
            add(dayCard, bottom = 16)
        }
        if (bootless) skiDayCard()
        val runCard = Snow.card(this@HomeActivity, 22, radius = 28)
        runCard.addView(t("Ready to ski?", Snow.Type.DISPLAY))
        runCard.add(t("Check your boots and earbuds, then start a run. Coaching plays through your earbuds with the phone in your pocket.", Snow.Type.BODY, Snow.INK_SOFT), top = 6)
        runCard.add(Snow.button(this@HomeActivity, "Start a run", if (bootless) Snow.ButtonKind.SECONDARY else Snow.ButtonKind.PRIMARY) {
            startActivity(Intent(this@HomeActivity, RunActivity::class.java).reuseIfOpen())
        }, top = 16)
        add(runCard, bottom = 16)
        if (!bootless) skiDayCard()

        val drill = progress.next(goal)
        if (drill != null) {
            val done = progress.stars(drill.id) > 0
            val hero = Snow.card(this@HomeActivity, 22, radius = 28)
            val kicker = LinearLayout(this@HomeActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            kicker.addView(PisteMarker(this@HomeActivity, drill.piste, 22))
            kicker.addView(t(if (done) "Replay to improve" else "Today's drill", Snow.Type.CAPTION, Snow.INK_SOFT),
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = Snow.dp(this@HomeActivity, 8) })
            hero.addView(kicker)
            hero.add(t(drill.title, Snow.Type.HERO), top = 10)
            hero.add(t(drill.summary, Snow.Type.BODY, Snow.INK_SOFT), top = 6)
            hero.add(t("${drill.minutes} min  ·  ${drill.movements} rolls  ·  aim for ${drill.depthDegrees.toInt()}°", Snow.Type.STRONG), top = 14)
            hero.add(Snow.button(this@HomeActivity, "Start drill", Snow.ButtonKind.SECONDARY) { openDrill(drill) }, top = 18)
            add(hero, bottom = 16)
        }

        val streakCard = Snow.card(this@HomeActivity, 18)
        streakCard.addView(t(if (streak == 0) "Start a streak today" else if (streak == 1) "1 day streak" else "$streak day streak", Snow.Type.TITLE))
        streakCard.add(weekStrip(progress, now), top = 12)
        add(streakCard, bottom = 16)

        val target = Programme.drills(goal.piste)
        val passed = target.count { progress.stars(it.id) >= 1 }
        val pathCard = Snow.card(this@HomeActivity, 18)
        val pathRow = LinearLayout(this@HomeActivity).apply { gravity = Gravity.CENTER_VERTICAL }
        pathRow.addView(PisteMarker(this@HomeActivity, goal.piste, 22))
        pathRow.addView(LinearLayout(this@HomeActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(t("Heading for ${goal.piste.title.lowercase()}", Snow.Type.TITLE))
            addView(t("$passed of ${target.size} drills passed", Snow.Type.BODY, Snow.INK_SOFT).apply { setPadding(0, Snow.dp(this@HomeActivity, 2), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Snow.dp(this@HomeActivity, 12) })
        pathCard.addView(pathRow)
        pathCard.add(bar(passed.toFloat() / target.size, Snow.pisteColor(goal.piste)), top = 14)
        pathCard.isClickable = true
        pathCard.isFocusable = true
        pathCard.contentDescription = "Open Path. ${goal.piste.title}, $passed of ${target.size} drills passed"
        pathCard.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
            }
        }
        pathRow.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        pathCard.setOnClickListener { tab = 1; render() }
        add(pathCard, bottom = 16)

        val boots = Snow.card(this@HomeActivity, 18, Snow.SNOW)
        val paired = pairedBoots()
        boots.addView(t(if (paired.isEmpty()) "Practising with demo boots" else "Boots paired", Snow.Type.TITLE))
        boots.add(t(if (paired.isEmpty()) "Pair your real sensors to score your own rolls."
            else "Start a drill and choose \"Start with my boots\".", Snow.Type.BODY, Snow.INK_SOFT), top = 4)
        boots.add(Snow.button(this@HomeActivity, if (paired.isEmpty()) "Set up boots" else "Open your boots", Snow.ButtonKind.SECONDARY) {
            if (paired.isEmpty()) openBoots() else { tab = 3; render() }
        }, top = 12)
        add(boots)
    }

    private fun weekStrip(progress: Progress, now: Long): View {
        val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return LinearLayout(this).apply {
            progress.week(now).forEach { (day, trained) ->
                val isToday = day == today
                val cell = TextView(this@HomeActivity).apply {
                    // A tick as well as the orange fill, so a trained day is not shown by colour alone.
                    text = day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) + if (trained) "\n✓" else ""
                    minHeight = Snow.dp(this@HomeActivity, 48)
                    textSize = 15f; gravity = Gravity.CENTER; includeFontPadding = false
                    typeface = resources.getFont(R.font.barlow_condensed_bold)
                    setTextColor(if (trained) Snow.INK else Snow.INK_SOFT)
                    background = Snow.rounded(this@HomeActivity, if (trained) Snow.ORANGE else Snow.SNOW, 20,
                        if (isToday) Snow.INK else Snow.EDGE, if (isToday) 2 else 1)
                    contentDescription = day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) +
                        if (trained) ", trained" else if (isToday) ", today" else ""
                }
                addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = Snow.dp(this@HomeActivity, 2); marginEnd = Snow.dp(this@HomeActivity, 2)
                })
            }
        }
    }

    private fun bar(fraction: Float, color: Int) = FrameLayout(this).apply {
        val height = Snow.dp(this@HomeActivity, 8)
        background = Snow.rounded(this@HomeActivity, Snow.GLACIER, 4)
        val fill = View(this@HomeActivity).apply { background = Snow.rounded(this@HomeActivity, color, 4) }
        addView(fill, FrameLayout.LayoutParams(0, height))
        layoutParams = LinearLayout.LayoutParams(-1, height)
        post { fill.layoutParams = FrameLayout.LayoutParams((width * fraction.coerceIn(0f, 1f)).toInt(), height) }
    }

    // Path ----------------------------------------------------------------------------------------------

    private fun path() = page {
        val progress = practice(demoProgress)
        sourcePicker()
        add(t("Your path", Snow.Type.HERO), bottom = 4)
        add(t("My practice unlocks with measured completed sets. Demo drills are all open.", Snow.Type.BODY, Snow.INK_SOFT), bottom = 12)
        add(Snow.button(this@HomeActivity, "Technique videos", Snow.ButtonKind.SECONDARY) { TechniqueVideos.open(this@HomeActivity) }, bottom = 20)
        Piste.entries.forEach { piste ->
            val reachable = piste.ordinal >= store.experience.startsOn.ordinal
            val heading = LinearLayout(this@HomeActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            heading.addView(PisteMarker(this@HomeActivity, piste, 28, !reachable))
            heading.addView(LinearLayout(this@HomeActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(t(piste.title, Snow.Type.DISPLAY))
                addView(t(if (reachable) piste.tagline else "Skipped for your level", Snow.Type.BODY, Snow.INK_SOFT))
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = Snow.dp(this@HomeActivity, 12) })
            add(heading, bottom = 10)
            val drills = Programme.drills(piste)
            drills.forEachIndexed { index, drill -> add(drillRow(progress, drill, index == drills.lastIndex), bottom = 0) }
            add(Snow.gap(this@HomeActivity, 20))
        }
    }

    private fun drillRow(progress: Progress, drill: Drill, last: Boolean): View {
        val open = progress.unlocked(drill)
        val stars = progress.stars(drill.id)
        val best = progress.best(drill.id)
        val row = LinearLayout(this).apply {
            isClickable = open; isFocusable = open
            contentDescription = "${drill.title}, ${if (open) "$stars of 3 stars" else "locked"}"
            if (open) setOnClickListener { openDrill(drill) }
        }
        val rail = FrameLayout(this)
        val color = Snow.pisteColor(drill.piste)
        rail.addView(View(this).apply { setBackgroundColor(Snow.GLACIER) },
            FrameLayout.LayoutParams(Snow.dp(this, 4), -1, Gravity.CENTER_HORIZONTAL).apply { if (last) bottomMargin = Snow.dp(this@HomeActivity, 36) })
        rail.addView(View(this).apply {
            background = Snow.rounded(this@HomeActivity, if (stars > 0) color else if (open) Snow.PAPER else Snow.SNOW, 12, if (open) color else Snow.GLACIER_DEEP, 3)
        }, FrameLayout.LayoutParams(Snow.dp(this, 24), Snow.dp(this, 24), Gravity.CENTER_HORIZONTAL).apply { topMargin = Snow.dp(this@HomeActivity, 16) })
        row.addView(rail, LinearLayout.LayoutParams(Snow.dp(this, 36), -1))
        val card = Snow.card(this, 16, if (open) Snow.PAPER else Snow.SNOW, 20)
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(t(drill.title, Snow.Type.TITLE), LinearLayout.LayoutParams(0, -2, 1f))
        if (open) top.addView(StarRow(this, stars, 16))
        card.addView(top)
        card.add(t(when {
            !open -> "Locked. Pass the drill before this one."
            best != null -> "Best ${best.score}  ·  ${drill.movements} rolls at ${drill.paceSeconds} s"
            else -> "${drill.movements} rolls at ${drill.paceSeconds} s  ·  ${drill.depthDegrees.toInt()}°"
        }, Snow.Type.BODY, Snow.INK_SOFT), top = 4)
        row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply { bottomMargin = Snow.dp(this@HomeActivity, 12); marginStart = Snow.dp(this@HomeActivity, 8) })
        return row
    }

    // Progress ------------------------------------------------------------------------------------------

    private fun progress() = page {
        season?.let { SeasonCards.add(this, this@HomeActivity, it) { day ->
            startActivity(Intent(this@HomeActivity, SkiDayActivity::class.java).putExtra(SkiDayActivity.EXTRA_DAY, day))
        } } ?: add(t(if (seasonRead) "Your ski days could not be read." else "Reading your ski days…", Snow.Type.BODY, Snow.INK_SOFT), bottom = 16)
        add(t("Practice", Snow.Type.DISPLAY), bottom = 10)
        addView(historyButton(), LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; bottomMargin = Snow.dp(this@HomeActivity, 4) })
        val progress = practice(demoProgress)
        sourcePicker()
        val now = System.currentTimeMillis()
        val stats = LinearLayout(this@HomeActivity)
        fun stat(value: String, label: String) = Snow.card(this@HomeActivity, 16).apply {
            addView(t(value, Snow.Type.DISPLAY)); addView(t(label, Snow.Type.BODY, Snow.INK_SOFT))
        }
        stats.addView(stat(NumberFormat.getInstance().format(progress.vert), "practice points"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Snow.dp(this@HomeActivity, 6) })
        stats.addView(stat("${progress.streak(now)}", "day streak"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Snow.dp(this@HomeActivity, 6) })
        add(stats, bottom = 12)
        val week = Snow.card(this@HomeActivity, 18)
        week.addView(t("This week", Snow.Type.TITLE))
        week.add(weekStrip(progress, now), top = 12)
        week.add(t("${progress.week(now).count { it.second }} of 3 training days", Snow.Type.BODY, Snow.INK_SOFT), top = 10)
        add(week, bottom = 20)
        add(t(if (demoProgress) "Demo best scores" else "My practice best scores", Snow.Type.DISPLAY), bottom = 10)
        val scores = Snow.card(this@HomeActivity, 18)
        Programme.drills.forEach { drill ->
            val best = progress.best(drill.id)
            val line = LinearLayout(this@HomeActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(PisteMarker(this@HomeActivity, drill.piste, 18))
            line.addView(t(drill.title, Snow.Type.STRONG), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Snow.dp(this@HomeActivity, 10) })
            line.addView(t(best?.score?.toString() ?: "–", Snow.Type.TITLE, if (best == null) Snow.INK_SOFT else Snow.INK))
            scores.add(line, bottom = 14)
        }
        add(scores, bottom = 20)
        val recent = practiceAttempts.filter { it.demo == demoProgress }.sortedByDescending { it.timeMs }.take(5)
        add(t("Your plan", Snow.Type.DISPLAY), bottom = 8)
        add(t("Goal: ${store.goal?.title ?: "not set"}\nStarting piste: ${store.experience.startsOn.title}", Snow.Type.BODY), bottom = 12)
        add(Snow.button(this@HomeActivity, "Change goal", Snow.ButtonKind.SECONDARY) {
            pickedGoal = store.goal; pickedExperience = store.experience; onboardingStep = 0
            store.goal = null; render()
        }, bottom = 20)
        add(t(if (demoProgress) "Recent demos" else "Recent practice", Snow.Type.DISPLAY), bottom = 10)
        if (recent.isEmpty()) add(t("Finish a drill and it will show up here.", Snow.Type.BODY, Snow.INK_SOFT))
        recent.forEach { attempt ->
            val drillTitle = Programme.drill(attempt.drillId)?.title ?: attempt.drillId
            val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(attempt.timeMs))
            add(t("$drillTitle  ·  ${if (attempt.eligible) attempt.score.toString() else attempt.resultLabel}  ·  $date" + if (attempt.demo) "  ·  Demo" else "  ·  My practice", Snow.Type.BODY), bottom = 8)
        }
    }

    // Boots ---------------------------------------------------------------------------------------------

    private fun pairedBoots(): List<String> = getSharedPreferences(SensorSessionService.PREFS, MODE_PRIVATE).let { prefs ->
        listOf("L", "R").filter { prefs.getString("sensor_$it", null) != null }
    }

    private fun boots() = page {
        add(t("Your boots", Snow.Type.HERO), bottom = 12)
        val status = Snow.card(this@HomeActivity, 18)
        SIDES.forEachIndexed { index, (side, name) ->
            status.add(t(name, Snow.Type.TITLE), top = if (index == 0) 0 else 14)
            val line = t("Checking…", Snow.Type.BODY, Snow.INK_SOFT)
            bootLines[side] = line
            status.add(line, top = 2)
        }
        add(status, bottom = 12)
        connectButton = Snow.button(this@HomeActivity, "Connect boots") { connectBoots() }
        add(connectButton!!, bottom = 10)
        zeroButton = Snow.button(this@HomeActivity, "Zero (stand still)", Snow.ButtonKind.SECONDARY) {
            command("Zero") { service, side -> service.zeroSensor(side) }
        }
        add(zeroButton!!, bottom = 10)
        skiButton = Snow.button(this@HomeActivity, "Ski mode (battery)", Snow.ButtonKind.SECONDARY) {
            val blocked = sensors?.productionBlockedReason()
            if (blocked != null) say(blocked) else command("Ski mode") { service, side -> service.setSensorMode(side, true) }
        }
        add(skiButton!!, bottom = 10)
        setupButton = Snow.button(this@HomeActivity, "Setup mode (Wi-Fi)", Snow.ButtonKind.SECONDARY) {
            command("Setup mode") { service, side -> service.setSensorMode(side, false) }
        }
        add(setupButton!!, bottom = 10)
        add(Snow.button(this@HomeActivity, "Copy recordings off boots", Snow.ButtonKind.SECONDARY) { copyRecordings() }, bottom = 10)
        hubNotice = t(notice, Snow.Type.STRONG)
        hubNotice?.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        add(hubNotice!!, bottom = 24)

        add(t("Tools", Snow.Type.DISPLAY), bottom = 10)
        fun tool(label: String, open: () -> Unit) =
            add(Snow.button(this@HomeActivity, label, Snow.ButtonKind.SECONDARY, open), bottom = 10)
        tool("Pair boots and set mounting") { openBoots() }
        tool("App and boot updates") { startActivity(Intent(this@HomeActivity, UpdatesActivity::class.java).reuseIfOpen()) }
        tool("Record raw data and sessions") { openRaw(0) }
        tool("Test lab") { openRaw(2) }
        tool("Bench tools for a loose board") { openBench() }
        tool("Coaching and sounds") { startActivity(Intent(this@HomeActivity, CoachingActivity::class.java).reuseIfOpen()) }
        add(t("Zero tells each boot that how you are standing now is upright, so lean is measured from there. Stand still for a couple of seconds. It is not a mode. Drills use dry-ski boot roll; carving and turn shape on snow are not measured yet.", Snow.Type.CAPTION, Snow.INK_SOFT), top = 10)
        renderHub()
    }

    // Boot controls -------------------------------------------------------------------------------------

    private fun bluetoothAllowed() = checkSelfPermission(if (Build.VERSION.SDK_INT >= 31) android.Manifest.permission.BLUETOOTH_CONNECT
        else android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun say(text: String) { notice = text; hubNotice?.text = text }

    private fun connectBoots() {
        val service = sensors
        if (pairedBoots().isEmpty() || !bluetoothAllowed()) { openBoots(); return }
        if (service == null) { say("Starting up. Tap Connect again."); return }
        runCatching { service.resumeSavedConnections() }
            .onSuccess { say("Connecting. Keep the boots switched on and close.") }
            .onFailure { say("Could not connect. Check Bluetooth is on.") }
    }

    private fun command(name: String, action: (SensorSessionService, String) -> Boolean) {
        val service = sensors
        val sides = service?.connectedSides().orEmpty()
        if (service == null || sides.isEmpty()) { say("Connect a boot first."); return }
        val failed = sides.filterNot { action(service, it) }
        say(if (failed.isEmpty()) "$name sent. The boot status above changes when it confirms."
            else "$name could not be sent. Finish any recording or copy, then try again.")
    }

    private fun copyRecordings() {
        val service = sensors ?: run { say("Starting up. Try again."); return }
        if (service.connectedSides().isEmpty()) { say("Connect a boot first."); return }
        say("Checking the boots for recordings…")
        runCatching { service.recoverFlash() }.onFailure { say("Could not start copying. Check Bluetooth and phone storage.") }
        copyRequested = android.os.SystemClock.elapsedRealtime()
    }

    private fun renderHub() {
        val service = sensors
        val boots = SIDES.map { (side, _) ->
            val known = snapshot?.boots?.firstOrNull { it.side == side }
            val connected = known?.connected == true
            val noSensor = BootsHub.noSensor(side in sensorless, connected, known?.onSnow, service?.isSilent(side) == true)
            if (noSensor) sensorless.add(side) else sensorless.remove(side)
            HubBoot(side, side in pairedBoots(), connected, known?.onSnow, known?.zeroed == true,
                service?.bootInfo(side)?.buildNumber, noSensor)
        }
        boots.forEach { bootLines[it.side]?.text = BootsHub.line(it) }
        val view = BootsHub.controls(boots)
        connectButton?.visibility = if (view.connect == null) View.GONE else View.VISIBLE
        connectButton?.text = view.connect ?: ""
        listOf(zeroButton, skiButton, setupButton).forEach { it?.isEnabled = view.anyConnected }
        mark(zeroButton, view.zeroed, view.zeroedLabel, "Zero (stand still)")
        // Nothing to command until a boot has been paired; Connect then reads "Set up boots".
        listOf(zeroButton, skiButton, setupButton).forEach { it?.visibility = if (pairedBoots().isEmpty()) View.GONE else View.VISIBLE }
        mark(skiButton, view.skiOn, "✓ Ski mode is on", "Ski mode (battery)")
        mark(setupButton, view.setupOn, "✓ Setup mode is on", "Setup mode (Wi-Fi)")
        val report = snapshot?.recovery
        if (copyRequested != 0L && report != null && android.os.SystemClock.elapsedRealtime() - copyRequested > 3000) {
            val waiting = report.items.filter { it.pending }
            say(if (waiting.isEmpty()) "Nothing left to copy off the boots." else waiting.joinToString("\n") { it.label() })
            if (waiting.isEmpty()) copyRequested = 0L
        }
    }

    private fun mark(button: android.widget.Button?, on: Boolean, onText: String, offText: String) {
        button ?: return
        val text = if (on) onText else offText
        if (button.text.toString() == text) return
        button.text = text
        button.isSelected = on
    }

    private val refreshHub = object : Runnable {
        override fun run() {
            val service = sensors
            if (tab == 3 && service != null && !loadingBoots) {
                loadingBoots = true
                service.loadPreparation { result ->
                    loadingBoots = false
                    result.onSuccess { snapshot = it; if (tab == 3 && !isDestroyed) renderHub() }
                }
            }
            hubHandler.postDelayed(this, 1000)
        }
    }

    private val hubConnection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, binder: android.os.IBinder?) {
            sensors = (binder as? SensorSessionService.LocalBinder)?.service
            if (pairedBoots().isNotEmpty() && bluetoothAllowed()) runCatching { sensors?.connectPaired() }
        }
        override fun onServiceDisconnected(name: android.content.ComponentName?) { sensors = null; loadingBoots = false }
    }

    override fun onStart() {
        super.onStart()
        loadingBoots = false
        bound = bindService(Intent(this, SensorSessionService::class.java), hubConnection, BIND_AUTO_CREATE)
        hubHandler.post(refreshHub)
    }

    override fun onStop() {
        hubHandler.removeCallbacks(refreshHub)
        if (bound) { unbindService(hubConnection); bound = false }
        sensors = null
        super.onStop()
    }

    private companion object {
        /** Boots setup mode has shown to send nothing; ski mode cannot tell, so it outlives the screen. */
        private val sensorless = mutableSetOf<String>()
 val SIDES = listOf("L" to "Left boot", "R" to "Right boot") }
}
