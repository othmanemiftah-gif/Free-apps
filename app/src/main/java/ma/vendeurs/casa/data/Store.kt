package ma.vendeurs.casa.data

import android.content.Context

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("vendeurs_casa", Context.MODE_PRIVATE)

    data class Cache(val vendors: List<Vendor>, val time: Long, val label: String)

    fun saveCache(vendors: List<Vendor>, label: String) {
        prefs.edit()
            .putString(KEY_CACHE, Vendor.listToJson(vendors))
            .putLong(KEY_CACHE_TIME, System.currentTimeMillis())
            .putString(KEY_CACHE_LABEL, label)
            .apply()
    }

    fun loadCache(): Cache? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        val vendors = Vendor.listFromJson(raw)
        if (vendors.isEmpty()) return null
        return Cache(vendors, prefs.getLong(KEY_CACHE_TIME, 0L), prefs.getString(KEY_CACHE_LABEL, "").orEmpty())
    }

    fun myVendors(): List<Vendor> = Vendor.listFromJson(prefs.getString(KEY_MINE, null))

    fun addMyVendor(vendor: Vendor) {
        val list = myVendors().toMutableList()
        list.add(0, vendor)
        prefs.edit().putString(KEY_MINE, Vendor.listToJson(list)).apply()
    }

    fun removeMyVendor(id: String) {
        val list = myVendors().filterNot { it.id == id }
        prefs.edit().putString(KEY_MINE, Vendor.listToJson(list)).apply()
    }

    /** Adresses email ajoutées à la main, par identifiant de vendeur. */
    fun vendorEmails(): Map<String, String> {
        val raw = prefs.getString(KEY_EMAILS, null) ?: return emptyMap()
        return try {
            val json = org.json.JSONObject(raw)
            val out = HashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                out[key] = json.optString(key)
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun saveVendorEmail(vendorId: String, email: String) {
        val json = org.json.JSONObject()
        vendorEmails().forEach { (key, value) -> json.put(key, value) }
        json.put(vendorId, email)
        prefs.edit().putString(KEY_EMAILS, json.toString()).apply()
    }

    private companion object {
        const val KEY_CACHE = "cache_vendors"
        const val KEY_CACHE_TIME = "cache_time"
        const val KEY_CACHE_LABEL = "cache_label"
        const val KEY_MINE = "my_vendors"
        const val KEY_EMAILS = "vendor_emails"
    }
}
