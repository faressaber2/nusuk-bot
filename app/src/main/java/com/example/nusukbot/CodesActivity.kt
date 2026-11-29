package com.example.nusukbot

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/**
 * Code exchange: everyone shares their own NG- invite code and takes someone else's.
 * Talks to Firebase over plain REST (anonymous sign-in + Firestore), so no extra SDK is needed.
 */
class CodesActivity : Activity() {

    private companion object {
        const val PRIMARY = 0xFF0B6E4F.toInt()
        const val PRIMARY_DARK = 0xFF064A35.toInt()
        const val BG = 0xFFF2F5F4.toInt()
        const val INK = 0xFF16241F.toInt()
        const val MUTED = 0xFF6A7A74.toInt()
        const val LINE = 0xFFE3E9E6.toInt()
        val CODE_RE = Regex("^NG-[A-Za-z0-9]{8}$")
    }

    private class Item(val code: String, val uid: String, val name: String, val uses: Int)

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var codeInput: EditText
    private lateinit var nameInput: EditText
    private lateinit var status: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var myCodeView: TextView
    private var items: List<Item> = emptyList()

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

    private fun vbox(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    private fun card(): LinearLayout {
        val c = vbox()
        c.background = bg(0xFFFFFFFF.toInt(), 24, LINE)
        c.elevation = dp(3).toFloat()
        c.setPadding(dp(18), dp(18), dp(18), dp(18))
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, 0, 0, dp(12))
        c.layoutParams = p
        return c
    }

