package com.partsez.kitapchy.data

import android.content.Context
import java.time.LocalDate

class Stats(context: Context) {
    private val prefs = context.getSharedPreferences("statistika", Context.MODE_PRIVATE)
    var goal: Int
        get() = prefs.getInt("goal", 500)
        set(v) = prefs.edit().putInt("goal", v).apply()
    fun day(d: LocalDate = LocalDate.now()) = prefs.getInt(d.toString(), 0)
    fun add(words: Int) {
        if (words != 0) prefs.edit().putInt(LocalDate.now().toString(), maxOf(0, day() + words)).apply()
    }
}
