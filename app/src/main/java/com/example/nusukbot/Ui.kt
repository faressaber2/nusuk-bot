package com.example.nusukbot

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * Shared design system for every screen: light/dark palette, type scale,
 * cards, buttons, switches, header and motion. Pure framework views, no libraries.
 */
object Ui {

    class Pal(
        val dark: Boolean,
        val primary: Int, val primaryDark: Int, val primaryMid: Int,
        val primarySoft: Int, val onPrimarySoft: Int,
        val gold: Int, val goldSoft: Int, val onGoldSoft: Int,
        val bg: Int, val card: Int, val soft: Int,
        val ink: Int, val muted: Int, val line: Int,
        val green: Int, val greenSoft: Int,
        val red: Int, val redSoft: Int,
        val amber: Int, val amberSoft: Int,
        val grey: Int
    )

    /** Theme choice: 0 = follow system (default), 1 = light, 2 = dark. */
    fun theme(c: Context): Int = try { c.applicationContext.getSharedPreferences("bot", Context.MODE_PRIVATE).getInt("theme", 0) } catch (_: Throwable) { 0 }
    fun setTheme(c: Context, t: Int) { try { c.applicationContext.getSharedPreferences("bot", Context.MODE_PRIVATE).edit().putInt("theme", t).apply() } catch (_: Throwable) {} }

