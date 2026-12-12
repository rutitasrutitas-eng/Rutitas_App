package mx.edu.uttt.rutitas.network

import android.content.SharedPreferences

/** SharedPreferences en memoria para pruebas JVM, con fallas simuladas de lectura y de escritura. */
class FakeSharedPreferences : SharedPreferences {
    val data = linkedMapOf<String, Any?>()
    @Volatile var failCommits = false
    @Volatile var failReads = false

    private fun read(): Map<String, Any?> { if (failReads) throw IllegalStateException("lectura simulada fallida"); return data }
    private fun value(key: String?): Any? { val m = read(); return if (key == null) null else m[key] }

    override fun getAll(): MutableMap<String, *> = HashMap(read())
    override fun getString(key: String?, defValue: String?): String? = value(key) as String? ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        value(key) as MutableSet<String>? ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = value(key) as Int? ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = value(key) as Long? ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = value(key) as Float? ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = value(key) as Boolean? ?: defValue
    override fun contains(key: String?): Boolean { val m = read(); return key != null && m.containsKey(key) }
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val puts = linkedMapOf<String, Any?>()
        private val removes = linkedSetOf<String>()
        private var clearAll = false
        override fun putString(key: String?, value: String?) = apply { puts[key!!] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { puts[key!!] = values }
        override fun putInt(key: String?, value: Int) = apply { puts[key!!] = value }
        override fun putLong(key: String?, value: Long) = apply { puts[key!!] = value }
        override fun putFloat(key: String?, value: Float) = apply { puts[key!!] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { puts[key!!] = value }
        override fun remove(key: String?) = apply { removes += key!! }
        override fun clear() = apply { clearAll = true }
        override fun commit(): Boolean {
            if (failCommits) return false
            if (clearAll) data.clear()
            removes.forEach { data.remove(it) }
            data.putAll(puts)
            return true
        }
        override fun apply() { commit() }
    }
}
