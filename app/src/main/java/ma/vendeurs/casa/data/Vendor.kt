package ma.vendeurs.casa.data

import org.json.JSONArray
import org.json.JSONObject

data class Vendor(
    val id: String,
    val name: String,
    val category: String,
    val address: String,
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val distanceMeters: Int = -1,
    val note: String = "",
    val mine: Boolean = false,
    val neighborhood: String = ""
) {
    val internationalPhone: String get() = Phone.toInternational(phone)
    val hasPhone: Boolean get() = Phone.digits(phone).isNotEmpty()
    val hasEmail: Boolean get() = email.contains("@")
    val hasPosition: Boolean get() = lat != 0.0 || lon != 0.0

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("category", category)
        put("address", address)
        put("phone", phone)
        put("email", email)
        put("website", website)
        put("lat", lat)
        put("lon", lon)
        put("distance", distanceMeters)
        put("note", note)
        put("mine", mine)
        put("neighborhood", neighborhood)
    }

    companion object {
        fun fromJson(o: JSONObject): Vendor = Vendor(
            id = o.optString("id"),
            name = o.optString("name"),
            category = o.optString("category", Categories.OTHER),
            address = o.optString("address"),
            phone = o.optString("phone"),
            email = o.optString("email"),
            website = o.optString("website"),
            lat = o.optDouble("lat", 0.0),
            lon = o.optDouble("lon", 0.0),
            distanceMeters = o.optInt("distance", -1),
            note = o.optString("note"),
            mine = o.optBoolean("mine", false),
            neighborhood = o.optString("neighborhood")
        )

        fun listToJson(list: List<Vendor>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<Vendor> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<Vendor>(arr.length())
                for (i in 0 until arr.length()) {
                    out.add(fromJson(arr.getJSONObject(i)))
                }
                out
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}

object Categories {
    const val ALL = "Tout"
    const val HERBS = "Herboristerie et épices"
    const val FOOD = "Alimentation"
    const val FISH = "Poissonnerie"
    const val BAKERY = "Boulangerie"
    const val CAFE = "Restaurant et café"
    const val OTHER = "Autre"

    val labels = listOf(ALL, HERBS, FOOD, FISH, BAKERY, CAFE, OTHER)

    private val herbsKeys = setOf("herbalist", "spices", "tea", "health_food", "nutrition_supplements")
    private val foodKeys = setOf(
        "supermarket", "convenience", "greengrocer", "butcher", "food", "general", "beverages",
        "deli", "cheese", "dairy", "frozen_food", "grocery", "kiosk", "farm", "wholesale",
        "vacant", "variety_store", "department_store", "mall", "alcohol", "wine", "water"
    )
    private val fishKeys = setOf("seafood", "fishmonger", "fish", "fishing")
    private val bakeryKeys = setOf("bakery", "pastry", "confectionery", "pastry_shop")
    private val cafeKeys = setOf("restaurant", "cafe", "fast_food", "food_court", "bar", "pub", "ice_cream", "canteen")

    fun classify(tags: Map<String, String>): String {
        val shop = tags["shop"].orEmpty().lowercase()
        val amenity = tags["amenity"].orEmpty().lowercase()
        val craft = tags["craft"].orEmpty().lowercase()
        val name = (tags["name"] ?: tags["name:fr"] ?: "").lowercase()

        if (shop in herbsKeys || craft in setOf("herbalist", "spices") || name.contains("herbor") ||
            name.contains("épice") || name.contains("epice") || name.contains("عطار")
        ) return HERBS

        if (shop in fishKeys || amenity == "seafood" || name.contains("poisson")) return FISH
        if (shop in bakeryKeys || name.contains("boulanger") || name.contains("pâtiss") || name.contains("patiss")) return BAKERY
        if (shop in cafeKeys || amenity in cafeKeys) return CAFE
        if (shop in foodKeys || shop == "marketplace" || amenity == "marketplace") return FOOD
        if (craft.isNotEmpty() && shop.isEmpty() && amenity.isEmpty()) return OTHER
        return OTHER
    }
}

object Phone {
    fun digits(raw: String): String = raw.filter { it.isDigit() }

    fun first(raw: String): String {
        if (raw.isBlank()) return ""
        val cleaned = raw.replace("\u00A0", " ")
        val parts = cleaned.split(";", ",", "/", " and ")
        for (p in parts) {
            if (digits(p).length >= 6) return p.trim()
        }
        return cleaned.trim()
    }

    fun toInternational(raw: String): String {
        var d = digits(first(raw))
        if (d.isEmpty()) return ""
        if (d.startsWith("00")) d = d.substring(2)
        if (d.startsWith("212")) return "+$d"
        if (d.startsWith("0")) return "+212" + d.substring(1)
        if (d.length == 9) return "+212$d"
        return "+$d"
    }

    fun forDial(raw: String): String = toInternational(raw)

    fun forWhatsapp(raw: String): String = digits(toInternational(raw))
}
