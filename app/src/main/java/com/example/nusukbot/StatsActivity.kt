package com.example.nusukbot

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** سجل الإحصائيات: المحلول، الدقة، المفاتيح، وسجل الجلسات. */
class StatsActivity : Activity() {

    private companion object {
        const val PRIMARY = 0xFF0B6E4F.toInt()
        const val PRIMARY_DARK = 0xFF064A35.toInt()
        const val BG = 0xFFF2F5F4.toInt()
        const val INK = 0xFF16241F.toInt()
        const val MUTED = 0xFF6A7A74.toInt()
        const val LINE = 0xFFE3E9E6.toInt()
        const val GREEN = 0xFF12905F.toInt()
        const val AMBER = 0xFFB7791F.toInt()
        const val RED = 0xFFC0392B.toInt()
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    private lateinit var store: Store
    private val df = SimpleDateFormat("dd/MM  HH:mm", Locale.US)

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun bg(color: Int, r: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        if (stroke != 0) g.setStroke(dp(1), stroke)
        return g
    }

    private fun tv(text: String, size: Float, color: Int = INK, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = text
        v.textSize = size
        v.setTextColor(color)
        v.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        if (bold) v.setTypeface(v.typeface, Typeface.BOLD)
        return v
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h)
        p.weight = weight
        return p
    }

