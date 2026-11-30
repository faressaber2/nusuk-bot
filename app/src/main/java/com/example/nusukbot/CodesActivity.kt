package com.example.nusukbot

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Code exchange: everyone shares their own NG- invite code and takes someone else's.
 * Talks to nusukkey.xyz over plain HTTP, so no extra SDK is needed.
 */
class CodesActivity : Activity() {

    private companion object {
        val CODE_RE = Regex("^NG-[A-Za-z0-9]{8}$")
    }

    private class Item(val code: String, val uid: String, val name: String, val uses: Int)

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var pal: Ui.Pal
    private lateinit var codeInput: EditText
    private lateinit var nameInput: EditText
    private lateinit var status: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var myCodeView: TextView
    private lateinit var pubBtn: TextView
    private lateinit var takeBtn: TextView
    private lateinit var refreshBtn: TextView
    private var items: List<Item> = emptyList()
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Loc.load(this)
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("codes", Context.MODE_PRIVATE)
        pal = Ui.pal(this)
        Ui.bars(this, pal)

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)

        val (header, hContent) = Ui.header(this, pal)
        hContent.addView(Ui.backRow(this) { finish() })
        hContent.addView(Ui.tv(this, Loc.s("تبادل الأكواد"), 25f, 0xFFFFFFFF.toInt(), true))
        hContent.addView(Ui.accentBar(this, pal))
        val hSub = Ui.tv(this, Loc.s("انشر كودك وخد كود من حد تاني"), 12.5f, 0xCCFFFFFF.toInt())
        hSub.setPadding(0, Ui.dp(this, 4), 0, 0)
        hContent.addView(hSub)
        page.addView(header)

        val body = Ui.vbox(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 26))

        val mine = Ui.card(this, pal)
        mine.addView(Ui.sectionTitle(this, pal, Loc.s("انشر كودك")))
        mine.addView(Ui.sectionHint(this, pal, Loc.s("اكتب كود الدعوة بتاعك (NG- وبعده 8 حروف أو أرقام) عشان غيرك يستخدمه.")))
        myCodeView = Ui.tv(this, "", 14f, pal.primary, true)
        mine.addView(myCodeView)
        codeInput = Ui.field(this, pal)
        codeInput.hint = "NG-XXXXXXXX"
        codeInput.setSingleLine()
        mine.addView(codeInput)
        nameInput = Ui.field(this, pal)
        nameInput.hint = Loc.s("اسم يظهر جنب الكود (اختياري)")
        nameInput.setSingleLine()
        val np = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        np.setMargins(0, Ui.dp(this, 8), 0, 0)
        nameInput.layoutParams = np
        mine.addView(nameInput)
        pubBtn = Ui.primaryButton(this, pal, Loc.s("انشر كودي")) { submit() }
        val pp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pp.setMargins(0, Ui.dp(this, 12), 0, 0)
        pubBtn.layoutParams = pp
        mine.addView(pubBtn)
        body.addView(mine)

        val take = Ui.card(this, pal)
        take.addView(Ui.sectionTitle(this, pal, Loc.s("خد كود")))
        take.addView(Ui.sectionHint(this, pal, Loc.s("اضغط وخد كود جاهز، هيتنسخ. ادخله في نسك وانت وصاحبه الاتنين تاخدوا المفتاح.")))
        takeBtn = Ui.primaryButton(this, pal, Loc.s("خد كود جديد"), R.drawable.ic_key) { takeNext() }
        take.addView(takeBtn)
        refreshBtn = Ui.outlineButton(this, pal, Loc.s("تحديث القائمة")) { reload() }
        val rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rp.setMargins(0, Ui.dp(this, 8), 0, 0)
        refreshBtn.layoutParams = rp
        take.addView(refreshBtn)
        status = Ui.tv(this, "", 13f, pal.muted)
        status.setPadding(0, Ui.dp(this, 10), 0, 0)
        take.addView(status)
        body.addView(take)

        val all = Ui.card(this, pal)
        all.addView(Ui.sectionTitle(this, pal, Loc.s("كل الأكواد")))
        listBox = Ui.vbox(this)
        all.addView(listBox)
        body.addView(all)

        page.addView(body)
        val sv = ScrollView(this)
        sv.setBackgroundColor(pal.bg)
        sv.isFillViewport = true
        sv.addView(page)
        setContentView(sv)
        Ui.applyFont(this, sv)
        sv.post { Ui.staggerIn(body) }
        showMine()
        reload()
    }

    private fun showMine() {
        val c = prefs.getString("mycode", "") ?: ""
        myCodeView.text = if (c.isEmpty()) "" else "كودك المنشور: $c"
        myCodeView.visibility = if (c.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun say(s: String) = runOnUiThread { if (Ui.alive(this)) status.text = s }

    /** One background job at a time: buttons grey out while it runs and failures get a friendly status. */
    private fun setBusy(b: Boolean) {
        busy = b
        runOnUiThread {
            if (!Ui.alive(this)) return@runOnUiThread
            Ui.setBtnEnabled(pubBtn, !b)
            Ui.setBtnEnabled(takeBtn, !b)
            Ui.setBtnEnabled(refreshBtn, !b)
        }
    }

    private fun bg2(f: () -> Unit) {
        if (busy) return
        setBusy(true)
        Thread {
            try { f() } catch (e: Exception) { say(Ui.failText(e)) }
            finally { setBusy(false) }
        }.start()
    }

    // ------------------------------------------------------------------ actions

    /** Runs on a background thread: fetch the list and paint it. */
    private fun fetchAndRender() {
        val out = ArrayList<Item>()
        for ((code, name, copies) in NusukKeySite.fetchItems(this)) out.add(Item(code, "", name, copies))
        items = out
        runOnUiThread {
            if (!Ui.alive(this)) return@runOnUiThread
            renderList()
            status.text = if (out.isEmpty()) "مفيش أكواد وصلت. جرّب تحدّث بعد شوية." else "${out.size} كود"
        }
    }

    private fun reload() {
        say("بحمّل الأكواد من الموقع...")
        bg2 { fetchAndRender() }
    }

    private fun submit() {
        var code = codeInput.text.toString().trim().replace(" ", "")
        if (code.length > 3 && code.substring(0, 3).equals("NG-", true)) code = "NG-" + code.substring(3)
        if (!CODE_RE.matches(code)) {
            status.text = Loc.s("الكود لازم يكون NG- وبعده 8 حروف أو أرقام")
            return
        }
        if (!prefs.getString("mycode", "").isNullOrEmpty()) {
            status.text = Loc.s("انت نشرت كود قبل كده. كل جهاز له كود واحد.")
            return
        }
        val name = nameInput.text.toString().trim().take(30)
        status.text = Loc.s("بنشر...")
        val finalCode = code
        bg2 {
            val err = NusukKeySite.publish(this, finalCode, name)
            if (err != null) throw Exception(err)
            prefs.edit().putString("mycode", finalCode).putString("site_uploaded", finalCode).apply()
            runOnUiThread {
                if (!Ui.alive(this)) return@runOnUiThread
                showMine(); codeInput.setText(""); status.text = "تم نشر كودك على nusukkey.xyz"
            }
            fetchAndRender()
        }
    }

    private fun copy(code: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("code", code))
        } catch (_: Exception) {}
    }

    private fun use(it: Item) {
        copy(it.code)
        Toast.makeText(this, "اتنسخ ${it.code}. ادخله في نسك", Toast.LENGTH_LONG).show()
        bg2 {
            CodeApi.markTaken(this, it.code)
            runOnUiThread { if (Ui.alive(this)) renderList() }
        }
    }

    private fun takeNext() {
        if (busy) return
        val taken = (prefs.getString("taken", "") ?: "").split(",").toSet()
        val mineCode = prefs.getString("mycode", "") ?: ""
        val pick = items.firstOrNull { it.code != mineCode && it.code !in taken }
        if (pick == null) {
            status.text = Loc.s("مفيش كود جديد دلوقتي. حدّث القائمة بعد شوية.")
            return
        }
        use(pick)
    }

    private fun renderList() {
        listBox.removeAllViews()
        val taken = (prefs.getString("taken", "") ?: "").split(",").toSet()
        val mineCode = prefs.getString("mycode", "") ?: ""
        if (items.isEmpty()) {
            val e = Ui.tv(this, Loc.s("لسه مفيش أكواد. انشر كودك الأول."), 13f, pal.muted)
            e.setPadding(0, Ui.dp(this, 10), 0, 0)
            listBox.addView(e)
        }
        for (it in items) {
            val row = Ui.hbox(this)
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12))
            row.background = Ui.bg(this, if (it.code == mineCode) pal.goldSoft else pal.soft, 16)
            val rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rp.setMargins(0, Ui.dp(this, 8), 0, 0)
            row.layoutParams = rp
            val left = Ui.vbox(this)
            left.addView(Ui.tv(this, it.code, 15f, pal.ink, true))
            val tag = when {
                it.code == mineCode -> Loc.s("كودك")
                it.code in taken -> Loc.s("استخدمته")
                it.name.isNotEmpty() -> it.name
                else -> ""
            }
            if (tag.isNotEmpty()) left.addView(Ui.tv(this, tag, 12f, pal.muted))
            row.addView(left, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val chip = Ui.tv(this, "${it.uses} استخدام", 11.5f, pal.onPrimarySoft, true)
            chip.background = Ui.bg(this, pal.primarySoft, 12)
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4))
            row.addView(chip)
            if (it.code != mineCode) {
                val b = Ui.tv(this, Loc.s("انسخ"), 13f, 0xFFFFFFFF.toInt(), true)
                b.background = Ui.ripple(Ui.bg(this, pal.primary, 12), 0x33FFFFFF)
                b.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6))
                val bp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                bp.setMargins(Ui.dp(this, 8), 0, 0, 0)
                b.layoutParams = bp
                row.addView(b)
                row.isClickable = true
                Ui.onTap(row) { use(it) }
            }
            listBox.addView(row)
        }
    }
}
