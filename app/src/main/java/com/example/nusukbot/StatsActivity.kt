package com.example.nusukbot

import android.app.Activity
import android.content.Intent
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

    private lateinit var store: Store
    private lateinit var pal: Ui.Pal
    private val df = SimpleDateFormat("dd/MM  HH:mm", Locale.US)

    private fun accColor(a: Int): Int = if (a >= 80) pal.green else if (a >= 50) pal.amber else pal.red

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

    private fun kpi(value: String, label: String, color: Int? = null): LinearLayout {
        val c = Ui.vbox(this)
        c.background = Ui.bg(this, pal.soft, 16)
        c.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 12))
        c.gravity = Gravity.CENTER
        val v = Ui.tv(this, value, 20f, color ?: pal.ink, true)
        v.gravity = Gravity.CENTER
        v.textAlignment = View.TEXT_ALIGNMENT_CENTER
        val l = Ui.tv(this, label, 11f, pal.muted)
        l.gravity = Gravity.CENTER
        l.textAlignment = View.TEXT_ALIGNMENT_CENTER
        l.setPadding(0, Ui.dp(this, 2), 0, 0)
        c.addView(v)
        c.addView(l)
        return c
    }

    private fun kpiRow(box: LinearLayout, cells: List<LinearLayout>) {
        val row = Ui.hbox(this)
        row.setPadding(0, Ui.dp(this, 10), 0, 0)
        var first = true
        for (cell in cells) {
            if (!first) {
                val gap = View(this)
                row.addView(gap, Ui.lp(Ui.dp(this, 8), 1))
            }
            first = false
            row.addView(cell, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        box.addView(row)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        pal = Ui.pal(this)
        Ui.bars(this, pal)

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)

        val (header, hContent) = Ui.header(this, pal)
        hContent.addView(Ui.backRow(this) { finish() })
        hContent.addView(Ui.tv(this, "الإحصائيات", 25f, 0xFFFFFFFF.toInt(), true))
        hContent.addView(Ui.accentBar(this, pal))
        val hSub = Ui.tv(this, "المحلول والدقة والمفاتيح، وسجل كل جلسة", 12.5f, 0xCCFFFFFF.toInt())
        hSub.setPadding(0, Ui.dp(this, 4), 0, 0)
        hContent.addView(hSub)
        page.addView(header)

        val body = Ui.vbox(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 26))
        page.addView(body)

        val all = store.sessions()
        val today = all.filter { it.startedAt >= startOfToday() }

        // ---- today
        val tc = Ui.card(this, pal)
        tc.addView(Ui.sectionTitle(this, pal, "النهارده"))
        val tSolved = today.sumOf { it.solved }
        val tWrong = today.sumOf { it.wrong }
        kpiRow(
            tc,
            listOf(
                kpi(tSolved.toString(), "محلول"),
                kpi("${acc(tSolved, tWrong)}%", "دقة", accColor(acc(tSolved, tWrong))),
                kpi(today.sumOf { it.keys }.toString(), "مفاتيح")
            )
        )
        body.addView(tc)

        // ---- all time
        val ac = Ui.card(this, pal)
        ac.addView(Ui.sectionTitle(this, pal, "الإجمالي"))
        kpiRow(
            ac,
            listOf(
                kpi(store.totalSolved.toString(), "محلول"),
                kpi("${acc(store.totalSolved, store.totalWrong)}%", "دقة", accColor(acc(store.totalSolved, store.totalWrong))),
                kpi(store.totalKeys.toString(), "مفاتيح"),
                kpi(all.size.toString(), "جلسة")
            )
        )
        val bal = store.keyBalance
        val balTv = Ui.tv(
            this,
            if (bal >= 0) "رصيد المفاتيح آخر قراءة: $bal" else "رصيد المفاتيح: لسه ما اتقراش",
            12f, pal.muted
        )
        balTv.setPadding(0, Ui.dp(this, 12), 0, 0)
        ac.addView(balTv)
        val learnedTv = Ui.tv(this, "أجوبة اتعلمتها منك: ${store.learnedCount}", 12f, pal.muted)
        learnedTv.setPadding(0, Ui.dp(this, 4), 0, 0)
        ac.addView(learnedTv)
        body.addView(ac)

        // ---- history
        val hc = Ui.card(this, pal)
        hc.addView(Ui.sectionTitle(this, pal, "آخر الجلسات"))
        if (all.isEmpty()) {
            val e = Ui.tv(this, "لسه ما فيش جلسات مسجلة. أول ما تخلص جلسة هتظهر هنا.", 13f, pal.muted)
            e.setPadding(0, Ui.dp(this, 10), 0, 0)
            hc.addView(e)
        } else {
            for (s in all.asReversed().take(50)) hc.addView(sessionRow(s))
        }
        body.addView(hc)

        // ---- share
        val sh = Ui.primaryButton(this, pal, "مشاركة السجل", R.drawable.ic_share) { share(all) }
        val sp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        sp.setMargins(0, Ui.dp(this, 2), 0, 0)
        sh.layoutParams = sp
        body.addView(sh)

        val sv = ScrollView(this)
        sv.setBackgroundColor(pal.bg)
        sv.isFillViewport = true
        sv.addView(page)
        setContentView(sv)
        Ui.applyFont(this, sv)
        sv.post { Ui.staggerIn(body) }
    }

    private fun sessionRow(s: Store.Session): View {
        val r = Ui.vbox(this)
        r.background = Ui.bg(this, pal.soft, 16)
        r.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, Ui.dp(this, 8), 0, 0)
        r.layoutParams = p

        val head = Ui.hbox(this)
        head.addView(Ui.tv(this, df.format(Date(s.startedAt)), 13.5f, pal.ink, true), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val accPill = Ui.tv(this, "${s.accuracy}%", 12.5f, accColor(s.accuracy), true)
        accPill.background = Ui.bg(this, Ui.withAlpha(accColor(s.accuracy), 0x1F), 12)
        accPill.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3))
        head.addView(accPill)
        r.addView(head)

        val mins = ((s.endedAt - s.startedAt) / 60000).coerceAtLeast(0)
        val meta = Ui.tv(this, "محلول ${s.solved}/${s.limit} · غلط ${s.wrong} · مفاتيح ${s.keys} · $mins د", 12f, pal.muted)
        meta.setPadding(0, Ui.dp(this, 4), 0, 0)
        r.addView(meta)
        if (s.reason.isNotBlank()) {
            val reason = Ui.tv(this, s.reason, 12f, pal.muted)
            reason.setPadding(0, Ui.dp(this, 2), 0, 0)
            r.addView(reason)
        }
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
        try {
            startActivity(Intent.createChooser(i, "مشاركة السجل"))
        } catch (_: Exception) {
            android.widget.Toast.makeText(this, "ما قدرتش أفتح المشاركة.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
