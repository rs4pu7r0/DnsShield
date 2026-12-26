package com.dnsshield

import android.content.Context

object Store {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("dnsshield", Context.MODE_PRIVATE)
    fun str(c: Context, k: String, d: String = "") = p(c).getString(k, d) ?: d
    fun bool(c: Context, k: String, d: Boolean = false) = p(c).getBoolean(k, d)
    fun has(c: Context, k: String) = p(c).contains(k)
    fun put(c: Context, k: String, v: Any) {
        val e = p(c).edit()
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            else -> e.putString(k, v.toString())
        }
        e.apply()
    }
    fun list(c: Context, k: String): List<String> = str(c, k).split("\n").filter { it.isNotBlank() }
    fun putList(c: Context, k: String, v: List<String>) = put(c, k, v.joinToString("\n"))
}
