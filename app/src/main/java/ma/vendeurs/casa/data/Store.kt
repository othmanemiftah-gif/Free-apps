package ma.vendeurs.casa.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("vendeurs_casa", Context.MODE_PRIVATE)

    data class Cache(val vendors: List<Vendor>, val time: Long, val label: String)

    data class Discussion(
        val vendorId: String,
        val vendorName: String,
        val channel: String,
        val text: String,
        val time: Long
    )

    // ---------- Accès du propriétaire ----------

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN, null).isNullOrBlank()

    fun setPin(pin: String) {
        prefs.edit().putString(KEY_PIN, hash(pin)).apply()
    }

    fun checkPin(pin: String): Boolean {
        val saved = prefs.getString(KEY_PIN, null) ?: return false
        return saved == hash(pin)
    }

    fun ownerName(): String = prefs.getString(KEY_OWNER_NAME, null).orEmpty().ifBlank { "Miftah" }

    fun setOwnerName(name: String) {
        prefs.edit().putString(KEY_OWNER_NAME, name.trim()).apply()
    }

    fun defaultRadiusKm(): Int = prefs.getInt(KEY_DEFAULT_RADIUS, 3).coerceIn(1, 10)

    fun setDefaultRadiusKm(km: Int) {
        prefs.edit().putInt(KEY_DEFAULT_RADIUS, km).apply()
    }

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(pin.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    // ---------- Liste mise en cache ----------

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

    // ---------- Mes vendeurs ----------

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

    // ---------- Emails ajoutés à la main ----------

    /** Adresses email ajoutées à la main, par identifiant de vendeur. */
    fun vendorEmails(): Map<String, String> {
        val raw = prefs.getString(KEY_EMAILS, null) ?: return emptyMap()
        return try {
            val json = JSONObject(raw)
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
        val json = JSONObject()
        vendorEmails().forEach { (key, value) -> json.put(key, value) }
        json.put(vendorId, email)
        prefs.edit().putString(KEY_EMAILS, json.toString()).apply()
    }

    // ---------- Discussions avec les vendeurs ----------

    fun discussions(vendorId: String): List<Discussion> =
        allDiscussions().filter { it.vendorId == vendorId }.sortedBy { it.time }

    fun addDiscussion(vendorId: String, vendorName: String, channel: String, text: String) {
        val list = allDiscussions().toMutableList()
        list.add(
            Discussion(
                vendorId = vendorId,
                vendorName = vendorName,
                channel = channel,
                text = text.trim(),
                time = System.currentTimeMillis()
            )
        )
        saveAllDiscussions(list)
    }

    fun clearDiscussions(vendorId: String) {
        saveAllDiscussions(allDiscussions().filterNot { it.vendorId == vendorId })
    }

    /** Vendeurs qui ont une discussion enregistrée, du plus récent au plus ancien. */
    fun discussionVendors(): List<Pair<String, String>> =
        allDiscussions()
            .sortedByDescending { it.time }
            .distinctBy { it.vendorId }
            .map { it.vendorId to it.vendorName }

    fun discussionCount(vendorId: String): Int = allDiscussions().count { it.vendorId == vendorId }

    private fun allDiscussions(): List<Discussion> {
        val raw = prefs.getString(KEY_DISCUSSIONS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Discussion>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val text = o.optString("text")
                if (text.isBlank()) continue
                out.add(
                    Discussion(
                        vendorId = o.optString("vendorId"),
                        vendorName = o.optString("vendorName", "Vendeur"),
                        channel = o.optString("channel", "Note"),
                        text = text,
                        time = o.optLong("time", 0L)
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveAllDiscussions(list: List<Discussion>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("vendorId", d.vendorId)
                    put("vendorName", d.vendorName)
                    put("channel", d.channel)
                    put("text", d.text)
                    put("time", d.time)
                }
            )
        }
        prefs.edit().putString(KEY_DISCUSSIONS, arr.toString()).apply()
    }

    private companion object {
        const val KEY_CACHE = "cache_vendors"
        const val KEY_CACHE_TIME = "cache_time"
        const val KEY_CACHE_LABEL = "cache_label"
        const val KEY_MINE = "my_vendors"
        const val KEY_EMAILS = "vendor_emails"
        const val KEY_PIN = "owner_pin"
        const val KEY_OWNER_NAME = "owner_name"
        const val KEY_DEFAULT_RADIUS = "default_radius"
        const val KEY_DISCUSSIONS = "discussions"
    }
}
