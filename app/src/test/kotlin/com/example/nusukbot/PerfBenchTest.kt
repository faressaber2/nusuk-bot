package com.example.nusukbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Timing of one question decision: whole-library scan (old) vs candidate scan (now), full bank and Madinah view. */
class PerfBenchTest {
    private fun load(): Bank {
        val entries = ArrayList<Entry>()
        val qs = ArrayList<List<Set<String>>>()
        val ass = ArrayList<List<Set<String>>>()
        for (line in File("src/main/assets/bank_index.txt").readLines(Charsets.UTF_8)) {
            if (line.isEmpty()) continue
            val f = line.split('\t')
            if (f.size < 11) continue
            val id = f[0].toIntOrNull() ?: continue
            val qAr = f[4].split('\u0001').filter { it.isNotEmpty() }
            val aAr = f[5].split('\u0001').filter { it.isNotEmpty() }
            if (qAr.isEmpty() || aAr.isEmpty()) continue
            entries.add(Entry(id, f[2], f[3], qAr, aAr, f[6].split('\u0001').filter { it.isNotEmpty() }, f[7].split('\u0001').filter { it.isNotEmpty() }, f[1]))
            qs.add(f[8].split('\u0001').map { v -> v.split(' ').filter { it.isNotEmpty() }.toSet() })
            ass.add(f[9].split('\u0001').map { v -> v.split(' ').filter { it.isNotEmpty() }.toSet() })
            val tri = f[10].split('\u0001')
            for (i in qAr.indices) if (i < tri.size && tri[i].isNotEmpty()) Matcher.seedGrams(qAr[i], tri[i].split('\u0002').filter { it.isNotEmpty() }.toSet())
        }
        return Bank(entries, qs, ass)
    }

    private class Q(val q: String, val opts: List<String>)

    private fun samples(): List<Q> {
        val rows = File("src/main/assets/bank_index.txt").readLines(Charsets.UTF_8).filter { it.isNotEmpty() }.map { it.split('\t') }.filter { it.size >= 11 }
        val out = ArrayList<Q>()
        var i = 7
        while (out.size < 60 && i < rows.size) {
            val r = rows[i]
            val q = r[4].split('\u0001').firstOrNull { it.isNotEmpty() }
            val a = r[5].split('\u0001').firstOrNull { it.isNotEmpty() }
            if (q != null && a != null) {
                val words = q.split(' ')
                val qq = if (words.size > 3) words.dropLast(1).joinToString(" ") else q
                val o = listOf(a, rows[(i + 101) % rows.size][5].split('\u0001')[0], rows[(i + 777) % rows.size][5].split('\u0001')[0], rows[(i + 1999) % rows.size][5].split('\u0001')[0])
                out.add(Q(qq, o))
            }
            i += 151
        }
        return out
    }

    private fun run(b: Bank, qs: List<Q>, full: Boolean): Pair<Double, List<String>> {
        b.forceFull = full
        val picks = ArrayList<String>()
        val t0 = System.nanoTime()
        for (q in qs) {
            val d = b.decide(q.q, q.opts)
            picks.add(if (d is Decision.Pick) "P${d.index}" else "U")
        }
        val ms = (System.nanoTime() - t0) / 1e6 / qs.size
        b.forceFull = false
        return ms to picks
    }

    @Test
    fun perQuestionTime() {
        val tl = System.nanoTime()
        val bank = load()
        println("PERFBENCH index parse (JVM, one-time at start) = ${(System.nanoTime() - tl) / 1000000} ms")
        val mad = bank.onlyMadinah()
        val qs = samples()
        run(bank, qs.take(5), true); run(bank, qs.take(5), false) // warm-up
        val rf = run(bank, qs, true)
        val rn = run(bank, qs, false)
        val mf = run(mad, qs, true)
        val mn = run(mad, qs, false)
        println("PERFBENCH bank=${bank.size} madinah=${mad.size} questions=${qs.size}")
        println("PERFBENCH full-bank   old(full scan) ms/q = ${"%.2f".format(rf.first)}   new(candidates) ms/q = ${"%.2f".format(rn.first)}")
        println("PERFBENCH madinah     old(full scan) ms/q = ${"%.2f".format(mf.first)}   new(candidates) ms/q = ${"%.2f".format(mn.first)}")
        var same = 0
        for (i in rf.second.indices) { if (rf.second[i] == rn.second[i]) same++ else println("PERFBENCH DIFF q='${qs[i].q}' old=${rf.second[i]} new=${rn.second[i]}") }
        println("PERFBENCH same answer old vs new: $same / ${qs.size}")
        assertTrue(qs.size >= 30)
    }
}
