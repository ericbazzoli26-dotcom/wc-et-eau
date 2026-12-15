package fr.wceau.app

import android.content.Context
import android.content.SharedPreferences

/** Connexion de l'utilisateur, gardee sur le telephone. */
object Session {
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)
    }

    var accessToken: String?
        get() = prefs?.getString("at", null)
        set(v) { prefs?.edit()?.putString("at", v)?.apply() }

    var refreshToken: String?
        get() = prefs?.getString("rt", null)
        set(v) { prefs?.edit()?.putString("rt", v)?.apply() }

    var email: String?
        get() = prefs?.getString("email", null)
        set(v) { prefs?.edit()?.putString("email", v)?.apply() }

    val loggedIn: Boolean
        get() = !accessToken.isNullOrBlank()

    fun clear() {
        prefs?.edit()?.clear()?.apply()
    }
}
