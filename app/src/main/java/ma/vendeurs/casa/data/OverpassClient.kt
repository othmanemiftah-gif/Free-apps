package ma.vendeurs.casa.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Un seul appel Overpass par recherche, sans clé API.
 * Endpoint public gratuit.
 */
object OverpassClient {

    /** Plusieurs serveurs publics : si l'un tombe (erreur 502), on essaie le suivant. */
    private val ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
    )
    private const val CONNECT_TIMEOUT = 20_000
    private const val READ_TIMEOUT = 45_000

    class SearchException(message: String) : IOException(message)

    fun buildQuery(lat: Double, lon: Double, radiusMeters: Int): String {
        val around = "around:$radiusMeters,${format(lat)},${format(lon)}"
        val contact = "[~\"^(phone|contact:phone|contact:mobile|email|contact:email)$\"~\".\"]"
        return buildString {
            appendLine("[out:json][timeout:40];")
            appendLine("(")
            appendLine("  nwr($around)[\"shop\"]$contact;")
            appendLine("  nwr($around)[\"amenity\"]$contact;")
            appendLine("  nwr($around)[\"craft\"]$contact;")
            appendLine("  nwr($around)[\"office\"]$contact;")
            appendLine(");")
            appendLine("out center;")
        }.trim()
    }

    private fun format(v: Double): String = String.format(java.util.Locale.US, "%.6f", v)

    /** Bloquant : à appeler depuis un thread de fond. */
    fun search(lat: Double, lon: Double, radiusMeters: Int): List<Vendor> {
        val query = buildQuery(lat, lon, radiusMeters)
        var lastError: SearchException? = null
        for (endpoint in ENDPOINTS) {
            try {
                return searchOn(endpoint, query, lat, lon)
            } catch (e: SearchException) {
                lastError = e
                // On passe au serveur suivant : 502, 503, 504, 429 ou réponse illisible.
            }
        }
        throw lastError ?: SearchException("Le service ne répond pas. Réessayez plus tard.")
    }

    private fun searchOn(endpoint: String, query: String, lat: Double, lon: Double): List<Vendor> {
        val body = "data=" + URLEncoder.encode(query, "UTF-8")
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VendeursCasa/1.1 (Android)")
        }

        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 429) {
                throw SearchException("Le service est très occupé. Attendez une minute, puis réessayez.")
            }
            if (code == 504 || code == 503 || code == 502) {
                throw SearchException("Le service met trop de temps à répondre. Réduisez le rayon et réessayez.")
            }
            if (code != 200) {
                throw SearchException("Le service a refusé la demande (code $code). Réessayez plus tard.")
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (text.contains("\"error\"") && !text.contains("\"elements\"")) {
                throw SearchException("Le service a renvoyé une erreur. Réessayez dans un instant.")
            }
            return try {
                parse(text, lat, lon)
            } catch (e: org.json.JSONException) {
                throw SearchException("Le service a renvoyé une réponse illisible. Réessayez dans un instant.")
            }
        } catch (e: SearchException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw SearchException("La connexion est trop lente. Vérifiez votre réseau et réessayez.")
        } catch (e: UnknownHostException) {
            throw SearchException("Pas d'internet. Vérifiez votre connexion et réessayez.")
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: String, lat: Double, lon: Double): List<Vendor> {
        val root = JSONObject(json)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Vendor>(elements.length())
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tagsJson = el.optJSONObject("tags") ?: continue
            val tags = HashMap<String, String>()
            val keys = tagsJson.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                tags[k] = tagsJson.optString(k)
            }

            val phone = Phone.first(
                tags["phone"] ?: tags["contact:phone"] ?: tags["contact:mobile"]
                ?: tags["mobile"] ?: tags["contact:whatsapp"] ?: ""
            )
            val email = (tags["email"] ?: tags["contact:email"] ?: "").trim()
            if (Phone.digits(phone).isEmpty() && !email.contains("@")) continue

            var vLat = el.optDouble("lat", Double.NaN)
            var vLon = el.optDouble("lon", Double.NaN)
            if (vLat.isNaN() || vLon.isNaN()) {
                val center = el.optJSONObject("center")
                if (center != null) {
                    vLat = center.optDouble("lat", Double.NaN)
                    vLon = center.optDouble("lon", Double.NaN)
                }
            }
            val hasPos = !vLat.isNaN() && !vLon.isNaN()
            val distance = if (hasPos) haversine(lat, lon, vLat, vLon).toInt() else -1

            val category = Categories.classify(tags)
            val name = (tags["name"] ?: tags["name:fr"] ?: tags["name:ar"] ?: tags["brand"]
                ?: tags["operator"] ?: "").trim().ifEmpty { "Vendeur sans nom ($category)" }

            val id = "osm:${el.optString("type", "node")}/${el.optString("id")}"
            out.add(
                Vendor(
                    id = id,
                    name = name,
                    category = category,
                    address = buildAddress(tags),
                    phone = phone,
                    email = email,
                    website = tags["website"] ?: tags["contact:website"] ?: "",
                    lat = if (hasPos) vLat else 0.0,
                    lon = if (hasPos) vLon else 0.0,
                    distanceMeters = distance,
                    neighborhood = tags["addr:suburb"] ?: tags["addr:district"] ?: ""
                )
            )
        }
        return out
    }

    private fun buildAddress(tags: Map<String, String>): String {
        tags["addr:full"]?.takeIf { it.isNotBlank() }?.let { return it }
        val street = listOfNotNull(
            tags["addr:housenumber"]?.takeIf { it.isNotBlank() },
            tags["addr:street"]?.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        val city = tags["addr:city"] ?: tags["addr:town"] ?: "Casablanca"
        val suburb = tags["addr:suburb"] ?: tags["addr:district"] ?: tags["addr:neighbourhood"]
        val parts = ArrayList<String>()
        if (street.isNotBlank()) parts.add(street)
        if (!suburb.isNullOrBlank()) parts.add(suburb)
        parts.add(city)
        if (tags["addr:postcode"]?.isNotBlank() == true) parts.add(tags["addr:postcode"]!!)
        return if (street.isBlank() && suburb.isNullOrBlank()) {
            "$city (adresse non précisée sur OpenStreetMap)"
        } else parts.joinToString(", ")
    }

    fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}