    fun isDark(c: Context): Boolean = when (theme(c)) {
        1 -> false
        2 -> true
        else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun pal(c: Context): Pal = if (isDark(c)) Pal(
        dark = true,
        primary = 0xFF35B07F.toInt(), primaryDark = 0xFF0A2C21.toInt(), primaryMid = 0xFF146649.toInt(),
        primarySoft = 0xFF16342A.toInt(), onPrimarySoft = 0xFFA8E5C9.toInt(),
        gold = 0xFFE3B754.toInt(), goldSoft = 0xFF2B2513.toInt(), onGoldSoft = 0xFFEBCD8A.toInt(),
        bg = 0xFF0A0F0D.toInt(), card = 0xFF131B17.toInt(), soft = 0xFF1B2621.toInt(),
        ink = 0xFFEAF3EE.toInt(), muted = 0xFF94A79E.toInt(), line = 0xFF24312B.toInt(),
        green = 0xFF41C18A.toInt(), greenSoft = 0xFF143226.toInt(),
        red = 0xFFE57373.toInt(), redSoft = 0xFF3A1E1E.toInt(),
        amber = 0xFFE3B341.toInt(), amberSoft = 0xFF2E2716.toInt(),
        grey = 0xFF5E6E67.toInt()
    ) else Pal(
        dark = false,
        primary = 0xFF0C6B49.toInt(), primaryDark = 0xFF06422D.toInt(), primaryMid = 0xFF128A5E.toInt(),
        primarySoft = 0xFFE1F2E9.toInt(), onPrimarySoft = 0xFF0A4A33.toInt(),
        gold = 0xFFB9890F.toInt(), goldSoft = 0xFFFAF2DA.toInt(), onGoldSoft = 0xFF6D5511.toInt(),
        bg = 0xFFF3F6F4.toInt(), card = 0xFFFFFFFF.toInt(), soft = 0xFFEBF1EE.toInt(),
        ink = 0xFF101E19.toInt(), muted = 0xFF5C7168.toInt(), line = 0xFFDEE7E2.toInt(),
        green = 0xFF15985F.toInt(), greenSoft = 0xFFE2F4EA.toInt(),
        red = 0xFFD64545.toInt(), redSoft = 0xFFFBEAEA.toInt(),
        amber = 0xFFDF9A10.toInt(), amberSoft = 0xFFFCF3DE.toInt(),
        grey = 0xFF9AA7A2.toInt()
    )

    // ---------------------------------------------------------------- basics

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    fun bg(c: Context, color: Int, radiusDp: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(c, radiusDp).toFloat()
        if (stroke != 0) g.setStroke(dp(c, 1), stroke)
        return g
    }

    fun primaryGrad(c: Context, pal: Pal, radiusDp: Int = 20): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pal.primaryMid, pal.primaryDark))
        g.cornerRadius = dp(c, radiusDp).toFloat()
        return g
    }

    /** Gold accent bar used under header titles. */
    fun accentBar(c: Context, pal: Pal): View {
        val v = View(c)
        v.background = bg(c, pal.gold, 999)
        val p = lp(dp(c, 44), dp(c, 4))
        p.setMargins(0, dp(c, 10), 0, 0)
        v.layoutParams = p
        return v
    }

    /** App mark: rounded gradient tile with the crescent icon. */
    fun logoTile(c: Context, pal: Pal, sizeDp: Int = 48): FrameLayout {
        val f = FrameLayout(c)
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x33FFFFFF, 0x11FFFFFF))
        g.cornerRadius = dp(c, 16).toFloat()
        g.setStroke(dp(c, 1), 0x40FFFFFF)
        f.background = g
        val iv = android.widget.ImageView(c)
        iv.setImageResource(R.drawable.ic_moon)
        iv.setColorFilter(0xFFFFFFFF.toInt())
        val ip = FrameLayout.LayoutParams(dp(c, sizeDp / 2), dp(c, sizeDp / 2), Gravity.CENTER)
        f.addView(iv, ip)
        f.layoutParams = lp(dp(c, sizeDp), dp(c, sizeDp))
        return f
    }

    /** Tonal circle with a tinted icon, used for quick actions. */
    fun tonalIcon(c: Context, pal: Pal, res: Int, sizeDp: Int = 44): FrameLayout {
        val f = FrameLayout(c)
        f.background = bg(c, pal.primarySoft, 999)
        val iv = android.widget.ImageView(c)
        iv.setImageResource(res)
        iv.setColorFilter(pal.primary)
        f.addView(iv, FrameLayout.LayoutParams(dp(c, sizeDp / 2), dp(c, sizeDp / 2), Gravity.CENTER))
        f.layoutParams = lp(dp(c, sizeDp), dp(c, sizeDp))
        return f
    }

    /** Springy selection feedback for segmented controls. */
    fun selectFX(v: View) {
        v.scaleX = 0.88f
        v.scaleY = 0.88f
        v.animate().scaleX(1f).scaleY(1f).setDuration(280)
            .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
    }

    fun ripple(base: GradientDrawable, color: Int = 0x24000000): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(color), base, null)

    fun tv(c: Context, text: CharSequence, sp: Float, color: Int, bold: Boolean = false): TextView {
        val v = TextView(c)
        v.text = text
        v.textSize = sp
        v.setTextColor(color)
        v.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        v.setLineSpacing(0f, 1.22f)
        v.typeface = font(c, bold)
        return v
    }

    private var fReg: Typeface? = null
    private var fBold: Typeface? = null

    /** Bundled Tajawal (OFL). Falls back to the system font if the asset can not load. */
    fun font(c: Context, bold: Boolean): Typeface {
        try {
            if (fReg == null) fReg = Typeface.createFromAsset(c.applicationContext.assets, "fonts/Cairo-Regular.ttf")
            if (fBold == null) fBold = Typeface.createFromAsset(c.applicationContext.assets, "fonts/Cairo-Bold.ttf")
        } catch (_: Throwable) {}
        val f = if (bold) fBold else fReg
        return f ?: Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private var fDima: Typeface? = null

    /** Dima Naskh (GPL, see assets/fonts/GPL.txt), used for big titles only. */
    fun dimaTitle(c: Context, v: TextView) {
        v.tag = "dima"
        try {
            if (fDima == null) fDima = Typeface.createFromAsset(c.applicationContext.assets, "fonts/dima-naskh-arabic.ttf")
        } catch (_: Throwable) {}
        fDima?.let { v.typeface = it }
    }

    /** Apply the bundled font to every text view under [v], keeping bold where it was bold. */
    fun applyFont(c: Context, v: View) {
        try {
            if (v is TextView && v.tag != "dima") v.typeface = font(c, v.typeface?.isBold == true)
            if (v is ViewGroup) for (i in 0 until v.childCount) applyFont(c, v.getChildAt(i))
        } catch (_: Throwable) {}
    }

    fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)

    fun vbox(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    fun hbox(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    fun card(c: Context, pal: Pal): LinearLayout {
        val v = vbox(c)
        v.background = bg(c, pal.card, 24, pal.line)
        v.setPadding(dp(c, 20), dp(c, 20), dp(c, 20), dp(c, 20))
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, 0, 0, dp(c, 16))
        v.layoutParams = p
        v.elevation = dp(c, if (pal.dark) 0 else 3).toFloat()
        if (Build.VERSION.SDK_INT >= 28 && !pal.dark) {
            v.outlineSpotShadowColor = withAlpha(0xFF06422D.toInt(), 0x1F)
        }
        return v
    }

    fun dot(c: Context, color: Int, sizeDp: Int = 10): View {
        val v = View(c)
        v.background = bg(c, color, sizeDp)
        val p = lp(dp(c, sizeDp), dp(c, sizeDp))
        p.setMargins(dp(c, 8), 0, dp(c, 8), 0)
        v.layoutParams = p
        return v
    }

    fun setDot(v: View, color: Int) {
        (v.background as? GradientDrawable)?.setColor(color)
    }

    // ---------------------------------------------------------------- safety

    private val lastTapAt = java.util.WeakHashMap<View, Long>()

    /** Debounced click: extra taps inside [ms] are ignored, so double taps and taps while busy never fire twice. */
    fun onTap(v: View, ms: Long = 600L, f: () -> Unit) {
        v.setOnClickListener {
            val now = SystemClock.uptimeMillis()
            val last = lastTapAt[v] ?: 0L
            if (now - last < ms) return@setOnClickListener
            lastTapAt[v] = now
            f()
        }
    }

    /** True while the activity can safely show dialogs and touch views. */
    fun alive(a: Activity): Boolean = !a.isFinishing && !a.isDestroyed

    /** Button enabled/disabled look: greys out and swallows clicks. */
    fun setBtnEnabled(b: View, enabled: Boolean) {
        b.isEnabled = enabled
        b.isClickable = enabled
        b.alpha = if (enabled) 1f else 0.55f
    }

    /** Friendly Arabic status for a background failure (no network, server error, timeout). */
    fun failText(e: Throwable): String = Loc.s(
        when (e) {
            is java.net.UnknownHostException,
            is java.net.SocketTimeoutException,
            is java.net.ConnectException -> "مفيش اتصال بالنت. جرّب تاني."
            else -> "حصل خطأ مؤقت. جرّب تاني."
        }
    )

    // ---------------------------------------------------------------- buttons

    /** Small press-in scale with a springy release so every tap feels alive. */
    fun pressFX(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(android.view.animation.OvershootInterpolator(2.5f)).start()
            }
            false
        }
    }

    fun iconOn(t: TextView, c: Context, res: Int, tint: Int, padDp: Int = 10) {
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(res, 0, 0, 0)
        t.compoundDrawablePadding = dp(c, padDp)
        if (Build.VERSION.SDK_INT >= 23) t.compoundDrawableTintList = ColorStateList.valueOf(tint)
    }

    fun noIcon(t: TextView) = t.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)

    private fun baseButton(c: Context, text: String, sp: Float, color: Int): TextView {
        val b = tv(c, text, sp, color, true)
        b.gravity = Gravity.CENTER
        b.textAlignment = View.TEXT_ALIGNMENT_CENTER
        b.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        b.isClickable = true
        pressFX(b)
        return b
    }

    fun primaryButton(c: Context, pal: Pal, text: String, icon: Int = 0, onClick: () -> Unit): TextView {
        val b = baseButton(c, text, 15.5f, Color.WHITE)
        b.background = ripple(primaryGrad(c, pal), 0x33FFFFFF)
        b.elevation = dp(c, 2).toFloat()
        if (icon != 0) iconOn(b, c, icon, Color.WHITE)
        onTap(b) { onClick() }
        return b
    }

    fun tonalButton(c: Context, pal: Pal, text: String, icon: Int = 0, onClick: () -> Unit): TextView {
        val b = baseButton(c, text, 14.5f, pal.onPrimarySoft)
        b.background = ripple(bg(c, pal.primarySoft, 16), withAlpha(pal.primary, 0x30))
        if (icon != 0) iconOn(b, c, icon, pal.onPrimarySoft)
        onTap(b) { onClick() }
        return b
    }

    fun outlineButton(c: Context, pal: Pal, text: String, icon: Int = 0, onClick: () -> Unit): TextView {
        val b = baseButton(c, text, 14.5f, pal.primary)
        b.background = ripple(bg(c, pal.card, 16, pal.line), withAlpha(pal.primary, 0x24))
        if (icon != 0) iconOn(b, c, icon, pal.primary)
        onTap(b) { onClick() }
        return b
    }

    fun dangerButton(c: Context, pal: Pal, text: String, icon: Int = 0, onClick: () -> Unit): TextView {
        val b = baseButton(c, text, 15.5f, Color.WHITE)
        b.background = ripple(bg(c, pal.red, 18), 0x33FFFFFF)
        b.elevation = dp(c, 2).toFloat()
        if (icon != 0) iconOn(b, c, icon, Color.WHITE)
        onTap(b) { onClick() }
        return b
    }

    fun chip(c: Context, pal: Pal, text: String, onClick: () -> Unit): TextView {
        val t = tv(c, text, 14f, pal.primary, true)
        t.gravity = Gravity.CENTER
        t.textAlignment = View.TEXT_ALIGNMENT_CENTER
        t.background = ripple(bg(c, pal.primarySoft, 14), withAlpha(pal.primary, 0x30))
        t.setPadding(0, dp(c, 11), 0, dp(c, 11))
        t.isClickable = true
        pressFX(t)
        onTap(t) { onClick() }
        return t
    }

    // ---------------------------------------------------------------- switches & inputs

    fun tintSwitch(sw: Switch, pal: Pal) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(
            states,
            intArrayOf(pal.primary, if (pal.dark) 0xFF7E8D85.toInt() else 0xFFFFFFFF.toInt())
        )
        sw.trackTintList = ColorStateList(
            states,
            intArrayOf(withAlpha(pal.primary, 0x59), if (pal.dark) 0xFF2A3831.toInt() else 0xFFCBD8D2.toInt())
        )
    }

    fun switchRow(c: Context, pal: Pal, title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = hbox(c)
        val texts = vbox(c)
        texts.addView(tv(c, title, 14.5f, pal.ink, true))
        if (hint.isNotEmpty()) {
            val hv = tv(c, hint, 12f, pal.muted)
            hv.setPadding(0, dp(c, 3), 0, 0)
            texts.addView(hv)
        }
        row.addView(texts, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(c)
        tintSwitch(sw, pal)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        row.addView(sw)
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(c, 12), 0, 0)
        row.layoutParams = p
        return row
    }

    fun sectionTitle(c: Context, pal: Pal, text: String): TextView {
        val t = tv(c, text, 16.5f, pal.ink, true)
        t.setPadding(0, 0, 0, dp(c, 2))
        return t
    }

    fun sectionHint(c: Context, pal: Pal, text: String): TextView {
        val t = tv(c, text, 12.5f, pal.muted)
        t.setPadding(0, dp(c, 4), 0, dp(c, 12))
        return t
    }

    fun field(c: Context, pal: Pal): android.widget.EditText {
        val e = android.widget.EditText(c)
        e.textSize = 15f
        e.setTextColor(pal.ink)
        e.setHintTextColor(pal.muted)
        e.background = bg(c, pal.soft, 14, pal.line)
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        e.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        return e
    }

    // ---------------------------------------------------------------- header

    /** Gradient header with soft decorative circles; add content views to the returned column. */
    fun header(c: Context, pal: Pal): Pair<FrameLayout, LinearLayout> {
        val frame = FrameLayout(c)
        frame.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val r = dp(c, 30).toFloat()
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pal.primaryMid, pal.primaryDark))
        g.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        frame.background = g
        frame.elevation = dp(c, 4).toFloat()

        val halo1 = View(c)
        halo1.background = bg(c, 0x14FFFFFF, 999)
        halo1.layoutParams = FrameLayout.LayoutParams(dp(c, 190), dp(c, 190), Gravity.TOP or Gravity.END)
        halo1.translationY = -dp(c, 70).toFloat()
        halo1.translationX = -dp(c, 40).toFloat()
        frame.addView(halo1)

        val halo2 = View(c)
        halo2.background = bg(c, 0x0DFFFFFF, 999)
        halo2.layoutParams = FrameLayout.LayoutParams(dp(c, 120), dp(c, 120), Gravity.BOTTOM or Gravity.START)
        halo2.translationY = dp(c, 50).toFloat()
        halo2.translationX = dp(c, 40).toFloat()
        frame.addView(halo2)

        val content = vbox(c)
        content.setPadding(dp(c, 22), dp(c, 36), dp(c, 22), dp(c, 26))
        frame.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return Pair(frame, content)
    }

    fun backRow(c: Context, onClick: () -> Unit): TextView {
        val back = tv(c, Loc.s("→  رجوع"), 13.5f, 0xE6FFFFFF.toInt(), true)
        back.setPadding(0, 0, 0, dp(c, 12))
        back.isClickable = true
        onTap(back) { onClick() }
        return back
    }

    // ---------------------------------------------------------------- bars & motion

    fun bars(a: Activity, pal: Pal) {
        a.window.statusBarColor = pal.primaryDark
        a.window.navigationBarColor = pal.bg
        if (Build.VERSION.SDK_INT >= 27 && !pal.dark) {
            val dv = a.window.decorView
            dv.systemUiVisibility = dv.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    /** Staggered fade-rise for the first paint of a screen. */
    fun staggerIn(root: ViewGroup) {
        for (i in 0 until root.childCount) {
            val ch = root.getChildAt(i)
            ch.alpha = 0f
            ch.translationY = ch.resources.displayMetrics.density * 14
            ch.animate().alpha(1f).translationY(0f)
                .setStartDelay(50L + 45L * i)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    /** Gentle infinite pulse used on the live status dot while running. */
    fun pulse(v: View): ValueAnimator {
        val a = ValueAnimator.ofFloat(1f, 0.35f, 1f)
        a.duration = 1100
        a.repeatCount = ValueAnimator.INFINITE
        a.addUpdateListener { v.alpha = it.animatedValue as Float }
        a.start()
        return a
    }
}
