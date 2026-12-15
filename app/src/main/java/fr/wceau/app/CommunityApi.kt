package fr.wceau.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ApiException(message: String, val code: Int) : Exception(message)

/**
 * Partie communautaire : comptes + points ajoutes par les utilisateurs.
 * Backend = Supabase (Postgres + authentification), appele en HTTPS "pur", sans bibliotheque.
 */
object CommunityApi {

    val configured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    private val base: String
        get() = BuildConfig.SUPABASE_URL.trim().trimEnd('/')

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        headers: Map<String, String> = emptyMap()
    ): String {
        val conn = URL(base + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code >= 400) throw ApiException(friendly(text, code), code)
            return text
        } catch (e: IOException) {
            throw ApiException("Reseau indisponible. Verifie ta connexion.", 0)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseMessage(body: String): String? {
        return try {
            val j = JSONObject(body)
            listOf("msg", "message", "error_description", "error")
                .map { j.optString(it, "") }
                .firstOrNull { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun friendly(body: String, code: Int): String {
        val raw = parseMessage(body) ?: "Erreur $code"
        val l = raw.lowercase()
        return when {
            "invalid login" in l -> "E-mail ou mot de passe incorrect."
            "already registered" in l || "already been registered" in l -> "Un compte existe déjà avec cet e-mail."
            "not confirmed" in l -> "E-mail pas encore confirmé : clique sur le lien reçu par mail."
            "password" in l && "least" in l -> "Mot de passe trop court (6 caractères minimum)."
            "rate limit" in l -> "Trop de tentatives, réessaie dans quelques minutes."
            "jwt" in l -> "Session expirée, reconnecte-toi."
            else -> raw
        }
    }

    private fun saveSession(json: JSONObject): Boolean {
        val at = json.optString("access_token", "")
        if (at.isBlank()) return false
        Session.accessToken = at
        Session.refreshToken = json.optString("refresh_token", "")
        Session.email = json.optJSONObject("user")?.optString("email", "")
        return true
    }

    /** true = connecte directement ; false = il faut d'abord confirmer l'e-mail. */
    fun signUp(email: String, password: String): Boolean {
        val body = JSONObject().put("email", email).put("password", password).toString()
        return saveSession(JSONObject(request("POST", "/auth/v1/signup", body)))
    }

    fun signIn(email: String, password: String) {
        val body = JSONObject().put("email", email).put("password", password).toString()
        val ok = saveSession(JSONObject(request("POST", "/auth/v1/token?grant_type=password", body)))
        if (!ok) throw ApiException("Connexion impossible.", 400)
    }

    private fun refresh(): Boolean {
        val rt = Session.refreshToken
        if (rt.isNullOrBlank()) return false
        return try {
            val body = JSONObject().put("refresh_token", rt).toString()
            saveSession(JSONObject(request("POST", "/auth/v1/token?grant_type=refresh_token", body)))
        } catch (e: ApiException) {
            Session.clear()
            false
        }
    }

    private fun withAuth(block: (String) -> String): String {
        val t = Session.accessToken ?: throw ApiException("Connecte-toi d'abord.", 401)
        try {
            return block(t)
        } catch (e: ApiException) {
            if (e.code == 401 && refresh()) {
                val t2 = Session.accessToken ?: throw e
                return block(t2)
            }
            throw e
        }
    }

    fun fetchPoints(south: Double, west: Double, north: Double, east: Double): List<Place> {
        val path = "/rest/v1/points?select=id,kind,name,description,lat,lon,fee,wheelchair,potable" +
            "&lat=gte.$south&lat=lte.$north&lon=gte.$west&lon=lte.$east&limit=1000"
        val arr = JSONArray(request("GET", path))
        val out = ArrayList<Place>(arr.length())
        for (i in 0 until arr.length()) {
            out.add(Place.fromJson(arr.getJSONObject(i)).copy(community = true))
        }
        return out
    }

    fun addPoint(
        kind: Kind,
        name: String?,
        description: String?,
        lat: Double,
        lon: Double,
        fee: Boolean,
        wheelchair: Boolean,
        potable: Boolean?
    ): Place {
        val body = JSONObject()
            .put("kind", kind.key)
            .put("name", name?.takeIf { it.isNotBlank() })
            .put("description", description?.takeIf { it.isNotBlank() })
            .put("lat", lat)
            .put("lon", lon)
            .put("fee", fee)
            .put("wheelchair", wheelchair)
            .put("potable", potable)
            .toString()
        val resp = withAuth { t ->
            request("POST", "/rest/v1/points", body, t, mapOf("Prefer" to "return=representation"))
        }
        val row = JSONArray(resp).getJSONObject(0)
        return Place.fromJson(row).copy(community = true)
    }

    fun report(pointId: String, reason: String) {
        val body = JSONObject().put("point_id", pointId).put("reason", reason).toString()
        withAuth { t -> request("POST", "/rest/v1/reports", body, t, mapOf("Prefer" to "return=minimal")) }
    }
}
