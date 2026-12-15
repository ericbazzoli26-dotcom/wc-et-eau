package fr.wceau.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class Kind(val key: String, val emoji: String, val label: String) {
    TOILETS("toilets", "🚻", "Toilettes"),
    WATER("water", "💧", "Point d'eau");

    companion object {
        fun fromKey(k: String?): Kind = values().firstOrNull { it.key == k } ?: TOILETS
    }
}

data class Place(
    val id: String,
    val kind: Kind,
    val lat: Double,
    val lon: Double,
    val name: String?,
    val description: String?,
    val fee: Boolean?,
    val wheelchair: Boolean?,
    val potable: Boolean?,
    val community: Boolean,
    val openingHours: String? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind.key)
        .put("lat", lat)
        .put("lon", lon)
        .put("name", name)
        .put("description", description)
        .put("fee", fee)
        .put("wheelchair", wheelchair)
        .put("potable", potable)
        .put("community", community)
        .put("openingHours", openingHours)

    companion object {
        fun fromJson(j: JSONObject): Place = Place(
            id = j.getString("id"),
            kind = Kind.fromKey(j.optString("kind")),
            lat = j.getDouble("lat"),
            lon = j.getDouble("lon"),
            name = j.strOrNull("name"),
            description = j.strOrNull("description"),
            fee = j.boolOrNull("fee"),
            wheelchair = j.boolOrNull("wheelchair"),
            potable = j.boolOrNull("potable"),
            community = j.optBoolean("community", false),
            openingHours = j.strOrNull("openingHours")
        )
    }
}

fun JSONObject.strOrNull(key: String): String? =
    if (isNull(key)) null else optString(key, "").takeIf { it.isNotBlank() }

fun JSONObject.boolOrNull(key: String): Boolean? =
    if (isNull(key)) null else optBoolean(key)

/** Distance en metres entre deux points GPS (formule de haversine). */
fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

/** Memorise sur le telephone les points OpenStreetMap deja vus (utile hors connexion). */
object PlaceCache {
    private const val FILE = "osm_cache.json"

    fun save(dir: File, places: Collection<Place>) {
        try {
            val arr = JSONArray()
            for (p in places) arr.put(p.toJson())
            File(dir, FILE).writeText(arr.toString())
        } catch (e: Exception) {
            // le cache est facultatif
        }
    }

    fun load(dir: File): List<Place> {
        return try {
            val f = File(dir, FILE)
            if (!f.exists()) return emptyList()
            val arr = JSONArray(f.readText())
            val out = ArrayList<Place>(arr.length())
            for (i in 0 until arr.length()) out.add(Place.fromJson(arr.getJSONObject(i)))
            out
        } catch (e: Exception) {
            emptyList()
        }
    }
}
