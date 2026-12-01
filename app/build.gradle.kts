plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.nusukbot"
    compileSdk = 34

    // Release signing key comes from CI secrets (never from the repo). Without them the release APK stays unsigned and CI fails.
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_PATH")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("KEY_PASSWORD")
                keyAlias = "nusuk"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "dev.faressaber.nusukbot"
        minSdk = 24
        targetSdk = 34
        versionCode = 31
        versionName = "2.21"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            if (System.getenv("KEYSTORE_PATH") != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

// Builds assets/bank_index.txt: every bank row pre-normalized with stems and trigrams,
// so the app starts with one fast file read instead of parsing/normalizing ~10k JSON rows.
// IndexConsistencyTest (CI) verifies this Groovy port against the app's Kotlin Matcher line by line.
tasks.register("generateBankIndex") {
    val assetsDir = File(projectDir, "src/main/assets")
    val out = File(assetsDir, "bank_index.txt")
    inputs.dir(assetsDir)
    outputs.file(out)
    doLast {
        val phrases = listOf(
            "صلي الله عليه وسلم", "صلي الله عليه واله وسلم", "رضي الله عنهما", "رضي الله عنها", "رضي الله عنهم", "رضي الله عنه",
            "عليه الصلاه والسلام", "صلي الله عليه وعلي اله وسلم", "سيدنا", "سيدتنا", "ام المؤمنين", "اجمعين", "جل وعلا", "تبارك وتعالي", "جل جلاله",
            "عليهم السلام", "عليها السلام", "عليه السلام", "رحمه الله", "رحمها الله", "رضوان الله عليهم", "عز وجل", "سبحانه وتعالي"
        )
        val prefixes = listOf("وبال", "ولل", "وال", "بال", "كال", "فال", "لل", "ال", "و", "ب", "ل", "ف")
        fun norm(s: String): String {
            val sb = StringBuilder()
            for (c0 in s) {
                val c = c0.lowercaseChar()
                when {
                    c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' -> {}
                    c in '﴾'..'﷿' -> {}
                    c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> sb.append('ا')
                    c == 'ى' || c == 'ی' -> sb.append('ي')
                    c == 'ک' -> sb.append('ك')
                    c == 'ة' -> sb.append('ه')
                    c == 'ؤ' || c == 'ئ' || c == 'ء' -> {}
                    c in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                    c in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                    c.isLetterOrDigit() -> sb.append(c)
                    else -> sb.append(' ')
                }
            }
            var r = sb.toString().replace(Regex("\\s+"), " ").trim()
            for (p in phrases) r = r.replace(p, " ")
            return r.replace(Regex("\\s+"), " ").trim()
        }
        val numbers = mapOf(
            "2" to "اثن", "3" to "ثلاث", "10" to "عشر", "13" to "ثلاث", "40" to "اربع", "300" to "ثلاثمئه",
            "4" to "اربع", "اربعه" to "اربع", "5" to "خمس", "خمسه" to "خمس", "6" to "ست", "سته" to "ست",
            "7" to "سبع", "سبعه" to "سبع", "8" to "ثمان", "ثمانيه" to "ثمان", "ثماني" to "ثمان", "9" to "تسع", "تسعه" to "تسع",
            "تلاته" to "ثلاث", "تلات" to "ثلاث", "اربعين" to "اربع", "خمسين" to "خمس",
            "مده" to "استمرت", "اثنان" to "اثن", "اثنين" to "اثن", "ثلاثه" to "ثلاث", "عشره" to "عشر", "عشرون" to "عشر"
        )
        fun stem(tok0: String): String {
            numbers[tok0]?.let { return it }
            var t = tok0
            for (p in prefixes) {
                if (t.startsWith(p) && t.length >= p.length + 3) {
                    t = t.substring(p.length)
                    break
                }
            }
            repeat(2) {
                if (t.length >= 5 && (t.endsWith("ون") || t.endsWith("ين") || t.endsWith("ان") || t.endsWith("ات"))) {
                    t = t.substring(0, t.length - 2)
                } else if (t.length >= 4 && (t.endsWith("ه") || t.endsWith("ا"))) {
                    t = t.substring(0, t.length - 1)
                }
            }
            return numbers[t] ?: t
        }
        val synGroups = listOf(
            listOf("امم", "والده", "والدته", "والدتها"),
            listOf("ابب", "والد"),
            listOf("توفي", "مات", "وفاه", "وفاته", "توفيت", "ماتت", "وفاتها", "اتوفي", "انتقل", "رحل", "انتقال", "رحيل"),
            listOf("مدينه", "طيبه", "يثرب", "طابه"),
            listOf("ولد", "ولادته", "ميلاده", "ميلاد", "مولد", "مولده", "ولدت", "اتولد", "اتولدت"),
            listOf("غزوه", "معركه", "غزوات", "معارك"),
            listOf("قائد", "قاده", "امير", "قائدا"),
            listOf("شهيد", "استشهد", "شهداء", "استشهدوا", "استشهادهم"),
            listOf("نزل", "نزلت", "انزلت", "نزول", "انزل"),
            listOf("لقب", "لقبه", "يلقب", "سمي", "يسمي", "تسميه", "لقبت"),
            listOf("بني", "بناء", "شيد", "اسس"),
            listOf("غار", "كهف"),
            listOf("هاجر", "هجره", "هجرته", "هاجروا"),
            listOf("تزوج", "تزوجها", "زواج", "زواجه", "تزوجت", "اتجوز", "جواز"),
            listOf("زوجه", "زوجته", "زوجات", "مرات")
        )
        val syn = synGroups.flatMap { g -> g.drop(1).map { it to g[0] } }.toMap()
        val synStem = synGroups.flatMap { g -> g.drop(1).map { stem(it) to stem(g[0]) } }.toMap()
        val stop = setOf(
            "في", "من", "ما", "هو", "هي", "هم", "الذي", "التي", "الذين", "ان", "علي", "الي", "عن", "مع", "كان", "كانت",
            "كم", "اي", "لماذا", "كيف", "ماذا", "هل", "اسم", "هذا", "هذه", "ذلك", "تلك", "قد", "ثم", "او", "لا", "بين",
            "عند", "بعد", "قبل", "حتي", "كل", "بما", "لم", "لن", "ايضا", "ومن", "وما", "التالي", "التاليه", "يعد", "تعد",
            "متي", "ايه", "ايش", "مين", "فين", "امتي", "ليه", "ازاي", "كام", "دي", "ده", "اللي", "بتاع", "ديه", "دول", "قولي",
            "السوال", "السال", "عشان", "يعني", "كده", "كدا", "برضو", "برضه", "لسه", "دلوقتي", "عايز", "خالص", "شو", "مو", "وش", "شنو", "شلون", "وين", "ليش", "هيك", "كمان", "الصحيحه", "الصحيح", "اختر", "هوالذي", "اول", "الاول",
            "مما", "يلي", "الاتي", "الاتيه", "الاجابه", "اجابه", "اجابات", "اختيار", "اختيارات", "ممايلي", "حدد", "اختار", "واحده", "واحد", "يأتي", "ياتي", "يعتبر", "تعتبر", "له", "لها", "لهم"
        )
        val stopStem = setOf("نبي", "نبوي", "رسول", "محمد", "صحابي", "اسم", "عام", "سنه", "هجري", "هجره")
        fun content(normd: String): Set<String> {
            val out = LinkedHashSet<String>()
            for (tok0 in normd.split(' ')) {
                val tok = syn[tok0] ?: tok0
                if (tok.length < 2 && tok.none { it.isDigit() }) continue
                if (tok in stop) continue
                var s = stem(tok)
                s = synStem[s] ?: s
                if (s.isNotEmpty() && s !in stopStem) out.add(s)
            }
            return out
        }
        fun grams(s: String): Set<String> {
            val t = " $s "
            if (t.length < 3) return setOf(t)
            val out = LinkedHashSet<String>()
            for (i in 0..t.length - 3) out.add(t.substring(i, i + 3))
            return out
        }
        val slurper = groovy.json.JsonSlurper()
        val files = assetsDir.listFiles { f -> f.name == "questions.json" || (f.name.startsWith("questions_extra") && f.name.endsWith(".json")) }!!
            .sortedBy { it.name }
        val sb = StringBuilder()
        var rows = 0
        for (file in files) {
            val arr = slurper.parse(file, "UTF-8") as List<*>
            for (o0 in arr) {
                val o = o0 as Map<*, *>
                val id = o["id"]
                val cat = (o["category"] ?: "").toString()
                val qEn = norm((o["q_en"] ?: "").toString())
                val aEn = norm((o["a_en"] ?: "").toString())
                fun strs(k: String) = ((o[k] ?: emptyList<Any>()) as List<*>).map { norm(it.toString()) }
                val qAr = strs("q_ar")
                val aAr = strs("a_ar")
                val must = strs("must")
                val aKw = strs("a_kw")
                if (qAr.isEmpty()) continue
                val aAll = aAr + listOf(aEn).filter { it.isNotEmpty() }
                val cols = listOf(
                    id.toString(), cat, qEn, aEn,
                    qAr.joinToString("\u0001"),
                    aAr.joinToString("\u0001"),
                    must.joinToString("\u0001"),
                    aKw.joinToString("\u0001"),
                    qAr.joinToString("\u0001") { content(it).joinToString(" ") },
                    aAll.joinToString("\u0001") { content(it).joinToString(" ") },
                    qAr.joinToString("\u0001") { grams(it).joinToString("\u0002") }
                )
                if (cols.any { it.contains('\t') || it.contains('\n') }) continue
                sb.append(cols.joinToString("\t")).append('\n')
                rows++
            }
        }
        out.writeText(sb.toString(), Charsets.UTF_8)
        logger.lifecycle("bank_index.txt: $rows rows, ${out.length()} bytes")
    }
}
tasks.matching { it.name == "preBuild" || it.name == "testDebugUnitTest" }.configureEach { dependsOn("generateBankIndex") }

tasks.withType<Test>().configureEach { testLogging { showStandardStreams = true } }
