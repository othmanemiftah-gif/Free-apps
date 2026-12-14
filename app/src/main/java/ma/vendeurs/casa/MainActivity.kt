package ma.vendeurs.casa

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.textfield.TextInputEditText
import ma.vendeurs.casa.data.Area
import ma.vendeurs.casa.data.Areas
import ma.vendeurs.casa.data.Categories
import ma.vendeurs.casa.data.OverpassClient
import ma.vendeurs.casa.data.Phone
import ma.vendeurs.casa.data.Store
import ma.vendeurs.casa.data.Vendor
import ma.vendeurs.casa.ui.Format
import ma.vendeurs.casa.ui.VendorAdapter

class MainActivity : AppCompatActivity() {

    private enum class Screen { HOME, RESULTS, DETAIL, EMAIL, ADD }

    private lateinit var store: Store
    private lateinit var toolbar: MaterialToolbar
    private lateinit var container: FrameLayout

    private var currentScreen = Screen.HOME
    private var addOpenedFromResults = false
    private var emailVendor: Vendor? = null
    private var emailOpenedFromDetail = false
    private var emailTemplateDarija = false

    // Choix de recherche
    private var currentArea: Area = Areas.default
    private var currentRadiusKm = 3
    private var currentCategory = Categories.ALL

    // Données affichées
    private var remoteVendors: List<Vendor> = emptyList()
    private var isSearching = false
    private var errorMessage: String? = null
    private var fromCache = false
    private var cacheTime: Long = 0L
    private var lastLabel = ""
    private var lastCenter: Pair<Double, Double>? = null
    private var searchToken = 0

    private var resultsAdapter: VendorAdapter? = null
    private var shownVendors: List<Vendor> = emptyList()

