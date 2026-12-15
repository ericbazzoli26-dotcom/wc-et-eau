package fr.wceau.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Base de depart : OpenStreetMap (via l'API Overpass).
 * C'est la base ouverte la plus complete au monde pour les toilettes publiques
 * (amenity=toilets) et les points d'eau (amenity=drinking_water, fontaines potables, sources...).
 * Donnees (c) contributeurs OpenStreetMap, licence ODbL.
 */
object OsmRepository {

    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter"
    )

    suspend fun fetch(south: Double, west: Double, north: Double, east: Double): List<Place> =
        withContext(Dispatchers.IO) {
            val bbox = "$south,$west,$north,$east"
            val query = """[out:json][timeout:25];
(
  nwr["amenity"="toilets"]($bbox);
  nwr["amenity"="drinking_water"]($bbox);
  nwr["amenity"="fountain"]["drinking_water"="yes"]($bbox);
  nwr["natural"="spring"]["drinking_water"="yes"]($bbox);
  nwr["man_made"="water_tap"]["drinking_water"="yes"]($bbox);
);
out center tags 600;"""
            var last: Exception? = null
            for (url in endpoints) {
                try {
                    return@withContext parse(post(url, query))
                } catch (e: Exception) {
                    last = e
                }
            }
            throw last ?: IOException("Overpass indisponible")
        }

    private fun post(url: String, query: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 40000
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", "WCEau/1.0 (Android; app communautaire toilettes et points d'eau)")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use {
                it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code != 200) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: String): List<Place> {
        val arr = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Place>(arr.length())
        for (i in 0 until arr.length()) {
            val el = arr.getJSONObject(i)
            val tags = el.optJSONObject("tags") ?: JSONObject()
            val lat: Double
            val lon: Double
            if (el.has("lat") && el.has("lon")) {
                lat = el.getDouble("lat")
                lon = el.getDouble("lon")
            } else {
                val c = el.optJSONObject("center") ?: continue
                lat = c.getDouble("lat")
                lon = c.getDouble("lon")
            }
            val kind = if (tags.strOrNull("amenity") == "toilets") Kind.TOILETS else Kind.WATER
            out.add(
                Place(
                    id = "osm:" + el.getString("type") + "/" + el.getLong("id"),
                    kind = kind,
                    lat = lat,
                    lon = lon,
                    name = tags.strOrNull("name"),
                    description = tags.strOrNull("description") ?: tags.strOrNull("note"),
                    fee = yesNo(tags.strOrNull("fee")),
                    wheelchair = yesNo(tags.strOrNull("wheelchair")),
                    potable = if (kind == Kind.WATER) tags.strOrNull("drinking_water") != "no" else null,
                    community = false,
                    openingHours = tags.strOrNull("opening_hours")
                )
            )
        }
        return out
    }

    private fun yesNo(v: String?): Boolean? = when (v) {
        "yes" -> true
        "no" -> false
        else -> null
    }
}
