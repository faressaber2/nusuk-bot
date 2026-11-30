package com.example.nusukbot

import android.content.Context

/** Optional English UI. Arabic stays the default; only static screen text goes through here. */
object Loc {
    @Volatile var en = false

    fun load(ctx: Context) {
        en = ctx.getSharedPreferences("loc", Context.MODE_PRIVATE).getBoolean("en", false)
    }

    fun set(ctx: Context, on: Boolean) {
        en = on
        ctx.getSharedPreferences("loc", Context.MODE_PRIVATE).edit().putBoolean("en", on).apply()
    }

    private val map = mapOf(
        "🔑  تبادل الأكواد" to "🔑  Code exchange",
        "انشر كود الدعوة بتاعك وخد كود من حد تاني، وانتوا الاتنين تاخدوا المفتاح." to "Share your invite code and take one from someone else — you both get a key.",
        "جمع المفاتيح تلقائيا لما تخلص" to "Collect keys automatically when done",
        "افتح قائمة الأكواد" to "Open the codes list",
        "بوت تحدي نسك" to "Nusuk Challenge Bot",
        "باب السيرة النبوية — حل سريع وآمن" to "Seerah section — fast and safe",
        "خطوة واحدة قبل البدء" to "One step before you start",
        "تفعيل خدمة إمكانية الوصول" to "Turn on accessibility service",
        "علّمني الإجابة الصحيحة" to "Teach me the correct answer",
        "اضغط الإجابة الصحيحة وهحفظها وأكمل فورًا." to "Tap the correct answer and I'll save it and continue right away.",
        "تخطي" to "Skip",
        "شغال..." to "Running…",
        "جاهز" to "Ready",
        "تم حلها" to "Solved",
        "الزمن" to "Time",
        "متوسط السؤال" to "Per question",
        "عدد الأسئلة" to "Questions",
        "السرعة" to "Speed",
        "الدائرة العائمة داخل نسك" to "Floating bubble over Nusuk",
        "تظهر فوق كل التطبيقات (ماعدا هذا التطبيق). اضغطها للبدء أو الإيقاف، واسحبها لتغيّر مكانها." to "Shows over other apps (except this one). Tap to start or stop, drag to move it.",
        "إظهارها داخل نسك فقط" to "Show inside Nusuk only",
        "تخمين ذكي بدل التوقف" to "Smart guess instead of stopping",
        "لو سؤالين متشابهين أو خيارين متقاربين يختار الأرجح ويكمل." to "If two questions look alike or two options are close, it picks the likelier one and carries on.",
        "البحث في النت" to "Web search",
        "لو السؤال مش في المكتبة يدوّر عليه في ويكيبيديا ويحفظ الإجابة لو طلعت صح." to "If the question isn't in the library, it looks it up on Wikipedia and saves the answer if it turns out right.",
        "ابدأ الحل" to "Start solving",
        "يقف فورًا لو مش متأكد من الإجابة، أو ظهر دفع/باسورد/صلاحية، أو عند الحد اللي حددته." to "Stops at once if it isn't sure of the answer, if a payment, password or permission screen appears, or at the limit you set.",
        "إعدادات متقدمة ▾" to "Advanced settings ▾",
        "اسم حزمة نسك (اتركه فاضي ليتحدد تلقائيًا)" to "Nusuk package name (leave empty to detect automatically)",
        "مفتاح Google Gemini للبحث (اختياري — يتحفظ على موبايلك بس)" to "Google Gemini key for search (optional — stored only on your phone)",
        "موديل Gemini" to "Gemini model",
        "التقرير" to "Report",
        "مشاركة" to "Share",
        "لسه ما فيش أسئلة. اضغط \"ابدأ الحل\"." to "No questions yet. Tap \"Start solving\".",
        "توقف: أوقفته بإيدك" to "Stopped: you stopped it",
        "فعّل خدمة إمكانية الوصول أولًا" to "Turn on the accessibility service first",
        "اكتب عدد الأسئلة (1 أو أكتر)" to "Enter the number of questions (1 or more)",
        "ما لقيتش نسك — افتحه بإيدك وهيبدأ تلقائيًا" to "Couldn't find Nusuk — open it yourself and it will start on its own",
        "إيقاف" to "Stop",
        "→  رجوع" to "←  Back",
        "انشر كودك وخد كود من حد تاني" to "Share your code, take someone else's",
        "📤  كودك" to "📤  Your code",
        "اكتب كود الدعوة بتاعك (NG- وبعده 8 حروف أو أرقام) عشان غيرك يستخدمه." to "Enter your invite code (NG- followed by 8 letters or digits) so others can use it.",
        "اسم يظهر جنب الكود (اختياري)" to "Name shown next to the code (optional)",
        "انشر كودي" to "Publish my code",
        "📥  خد كود" to "📥  Take a code",
        "اضغط وخد كود جاهز، هيتنسخ. ادخله في نسك وانت وصاحبه الاتنين تاخدوا المفتاح." to "Tap to get a ready code and it's copied. Enter it in Nusuk and you both get a key.",
        "خد كود جديد" to "Get a new code",
        "تحديث القائمة" to "Refresh list",
        "📋  كل الأكواد" to "📋  All codes",
        "الكود لازم يكون NG- وبعده 8 حروف أو أرقام" to "The code must be NG- followed by 8 letters or digits",
        "انت نشرت كود قبل كده. كل جهاز له كود واحد." to "You already published a code. Each device gets one.",
        "بنشر..." to "Publishing…",
        "مفيش كود جديد دلوقتي. حدّث القائمة بعد شوية." to "No new code right now. Refresh in a bit.",
        "لسه مفيش أكواد. انشر كودك الأول." to "No codes yet. Publish your code first.",
        "كودك" to "Yours",
        "استخدمته" to "Used",
        "انسخ" to "Copy",
        "المكتبة" to "Library",
        "سؤال" to "questions",
        "الخدمة مفعّلة" to "Service on",
        "الخدمة متوقفة" to "Service off",
        "إعداد الجلسة" to "Session setup",
        "تلقائي" to "Auto",
        "من" to "of",
        "الإعدادات" to "Settings",
        "الإحصائيات" to "Stats",
        "الأكواد" to "Codes",
        "شارك التطبيق" to "Share the app",
        "مساعدة" to "Help",
        "تبادل الأكواد" to "Code exchange",
        "انشر كودك" to "Publish your code",
        "خد كود" to "Take a code",
        "كل الأكواد" to "All codes",
        "مفيش اتصال بالنت. جرّب تاني." to "No internet connection. Try again.",
        "حصل خطأ مؤقت. جرّب تاني." to "Something went wrong. Try again.",
        "ما قدرتش أفتح نسك. افتحه بإيدك." to "Couldn't open Nusuk. Open it manually.",
        "ما قدرتش أفتح المشاركة." to "Couldn't open the share sheet.",
        "أوقف الجلسة الأول عشان تغيّر السرعة" to "Stop the session first to change the speed"
    )

    fun s(ar: String): String = if (en) (map[ar] ?: ar) else ar
}