    private fun button(text: String, fill: Int, color: Int, onClick: () -> Unit): TextView {
        val b = tv(text, 15f, color, true)
        b.gravity = Gravity.CENTER
        b.textAlignment = View.TEXT_ALIGNMENT_CENTER
        b.setPadding(dp(16), dp(13), dp(16), dp(13))
        if (fill == PRIMARY) {
            val gr = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PRIMARY_DARK, 0xFF12905F.toInt()))
            gr.cornerRadius = dp(16).toFloat()
            b.background = gr
            b.elevation = dp(2).toFloat()
        } else {
            b.background = bg(0xFFFFFFFF.toInt(), 16, PRIMARY)
        }
        b.isClickable = true
        b.setOnClickListener { onClick() }
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(8), 0, 0)
        b.layoutParams = p
        return b
    }

    private fun input(hint: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.textSize = 15f
        e.setSingleLine()
        e.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        e.background = bg(0xFFF4F7F6.toInt(), 14, LINE)
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(8), 0, 0)
        e.layoutParams = p
        return e
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Loc.load(this)
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("codes", Context.MODE_PRIVATE)
        window.statusBarColor = PRIMARY_DARK

        val page = vbox()
        page.setBackgroundColor(BG)

        val header = vbox()
        val hg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(PRIMARY_DARK, PRIMARY))
        val hr = dp(28).toFloat()
        hg.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, hr, hr, hr, hr)
        header.background = hg
        header.setPadding(dp(22), dp(34), dp(22), dp(28))
        header.elevation = dp(4).toFloat()
        val back = tv(Loc.s("→  رجوع"), 13f, 0xCCFFFFFF.toInt(), true)
        back.setPadding(0, 0, 0, dp(10))
        back.isClickable = true
        back.setOnClickListener { finish() }
        header.addView(back)
        header.addView(tv(Loc.s("🔑  تبادل الأكواد"), 26f, 0xFFFFFFFF.toInt(), true))
        header.addView(tv(Loc.s("انشر كودك وخد كود من حد تاني"), 13f, 0xCCFFFFFF.toInt()))
        page.addView(header)

        val body = vbox()
        body.setPadding(dp(16), dp(16), dp(16), dp(24))

        val mine = card()
        mine.addView(tv(Loc.s("📤  كودك"), 17f, INK, true))
        mine.addView(tv(Loc.s("اكتب كود الدعوة بتاعك (NG- وبعده 8 حروف أو أرقام) عشان غيرك يستخدمه."), 13f, MUTED))
        myCodeView = tv("", 14f, PRIMARY, true)
        mine.addView(myCodeView)
        codeInput = input("NG-XXXXXXXX")
        mine.addView(codeInput)
        nameInput = input(Loc.s("اسم يظهر جنب الكود (اختياري)"))
        mine.addView(nameInput)
        mine.addView(button(Loc.s("انشر كودي"), PRIMARY, 0xFFFFFFFF.toInt()) { submit() })
        body.addView(mine)

        val take = card()
        take.addView(tv(Loc.s("📥  خد كود"), 17f, INK, true))
        take.addView(tv(Loc.s("اضغط وخد كود جاهز، هيتنسخ. ادخله في نسك وانت وصاحبه الاتنين تاخدوا المفتاح."), 13f, MUTED))
        take.addView(button(Loc.s("خد كود جديد"), PRIMARY, 0xFFFFFFFF.toInt()) { takeNext() })
        take.addView(button(Loc.s("تحديث القائمة"), 0xFFFFFFFF.toInt(), PRIMARY) { reload() })
        status = tv("", 13f, MUTED)
        status.setPadding(0, dp(10), 0, 0)
        take.addView(status)
        body.addView(take)

        val all = card()
        all.addView(tv(Loc.s("📋  كل الأكواد"), 17f, INK, true))
        listBox = vbox()
        all.addView(listBox)
        body.addView(all)

        page.addView(body)
        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        sv.isFillViewport = true
        sv.addView(page)
        setContentView(sv)
        showMine()
        reload()
    }

    private fun showMine() {
        val c = prefs.getString("mycode", "") ?: ""
        myCodeView.text = if (c.isEmpty()) "" else "كودك المنشور: $c"
        myCodeView.visibility = if (c.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun say(s: String) = runOnUiThread { status.text = s }

    private fun bg2(f: () -> Unit) {
        Thread {
            try { f() } catch (e: Exception) { say("مشكلة: " + (e.message ?: e.javaClass.simpleName)) }
        }.start()
    }

    // ------------------------------------------------------------------ HTTP

    private fun myUid() = ""

    // ------------------------------------------------------------------ actions

    private fun reload() {
        say("بحمّل الأكواد من الموقع...")
        bg2 {
            val out = ArrayList<Item>()
            for ((code, name, copies) in NusukKeySite.fetchItems(this)) out.add(Item(code, "", name, copies))
            items = out
            runOnUiThread { renderList(); status.text = if (out.isEmpty()) "مفيش أكواد وصلت. جرّب تحدّث بعد شوية." else "${out.size} كود" }
        }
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
            runOnUiThread { showMine(); codeInput.setText(""); status.text = "تم نشر كودك على nusukkey.xyz" }
            reload()
        }
    }

    private fun copy(code: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("code", code))
    }

    private fun use(it: Item) {
        copy(it.code)
        Toast.makeText(this, "اتنسخ ${it.code}. ادخله في نسك", Toast.LENGTH_LONG).show()
        bg2 {
            CodeApi.markTaken(this, it.code)
            runOnUiThread { renderList() }
        }
    }

    private fun takeNext() {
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
        if (items.isEmpty()) listBox.addView(tv(Loc.s("لسه مفيش أكواد. انشر كودك الأول."), 13f, MUTED))
        for (it in items) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            row.setPadding(dp(12), dp(12), dp(12), dp(12))
            row.background = bg(if (it.code == mineCode) 0xFFFFF7E0.toInt() else 0xFFF4F7F6.toInt(), 16)
            val rp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rp.setMargins(0, dp(8), 0, 0)
            row.layoutParams = rp
            val left = vbox()
            left.addView(tv(it.code, 15f, INK, true))
            val tag = when {
                it.code == mineCode -> Loc.s("كودك")
                it.code in taken -> Loc.s("استخدمته")
                it.name.isNotEmpty() -> it.name
                else -> ""
            }
            if (tag.isNotEmpty()) left.addView(tv(tag, 12f, MUTED))
            row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val chip = tv("${it.uses} استخدام", 11.5f, PRIMARY_DARK, true)
            chip.background = bg(0xFFDDEFE6.toInt(), 12)
            chip.setPadding(dp(10), dp(4), dp(10), dp(4))
            row.addView(chip)
            if (it.code != mineCode) {
                val b = tv(Loc.s("انسخ"), 13f, 0xFFFFFFFF.toInt(), true)
                b.background = bg(PRIMARY, 12)
                b.setPadding(dp(14), dp(6), dp(14), dp(6))
                val bp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                bp.setMargins(dp(8), 0, 0, 0)
                b.layoutParams = bp
                row.addView(b)
            }
            if (it.code != mineCode) {
                row.isClickable = true
                row.setOnClickListener { _ -> use(it) }
            }
            listBox.addView(row)
        }
    }
}