    // Vues de l'écran résultats (null quand l'écran n'est pas affiché)
    private var resultsSummary: TextView? = null
    private var resultsBadge: TextView? = null
    private var resultsProgress: ProgressBar? = null
    private var resultsLoading: TextView? = null
    private var resultsEmpty: TextView? = null
    private var resultsErrorBox: LinearLayout? = null
    private var resultsErrorText: TextView? = null
    private var resultsList: RecyclerView? = null

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.any { it }) {
                startLocationSearch()
            } else {
                toast("Sans localisation, choisissez un quartier dans la liste.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        toolbar = findViewById(R.id.toolbar)
        container = findViewById(R.id.container)
        store = Store(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })

        showHome()
    }

    // ---------- Navigation ----------

    private fun showScreen(screen: Screen, title: String, withBack: Boolean) {
        currentScreen = screen
        toolbar.title = title
        if (withBack) {
            toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
            toolbar.setNavigationOnClickListener { goBack() }
        } else {
            toolbar.navigationIcon = null
            toolbar.setNavigationOnClickListener(null)
        }
    }

    private fun goBack() {
        when (currentScreen) {
            Screen.DETAIL, Screen.RESULTS -> if (remoteVendors.isNotEmpty() || lastCenter != null) {
                showResults()
            } else {
                showHome()
            }
            Screen.EMAIL -> {
                val vendor = emailVendor
                if (emailOpenedFromDetail && vendor != null) showDetail(vendor) else showResults()
            }
            Screen.ADD -> if (addOpenedFromResults) showResults() else showHome()
            Screen.HOME -> finish()
        }
    }

    // ---------- Écran principal ----------

    private fun showHome() {
        addOpenedFromResults = false
        showScreen(Screen.HOME, getString(R.string.app_name), false)
        container.removeAllViews()
        val view = layoutInflater.inflate(R.layout.screen_home, container, false)
        container.addView(view)

        val spinnerArea = view.findViewById<Spinner>(R.id.spinnerArea)
        val spinnerCategory = view.findViewById<Spinner>(R.id.spinnerCategory)
        val radiusGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.radiusGroup)
        val btnAround = view.findViewById<MaterialButton>(R.id.btnAround)
        val btnSearch = view.findViewById<MaterialButton>(R.id.btnSearch)
        val btnAdd = view.findViewById<MaterialButton>(R.id.btnAddHome)
        val btnViewCache = view.findViewById<MaterialButton>(R.id.btnViewCache)
        val txtCacheInfo = view.findViewById<TextView>(R.id.txtCacheInfo)

        spinnerArea.adapter = simpleSpinner(Areas.list.map { it.name })
        spinnerArea.setSelection(Areas.list.indexOfFirst { it.name == currentArea.name }.coerceAtLeast(0))
        spinnerArea.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentArea = Areas.list[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spinnerCategory.adapter = simpleSpinner(Categories.labels)
        spinnerCategory.setSelection(Categories.labels.indexOf(currentCategory).coerceAtLeast(0))
        spinnerCategory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentCategory = Categories.labels[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        radiusGroup.check(radiusId(currentRadiusKm))
        radiusGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) currentRadiusKm = radiusFromId(checkedId)
        }

        btnAround.setOnClickListener { requestLocation() }
        btnSearch.setOnClickListener {
            runSearch(currentArea.lat, currentArea.lon, currentArea.name)
        }
        btnAdd.setOnClickListener {
            addOpenedFromResults = false
            showAdd()
        }

        val cache = store.loadCache()
        if (cache == null) {
            txtCacheInfo.text = getString(R.string.no_cache)
            btnViewCache.isEnabled = false
            btnViewCache.alpha = 0.5f
        } else {
            txtCacheInfo.text = getString(
                R.string.cache_info, Format.date(cache.time), cache.vendors.size
            )
            btnViewCache.isEnabled = true
            btnViewCache.alpha = 1f
            btnViewCache.setOnClickListener { loadCacheAndShow(cache) }
        }
    }

    private fun simpleSpinner(values: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, values)

    private fun radiusId(km: Int): Int = when (km) {
        1 -> R.id.radius1
        5 -> R.id.radius5
        10 -> R.id.radius10
        else -> R.id.radius3
    }

    private fun radiusFromId(id: Int): Int = when (id) {
        R.id.radius1 -> 1
        R.id.radius5 -> 5
        R.id.radius10 -> 10
        else -> 3
    }

    // ---------- Localisation ----------

    private fun requestLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
            startLocationSearch()
        } else {
            locationPermission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun startLocationSearch() {
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = when {
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }
        if (provider == null) {
            toast("La localisation est désactivée. Activez-la, ou choisissez un quartier.")
            return
        }

        toast("Recherche de votre position…")
        try {
            LocationManagerCompat.getCurrentLocation(
                manager, provider, null as android.os.CancellationSignal?,
                ContextCompat.getMainExecutor(this)
            ) { location: android.location.Location? ->
                if (location == null) {
                    toast("Position introuvable. Choisissez un quartier dans la liste.")
                } else {
                    runSearch(location.latitude, location.longitude, "")
                }
            }
        } catch (e: SecurityException) {
            toast("Permission de localisation refusée. Choisissez un quartier.")
        }
    }

    // ---------- Recherche ----------

    private fun runSearch(lat: Double, lon: Double, label: String) {
        if (isSearching) return
        isSearching = true
        errorMessage = null
        lastCenter = Pair(lat, lon)
        lastLabel = label
        searchToken += 1
        val token = searchToken
        showResults()

        Thread {
            try {
                val vendors = OverpassClient.search(lat, lon, currentRadiusKm * 1000)
                runOnUiThread {
                    if (token != searchToken) return@runOnUiThread
                    isSearching = false
                    errorMessage = null
                    remoteVendors = vendors
                    fromCache = false
                    cacheTime = 0L
                    store.saveCache(vendors, label)
                    renderResults()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (token != searchToken) return@runOnUiThread
                    isSearching = false
                    errorMessage = e.message ?: getString(R.string.no_internet)
                    renderResults()
                }
            }
        }.start()
    }

    private fun loadCacheAndShow(cache: Store.Cache) {
        remoteVendors = cache.vendors
        fromCache = true
        cacheTime = cache.time
        lastLabel = cache.label
        errorMessage = null
        isSearching = false
        showResults()
    }

    // ---------- Écran résultats ----------

    private fun showResults() {
        showScreen(Screen.RESULTS, getString(R.string.results_title), true)
        container.removeAllViews()
        val view = layoutInflater.inflate(R.layout.screen_results, container, false)
        container.addView(view)

        resultsSummary = view.findViewById(R.id.txtSummary)
        resultsBadge = view.findViewById(R.id.txtDataBadge)
        resultsProgress = view.findViewById(R.id.progressResults)
        resultsLoading = view.findViewById(R.id.txtLoading)
        resultsEmpty = view.findViewById(R.id.txtEmpty)
        resultsErrorBox = view.findViewById(R.id.errorBoxResults)
        resultsErrorText = view.findViewById(R.id.txtErrorResults)
        resultsList = view.findViewById(R.id.listVendors)

        val adapter = VendorAdapter(
            onOpen = { showDetail(it) },
            onCall = { dial(it) },
            onWhatsapp = { openWhatsapp(it, getString(R.string.wa_generic)) },
            onEmail = { showEmail(it) }
        )
        resultsAdapter = adapter
        resultsList?.layoutManager = LinearLayoutManager(this)
        resultsList?.adapter = adapter

        view.findViewById<MaterialButton>(R.id.btnRetryResults).setOnClickListener {
            val center = lastCenter
            if (center != null) {
                runSearch(center.first, center.second, lastLabel)
            } else {
                showHome()
            }
        }
        view.findViewById<MaterialButton>(R.id.btnAddResults).setOnClickListener {
            addOpenedFromResults = true
            showAdd()
        }
        view.findViewById<MaterialButton>(R.id.btnEmailList).setOnClickListener {
            chooseVendorForEmail()
        }

        renderResults()
    }

    private fun renderResults() {
        val adapter = resultsAdapter ?: return
        val summary = resultsSummary ?: return
        val badge = resultsBadge ?: return
        val progress = resultsProgress ?: return
        val loading = resultsLoading ?: return
        val empty = resultsEmpty ?: return
        val errorBox = resultsErrorBox ?: return
        val errorText = resultsErrorText ?: return
        val list = resultsList ?: return

        progress.visibility = if (isSearching) View.VISIBLE else View.GONE
        loading.visibility = if (isSearching) View.VISIBLE else View.GONE

        val message = errorMessage
        if (message != null && !isSearching) {
            errorBox.visibility = View.VISIBLE
            errorText.text = getString(R.string.error_prefix, message)
        } else {
            errorBox.visibility = View.GONE
        }

        val mine = store.myVendors()
        val all = remoteVendors + mine.filterNot { m -> remoteVendors.any { it.id == m.id } }
        val savedEmails = store.vendorEmails()
        val shown = all
            .filter { currentCategory == Categories.ALL || it.category == currentCategory }
            .map { v ->
                val saved = savedEmails[v.id]
                if (!saved.isNullOrBlank()) v.copy(email = saved) else v
            }
            .sortedBy { if (it.distanceMeters < 0) Int.MAX_VALUE else it.distanceMeters }

        shownVendors = shown
        adapter.submit(shown)

        val count = shown.size
        summary.text = if (count > 0) {
            if (lastLabel.isBlank()) {
                getString(R.string.summary_gps, count, currentRadiusKm)
            } else {
                getString(R.string.summary_area, count, currentRadiusKm, lastLabel)
            }
        } else {
            ""
        }
        summary.visibility = if (count > 0) View.VISIBLE else View.GONE

        when {
            isSearching -> {
                badge.visibility = View.GONE
                list.visibility = View.GONE
                empty.visibility = View.GONE
            }
            fromCache && cacheTime > 0L -> {
                badge.visibility = View.VISIBLE
                badge.text = getString(R.string.from_cache, Format.date(cacheTime))
                badge.setBackgroundColor(ContextCompat.getColor(this, R.color.amber_container))
                badge.setTextColor(ContextCompat.getColor(this, R.color.amber))
                list.visibility = if (count > 0) View.VISIBLE else View.GONE
                empty.visibility = if (count == 0) View.VISIBLE else View.GONE
            }
            remoteVendors.isNotEmpty() -> {
                badge.visibility = View.VISIBLE
                badge.text = getString(R.string.live_data)
                badge.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_container))
                badge.setTextColor(ContextCompat.getColor(this, R.color.on_primary_container))
                list.visibility = if (count > 0) View.VISIBLE else View.GONE
                empty.visibility = if (count == 0) View.VISIBLE else View.GONE
            }
            else -> {
                badge.visibility = View.GONE
                list.visibility = if (count > 0) View.VISIBLE else View.GONE
                empty.visibility = if (count == 0 && message == null) View.VISIBLE else View.GONE
            }
        }
    }

    // ---------- Détail ----------

    private fun showDetail(vendor: Vendor) {
        showScreen(Screen.DETAIL, getString(R.string.detail_title), true)
        container.removeAllViews()
        val view = layoutInflater.inflate(R.layout.screen_detail, container, false)
        container.addView(view)

        view.findViewById<TextView>(R.id.txtDetailName).text = vendor.name
        view.findViewById<TextView>(R.id.txtDetailMine).visibility =
            if (vendor.mine) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.txtDetailCategory).text =
            vendor.category + " · " + Format.distance(vendor.distanceMeters)
        view.findViewById<TextView>(R.id.txtDetailAddress).text = vendor.address.ifBlank {
            getString(R.string.unknown_address)
        }
        view.findViewById<TextView>(R.id.txtDetailPhone).text =
            if (vendor.hasPhone) vendor.phone else getString(R.string.no_phone)
        view.findViewById<TextView>(R.id.txtDetailEmail).text =
            if (vendor.hasEmail) vendor.email else getString(R.string.no_email)
        view.findViewById<TextView>(R.id.txtDetailWebsite).text =
            if (vendor.website.isNotBlank()) vendor.website else "—"
        view.findViewById<TextView>(R.id.txtDetailNote).text =
            if (vendor.note.isNotBlank()) vendor.note else "—"

        view.findViewById<MaterialButton>(R.id.btnCallDetail).isEnabled = vendor.hasPhone
        view.findViewById<MaterialButton>(R.id.btnWhatsappDetail).isEnabled = vendor.hasPhone
        view.findViewById<MaterialButton>(R.id.btnMessage).isEnabled = vendor.hasPhone
        view.findViewById<MaterialButton>(R.id.btnEmailDetail).isEnabled = vendor.hasEmail

        view.findViewById<MaterialButton>(R.id.btnCallDetail).setOnClickListener { dial(vendor) }
        view.findViewById<MaterialButton>(R.id.btnWhatsappDetail).setOnClickListener {
            openWhatsapp(vendor, getString(R.string.wa_generic))
        }
        view.findViewById<MaterialButton>(R.id.btnMessage).setOnClickListener {
            openWhatsapp(vendor, getString(R.string.ready_message_text))
        }
        view.findViewById<MaterialButton>(R.id.btnEmailDetail).setOnClickListener { showEmail(vendor) }
        view.findViewById<MaterialButton>(R.id.btnMaps).setOnClickListener { openMaps(vendor) }

        val deleteButton = view.findViewById<MaterialButton>(R.id.btnDelete)
        if (vendor.mine) {
            deleteButton.visibility = View.VISIBLE
            deleteButton.setOnClickListener {
                store.removeMyVendor(vendor.id)
                toast(getString(R.string.deleted))
                showResults()
            }
        }
    }

    // ---------- Ajout manuel ----------

    private fun showAdd() {
        showScreen(Screen.ADD, getString(R.string.add_title), true)
        container.removeAllViews()
        val view = layoutInflater.inflate(R.layout.screen_add, container, false)
        container.addView(view)

        val inputName = view.findViewById<TextInputEditText>(R.id.inputName)
        val inputPhone = view.findViewById<TextInputEditText>(R.id.inputPhone)
        val inputEmail = view.findViewById<TextInputEditText>(R.id.inputEmail)
        val inputNote = view.findViewById<TextInputEditText>(R.id.inputNote)
        val spinnerArea = view.findViewById<Spinner>(R.id.spinnerFormArea)

        spinnerArea.adapter = simpleSpinner(Areas.list.map { it.name })
        spinnerArea.setSelection(Areas.list.indexOfFirst { it.name == currentArea.name }.coerceAtLeast(0))

        view.findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
            val name = inputName.text?.toString()?.trim().orEmpty()
            val phoneValue = inputPhone.text?.toString()?.trim().orEmpty()
            val emailValue = inputEmail.text?.toString()?.trim().orEmpty()
            val noteValue = inputNote.text?.toString()?.trim().orEmpty()

            if (name.isEmpty()) {
                toast(getString(R.string.required_name))
                return@setOnClickListener
            }
            if (Phone.digits(phoneValue).isEmpty() && !emailValue.contains("@")) {
                toast(getString(R.string.required_contact))
                return@setOnClickListener
            }

            val area = Areas.list.getOrElse(spinnerArea.selectedItemPosition) { Areas.default }
            val vendor = Vendor(
                id = "local:" + System.currentTimeMillis(),
                name = name,
                category = Categories.OTHER,
                address = area.name + ", Casablanca",
                phone = phoneValue,
                email = emailValue,
                website = "",
                lat = area.lat,
                lon = area.lon,
                distanceMeters = -1,
                note = noteValue,
                mine = true,
                neighborhood = area.name
            )
            store.addMyVendor(vendor)
            currentArea = area
            toast(getString(R.string.saved))
            if (addOpenedFromResults) {
                showResults()
            } else {
                showHome()
            }
        }
    }

    // ---------- Actions de contact ----------

    private fun dial(vendor: Vendor) {
        if (!vendor.hasPhone) {
            toast(getString(R.string.no_phone))
            return
        }
        val number = Phone.forDial(vendor.phone)
        safeStart(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    }

    private fun openWhatsapp(vendor: Vendor, message: String) {
        val number = Phone.forWhatsapp(vendor.phone)
        if (number.isEmpty()) {
            toast(getString(R.string.no_phone))
            return
        }
        var url = "https://wa.me/$number"
        if (message.isNotBlank()) {
            url += "?text=" + Uri.encode(message)
        }
        safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    // ---------- Écran Email ----------

    private fun chooseVendorForEmail() {
        val withEmail = shownVendors.filter { it.hasEmail }
        if (withEmail.isEmpty()) {
            toast(getString(R.string.no_email_in_list))
            return
        }
        val names = withEmail.map { it.name }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.choose_vendor_email))
            .setItems(names) { _, index -> showEmail(withEmail[index]) }
            .show()
    }

    private fun withSavedEmail(vendor: Vendor): Vendor {
        val saved = store.vendorEmails()[vendor.id]
        return if (!saved.isNullOrBlank()) vendor.copy(email = saved) else vendor
    }

    private fun showEmail(vendor: Vendor) {
        val current = withSavedEmail(vendor)
        emailVendor = current
        emailOpenedFromDetail = currentScreen == Screen.DETAIL
        emailTemplateDarija = false
        showScreen(Screen.EMAIL, getString(R.string.email_title), true)
        container.removeAllViews()
        val view = layoutInflater.inflate(R.layout.screen_email, container, false)
        container.addView(view)

        val noEmailBox = view.findViewById<LinearLayout>(R.id.boxNoEmail)
        val inputRecipient = view.findViewById<TextInputEditText>(R.id.inputRecipient)
        val inputSubject = view.findViewById<TextInputEditText>(R.id.inputSubject)
        val inputMessage = view.findViewById<TextInputEditText>(R.id.inputMessage)
        val btnTemplate = view.findViewById<MaterialButton>(R.id.btnTemplate)

        view.findViewById<TextView>(R.id.txtEmailVendor).text = current.name
        inputRecipient.setText(current.email)
        noEmailBox.visibility = if (current.hasEmail) View.GONE else View.VISIBLE

        fun applyTemplate(darija: Boolean) {
            inputSubject.setText(
                getString(if (darija) R.string.email_subject_darija else R.string.email_subject_fr)
            )
            inputMessage.setText(
                getString(if (darija) R.string.email_body_darija else R.string.email_body_fr)
            )
            btnTemplate.text = getString(
                if (darija) R.string.template_to_french else R.string.template_to_darija
            )
        }
        applyTemplate(emailTemplateDarija)

        btnTemplate.setOnClickListener {
            emailTemplateDarija = !emailTemplateDarija
            applyTemplate(emailTemplateDarija)
        }

        view.findViewById<MaterialButton>(R.id.btnSaveEmail).setOnClickListener {
            val newEmail = view.findViewById<TextInputEditText>(R.id.inputNewEmail)
                .text?.toString()?.trim().orEmpty()
            if (!newEmail.contains("@") || !newEmail.substringAfter("@").contains(".")) {
                toast(getString(R.string.invalid_email))
                return@setOnClickListener
            }
            store.saveVendorEmail(current.id, newEmail)
            inputRecipient.setText(newEmail)
            noEmailBox.visibility = View.GONE
            emailVendor = current.copy(email = newEmail)
            toast(getString(R.string.email_saved))
        }

        view.findViewById<MaterialButton>(R.id.btnSendGmail).setOnClickListener {
            val recipient = inputRecipient.text?.toString()?.trim().orEmpty()
            val subject = inputSubject.text?.toString().orEmpty()
            val body = inputMessage.text?.toString().orEmpty()
            if (!recipient.contains("@")) {
                toast(getString(R.string.enter_email_first))
                return@setOnClickListener
            }
            sendWithGmail(recipient, subject, body)
        }

        view.findViewById<MaterialButton>(R.id.btnCopy).setOnClickListener {
            val subject = inputSubject.text?.toString().orEmpty()
            val body = inputMessage.text?.toString().orEmpty()
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Email", subject + "\n\n" + body))
            toast(getString(R.string.copied))
        }

        view.findViewById<MaterialButton>(R.id.btnSendWhatsapp).setOnClickListener {
            val body = inputMessage.text?.toString().orEmpty()
            openWhatsapp(current, body)
        }
    }

    private fun sendWithGmail(recipient: String, subject: String, body: String) {
        val uri = Uri.parse(
            "mailto:" + Uri.encode(recipient) +
                "?subject=" + Uri.encode(subject) +
                "&body=" + Uri.encode(body)
        )
        val mail = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val gmail = Intent(mail).setPackage("com.google.android.gm")
        if (gmail.resolveActivity(packageManager) != null) {
            safeStart(gmail)
        } else {
            safeStart(Intent.createChooser(mail, getString(R.string.choose_mail_app)))
        }
    }

    private fun openMaps(vendor: Vendor) {
        try {
            if (vendor.hasPosition) {
                val uri = Uri.parse(
                    "geo:${vendor.lat},${vendor.lon}?q=${vendor.lat},${vendor.lon}(" +
                        Uri.encode(vendor.name) + ")"
                )
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } else {
                val query = if (vendor.address.isNotBlank()) vendor.address else vendor.name
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.openstreetmap.org/search?query=" + Uri.encode(query))
                    )
                )
            }
        } catch (e: ActivityNotFoundException) {
            val url = if (vendor.hasPosition) {
                "https://www.openstreetmap.org/?mlat=${vendor.lat}&mlon=${vendor.lon}#map=18/${vendor.lat}/${vendor.lon}"
            } else {
                "https://www.openstreetmap.org/search?query=" +
                    Uri.encode(vendor.address.ifBlank { vendor.name })
            }
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast(getString(R.string.no_app))
        }
    }

    private fun safeStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.no_app))
        } catch (e: Exception) {
            toast(getString(R.string.no_app))
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
