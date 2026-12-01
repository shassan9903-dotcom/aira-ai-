package com.aira.assistant

import android.content.Context

/** Aira ki yaaddasht: naam, rishtay, pasand... app band hone ke baad bhi yaad rehti hai. */
object Memory {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("aira_memory", Context.MODE_PRIVATE)
    fun put(c: Context, k: String, v: String) { p(c).edit().putString(k.lowercase().trim(), v).apply() }
    fun dump(c: Context): String = p(c).all.entries.joinToString("\n") { "${it.key}: ${it.value}" }
}