    private fun vbox(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    private fun hbox(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    private fun card(): LinearLayout {
        val c = vbox()
        c.background = bg(0xFFFFFFFF.toInt(), 24, LINE)
        c.elevation = dp(3).toFloat()
        c.setPadding(dp(18), dp(18), dp(18), dp(18))
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP)
        p.setMargins(0, 0, 0, dp(12))
        c.layoutParams = p
        return c
    }

    private fun kpi(value: String, label: String): LinearLayout {
        val c = vbox()
        c.background = bg(0xFFF4F7F6.toInt(), 16, LINE)
        c.setPadding(dp(10), dp(12), dp(10), dp(12))
        c.gravity = Gravity.CENTER
        val v = tv(value, 20f, PRIMARY_DARK, true)
        v.gravity = Gravity.CENTER
        val l = tv(label, 11f, MUTED)
        l.gravity = Gravity.CENTER
        c.addView(v)
        c.addView(l)
        return c
    }

    private fun accColor(a: Int): Int = if (a >= 80) GREEN else if (a >= 50) AMBER else RED

    private fun acc(solved: Int, wrong: Int): Int {
        val t = solved + wrong
        return if (t == 0) 0 else solved * 100 / t
    }

    private fun startOfToday(): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        window.statusBarColor = PRIMARY_DARK

        val page = vbox()
        page.setBackgroundColor(BG)

        val header = vbox()
        val hg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(PRIMARY_DARK, PRIMARY))
        val hr = dp(28).toFloat()
        hg.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, hr, hr, hr, hr)
        header.background = hg
        header.setPadding(dp(22), dp(34), dp(22), dp(24))
        header.elevation = dp(4).toFloat()
        val back = tv("→  رجوع", 13f, 0xCCFFFFFF.toInt(), true)
        back.setPadding(0, 0, 0, dp(10))
        back.isClickable = true
        back.setOnClickListener { finish() }
        header.addView(back)
        header.addView(tv("📊  الإحصائيات", 22f, 0xFFFFFFFF.toInt(), true))
        header.addView(tv("المحلول والدقة والمفاتيح، وسجل كل جلسة", 13f, 0xCCFFFFFF.toInt()))
        page.addView(header)

        val body = vbox()
        body.setPadding(dp(14), dp(14), dp(14), dp(24))
        page.addView(body)

        val all = store.sessions()
        val today = all.filter { it.startedAt >= startOfToday() }

        // ---- today
        val tc = card()
        tc.addView(tv("النهارده", 16f, INK, true))
        val t1 = hbox()
        t1.setPadding(0, dp(10), 0, 0)
        val tSolved = today.sumOf { it.solved }
        val tWrong = today.sumOf { it.wrong }
        t1.addView(kpi(tSolved.toString(), "محلول"), lp(0, WRAP, 1f))
        t1.addView(kpi("${acc(tSolved, tWrong)}%", "دقة"), lp(0, WRAP, 1f))
        t1.addView(kpi(today.sumOf { it.keys }.toString(), "مفاتيح"), lp(0, WRAP, 1f))
        tc.addView(t1)
        body.addView(tc)

        // ---- all time
        val ac = card()
        ac.addView(tv("الإجمالي", 16f, INK, true))
        val a1 = hbox()
        a1.setPadding(0, dp(10), 0, 0)
        a1.addView(kpi(store.totalSolved.toString(), "محلول"), lp(0, WRAP, 1f))
        a1.addView(kpi("${acc(store.totalSolved, store.totalWrong)}%", "دقة"), lp(0, WRAP, 1f))
        a1.addView(kpi(store.totalKeys.toString(), "مفاتيح"), lp(0, WRAP, 1f))
        a1.addView(kpi(all.size.toString(), "جلسة"), lp(0, WRAP, 1f))
        ac.addView(a1)
        val bal = store.keyBalance
        ac.addView(
            tv(
                if (bal >= 0) "رصيد المفاتيح آخر قراءة: $bal" else "رصيد المفاتيح: لسه ما اتقراش",
                12f, MUTED
            )
        )
        ac.addView(tv("أجوبة اتعلمتها منك: ${store.learnedCount}", 12f, MUTED))
        body.addView(ac)

        // ---- history
        val hc = card()
        hc.addView(tv("آخر الجلسات", 16f, INK, true))
        if (all.isEmpty()) {
            val e = tv("لسه ما فيش جلسات مسجلة. أول ما تخلص جلسة هتظهر هنا.", 13f, MUTED)
            e.setPadding(0, dp(10), 0, 0)
            hc.addView(e)
        } else {
            for (s in all.asReversed().take(50)) hc.addView(sessionRow(s))
        }
        body.addView(hc)

        // ---- share
        val sh = tv("مشاركة السجل", 15f, 0xFFFFFFFF.toInt(), true)
        sh.gravity = Gravity.CENTER
        sh.setPadding(dp(16), dp(13), dp(16), dp(13))
        val sg = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PRIMARY_DARK, 0xFF12905F.toInt()))
        sg.cornerRadius = dp(16).toFloat()
        sh.background = sg
        sh.isClickable = true
        sh.setOnClickListener { share(all) }
        val sp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP)
        sp.setMargins(0, dp(4), 0, 0)
        sh.layoutParams = sp
        body.addView(sh)

        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        sv.isFillViewport = true
        sv.addView(page)
        setContentView(sv)
    }

    private fun sessionRow(s: Store.Session): View {
        val r = vbox()
        r.background = bg(0xFFF4F7F6.toInt(), 14, LINE)
        r.setPadding(dp(12), dp(10), dp(12), dp(10))
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP)
        p.setMargins(0, dp(8), 0, 0)
        r.layoutParams = p

        val head = hbox()
        head.addView(tv(df.format(Date(s.startedAt)), 13f, INK, true), lp(0, WRAP, 1f))
        head.addView(tv("${s.accuracy}%", 13f, accColor(s.accuracy), true))
        r.addView(head)

        val mins = ((s.endedAt - s.startedAt) / 60000).coerceAtLeast(0)
        r.addView(tv("محلول ${s.solved}/${s.limit} · غلط ${s.wrong} · مفاتيح ${s.keys} · $mins د", 12f, MUTED))
        if (s.reason.isNotBlank()) r.addView(tv(s.reason, 12f, MUTED))
        return r
    }

    private fun share(all: List<Store.Session>) {
        val sb = StringBuilder()
        sb.append("إحصائيات بوت نسك\n")
        sb.append("الإجمالي: ${store.totalSolved} محلول · دقة ${acc(store.totalSolved, store.totalWrong)}% · مفاتيح ${store.totalKeys}\n")
        sb.append("الجلسات: ${all.size}\n\n")
        for (s in all.asReversed().take(30)) {
            sb.append(df.format(Date(s.startedAt)))
                .append(" — محلول ${s.solved}/${s.limit} · دقة ${s.accuracy}% · مفاتيح ${s.keys}")
            if (s.reason.isNotBlank()) sb.append(" · ${s.reason}")
            sb.append("\n")
        }
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/plain"
        i.putExtra(Intent.EXTRA_TEXT, sb.toString())
        startActivity(Intent.createChooser(i, "مشاركة السجل"))
    }
}
