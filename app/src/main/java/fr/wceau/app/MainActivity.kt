package fr.wceau.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import fr.wceau.app.databinding.ActivityMainBinding
import fr.wceau.app.databinding.DialogAddPointBinding
import fr.wceau.app.databinding.DialogAuthBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        private const val MIN_ZOOM = 13.0
        private const val MAX_MARKERS = 500
    }

    private lateinit var b: ActivityMainBinding
    private lateinit var locOverlay: MyLocationNewOverlay

    private val store = LinkedHashMap<String, Place>()
    private val markers = ArrayList<Marker>()
    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = Runnable { refreshData() }

    private var coveredBox: DoubleArray? = null // sud, ouest, nord, est deja charges
    private var loadJob: Job? = null
    private var lastFailMs = 0L
    private var locationEnabled = false
    private var addMode = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res.values.any { it }) {
                enableLocation()
            } else {
                toast("Sans localisation, la carte reste utilisable mais ne te suit pas.")
            }
        }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            stopAddMode()
        }
    }

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Session.init(this)

        val conf = Configuration.getInstance()
        conf.load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        conf.userAgentValue = packageName
        conf.osmdroidBasePath = File(cacheDir, "osmdroid")
        conf.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")

        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        onBackPressedDispatcher.addCallback(this, backCallback)

        setupMap()
        for (p in PlaceCache.load(filesDir)) store[p.id] = p

        b.chipToilets.setOnCheckedChangeListener { _, _ -> render() }
        b.chipWater.setOnCheckedChangeListener { _, _ -> render() }
        b.fabLocate.setOnClickListener { goToMyLocation() }
        b.fabList.setOnClickListener { showNearbyList() }
        b.fabAccount.setOnClickListener { onAccountClicked() }
        b.fabAdd.setOnClickListener { onAddClicked() }
        b.btnValidate.setOnClickListener { onValidateLocation() }
        b.btnCancel.setOnClickListener { stopAddMode() }

        if (hasLocationPermission()) {
            enableLocation()
        } else {
            permLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        b.map.onResume()
        if (hasLocationPermission()) locOverlay.enableMyLocation()
    }

    override fun onPause() {
        saveView()
        locOverlay.disableMyLocation()
        b.map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        b.map.onDetach()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ carte

    private fun setupMap() {
        val map = b.map
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.minZoomLevel = 4.0

        val prefs = getSharedPreferences("view", MODE_PRIVATE)
        val lat = prefs.getString("lat", null)?.toDoubleOrNull() ?: 46.6
        val lon = prefs.getString("lon", null)?.toDoubleOrNull() ?: 2.5
        val zoom = prefs.getString("zoom", null)?.toDoubleOrNull() ?: 6.0
        map.controller.setZoom(zoom)
        map.controller.setCenter(GeoPoint(lat, lon))

        locOverlay = MyLocationNewOverlay(GpsMyLocationProvider(this), map)
        map.overlays.add(locOverlay)

        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                scheduleRefresh()
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                scheduleRefresh()
                return false
            }
        })
        map.post { refreshData() }
    }

    private fun saveView() {
        val c = b.map.mapCenter
        getSharedPreferences("view", MODE_PRIVATE).edit()
            .putString("lat", c.latitude.toString())
            .putString("lon", c.longitude.toString())
            .putString("zoom", b.map.zoomLevelDouble.toString())
            .apply()
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun enableLocation() {
        if (!locationEnabled) {
            locationEnabled = true
            // Au demarrage, on centre la carte sur la position GPS des qu'elle est connue.
            locOverlay.runOnFirstFix {
                runOnUiThread {
                    val p = locOverlay.myLocation
                    if (p != null && !addMode) {
                        b.map.controller.setZoom(16.0)
                        b.map.controller.animateTo(p)
                    }
                }
            }
        }
        locOverlay.enableMyLocation()
    }

    private fun currentPos(): GeoPoint? = if (::locOverlay.isInitialized) locOverlay.myLocation else null

    private fun goToMyLocation() {
        if (!hasLocationPermission()) {
            permLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        locOverlay.enableMyLocation()
        val p = currentPos()
        if (p == null) {
            toast("Recherche de ta position GPS… patiente quelques secondes (idéalement en extérieur).")
            return
        }
        b.map.controller.setZoom(16.0)
        b.map.controller.animateTo(p)
    }

    // ------------------------------------------------------------------ donnees

    private fun scheduleRefresh() {
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, 700)
    }

    private fun refreshData() {
        val map = b.map
        if (map.width == 0 || map.height == 0) return
        if (map.zoomLevelDouble < MIN_ZOOM) {
            b.hint.visibility = View.VISIBLE
            render()
            return
        }
        b.hint.visibility = View.GONE
        render()

        val bb = map.boundingBox
        val cov = coveredBox
        if (cov != null && bb.latSouth >= cov[0] && bb.lonWest >= cov[1] &&
            bb.latNorth <= cov[2] && bb.lonEast <= cov[3]
        ) return
        if (System.currentTimeMillis() - lastFailMs < 10_000) return

        val dLat = (bb.latNorth - bb.latSouth) * 0.5
        val dLon = (bb.lonEast - bb.lonWest) * 0.5
        val s = (bb.latSouth - dLat).coerceAtLeast(-85.0)
        val n = (bb.latNorth + dLat).coerceAtMost(85.0)
        val w = (bb.lonWest - dLon).coerceAtLeast(-180.0)
        val e = (bb.lonEast + dLon).coerceAtMost(180.0)
        loadArea(s, w, n, e)
    }

    private fun loadArea(s: Double, w: Double, n: Double, e: Double) {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            b.progress.visibility = View.VISIBLE
            try {
                val osmDef = async { runCatching { OsmRepository.fetch(s, w, n, e) } }
                val comDef = async {
                    if (CommunityApi.configured) {
                        runCatching { withContext(Dispatchers.IO) { CommunityApi.fetchPoints(s, w, n, e) } }
                    } else {
                        Result.success(emptyList<Place>())
                    }
                }
                val osm = osmDef.await()
                val com = comDef.await()

                osm.getOrNull()?.forEach { store[it.id] = it }
                com.getOrNull()?.forEach { store[it.id] = it }

                if (osm.isSuccess) {
                    coveredBox = doubleArrayOf(s, w, n, e)
                    lastFailMs = 0L
                } else {
                    lastFailMs = System.currentTimeMillis()
                    toast("Impossible de charger OpenStreetMap (réseau ?). Nouvel essai dans un instant.")
                }
                trimStore()
                saveCache()
                render()
            } finally {
                if (isActive) b.progress.visibility = View.GONE
            }
        }
    }

    private fun trimStore() {
        if (store.size > 8000) {
            val drop = store.keys.take(store.size - 6000)
            for (k in drop) store.remove(k)
            coveredBox = null
        }
    }

    private fun saveCache() {
        val snapshot = store.values.filter { !it.community }
        lifecycleScope.launch(Dispatchers.IO) { PlaceCache.save(filesDir, snapshot) }
    }

    // ------------------------------------------------------------------ affichage des points

    private fun render() {
        val map = b.map
        map.overlays.removeAll(markers)
        markers.clear()
        if (map.width == 0 || map.zoomLevelDouble < MIN_ZOOM) {
            map.invalidate()
            return
        }
        val bb = map.boundingBox
        val showT = b.chipToilets.isChecked
        val showW = b.chipWater.isChecked
        var count = 0
        for (p in store.values) {
            if (count >= MAX_MARKERS) break
            if (p.lat < bb.latSouth || p.lat > bb.latNorth || p.lon < bb.lonWest || p.lon > bb.lonEast) continue
            if (p.kind == Kind.TOILETS && !showT) continue
            if (p.kind == Kind.WATER && !showW) continue
            val m = Marker(map)
            m.position = GeoPoint(p.lat, p.lon)
            m.icon = Icons.get(this, p.kind, p.community)
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            m.title = p.name ?: p.kind.label
            m.setOnMarkerClickListener { _, _ ->
                showDetails(p)
                true
            }
            markers.add(m)
            map.overlays.add(m)
            count++
        }
        map.invalidate()
    }

    private fun showDetails(p: Place) {
        val lines = ArrayList<String>()
        p.description?.let { lines.add(it) }
        distanceText(p)?.let { lines.add("📍 $it") }
        p.fee?.let { lines.add(if (it) "💶 Payant" else "🆓 Gratuit") }
        p.wheelchair?.let { lines.add(if (it) "♿ Accessible PMR" else "♿ Non accessible PMR") }
        if (p.kind == Kind.WATER) {
            p.potable?.let { lines.add(if (it) "✅ Eau potable" else "⚠️ Eau non potable") }
        }
        p.openingHours?.let { lines.add("🕒 $it") }
        lines.add(if (p.community) "👥 Ajouté par la communauté" else "🗺️ Source : OpenStreetMap")

        val dlg = AlertDialog.Builder(this)
            .setTitle(p.kind.emoji + " " + (p.name ?: p.kind.label))
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton("Itinéraire") { _, _ -> navigateTo(p) }
            .setNegativeButton("Fermer", null)
        if (p.community) dlg.setNeutralButton("Signaler") { _, _ -> reportPlace(p) }
        dlg.show()
    }

    private fun distanceText(p: Place): String? {
        val me = currentPos() ?: return null
        return fmtDist(distanceM(me.latitude, me.longitude, p.lat, p.lon))
    }

    private fun fmtDist(m: Double): String =
        if (m < 1000) "${m.roundToInt()} m" else String.format(Locale.getDefault(), "%.1f km", m / 1000)

    private fun navigateTo(p: Place) {
        val label = Uri.encode(p.name ?: p.kind.label)
        val uri = Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}($label)")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            toast("Aucune application de cartes trouvée sur ce téléphone.")
        }
    }

    private fun reportPlace(p: Place) {
        if (!Session.loggedIn) {
            toast("Connecte-toi (bouton compte) pour signaler un point.")
            return
        }
        val reasons = arrayOf("N'existe plus", "Fermé ou hors service", "Mauvaise position", "Autre problème")
        AlertDialog.Builder(this)
            .setTitle("Signaler ce point")
            .setItems(reasons) { _, i ->
                lifecycleScope.launch {
                    val r = runCatching { withContext(Dispatchers.IO) { CommunityApi.report(p.id, reasons[i]) } }
                    if (r.isSuccess) toast("Merci, signalement envoyé.") else toast(r.exceptionOrNull()?.message ?: "Erreur")
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showNearbyList() {
        val me = currentPos()
        val c = b.map.mapCenter
        val refLat = me?.latitude ?: c.latitude
        val refLon = me?.longitude ?: c.longitude
        val showT = b.chipToilets.isChecked
        val showW = b.chipWater.isChecked
        val items = store.values
            .filter { (it.kind == Kind.TOILETS && showT) || (it.kind == Kind.WATER && showW) }
            .map { it to distanceM(refLat, refLon, it.lat, it.lon) }
            .sortedBy { it.second }
            .take(40)
        if (items.isEmpty()) {
            toast("Aucun point chargé ici. Zoome sur la carte pour en charger.")
            return
        }
        val labels = items.map { (p, d) ->
            val tag = if (p.community) " 👥" else ""
            p.kind.emoji + tag + "  " + (p.name ?: p.kind.label) + " — " + fmtDist(d)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(if (me != null) "Les plus proches de toi" else "Les plus proches du centre de la carte")
            .setItems(labels) { _, i ->
                val p = items[i].first
                b.map.controller.animateTo(GeoPoint(p.lat, p.lon))
                showDetails(p)
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    // ------------------------------------------------------------------ compte

    private fun showNotConfigured() {
        AlertDialog.Builder(this)
            .setTitle("Partie communautaire non activée")
            .setMessage(
                "Le serveur communautaire n'est pas encore branché dans cette version de l'appli " +
                    "(voir GUIDE.md, partie 3 : Supabase).\n\nLa carte avec les toilettes et points d'eau " +
                    "d'OpenStreetMap fonctionne déjà."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun onAccountClicked() {
        if (!CommunityApi.configured) {
            showNotConfigured()
            return
        }
        if (Session.loggedIn) {
            AlertDialog.Builder(this)
                .setTitle("Mon compte")
                .setMessage("Connecté : " + (Session.email ?: ""))
                .setPositiveButton("Se déconnecter") { _, _ ->
                    Session.clear()
                    toast("Déconnecté.")
                }
                .setNegativeButton("Fermer", null)
                .show()
        } else {
            showAuthDialog(null)
        }
    }

    private fun showAuthDialog(onSuccess: (() -> Unit)?) {
        val vb = DialogAuthBinding.inflate(layoutInflater)
        val dlg = AlertDialog.Builder(this)
            .setTitle("Compte communautaire")
            .setView(vb.root)
            .setPositiveButton("Se connecter", null)
            .setNeutralButton("Créer un compte", null)
            .setNegativeButton("Annuler", null)
            .create()
        dlg.show()

        fun setButtonsEnabled(on: Boolean) {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = on
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = on
        }

        fun submit(signup: Boolean) {
            val email = vb.etEmail.text.toString().trim()
            val pw = vb.etPassword.text.toString()
            if (!email.contains("@") || pw.length < 6) {
                toast("Indique un e-mail valide et un mot de passe de 6 caractères minimum.")
                return
            }
            setButtonsEnabled(false)
            lifecycleScope.launch {
                val r = runCatching {
                    withContext(Dispatchers.IO) {
                        if (signup) {
                            CommunityApi.signUp(email, pw)
                        } else {
                            CommunityApi.signIn(email, pw)
                            true
                        }
                    }
                }
                if (r.isSuccess) {
                    dlg.dismiss()
                    if (r.getOrNull() == true) {
                        toast("Connecté : $email")
                        onSuccess?.invoke()
                    } else {
                        toast("Compte créé. Confirme ton e-mail (lien reçu par mail), puis connecte-toi.")
                    }
                } else {
                    toast(r.exceptionOrNull()?.message ?: "Erreur")
                    setButtonsEnabled(true)
                }
            }
        }

        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { submit(false) }
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { submit(true) }
    }

    // ------------------------------------------------------------------ ajout communautaire

    private fun onAddClicked() {
        if (!CommunityApi.configured) {
            showNotConfigured()
            return
        }
        if (!Session.loggedIn) {
            showAuthDialog { startAddMode() }
            return
        }
        startAddMode()
    }

    private fun startAddMode() {
        addMode = true
        backCallback.isEnabled = true
        b.crosshair.visibility = View.VISIBLE
        b.addBar.visibility = View.VISIBLE
        b.fabColumn.visibility = View.GONE
        if (b.map.zoomLevelDouble < 16.0) {
            b.map.controller.setZoom(17.0)
            currentPos()?.let { b.map.controller.setCenter(it) }
        }
    }

    private fun stopAddMode() {
        addMode = false
        backCallback.isEnabled = false
        b.crosshair.visibility = View.GONE
        b.addBar.visibility = View.GONE
        b.fabColumn.visibility = View.VISIBLE
    }

    private fun onValidateLocation() {
        val c = b.map.mapCenter
        showAddForm(c.latitude, c.longitude)
    }

    private fun showAddForm(lat: Double, lon: Double) {
        val vb = DialogAddPointBinding.inflate(layoutInflater)
        vb.rgKind.setOnCheckedChangeListener { _, id ->
            vb.cbPotable.visibility = if (id == R.id.rbWater) View.VISIBLE else View.GONE
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("Ajouter un point")
            .setView(vb.root)
            .setPositiveButton("Publier", null)
            .setNegativeButton("Annuler", null)
            .create()
        dlg.show()

        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val kind = if (vb.rbWater.isChecked) Kind.WATER else Kind.TOILETS
            val name = vb.etName.text.toString().trim()
            val desc = vb.etDesc.text.toString().trim()
            val fee = vb.cbFee.isChecked
            val wheelchair = vb.cbWheelchair.isChecked
            val potable: Boolean? = if (kind == Kind.WATER) vb.cbPotable.isChecked else null
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            lifecycleScope.launch {
                val r = runCatching {
                    withContext(Dispatchers.IO) {
                        CommunityApi.addPoint(kind, name, desc, lat, lon, fee, wheelchair, potable)
                    }
                }
                val placed = r.getOrNull()
                if (placed != null) {
                    store[placed.id] = placed
                    dlg.dismiss()
                    stopAddMode()
                    render()
                    toast("Merci ! Point ajouté pour toute la communauté.")
                } else {
                    toast(r.exceptionOrNull()?.message ?: "Erreur")
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                }
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}
