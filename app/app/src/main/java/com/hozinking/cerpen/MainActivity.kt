package com.hozinking.cerpen

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.navigation.NavigationView
import java.io.File
import java.io.IOException

class MainActivity : AppCompatActivity() {

    companion object {
        /**
         * v1.1.35: pesan toast sync saat tidak ada perubahan — pisahkan
         * "Sudah terbaru" (online, memang tidak ada yang baru) dari
         * "Tidak ada internet" (offline). Fungsi murni, diuji unit.
         */
        fun syncUnchangedToast(result: SyncResult): String =
            if (result.offline) "Tidak ada internet" else "Sudah terbaru"
    }

    private lateinit var root: View
    private lateinit var appTitle: TextView
    private lateinit var appSubtitle: TextView
    private lateinit var appFooter: TextView
    private lateinit var mainScroll: ScrollView
    // v1.1.10: bottom dock kaca — satu sel = ikon + label; tab 3 = Koleksi.
    // v1.1.41: ikon = ImageView vector garis (dulu TextView emoji).
    private data class DockItem(val cell: View, val icon: ImageView, val label: TextView, val tab: Int)
    private lateinit var dockBar: LinearLayout
    private lateinit var dockBarBg: GlassView
    private lateinit var dockCari: View
    private lateinit var dockCariBg: GlassView
    private lateinit var dockCariIcon: ImageView
    // v1.1.14: remote config — banner di atas daftar + spacer dock (tempat bubble Cari).
    private lateinit var remoteBanner: TextView
    private lateinit var dockSpacer: View
    private lateinit var dockItems: List<DockItem>
    private lateinit var cerpenTab: LinearLayout
    private lateinit var newsTab: LinearLayout
    private lateinit var komikTab: LinearLayout
    private lateinit var koleksiTab: LinearLayout
    private lateinit var koleksiTitle: TextView
    private lateinit var koleksiSubtitle: TextView
    private lateinit var koleksiSettingsButton: Button
    // v1.1.30: navigation drawer + chip saldo koin.
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navView: NavigationView
    private lateinit var drawerButton: TextView
    private lateinit var coinChip: TextView
    private lateinit var historyTitle: TextView
    private lateinit var bookmarkTitle: TextView
    private lateinit var allCerpenTitle: TextView
    private lateinit var newsTitle: TextView
    private lateinit var newsSubtitle: TextView
    private lateinit var komikTitle: TextView
    private lateinit var komikSubtitle: TextView
    private lateinit var continueSection: LinearLayout
    private lateinit var continueLabel: TextView
    private lateinit var continueTitle: TextView
    private lateinit var continueMeta: TextView
    private lateinit var continueButton: Button
    private lateinit var searchInput: EditText
    private lateinit var searchNewsInput: EditText
    private lateinit var searchKomikInput: EditText
    private lateinit var genreRow: LinearLayout
    private lateinit var cerpenList: RecyclerView
    private lateinit var historySection: LinearLayout
    private lateinit var historyList: RecyclerView
    private lateinit var bookmarkSection: LinearLayout
    private lateinit var bookmarkList: RecyclerView
    /** v1.1.33: konten yang disimpan lewat tombol bookmark detail. */
    private lateinit var seriesBookmarkSection: LinearLayout
    private lateinit var seriesBookmarkList: RecyclerView
    private lateinit var newsList: RecyclerView
    private lateinit var komikList: RecyclerView
    private lateinit var loading: ProgressBar
    private lateinit var syncProgressBar: ProgressBar
    private lateinit var syncProgressText: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout

    private var cerpenData: List<Cerpen> = emptyList()
    private var newsData: List<NewsArticle> = emptyList()
    private var komikData: List<Komik> = emptyList()
    private var query: String = ""
    private var newsQuery: String = ""
    private var komikQuery: String = ""
    private var selectedGenre: String = "Semua"
    /** Filter jenis daftar Cerbung (v1.1.12): Semua / Cerbung / Cergam. */
    private var selectedType: String = "Semua"
    private var selectedTab: Int = 0 // 0 = Cerpen, 1 = Berita, 2 = Komik, 3 = Koleksi
    /** Remote config aktif (v1.1.14) + warna aksen override-nya (null = palette.accent). */
    private var remoteConfig: RemoteConfig = RemoteConfig.DEFAULT
    private var remoteAccent: Int? = null
    /** v1.1.20: token tautan berbagi yang menunggu konten selesai dimuat. */
    private var pendingShareToken: String? = null
    /** true saat satu proses sync sedang berjalan — cegah tumpuk. */
    private var syncBusy = false
    /** Daftar terfilter terakhir. */
    private var lastNewsFiltered: List<NewsArticle> = emptyList()
    private var lastKomikFiltered: List<Komik> = emptyList()
    private var lastMixedFiltered: List<CerbungItem> = emptyList()
    /** v1.1.32: server mengunci versi ini (HTTP 426) — sync diblokir sampai update. */
    private var serverVersionLocked = false
    /** v1.1.38: posisi scroll persisten per daftar (lihat ScrollStateStore).
     * Disimpan di SharedPreferences "scroll_state" (kunci per daftar) —
     * bertahan setelah aplikasi ditutup. [userScrolledKeys] = daftar yang
     * sudah digulir user sejak data terakhir dimuat — restore dilewati
     * untuk daftar itu (jangan menarik kembali posisi lama saat user
     * sudah menggulir sendiri). */
    private val scrollPrefs by lazy { getSharedPreferences("scroll_state", MODE_PRIVATE) }
    private val userScrolledKeys = HashSet<String>()
    /** Id item terbaru per daftar (badge NEW); dihitung tiap loadContent. */
    private var newestCerpenId: String? = null
    private var newestKomikId: String? = null
    /** Kunci unduh yang sedang berjalan — cegah ketuk ganda. */
    private val downloadingKeys = HashSet<String>()

    // ============ AUTO-UPDATE APLIKASI (v1.1.5) ============
    // Cek rilis GitHub terbaru; dialog HANYA untuk update kode aplikasi —
    // konten tetap di-sync DataManager tanpa update APK.
    private val updatePrefs by lazy { getSharedPreferences("update_check", MODE_PRIVATE) }
    private var updateDialog: AlertDialog? = null
    /** v1.1.24: dialog konfirmasi keluar (kaca iOS, non-cancelable). */
    private var exitDialog: AlertDialog? = null
    private var updateProgressDialog: AlertDialog? = null
    private var updateDownloadCancelled = false

    // ============ PEMICU KUNCI VERSI SAAT KONEK INTERNET (v1.1.39) ============
    // Keluhan user (tes POCO v1.1.36): dialog "Update wajib" HANYA muncul
    // setelah refresh manual; aplikasi yang didiamkan tidak pernah
    // mengunci. NetworkCallback ini menjalankan cek version-gate SEKE-
    // TIKA saat jaringan (kembali) tersedia — event-driven, tanpa
    // polling. Bila kunci versi sudah tersimpan, dialog tampil seketika
    // tanpa menunggu hasil cek jaringan.
    private val connectivityCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (serverVersionLocked) showVersionLockedDialog()
                checkForAppUpdate()
            }
        }
    }

    private fun registerConnectivityCallback() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(connectivityCallback)
        } catch (e: Exception) {
            // Tanpa callback, cek update tetap jalan lewat onResume/refresh.
        }
    }

    private fun unregisterConnectivityCallback() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(connectivityCallback)
        } catch (e: Exception) {
            // Sudah tidak terdaftar / activity mati.
        }
    }

    // v1.1.5: InvalidSetHasFixedSize di-suppress — false positive dari
    // detector lint (file-scoped): history_list/bookmark_list memang
    // wrap_content BY DESIGN (daftar pendek, expand penuh di ScrollView,
    // nested scrolling mati), dan keberadaannya membuat SEMUA
    // setHasFixedSize() di file ini ditandai. cerpen/news/komik_list
    // tingginya TETAP (480/560/480dp), jadi setHasFixedSize(true) valid.
    @SuppressLint("InvalidSetHasFixedSize")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // v1.1.38: identitas gerbang versi untuk gambar CMS (sebelum unduh
        // apa pun) + pulihkan penanda kunci versi dari sesi sebelumnya
        // (hanya berlaku untuk versi ini — update aplikasi menghapusnya).
        DataManager.setAppIdentity(this)
        serverVersionLocked = isVersionLockedPersisted()
        // Paket admin: cek ban saat buka aplikasi (deep link bisa langsung
        // ke Main tanpa Splash — single-flight dengan Splash, hasil
        // dipakai bersama 60 detik). Di-ban -> layar banned.
        AdminGate.checkOnLaunch(this) { reason, exp ->
            if (!isFinishing && !isDestroyed) {
                AdminEnforcer.showBanned(this, reason, exp)
            }
        }
        AdminGate.registerIfNeeded(this)

        root = findViewById(R.id.main_root)
        appTitle = findViewById(R.id.app_title)
        appSubtitle = findViewById(R.id.app_subtitle)
        appFooter = findViewById(R.id.app_footer)
        mainScroll = findViewById(R.id.main_scroll)
        dockBar = findViewById(R.id.dock_bar)
        dockBarBg = findViewById(R.id.dock_bar_bg)
        dockCari = findViewById(R.id.dock_cari)
        dockCariBg = findViewById(R.id.dock_cari_bg)
        dockCariIcon = findViewById(R.id.dock_cari_icon)
        remoteBanner = findViewById(R.id.remote_banner)
        dockSpacer = findViewById(R.id.dock_spacer)
        dockItems = listOf(
            DockItem(findViewById(R.id.dock_cerbung), findViewById(R.id.dock_cerbung_icon), findViewById(R.id.dock_cerbung_label), 0),
            DockItem(findViewById(R.id.dock_berita), findViewById(R.id.dock_berita_icon), findViewById(R.id.dock_berita_label), 1),
            DockItem(findViewById(R.id.dock_komik), findViewById(R.id.dock_komik_icon), findViewById(R.id.dock_komik_label), 2),
            DockItem(findViewById(R.id.dock_koleksi), findViewById(R.id.dock_koleksi_icon), findViewById(R.id.dock_koleksi_label), 3)
        )
        cerpenTab = findViewById(R.id.cerpen_tab)
        newsTab = findViewById(R.id.news_tab)
        komikTab = findViewById(R.id.komik_tab)
        koleksiTab = findViewById(R.id.koleksi_tab)
        koleksiTitle = findViewById(R.id.koleksi_title)
        koleksiSubtitle = findViewById(R.id.koleksi_subtitle)
        koleksiSettingsButton = findViewById(R.id.koleksi_settings_button)
        historyTitle = findViewById(R.id.history_title)
        bookmarkTitle = findViewById(R.id.bookmark_title)
        allCerpenTitle = findViewById(R.id.all_cerpen_title)
        newsTitle = findViewById(R.id.news_title)
        newsSubtitle = findViewById(R.id.news_subtitle)
        komikTitle = findViewById(R.id.komik_title)
        komikSubtitle = findViewById(R.id.komik_subtitle)
        continueSection = findViewById(R.id.continue_section)
        continueLabel = findViewById(R.id.continue_label)
        continueTitle = findViewById(R.id.continue_title)
        continueMeta = findViewById(R.id.continue_meta)
        continueButton = findViewById(R.id.continue_button)
        searchInput = findViewById(R.id.search_input)
        searchNewsInput = findViewById(R.id.search_news_input)
        searchKomikInput = findViewById(R.id.search_komik_input)
        genreRow = findViewById(R.id.genre_row)
        // v1.1.12: latar kaca dock menangkap konten di baliknya.
        dockBarBg.backdropView = mainScroll
        dockCariBg.backdropView = mainScroll
        buildFilterChips()
        cerpenList = findViewById(R.id.cerpen_list)
        historySection = findViewById(R.id.history_section)
        historyList = findViewById(R.id.history_list)
        bookmarkSection = findViewById(R.id.bookmark_section)
        bookmarkList = findViewById(R.id.bookmark_list)
        seriesBookmarkSection = findViewById(R.id.series_bookmark_section)
        seriesBookmarkList = findViewById(R.id.series_bookmark_list)
        newsList = findViewById(R.id.news_list)
        komikList = findViewById(R.id.komik_list)
        loading = findViewById(R.id.loading)
        syncProgressBar = findViewById(R.id.sync_progress_bar)
        syncProgressText = findViewById(R.id.sync_progress_text)
        swipeRefresh = findViewById(R.id.swipe_refresh)

        // v1.2: pull-to-refresh = satu-satunya pemicu sync manual (syncNow).
        swipeRefresh.setOnRefreshListener { syncNow() }
        // v1.1.17: SwipeRefreshLayout hanya melihat child langsung
        // (ScrollView), jadi tarikan ke bawah saat RecyclerView tab aktif
        // sedang ter-scroll ikut ke-intercept jadi refresh. Callback ini
        // menganggap "bisa scroll ke atas" bila ScrollView ATAU daftar
        // tab aktif masih bisa scroll — refresh hanya saat semuanya di atas.
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            mainScroll.canScrollVertically(-1) || when (selectedTab) {
                0 -> cerpenList.canScrollVertically(-1)
                1 -> newsList.canScrollVertically(-1)
                2 -> komikList.canScrollVertically(-1)
                else -> historyList.canScrollVertically(-1) ||
                    bookmarkList.canScrollVertically(-1) ||
                    seriesBookmarkList.canScrollVertically(-1)
            }
        }

        cerpenList.layoutManager = LinearLayoutManager(this)
        historyList.layoutManager = LinearLayoutManager(this)
        bookmarkList.layoutManager = LinearLayoutManager(this)
        seriesBookmarkList.layoutManager = LinearLayoutManager(this)
        newsList.layoutManager = LinearLayoutManager(this)
        komikList.layoutManager = LinearLayoutManager(this)

        // v1.1.38: penjaga posisi scroll — tandai guliran user + simpan
        // posisi saat daftar berhenti (idle). Restore dijadwalkan tiap
        // adapter baru dipasang (apply*/showHistoryAndBookmarks/showTab).
        listOf(cerpenList, newsList, komikList, historyList, bookmarkList, seriesBookmarkList)
            .forEach { attachScrollGuard(it) }

        // v1.1.5: ukuran tetap agar recycling aktif (daftar 916 berita).
        cerpenList.setHasFixedSize(true)
        newsList.setHasFixedSize(true)
        komikList.setHasFixedSize(true)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString()?.trim() ?: ""
                applyCerpenFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // v1.1.11: cari di Berita (judul/sumber) + Komik (judul/genre),
        // pola sama dengan search Cerpen di atas.
        searchNewsInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                newsQuery = s?.toString()?.trim() ?: ""
                applyNewsList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        searchKomikInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                komikQuery = s?.toString()?.trim() ?: ""
                applyKomikList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        koleksiSettingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        dockItems.forEach { item ->
            // v1.1.11: ketuk-ulang tab aktif = scroll ke atas + refresh.
            item.cell.setOnClickListener {
                if (item.tab == selectedTab) onTabReselected(item.tab) else showTab(item.tab)
            }
        }
        dockCari.setOnClickListener { focusSearch() }
        // v1.1.30: navigation drawer + chip saldo (lihat setupDrawer).
        setupDrawer()

        // v1.1.12: bubble Cari muncul dengan morphing — scale + overshoot,
        // menempel ke tepi pill (leher cair didekati overlap, tanpa path).
        dockCari.scaleX = 0.5f
        dockCari.scaleY = 0.5f
        dockCari.translationY = 28f * resources.displayMetrics.density
        dockCari.animate()
            .scaleX(1f).scaleY(1f).translationY(0f)
            .setStartDelay(150)
            .setDuration(450)
            .setInterpolator(OvershootInterpolator(2f))
            .start()

        applyThemeAndFont()
        showTab(selectedTab)
        loadContent()
        // v1.1.20: dibuka lewat tautan berbagi — token ditahan sampai
        // daftar konten selesai dimuat (lihat loadContent), baru di-resolve.
        pendingShareToken = ShareLink.extractTokenFromPath(intent?.data?.path)
        // v1.1.14: remote config — terapkan cache dulu, lalu fetch
        // non-blocking (gagal = diam, cache/DEFAULT tetap dipakai).
        remoteConfig = RemoteConfig.loadCached(this)
        applyRemoteConfig(remoteConfig)
        fetchRemoteConfig()
        // v1.1.6: konten auto-update — tiap buka aplikasi (throttle 30 mnt)
        // langsung cek manifest GitHub dan unduh yang baru, tanpa aksi
        // pengguna. Gagal (tanpa internet) = diam, konten lama
        // tetap bisa dibaca.
        // v1.1.23: hapus APK update yang instalnya sudah sukses
        // (versi terpasang >= tag APK) — file tidak lagi dibutuhkan.
        // Gagal/batal instal = file tetap ada untuk retry.
        AppUpdate.deleteInstalledApks(this, BuildConfig.VERSION_NAME)
        checkForAppUpdate()
        // v1.1.39: kunci versi langsung saat (kembali) konek internet.
        registerConnectivityCallback()
        // v1.1.24: back di beranda = konfirmasi keluar, bukan langsung tutup.
        // Sub-layar (detail/baca/pengaturan) adalah activity terpisah —
        // back di sana kembali sendiri tanpa menyentuh callback ini.
        // v1.1.30: back saat drawer terbuka = tutup drawer dulu.
        onBackPressedDispatcher.addCallback(this) {
            if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START)
            } else {
                showExitDialog()
            }
        }
        autoSyncContent()
        // v1.1.34: bookmark ikut akun — kirim antrean + tarik dari server.
        BookmarkSync.syncNow(this)
    }

    override fun onDestroy() {
        unregisterConnectivityCallback()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // Paket admin: activity foreground untuk showBanned/kick + heartbeat.
        AdminGate.setForeground(this)
        AdminGate.startHeartbeat(this)
        // v1.1.15: cek update manual dari Pengaturan — jalan sekali saat kembali.
        if (updatePrefs.getBoolean("manual_check_requested", false)) {
            updatePrefs.edit().remove("manual_check_requested").apply()
            checkForAppUpdateManual()
        }
        // v1.1.38: unduh gambar di luar sync juga bisa kena kunci versi
        // (DataManager.cmsVersionLocked) — tampilkan dialog paksa.
        if (DataManager.cmsVersionLocked) {
            serverVersionLocked = true
            setVersionLockedPersisted(true)
        }
        applyThemeAndFont()
        showContinueReading()
        showHistoryAndBookmarks()
        showPendingInstallIfReady()
        checkForAppUpdate()
        // v1.1.24: pulihkan dialog keluar yang tertunda (rotasi / proses mati).
        restorePendingExitDialog()
        autoSyncContent()
        if (serverVersionLocked) showVersionLockedDialog()
        if (cerpenData.isNotEmpty()) {
            applyCerpenFilter()
        }
        if (newsData.isNotEmpty()) {
            applyNewsList()
        }
        if (komikData.isNotEmpty()) {
            applyKomikList()
        }
        refreshGlass()
        // v1.1.30: chip saldo + header drawer dari cache, lalu validasi
        // ulang dari server (/me) bila online.
        refreshCoinChip()
        refreshDrawerHeader()
        CoinUi.refreshMeAsync(this) {
            refreshCoinChip()
            refreshDrawerHeader()
        }
    }

    /** v1.1.38: simpan posisi semua daftar saat aplikasi ditinggalkan. */
    override fun onPause() {
        // Paket admin: lepas foreground + hentikan heartbeat (reader yang
        // dibuka sesudah ini menyalakannya lagi di onResume-nya).
        AdminGate.clearForeground(this)
        AdminGate.stopHeartbeat()
        saveAllScroll()
        super.onPause()
    }

    /** Terapkan tema + ukuran font global ke layar ini (dipanggil tiap resume). */
    private fun applyThemeAndFont() {
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        root.setBackgroundColor(palette.bg)
        appTitle.setTextColor(palette.titleInk)
        appSubtitle.setTextColor(palette.muted)
        appFooter.setTextColor(palette.muted)
        // v1.2: footer menampilkan versi asli dari BuildConfig (bukan hardcode).
        appFooter.text = "Cerpen Hozin v${BuildConfig.VERSION_NAME} · semua konten tersimpan di perangkat"
        swipeRefresh.setColorSchemeColors(palette.accent)
        historyTitle.setTextColor(palette.ink)
        bookmarkTitle.setTextColor(palette.ink)
        allCerpenTitle.setTextColor(palette.ink)
        newsTitle.setTextColor(palette.ink)
        newsSubtitle.setTextColor(palette.muted)
        komikTitle.setTextColor(palette.ink)
        komikSubtitle.setTextColor(palette.muted)
        koleksiTitle.setTextColor(palette.ink)
        koleksiSubtitle.setTextColor(palette.muted)
        continueTitle.setTextColor(palette.ink)
        continueMeta.setTextColor(palette.muted)
        continueLabel.setTextColor(palette.accent)
        // v1.1.30.1: teks progres sync ikut palet (dulu @color/muted statis).
        syncProgressText.setTextColor(palette.muted)
        searchInput.setTextColor(palette.ink)
        searchInput.setHintTextColor(palette.muted)
        searchInput.background = ThemeHelper.cardBackground(this, palette)
        searchNewsInput.setTextColor(palette.ink)
        searchNewsInput.setHintTextColor(palette.muted)
        searchNewsInput.background = ThemeHelper.cardBackground(this, palette)
        searchKomikInput.setTextColor(palette.ink)
        searchKomikInput.setHintTextColor(palette.muted)
        searchKomikInput.background = ThemeHelper.cardBackground(this, palette)
        continueSection.background = ThemeHelper.cardBackground(this, palette)
        // v1.1.12: dock + bubble digambar GlassView (blur latar + tint +
        // stroke); dockBar/dockCari sendiri transparan.
        dockBarBg.setGlass(palette, GlassView.SHAPE_PILL)
        dockCariBg.setGlass(palette, GlassView.SHAPE_OVAL)
        // v1.1.41: ikon Cari garis gelap di atas kaca putih (dulu teks
        // emoji warna onAccent — tak terbaca di atas kaca terang).
        dockCariIcon.imageTintList = ColorStateList.valueOf(palette.ink)
        // v1.1.14: terapkan lagi urutan/label/banner/aksen config (tema
        // bisa berubah dari Settings — styling banner ikut palet baru).
        applyRemoteConfig(remoteConfig)
    }

    // ============ REMOTE CONFIG (v1.1.14) ============
    // Tab dock, banner, dan aksen dari CMS — tanpa toast/error ke user
    // bila fetch gagal (cache terakhir / DEFAULT tetap dipakai).

    /** Fetch config di thread background; sukses -> simpan + terapkan. */
    private fun fetchRemoteConfig() {
        Thread {
            val fetched = RemoteConfig.fetch(this) ?: return@Thread
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                applyRemoteConfig(fetched)
            }
        }.start()
    }

    /** Indeks tab (0..3) yang visible menurut config aktif. */
    private fun visibleTabIndices(): List<Int> =
        remoteConfig.tabs.mapNotNull { t ->
            RemoteConfig.tabIndex(t.id).takeIf { it >= 0 && t.visible }
        }

    /**
     * Terapkan config ke dock + banner + aksen. Urutan sel dock mengikuti
     * urutan `tabs`; spacer (tempat bubble Cari) tetap di tengah (posisi
     * ke-3). Semua tab hidden -> tampilkan semua dengan default.
     */
    private fun applyRemoteConfig(config: RemoteConfig) {
        remoteConfig = config
        remoteAccent = config.accentColor()
        val tabs = if (config.tabs.any { it.visible }) config.tabs else RemoteConfig.DEFAULT.tabs
        dockBar.removeAllViews()
        var spacerAdded = false
        tabs.forEachIndexed { i, t ->
            if (i == 2) {
                dockBar.addView(dockSpacer)
                spacerAdded = true
            }
            val item = dockItems.firstOrNull { it.tab == RemoteConfig.tabIndex(t.id) } ?: return@forEachIndexed
            item.label.text = t.label.ifEmpty { RemoteConfig.defaultLabel(t.id) }
            item.cell.visibility = if (t.visible) View.VISIBLE else View.GONE
            dockBar.addView(item.cell)
        }
        if (!spacerAdded) dockBar.addView(dockSpacer)
        // Banner: satu untuk semua tab, maks 140 karakter; kosong = sembunyi.
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val bannerText = config.banner.trim().take(RemoteConfig.MAX_BANNER_CHARS)
        if (bannerText.isEmpty()) {
            remoteBanner.visibility = View.GONE
        } else {
            remoteBanner.text = bannerText
            remoteBanner.setTextColor(palette.ink)
            remoteBanner.background = ThemeHelper.cardBackground(this, palette)
            remoteBanner.visibility = View.VISIBLE
        }
        // Bila tab aktif disembunyikan -> showTab pindah ke visible pertama.
        showTab(selectedTab)
    }

    /** Minta tangkap ulang blur kaca (saat konten berubah). */
    private fun refreshGlass() {
        dockBarBg.scheduleRefresh()
        dockCariBg.scheduleRefresh()
    }

    private fun showTab(tab: Int) {
        // v1.1.14: tab yang disembunyikan config tidak bisa dibuka —
        // pindah ke tab visible pertama (fail-closed bila semua hidden).
        val visible = visibleTabIndices()
        val effective = if (tab in visible) tab else visible.firstOrNull() ?: 0
        // v1.1.38: simpan posisi ScrollView tab lama sebelum pindah.
        ScrollStateStore.saveScrollY(scrollPrefs, "main_$selectedTab", mainScroll.scrollY)
        selectedTab = effective
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        cerpenTab.visibility = if (effective == 0) View.VISIBLE else View.GONE
        newsTab.visibility = if (effective == 1) View.VISIBLE else View.GONE
        komikTab.visibility = if (effective == 2) View.VISIBLE else View.GONE
        koleksiTab.visibility = if (effective == 3) View.VISIBLE else View.GONE
        dockItems.forEach { styleDockItem(it, it.tab == effective, palette) }
        // v1.1.38: kembalikan posisi scroll tab yang baru tampil (daftar
        // + ScrollView) — restore dilewati bila user sudah menggulir.
        restoreTabScroll()
    }

    // ============ POSISI SCROLL PERSISTEN (v1.1.38) ============
    // Perintah user 16 Nov 2026: posisi scroll tersimpan persis per daftar
    // (Cerita, Berita, Komik, Koleksi) — kembali saat pindah tab / keluar
    // lalu kembali, termasuk setelah aplikasi ditutup (SharedPreferences).
    // Daftar yang sedang terfilter (query tidak kosong) TIDAK disimpan /
    // di-restore — posisi tersimpan milik daftar penuh; saat query
    // dibersihkan, daftar penuh kembali dan restore berlaku lagi.
    private fun scrollKeyFor(list: RecyclerView): String = when (list) {
        cerpenList -> "cerpen"
        newsList -> "news"
        komikList -> "komik"
        historyList -> "history"
        bookmarkList -> "bookmark"
        seriesBookmarkList -> "series_bookmark"
        else -> "unknown"
    }

    private fun scrollQueryFor(key: String): String = when (key) {
        "cerpen" -> query
        "news" -> newsQuery
        "komik" -> komikQuery
        else -> ""
    }

    private fun saveListScroll(list: RecyclerView) {
        val key = scrollKeyFor(list)
        if (key == "unknown") return
        if (scrollQueryFor(key).isNotEmpty()) return
        val lm = list.layoutManager as? LinearLayoutManager ?: return
        ScrollStateStore.capture(lm)?.let { ScrollStateStore.save(scrollPrefs, key, it) }
    }

    private fun restoreListScroll(list: RecyclerView) {
        val key = scrollKeyFor(list)
        if (key == "unknown") return
        if (key in userScrolledKeys) return
        if (scrollQueryFor(key).isNotEmpty()) return
        // Jangan menarik posisi saat user sedang menggulir (drag/fling).
        if (list.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        val lm = list.layoutManager as? LinearLayoutManager ?: return
        val count = list.adapter?.itemCount ?: 0
        val saved = ScrollStateStore.load(scrollPrefs, key) ?: return
        val pos = ScrollStateStore.clamp(saved, count) ?: return
        ScrollStateStore.apply(lm, pos)
    }

    /** Daftar tab yang sedang tampil + ScrollView-nya. */
    private fun restoreTabScroll() {
        val lists = when (selectedTab) {
            0 -> listOf(cerpenList)
            1 -> listOf(newsList)
            2 -> listOf(komikList)
            else -> listOf(historyList, bookmarkList, seriesBookmarkList)
        }
        lists.forEach { list -> list.post { restoreListScroll(list) } }
        mainScroll.post {
            val y = ScrollStateStore.loadScrollY(scrollPrefs, "main_$selectedTab")
            if (y > 0) mainScroll.scrollTo(0, y)
        }
    }

    /** Simpan semua daftar + ScrollView (dipanggil onPause). */
    private fun saveAllScroll() {
        listOf(cerpenList, newsList, komikList, historyList, bookmarkList, seriesBookmarkList)
            .forEach { saveListScroll(it) }
        ScrollStateStore.saveScrollY(scrollPrefs, "main_$selectedTab", mainScroll.scrollY)
    }

    /** Pasang penjaga scroll ke satu daftar: tandai guliran user + simpan saat berhenti. */
    private fun attachScrollGuard(list: RecyclerView) {
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                val key = scrollKeyFor(recyclerView)
                if (key == "unknown") return
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    userScrolledKeys.add(key)
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    saveListScroll(recyclerView)
                }
            }
        })
    }

    /** Setelah adapter baru dipasang: izinkan restore + jadwalkan (setelah layout). */
    private fun requestListRestore(list: RecyclerView) {
        userScrolledKeys.remove(scrollKeyFor(list))
        list.post { restoreListScroll(list) }
    }

    private fun styleDockItem(item: DockItem, selected: Boolean, palette: ThemePalette) {
        // v1.1.14: aksen config menggantikan palette.accent HANYA untuk
        // label/ikon tab aktif di dock — warna lain tidak berubah.
        // v1.1.41: ikon vector di-tint (dulu warna teks emoji).
        val color = if (selected) remoteAccent ?: palette.accent else palette.muted
        item.icon.imageTintList = ColorStateList.valueOf(color)
        item.label.setTextColor(color)
    }

    /** Bubble Cari (v1.1.11): fokus ke kolom cari TAB YANG SEDANG
     * AKTIF, scroll ke atas, tampilkan keyboard. Koleksi tidak punya
     * kolom cari — tetap lompat ke Cerpen seperti dulu. */
    private fun focusSearch() {
        val target: EditText = when (selectedTab) {
            1 -> searchNewsInput
            2 -> searchKomikInput
            else -> {
                if (selectedTab == 3) showTab(0)
                searchInput
            }
        }
        mainScroll.post {
            mainScroll.smoothScrollTo(0, 0)
            target.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** Ketuk-ulang tab aktif (v1.1.11): scroll ke atas + refresh
     * konten (syncNow tanpa throttle, sama seperti pull-to-refresh).
     * Koleksi isinya lokal — scroll saja, tanpa sync. */
    private fun onTabReselected(tab: Int) {
        mainScroll.post { mainScroll.smoothScrollTo(0, 0) }
        when (tab) {
            0 -> { cerpenList.scrollToPosition(0); syncNow() }
            1 -> { newsList.scrollToPosition(0); syncNow() }
            2 -> { komikList.scrollToPosition(0); syncNow() }
            3 -> Unit
        }
    }

    private fun openNewsDetail(article: NewsArticle) {
        val i = Intent(this, NewsDetailActivity::class.java)
        i.putExtra(NewsDetailActivity.EXTRA_TITLE, article.title)
        i.putExtra(NewsDetailActivity.EXTRA_SOURCE, article.source)
        i.putExtra(NewsDetailActivity.EXTRA_DATE, article.date)
        i.putExtra(NewsDetailActivity.EXTRA_SUMMARY, article.summary)
        i.putExtra(NewsDetailActivity.EXTRA_DETAILS, article.details)
        i.putStringArrayListExtra(
            NewsDetailActivity.EXTRA_IMAGES,
            ArrayList(article.images)
        )
        i.putStringArrayListExtra(
            NewsDetailActivity.EXTRA_IMAGE_URLS,
            ArrayList(article.imageUrls)
        )
        i.putExtra(NewsDetailActivity.EXTRA_ADDED_AT, article.addedAt)
        i.putExtra(NewsDetailActivity.EXTRA_ID, article.id)
        startActivity(i)
    }

    private fun loadContent() {
        loading.visibility = View.VISIBLE
        Thread {
            val cerpen = DataManager.loadCerpen(this)
            val news = DataManager.loadNews(this)
            val komik = DataManager.loadKomik(this)
            runOnUiThread {
                // v1.1.5: semua daftar urut terbaru dulu. Berita: addedAt
                // (ISO) menurun; cerpen/komik: nomor id menurun.
                cerpenData = cerpen.sortedByDescending { ItemDates.trailingNumber(it.id) }
                newsData = news.sortedByDescending { it.addedAt.ifEmpty { it.date } }
                komikData = komik.sortedByDescending { ItemDates.trailingNumber(it.id) }
                newestCerpenId = cerpenData.firstOrNull()?.id
                newestKomikId = komikData.firstOrNull()?.id
                loading.visibility = View.GONE
                buildFilterChips()
                applyCerpenFilter()
                applyNewsList()
                applyKomikList()
                showContinueReading()
                showHistoryAndBookmarks()
                refreshGlass()
                // v1.1.20: konten sudah ada — resolve tautan berbagi yang
                // menunggu (bila ada); gagal = diam di daftar biasa.
                pendingShareToken?.let { token ->
                    pendingShareToken = null
                    handleShareToken(token)
                }
            }
        }.start()
    }

    /** v1.1.31: satu stats-batch per daftar (view + like kartu).
     *  Best-effort: gagal/offline = angka tetap disembunyikan. */
    private fun loadListSocialStats(
        items: List<Pair<String, String>>,
        apply: (Map<String, SocialApi.Stats>) -> Unit
    ) {
        if (items.isEmpty()) return
        Thread {
            val map = SocialApi.fetchStatsBatch(this, items)
            runOnUiThread { if (map.isNotEmpty()) apply(map) }
        }.start()
    }

    /** v1.1.31: total view/like per SERIES = jumlah stats semua episodenya.
     *  Backend hanya menyimpan stats per episode (ref series "cerpen-01"
     *  mengembalikan stats kosong), jadi aplikasi yang menjumlahkan.
     *  Peta hasil berkunci "kind|seriesId" — sama seperti yang dibaca adapter. */
    private fun loadSeriesSocialStats(
        episodeItems: List<Pair<String, String>>,
        apply: (Map<String, SocialApi.Stats>) -> Unit
    ) {
        if (episodeItems.isEmpty()) return
        Thread {
            val raw = SocialApi.fetchStatsBatch(this, episodeItems)
            val summed = HashMap<String, SocialApi.Stats>()
            for ((k, s) in raw) {
                val kind = k.substringBefore("|")
                val seriesId = k.substringAfter("|").substringBefore(":")
                val key = SocialApi.key(kind, seriesId)
                val prev = summed[key]
                summed[key] = if (prev == null) s.copy(myVote = 0)
                else prev.copy(
                    views = prev.views + s.views,
                    likes = prev.likes + s.likes,
                    dislikes = prev.dislikes + s.dislikes
                )
            }
            runOnUiThread { if (summed.isNotEmpty()) apply(summed) }
        }.start()
    }

    /** Item stats-batch untuk satu daftar berita (dipakai apply + polling). */
    private fun newsStatsItems(list: List<NewsArticle>): List<Pair<String, String>> =
        list.map { "berita" to SocialApi.newsRef(it) }

    /** Item stats-batch untuk satu daftar komik (per episode, lalu dijumlahkan). */
    private fun komikStatsItems(list: List<Komik>): List<Pair<String, String>> =
        list.flatMap { k -> k.episodes.map { e -> "komik" to SocialApi.komikRef(k.id, e.no) } }

    /** Item stats-batch untuk daftar campur (dipakai apply + polling). */
    private fun mixedStatsItems(mixed: List<CerbungItem>): List<Pair<String, String>> =
        mixed.flatMap {
            when (it) {
                is CerbungItem.CerpenItem -> it.cerpen.seasons.flatMap { s ->
                    s.episodes.map { e -> "cerpen" to SocialApi.cerpenRef(it.cerpen.id, s.season, e.no) }
                }
                is CerbungItem.CergamItem -> it.komik.episodes.map { e ->
                    "komik" to SocialApi.komikRef(it.komik.id, e.no)
                }
            }
        }

    /** Daftar berita (difilter query cari bila ada) — v1.1.11. */
    private fun applyNewsList() {
        val q = newsQuery.lowercase()
        val filtered = if (q.isEmpty()) newsData else newsData.filter { a ->
            a.title.lowercase().contains(q) || a.source.lowercase().contains(q)
        }
        lastNewsFiltered = filtered
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val scale = ThemeHelper.fontScale(this)
        newsList.adapter = NewsAdapter(
            filtered, { openNewsDetail(it) }, palette, scale,
            onDownload = { a, pos -> downloadNews(a, pos) }
        )
        // v1.1.38: kembalikan posisi scroll setelah adapter baru dipasang.
        requestListRestore(newsList)
        loadListSocialStats(newsStatsItems(filtered)) { m ->
            (newsList.adapter as? NewsAdapter)?.updateSocialStats(m)
        }
    }

    private fun applyKomikList() {
        val q = komikQuery.lowercase()
        val filtered = if (q.isEmpty()) komikData else komikData.filter { k ->
            k.judul.lowercase().contains(q) || k.genre.lowercase().contains(q)
        }
        lastKomikFiltered = filtered
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val scale = ThemeHelper.fontScale(this)
        komikList.adapter = KomikAdapter(
            filtered, { openKomikDetail(it) }, palette, scale,
            onDownload = { k, pos -> downloadKomik(k, pos) },
            newestId = newestKomikId
        )
        // v1.1.38: kembalikan posisi scroll setelah adapter baru dipasang.
        requestListRestore(komikList)
        loadSeriesSocialStats(komikStatsItems(filtered)) { m ->
            (komikList.adapter as? KomikAdapter)?.updateSocialStats(m)
        }
    }

    private fun openKomikDetail(komik: Komik) {
        val i = Intent(this, KomikDetailActivity::class.java)
        i.putExtra(KomikDetailActivity.EXTRA_KOMIK_ID, komik.id)
        startActivity(i)
    }

    /** Chip filter SATU baris (v1.1.33): jenis dulu (Semua/Cerbung/
     *  Cergam), lalu genre (disembunyikan bila jenis = Cergam — genre
     *  hanya memfilter cerpen). Dulu dua baris bertumpuk (genre + jenis).
     *  Satu builder untuk keduanya (dulu buildGenreChips + buildTypeChips
     *  yang isinya nyaris identik). */
    private fun buildFilterChips() {
        genreRow.removeAllViews()
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val d = resources.displayMetrics.density
        fun makeChip(label: String, selected: Boolean, onClick: () -> Unit) {
            val chip = Button(this).apply {
                text = label
                textSize = 13f
                isSingleLine = true
                // Button bawaan punya minWidth 88dp/minHeight 48dp dan
                // padding 0 begitu setBackgroundColor() mengganti background
                // 9-patch bawaan dengan ColorDrawable — teks menempel/
                // terpotong di tepi chip. Nol-kan minimum bawaan dan beri
                // padding eksplisit agar lebar chip = lebar teks + padding.
                minimumWidth = 0
                minimumHeight = 0
                setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
                setTextColor(if (selected) palette.onAccent else palette.accent)
                setBackgroundColor(if (selected) palette.accent else palette.card)
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.marginEnd = 8
                layoutParams = params
                setOnClickListener { onClick() }
            }
            genreRow.addView(chip)
        }
        for (t in listOf("Semua", "Cerbung", "Cergam")) {
            makeChip(t, t == selectedType) {
                selectedType = t
                buildFilterChips()
                applyCerpenFilter()
            }
        }
        if (selectedType != "Cergam") {
            val genres = listOf("Semua") + cerpenData.map { it.genre }.distinct()
            for (g in genres) {
                makeChip(g, g == selectedGenre) {
                    selectedGenre = g
                    buildFilterChips()
                    applyCerpenFilter()
                }
            }
        }
    }

    /** Daftar Cerbung campur cerpen + cergam (v1.1.12), terbaru dulu. */
    private fun applyCerpenFilter() {
        val q = query.lowercase()
        val cerpenItems = if (selectedType == "Cergam") emptyList() else cerpenData.filter { c ->
            (selectedGenre == "Semua" || c.genre == selectedGenre) &&
                (q.isEmpty() || c.judul.lowercase().contains(q) || c.genre.lowercase().contains(q))
        }.map { CerbungItem.CerpenItem(it) }
        val komikItems = if (selectedType == "Cerbung") emptyList() else komikData.filter { k ->
            q.isEmpty() || k.judul.lowercase().contains(q) || k.genre.lowercase().contains(q)
        }.map { CerbungItem.CergamItem(it) }
        val mixed = (cerpenItems + komikItems).sortedWith(
            compareByDescending<CerbungItem> { it.date }
                .thenByDescending { ItemDates.trailingNumber(it.id) }
        )
        lastMixedFiltered = mixed
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val scale = ThemeHelper.fontScale(this)
        cerpenList.adapter = CerbungAdapter(
            mixed, { openDetail(it) }, { openKomikDetail(it) }, palette, scale,
            onCerpenDownload = { c, pos -> downloadCerpen(c, pos) },
            onKomikDownload = { k, pos -> downloadKomik(k, pos) },
            newestCerpenId = newestCerpenId,
            newestKomikId = newestKomikId
        )
        // v1.1.38: kembalikan posisi scroll setelah adapter baru dipasang.
        requestListRestore(cerpenList)
        loadSeriesSocialStats(mixedStatsItems(mixed)) { m ->
            (cerpenList.adapter as? CerbungAdapter)?.updateSocialStats(m)
        }
    }

    private fun showContinueReading() {
        val last = ProgressStore.getLast(this)
        if (last == null) {
            continueSection.visibility = View.GONE
            return
        }
        val cerpen = cerpenData.firstOrNull { it.id == last.cerpenId } ?: run {
            continueSection.visibility = View.GONE
            return
        }
        val ep = cerpen.episode(last.season, last.episode)
        continueSection.visibility = View.VISIBLE
        continueTitle.text = cerpen.judul
        val epTitle = ep?.judul ?: "Episode ${last.episode}"
        continueMeta.text = "Season ${last.season} · Episode ${last.episode}: $epTitle · ${last.percent}% dibaca"
        continueButton.setOnClickListener {
            openReader(cerpen.id, last.season, last.episode)
        }
    }

    private fun showHistoryAndBookmarks() {
        // Riwayat baca.
        val history = ProgressStore.getHistory(this).mapNotNull { h ->
            val c = cerpenData.firstOrNull { it.id == h.cerpenId } ?: return@mapNotNull null
            val ep = c.episode(h.season, h.episode) ?: return@mapNotNull null
            Triple(c, h.season, ep)
        }
        if (history.isEmpty()) {
            historySection.visibility = View.GONE
        } else {
            historySection.visibility = View.VISIBLE
            val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
            val scale = ThemeHelper.fontScale(this)
            historyList.adapter = HistoryAdapter(history, { c, s, e -> openReader(c.id, s, e.no) }, palette, scale)
        }
        // Bookmark.
        val marks = ProgressStore.getBookmarks(this).mapNotNull { b ->
            val c = cerpenData.firstOrNull { it.id == b.cerpenId } ?: return@mapNotNull null
            val ep = c.episode(b.season, b.episode) ?: return@mapNotNull null
            Triple(c, b.season, ep)
        }
        if (marks.isEmpty()) {
            bookmarkSection.visibility = View.GONE
        } else {
            bookmarkSection.visibility = View.VISIBLE
            val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
            val scale = ThemeHelper.fontScale(this)
            bookmarkList.adapter = HistoryAdapter(marks, { c, s, e -> openReader(c.id, s, e.no) }, palette, scale)
        }
        // v1.1.33: konten yang disimpan lewat tombol bookmark di halaman
        // detail (cerpen/komik/berita) — ketuk untuk buka halaman detail.
        // Di-resolve dari data yang sudah dimuat; yang sudah tidak ada
        // di katalog dilewati (bukan dikarang).
        val saved = ProgressStore.getSeriesBookmarks(this).mapNotNull { b ->
            when (b.kind) {
                "cerpen" -> {
                    val c = cerpenData.firstOrNull { it.id == b.id } ?: return@mapNotNull null
                    Triple(c.judul, "Cerpen · ${c.totalEpisodes} episode · ${c.genre}") { openDetail(c) }
                }
                "komik" -> {
                    val k = komikData.firstOrNull { it.id == b.id } ?: return@mapNotNull null
                    Triple(k.judul, "Komik · ${k.totalEpisodes} episode · ${k.totalPanels} panel") { openKomikDetail(k) }
                }
                "berita" -> {
                    val a = newsData.firstOrNull { SocialApi.newsRef(it) == b.id } ?: return@mapNotNull null
                    val dateLabel = if (a.date.isNotEmpty()) " · ${ItemDates.format(a.date)}" else ""
                    Triple(a.title, "Berita · ${a.source}$dateLabel") { openNewsDetail(a) }
                }
                else -> null
            }
        }
        if (saved.isEmpty()) {
            seriesBookmarkSection.visibility = View.GONE
        } else {
            seriesBookmarkSection.visibility = View.VISIBLE
            val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
            val scale = ThemeHelper.fontScale(this)
            seriesBookmarkList.adapter = SeriesBookmarkAdapter(saved, palette, scale)
        }
        // v1.1.38: kembalikan posisi scroll ketiga daftar Koleksi.
        requestListRestore(historyList)
        requestListRestore(bookmarkList)
        requestListRestore(seriesBookmarkList)
    }

    private fun openDetail(cerpen: Cerpen) {
        val i = Intent(this, DetailActivity::class.java)
        i.putExtra(DetailActivity.EXTRA_CERPEN_ID, cerpen.id)
        startActivity(i)
    }

    // v1.1.30: buka episode cerpen lewat gerbang koin — semua jalur baca
    // (lanjutkan, riwayat, bookmark, tautan berbagi) lewat sini.
    private fun openReader(cerpenId: String, season: Int, episode: Int) {
        val locallyRead = ProgressStore.isDone(this, cerpenId, season, episode) ||
            ProgressStore.getHistory(this).any {
                it.cerpenId == cerpenId && it.season == season && it.episode == episode
            }
        CoinUi.openEpisode(this, "cerpen", cerpenId, season, episode, locallyRead) {
            val i = Intent(this, ReaderActivity::class.java)
            i.putExtra(ReaderActivity.EXTRA_CERPEN_ID, cerpenId)
            i.putExtra(ReaderActivity.EXTRA_SEASON, season)
            i.putExtra(ReaderActivity.EXTRA_EPISODE, episode)
            startActivity(i)
        }
    }

    // ============ NAVIGATION DRAWER (v1.1.30) ============
    // Drawer hanya merapikan navigasi — semua tujuan memanggil handler
    // yang sudah ada (showTab / activity lain / cek update). Tidak ada
    // alur baca/sync/update yang diubah di sini.

    private fun setupDrawer() {
        drawerLayout = findViewById(R.id.drawer_layout)
        navView = findViewById(R.id.nav_view)
        drawerButton = findViewById(R.id.drawer_button)
        coinChip = findViewById(R.id.coin_chip)
        drawerButton.setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        coinChip.setOnClickListener { startActivity(CoinUi.accountIntent(this)) }
        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.drawer_account -> startActivity(CoinUi.accountIntent(this))
                R.id.drawer_redeem -> startActivity(CoinUi.accountIntent(this, redeemFirst = true))
                R.id.drawer_donate -> CoinUi.openDonate(this)
                R.id.drawer_home -> showTab(0)
                R.id.drawer_collection -> showTab(3)
                R.id.drawer_komik -> showTab(2)
                R.id.drawer_news -> showTab(1)
                R.id.drawer_leaderboard -> startActivity(Intent(this, LeaderboardActivity::class.java))
                R.id.drawer_history -> startActivity(Intent(this, HistoryActivity::class.java))
                R.id.drawer_purchased -> startActivity(Intent(this, PurchasedActivity::class.java))
                R.id.drawer_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                R.id.drawer_check_update -> checkForAppUpdateManual()
                R.id.drawer_about -> showAboutDialog()
            }
            true
        }
        refreshCoinChip()
        refreshDrawerHeader()
    }

    /** Chip saldo di header — dari cache CoinStore (di-refresh tiap resume). */
    private fun refreshCoinChip() {
        if (!::coinChip.isInitialized) return
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        val state = CoinStore.snapshot(this)
        coinChip.text = "${state.balance} koin"
        // v1.1.30.1: chip ikut palet — dulu card_bg statis putih di tema Malam.
        coinChip.background = ThemeHelper.cardBackground(this, palette)
        coinChip.setTextColor(palette.accent)
        drawerButton.setTextColor(palette.titleInk)
    }

    /** Header drawer: nama/ID akun (atau Guest + ID perangkat) + saldo + VIP. */
    private fun refreshDrawerHeader() {
        if (!::navView.isInitialized) return
        val header = navView.getHeaderView(0) ?: return
        val palette = ThemeHelper.palette(ProgressStore.getTheme(this))
        // v1.1.30.1: drawer ikut palet — dulu @color/paper statis terang
        // (latar + header) di tema Malam.
        navView.setBackgroundColor(palette.bg)
        navView.itemTextColor = ColorStateList.valueOf(palette.ink)
        header.setBackgroundColor(palette.card)
        val state = CoinStore.snapshot(this)
        val nameView: TextView = header.findViewById(R.id.drawer_header_name)
        val idView: TextView = header.findViewById(R.id.drawer_header_id)
        val balanceView: TextView = header.findViewById(R.id.drawer_header_balance)
        val vipView: TextView = header.findViewById(R.id.drawer_header_vip)
        nameView.setTextColor(palette.titleInk)
        idView.setTextColor(palette.muted)
        balanceView.setTextColor(palette.accent)
        vipView.setTextColor(palette.accent)
        if (state.hasSession) {
            nameView.text = state.username ?: "Akun"
            idView.text = "ID: ${state.userId ?: "-"}"
        } else {
            nameView.text = "Guest"
            idView.text = "ID perangkat: ${CoinGate.shortId(CoinStore.deviceId(this))}"
        }
        balanceView.text = "${state.balance} koin"
        val vipLeft = CoinGate.vipRemainingText(state.vipExpiresAtMs, System.currentTimeMillis())
        if (vipLeft != null) {
            vipView.visibility = View.VISIBLE
            vipView.text = "VIP aktif · $vipLeft"
        } else {
            vipView.visibility = View.GONE
        }
        // Dukung kreator: tampil hanya bila donate_url terisi (config online).
        navView.menu.findItem(R.id.drawer_donate)?.isVisible =
            RemoteConfig.loadCached(this).donateUrl.isNotBlank()
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this)
            .setTitle("Cerpen Hozin v${BuildConfig.VERSION_NAME}")
            .setMessage(
                "Cerita bersambung Indonesia · baca offline.\n" +
                    "Koin dipakai untuk membuka episode terkunci; " +
                    "episode pertama tiap series gratis."
            )
            .setPositiveButton("Tutup", null)
            .show()
    }

    // ============ DEEP LINK TAUTAN BERBAGI (v1.1.20) ============
    // Tautan https://hozinking.my.id/s/<token> masuk lewat intent-filter
    // di manifest. Resolve di thread latar; gagal (404 / tanpa internet
    // / konten tidak ada) = diam di daftar biasa (fail-open, tanpa crash
    // dan tanpa dialog error). Berita dicari berdasarkan judul — sama
    // seperti kunci unduh offline-nya (NewsArticle tidak punya id).

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val token = ShareLink.extractTokenFromPath(intent.data?.path) ?: return
        if (cerpenData.isNotEmpty() || newsData.isNotEmpty() || komikData.isNotEmpty()) {
            handleShareToken(token)
        } else {
            pendingShareToken = token
        }
    }

    /** Resolve token lalu navigasi; gagal = tetap di daftar biasa. */
    private fun handleShareToken(token: String) {
        Thread {
            val resolved = ShareLink.resolveShare(token) ?: return@Thread
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                navigateResolved(resolved)
            }
        }.start()
    }

    private fun navigateResolved(r: ShareLink.ResolvedShare) {
        when (r.contentType) {
            "cerpen" -> {
                val c = cerpenData.firstOrNull { it.id == r.contentId } ?: return
                val season = r.season
                val episode = r.episodeNo
                if (season != null && episode != null && c.episode(season, episode) != null) {
                    openReader(c.id, season, episode)
                } else {
                    openDetail(c)
                }
            }
            "komik" -> {
                val k = komikData.firstOrNull { it.id == r.contentId } ?: return
                val episode = r.episodeNo
                if (episode != null && k.episode(episode) != null) {
                    // v1.1.30: tautan berbagi ke episode komik juga lewat gerbang.
                    val locallyRead = CoinStore.isKomikReadLocally(this, k.id, episode) ||
                        ProgressStore.getLastKomik(this, k.id)?.episode == episode
                    // v1.1.39: aturan buka offline (semua panel terunduh).
                    val downloaded = k.episode(episode)?.let { DataManager.isKomikEpisodeOffline(this, it) } ?: false
                    CoinUi.openEpisode(this, "komik", k.id, 1, episode, locallyRead, downloaded) {
                        val i = Intent(this, KomikReaderActivity::class.java)
                        i.putExtra(KomikReaderActivity.EXTRA_KOMIK_ID, k.id)
                        i.putExtra(KomikReaderActivity.EXTRA_EPISODE, episode)
                        startActivity(i)
                    }
                } else {
                    openKomikDetail(k)
                }
            }
            "berita" -> {
                val a = newsData.firstOrNull { it.title == r.contentId } ?: return
                openNewsDetail(a)
            }
            else -> Unit
        }
    }

    // ============ UNDUH PER KONTEN (v1.1.5) ============
    // Progres tampil di tombol baris itu ("Mengunduh 3/10…"); selesai
    // -> baris di-refresh (tombol jadi ikon unduh) + toast ringkasan.

    /** Update tombol Unduh baris yang sedang terlihat. */
    private fun setRowDownloading(list: RecyclerView, pos: Int, text: String) {
        val vh = list.findViewHolderForAdapterPosition(pos) as? DownloadRow ?: return
        vh.downloadButton.text = text
        vh.downloadButton.isEnabled = false
    }

    /** Refresh satu baris setelah unduh selesai (ikon/badge dihitung ulang). */
    private fun refreshRow(list: RecyclerView, pos: Int) {
        list.adapter?.notifyItemChanged(pos)
    }

    private fun downloadCerpen(c: Cerpen, pos: Int) {
        if (!downloadingKeys.add("cerpen:${c.id}")) return
        DataManager.downloadCerpen(this, c, onProgress = { done, total, _ ->
            setRowDownloading(cerpenList, pos, "Mengunduh $done/$total…")
        }) { result ->
            downloadingKeys.remove("cerpen:${c.id}")
            refreshRow(cerpenList, pos)
            Toast.makeText(this, downloadToast(result, "Cover"), Toast.LENGTH_LONG).show()
        }
    }

    private fun downloadNews(a: NewsArticle, pos: Int) {
        if (!downloadingKeys.add("news:${a.title}")) return
        DataManager.downloadNewsItem(this, a, onProgress = { done, total, _ ->
            setRowDownloading(newsList, pos, "Mengunduh $done/$total…")
        }) { result ->
            downloadingKeys.remove("news:${a.title}")
            refreshRow(newsList, pos)
            Toast.makeText(this, downloadToast(result, "Gambar"), Toast.LENGTH_LONG).show()
        }
    }

    private fun downloadKomik(k: Komik, pos: Int) {
        if (!downloadingKeys.add("komik:${k.id}")) return
        DataManager.downloadKomik(this, k, onProgress = { done, total, _ ->
            setRowDownloading(komikList, pos, "Mengunduh $done/$total…")
        }) { result ->
            downloadingKeys.remove("komik:${k.id}")
            refreshRow(komikList, pos)
            Toast.makeText(this, downloadToast(result, "Panel"), Toast.LENGTH_LONG).show()
        }
    }

    private fun downloadToast(result: SyncResult, what: String): String {
        return if (result.downloaded == 0 && result.failed == 0) {
            "Sudah tersimpan offline"
        } else if (result.failed == 0) {
            "$what tersimpan offline (${result.downloaded} baru)"
        } else if (result.downloaded == 0) {
            "Gagal mengunduh — periksa internet lalu coba lagi"
        } else {
            "${result.downloaded} $what diunduh, ${result.failed} gagal — coba lagi saat sinyal bagus"
        }
    }

    /** Tandai satu proses sync sedang berjalan (ganti tombol yang dihapus). */
    private fun setSyncBusy(busy: Boolean) {
        syncBusy = busy
    }

    /** Tampilkan progres sync: bilah determinan bila total diketahui. */
    private fun showSyncProgress(done: Int, total: Int, label: String) {
        syncProgressBar.visibility = View.VISIBLE
        syncProgressText.visibility = View.VISIBLE
        if (total > 0) {
            syncProgressBar.isIndeterminate = false
            syncProgressBar.max = total
            syncProgressBar.progress = done
            syncProgressText.text = "$label ($done/$total)"
        } else {
            syncProgressBar.isIndeterminate = true
            syncProgressText.text = label
        }
    }

    private fun hideSyncProgress() {
        syncProgressBar.visibility = View.GONE
        syncProgressText.visibility = View.GONE
    }

    /**
     * Perbaikan Des 2026 (bug refresh): bind ulang baris daftar yang
     * sedang tampil TANPA membuat ulang adapter (posisi scroll tetap).
     * Rebind memicu CoverCache.loadInto lagi per baris, jadi thumb/
     * cover yang BARU tiba di server (atau baru berhasil diunduh)
     * langsung dicoba tampil — sebelumnya refresh yang menemukan
     * katalog tidak berubah (changed = false) tidak menyentuh daftar
     * sama sekali, sehingga placeholder cover tetap placeholder walau
     * gambarnya sudah ada di server. Dipanggil tiap sync sukses,
     * berubah atau tidak (selama tidak offline / terkunci versi).
     */
    private fun rebindVisibleLists() {
        listOf(cerpenList, newsList, komikList, historyList, bookmarkList, seriesBookmarkList)
            .forEach { it.adapter?.notifyDataSetChanged() }
    }

    // ============ AUTO-UPDATE KONTEN (v1.1.6) ============
    // Tiap buka aplikasi / kembali ke aplikasi: cek manifest GitHub dan
    // perbarui katalog konten baru (cerpen/berita/komik) secara otomatis,
    // tanpa aksi pengguna. v1.1.32: gambar TIDAK ikut diunduh saat sync
    // (on-demand saat konten dibuka). Throttle maks 1x per 5 menit
    // (v1.1.28: dulu 30 menit — aplikasi yang dibuka lagi dalam 30 menit
    // tidak pernah tahu ada konten baru). Fail-open: tanpa internet atau
    // gagal = diam, konten lama tetap bisa dibaca. Toast HANYA bila ada
    // konten baru — bila sudah terbaru, diam. v1.1.36: TIDAK ADA lagi cek
    // berkala saat aplikasi terbuka (dulu tiap 5 menit) — refresh hanya
    // saat aplikasi dibuka (throttle 5 menit di bawah) atau tarik untuk
    // refresh. Angka view/like daftar juga tidak lagi di-poll tiap
    // 60 detik; angka dimuat saat daftar diterapkan (buka/filter/ganti
    // tab) — fiturnya tetap, pollingnya yang hilang.
    private fun autoSyncContent(force: Boolean = false) {
        // Jangan tumpuk dengan sync manual yang sedang berjalan.
        if (syncBusy) return
        // v1.1.32: versi dikunci server — sync diblokir sampai update.
        if (serverVersionLocked) {
            showVersionLockedDialog()
            return
        }
        val now = System.currentTimeMillis()
        val last = updatePrefs.getLong("last_auto_sync_ms", 0)
        if (!force && now - last < 5 * 60 * 1000L) return
        updatePrefs.edit().putLong("last_auto_sync_ms", now).apply()
        setSyncBusy(true)
        DataManager.syncContent(this, onProgress = { done, total, label ->
            showSyncProgress(done, total, label)
        }) { result ->
            setSyncBusy(false)
            hideSyncProgress()
            // Perbaikan Des 2026: tarikan refresh yang terjadi SELAMA
            // auto-sync sedang jalan memicu syncNow() yang langsung
            // return (syncBusy) — spinner-nya tidak pernah dimatikan
            // siapa pun, karena callback auto-sync ini tidak menyentuh
            // swipeRefresh. Matikan di sini supaya tidak nyangkut.
            swipeRefresh.isRefreshing = false
            if (result.versionLocked) {
                serverVersionLocked = true
                setVersionLockedPersisted(true)
                showVersionLockedDialog()
            } else {
                // v1.1.38: sync berhasil tanpa kunci (dan tidak offline) =
                // penanda kunci lama dihapus.
                if (!result.offline) {
                    serverVersionLocked = false
                    setVersionLockedPersisted(false)
                }
                if (result.changed) {
                    loadContent()
                    Toast.makeText(this, "Konten diperbarui", Toast.LENGTH_SHORT).show()
                } else if (!result.offline) {
                    // Perbaikan Des 2026: katalog tidak berubah bukan
                    // berarti gambar tidak berubah — cover/thumb yang
                    // baru tiba di server tetap harus dicoba tampil.
                    rebindVisibleLists()
                }
            }
        }
    }

    private fun syncNow() {
        // v1.1.14: pull-to-refresh juga me-refresh remote config
        // (non-blocking, sejajar dengan sync konten — tetap jalan walau
        // sync konten sedang sibuk).
        fetchRemoteConfig()
        // Cegah sync ganda (auto + tarik bersamaan).
        // Perbaikan Des 2026 (bug refresh): SwipeRefreshLayout sudah
        // menyalakan spinner SEBELUM memanggil listener ini — return
        // tanpa mematikannya membuat spinner berputar selamanya.
        // Dulu kedua return awal ini tidak menyentuh isRefreshing.
        if (syncBusy) {
            swipeRefresh.isRefreshing = false
            return
        }
        // v1.1.32: versi dikunci server — sync diblokir sampai update.
        if (serverVersionLocked) {
            swipeRefresh.isRefreshing = false
            showVersionLockedDialog()
            return
        }
        setSyncBusy(true)
        swipeRefresh.isRefreshing = true
        DataManager.syncContent(this, onProgress = { done, total, label ->
            showSyncProgress(done, total, label)
        }) { result ->
            setSyncBusy(false)
            swipeRefresh.isRefreshing = false
            hideSyncProgress()
            if (result.versionLocked) {
                serverVersionLocked = true
                setVersionLockedPersisted(true)
                showVersionLockedDialog()
            } else {
                // v1.1.38: sync berhasil tanpa kunci (dan tidak offline) =
                // penanda kunci lama dihapus.
                if (!result.offline) {
                    serverVersionLocked = false
                    setVersionLockedPersisted(false)
                }
                if (result.changed) {
                    loadContent()
                    Toast.makeText(this, "Konten diperbarui", Toast.LENGTH_SHORT).show()
                } else {
                    // v1.1.35: jangan lagi "Sudah terbaru / tidak ada
                    // internet" — dua keadaan itu pesannya dipisah.
                    // Perbaikan Des 2026: walau katalog tidak berubah,
                    // bind ulang daftar supaya cover/thumb yang baru
                    // tiba di server dicoba tampil (lihat
                    // rebindVisibleLists) — jangan diam di placeholder.
                    if (!result.offline) rebindVisibleLists()
                    Toast.makeText(this, syncUnchangedToast(result), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ============ AUTO-UPDATE APLIKASI (v1.1.5) ============
    // Sumber: GitHub Releases API (otomatis, tanpa file versi manual).
    // Fail-open: cek gagal (tanpa internet / API error) = diam, aplikasi
    // tetap jalan normal. Dialog ini HANYA update kode — konten di-sync
    // DataManager dan bisa update tanpa update APK.

    /**
     * Cek update MANUAL (v1.1.15, tombol "Periksa Pembaruan" di Pengaturan):
     * lewati throttle 6 jam + abaikan dismissed_tag. Hasil SELALU
     * diberitahu: ada update -> dialog seperti biasa; sudah terbaru ->
     * toast; gagal jaringan/respons aneh -> toast gagal (jangan diam).
     * Throttle auto-check 6 jam TIDAK diubah (last_check_ms tetap
     * ditulis agar auto-check tidak langsung mengulang).
     */
    private fun checkForAppUpdateManual() {
        val installed = BuildConfig.VERSION_NAME
        updatePrefs.edit().putLong("last_check_ms", System.currentTimeMillis()).apply()
        Thread {
            // v1.1.29: versi dari CMS Worker (fallback workers.dev bila
            // hozinking.my.id gagal koneksi). Daftar tag tidak lagi
            // diambil — decide(tags kosong) = Soft, sesuai logika lama.
            val latestJson = try {
                Hosts.withFallback(UpdateCheck.LATEST_RELEASE_URL) {
                    UpdateCheck.fetchText(
                        it, BuildConfig.VERSION_NAME, AppUpdate.installedSignerSha256(this),
                        CoinStore.deviceId(this)
                    )
                }
            } catch (e: IOException) {
                null
            }
            // v1.1.32: server mengunci versi ini (HTTP 426) — paksa update.
            if (UpdateCheck.versionLocked) {
                runOnUiThread {
                    serverVersionLocked = true
                    setVersionLockedPersisted(true)
                    showVersionLockedDialog()
                }
                return@Thread
            }
            if (latestJson == null) {
                runOnUiThread {
                    Toast.makeText(this, "Gagal memeriksa pembaruan — periksa internet lalu coba lagi", Toast.LENGTH_LONG).show()
                }
                return@Thread
            }
            val latest = UpdateCheck.parseLatestRelease(latestJson)
            if (latest == null) {
                runOnUiThread {
                    Toast.makeText(this, "Gagal memeriksa pembaruan — respons tidak dikenal", Toast.LENGTH_LONG).show()
                }
                return@Thread
            }
            // v1.1.23: signer tidak cocok = paksa update meski versi
            // mengklaim terbaru (jangan toast "Sudah versi terbaru").
            if (isSignerMismatch()) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showUpdateDialog(UpdateCheck.Decision.SignerMismatch(latest))
                }
                return@Thread
            }
            if (UpdateCheck.compareVersions(latest.version, installed) <= 0) {
                runOnUiThread {
                    Toast.makeText(this, "Sudah versi terbaru (v$installed)", Toast.LENGTH_SHORT).show()
                }
                return@Thread
            }
            val decision = UpdateCheck.decide(installed, latest, emptyList())
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (decision is UpdateCheck.Decision.Force) {
                    updatePrefs.edit()
                        .putString("force_tag", decision.release.tag)
                        .putString("force_apk_url", decision.release.apkUrl)
                        .apply()
                }
                showUpdateDialog(decision)
            }
        }.start()
    }

    /** Cek update: onCreate + onResume, throttle maks 1x per 6 jam. */
    private fun checkForAppUpdate() {
        val installed = BuildConfig.VERSION_NAME
        // v1.1.23: pulihkan dialog yang tertunda (rotasi / proses mati).
        if (restorePendingUpdateDialog(installed)) return
        // v1.1.23: cek SHA signer lokal (tanpa jaringan). Bila tidak
        // cocok, throttle dilewati — mismatch harus dicek tiap buka.
        val signerMismatch = isSignerMismatch()
        // Force yang tertunda (tersimpan di prefs) tampil lagi tanpa jaringan.
        val forceTag = updatePrefs.getString("force_tag", null)
        val forceUrl = updatePrefs.getString("force_apk_url", null)
        if (forceTag != null && UpdateCheck.compareVersions(forceTag, installed) > 0) {
            val release = UpdateCheck.ReleaseInfo(
                forceTag, forceTag.removePrefix("v").removePrefix("V"), forceUrl
            )
            showUpdateDialog(UpdateCheck.Decision.Force(release))
            return
        }
        val now = System.currentTimeMillis()
        val last = updatePrefs.getLong("last_check_ms", 0)
        if (!signerMismatch && now - last < 6 * 60 * 60 * 1000L) return
        Thread {
            // v1.1.39: throttle baru dikonsumsi bila cek benar-benar
            // selesai (server menjawab — 200/426/403/404). Gagal jaringan
            // (IOException di kedua host) TIDAK mengonsumsi throttle:
            // dulu start offline menghabiskan jatah 6 jam sehingga dialog
            // kunci tidak pernah muncul saat data dinyalakan lagi.
            var networkFailed = false
            val latestJson = try {
                Hosts.withFallback(UpdateCheck.LATEST_RELEASE_URL) {
                    UpdateCheck.fetchText(
                        it, BuildConfig.VERSION_NAME, AppUpdate.installedSignerSha256(this),
                        CoinStore.deviceId(this)
                    )
                }
            } catch (e: IOException) {
                networkFailed = true
                null
            }
            if (!networkFailed) {
                updatePrefs.edit().putLong("last_check_ms", System.currentTimeMillis()).apply()
            }
            // v1.1.32: server mengunci versi ini (HTTP 426) — paksa update.
            if (UpdateCheck.versionLocked) {
                runOnUiThread {
                    serverVersionLocked = true
                    setVersionLockedPersisted(true)
                    showVersionLockedDialog()
                }
                return@Thread
            }
            val latest = latestJson?.let { UpdateCheck.parseLatestRelease(it) }
            val decision = when {
                // Signer salah = paksa update apa pun kata versi. Tanpa
                // jaringan, rilis sintetis (tanpa apkUrl) — tombol Update
                // membuka halaman rilis lewat browser.
                signerMismatch -> UpdateCheck.Decision.SignerMismatch(
                    latest ?: UpdateCheck.ReleaseInfo("mismatch", installed, null)
                )
                latest == null -> UpdateCheck.Decision.None
                else -> UpdateCheck.decide(installed, latest, emptyList())
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (decision) {
                    is UpdateCheck.Decision.None -> Unit
                    is UpdateCheck.Decision.Soft -> {
                        // Sekali ditutup untuk versi itu, jangan muncul lagi
                        // sampai ada versi yang LEBIH baru.
                        if (updatePrefs.getString("dismissed_tag", null) == decision.release.tag) return@runOnUiThread
                        showUpdateDialog(decision)
                    }
                    is UpdateCheck.Decision.Force -> {
                        updatePrefs.edit()
                            .putString("force_tag", decision.release.tag)
                            .putString("force_apk_url", decision.release.apkUrl)
                            .apply()
                        showUpdateDialog(decision)
                    }
                    is UpdateCheck.Decision.SignerMismatch -> showUpdateDialog(decision)
                }
            }
        }.start()
    }

    /** v1.1.23: true bila SHA signer terpasang bisa dibaca DAN tidak cocok resmi. */
    private fun isSignerMismatch(): Boolean {
        val sha = AppUpdate.installedSignerSha256(this) ?: return false
        return !UpdateCheck.signerMatches(sha)
    }

    /** v1.1.23: hapus penanda dialog update yang tertunda. */
    private fun clearPendingUpdate() {
        updatePrefs.edit()
            .remove("pending_update_tag")
            .remove("pending_update_version")
            .remove("pending_update_url")
            .remove("pending_update_kind")
            .apply()
    }

    /** v1.1.24: hapus penanda dialog keluar yang tertunda. */
    private fun clearPendingExit() {
        updatePrefs.edit().remove("pending_exit_dialog").apply()
    }

    /**
     * v1.1.24: tampilkan lagi dialog keluar yang tertunda (rotasi /
     * proses mati). Dialog update yang sedang tampil menang — penanda
     * keluar tetap, tampil lagi saat onResume berikutnya.
     */
    private fun restorePendingExitDialog() {
        if (!updatePrefs.getBoolean("pending_exit_dialog", false)) return
        if (updateDialog?.isShowing == true) return
        showExitDialog()
    }

    /**
     * v1.1.24: dialog konfirmasi keluar, kaca ala iOS + non-cancelable
     * seperti dialog update — satu-satunya jalan keluar adalah tombolnya.
     * BATAL = tutup dialog, aplikasi tetap jalan. KELUAR = tutup aplikasi.
     */
    private fun showExitDialog() {
        if (!ExitBack.shouldShowExitDialog(
                updateDialog?.isShowing == true,
                exitDialog?.isShowing == true
            )
        ) return
        // Simpan penanda agar dialog tampil lagi setelah rotasi / proses mati.
        updatePrefs.edit().putBoolean("pending_exit_dialog", true).apply()
        val dialog = GlassDialog.create(
            context = this,
            title = "Keluar dari Cerpen Hozin?",
            message = "Yakin mau keluar dari aplikasi?",
            negative = GlassDialog.Button("Batal", accent = false) {
                clearPendingExit()
            },
            positive = GlassDialog.Button("Keluar", accent = true) {
                clearPendingExit()
                finishAffinity()
            }
        )
        dialog.setOnDismissListener { exitDialog = null }
        exitDialog = dialog
        dialog.show()
    }

    /**
     * v1.1.23: tampilkan lagi dialog update yang tertunda (rotasi /
     * proses mati). True bila dialog ditampilkan — pemanggil tidak perlu
     * cek lanjut. False bila tidak ada yang tertunda / sudah tidak relevan.
     */
    private fun restorePendingUpdateDialog(installed: String): Boolean {
        val tag = updatePrefs.getString("pending_update_tag", null) ?: return false
        val version = updatePrefs.getString("pending_update_version", null) ?: return false
        val url = updatePrefs.getString("pending_update_url", null)
        val kind = updatePrefs.getString("pending_update_kind", null) ?: return false
        if (kind == "mismatch") {
            // Tanda tangan masih salah? Bila sudah resmi, hapus penanda.
            if (!isSignerMismatch()) {
                clearPendingUpdate()
                return false
            }
            showUpdateDialog(
                UpdateCheck.Decision.SignerMismatch(UpdateCheck.ReleaseInfo(tag, version, url))
            )
            return true
        }
        if (UpdateCheck.compareVersions(installed, version) >= 0) {
            clearPendingUpdate()
            return false
        }
        if (kind == "soft" && updatePrefs.getString("dismissed_tag", null) == tag) {
            clearPendingUpdate()
            return false
        }
        val release = UpdateCheck.ReleaseInfo(tag, version, url)
        showUpdateDialog(
            if (kind == "force") UpdateCheck.Decision.Force(release)
            else UpdateCheck.Decision.Soft(release)
        )
        return true
    }

    // ============ PENANDA KUNCI VERSI PERSISTEN (v1.1.38) ============
    // serverVersionLocked harus bertahan saat proses mati / kembali dari
    // browser — kalau tidak, dialog paksa hilang dan user bisa memakai
    // versi lama. Disimpan bersama nama versinya: update aplikasi
    // otomatis menghapus penanda (versi baru belum tentu terkunci).
    private fun isVersionLockedPersisted(): Boolean =
        updatePrefs.getBoolean("server_version_locked", false) &&
            updatePrefs.getString("server_version_locked_for", "") == BuildConfig.VERSION_NAME

    private fun setVersionLockedPersisted(locked: Boolean) {
        updatePrefs.edit()
            .putBoolean("server_version_locked", locked)
            .putString("server_version_locked_for", BuildConfig.VERSION_NAME)
            .apply()
    }

    /**
     * v1.1.32: server mengunci versi ini (HTTP 426 version_locked) —
     * dialog paksa yang tidak bisa ditutup/dilewati (GlassDialog selalu
     * non-cancelable); sync diblokir sampai update. Tombol membuka
     * halaman rilis — tanpa apkUrl yang pasti dari respons 426, unduh
     * dalam aplikasi tidak bisa dijamin, jadi pakai fallback browser.
     * v1.1.38: dialog tampil LAGI saat di-dismiss selama kunci masih
     * berlaku — GlassDialog selalu dismiss setelah tombol diklik, jadi
     * tanpa ini user bisa kembali ke aplikasi tanpa dialog.
     */
    private fun showVersionLockedDialog() {
        if (updateDialog?.isShowing == true) return
        // Dialog update lebih penting — tutup dialog keluar bila tampil.
        exitDialog?.dismiss()
        val dialog = GlassDialog.create(
            context = this,
            title = "Update wajib",
            message = "Server mengunci versi Cerpen Hozin v${BuildConfig.VERSION_NAME} ini. " +
                "Perbarui ke versi terbaru untuk melanjutkan.",
            negative = null,
            positive = GlassDialog.Button("Update Sekarang", accent = true) {
                AppUpdate.openInBrowser(this, UpdateCheck.RELEASES_PAGE_URL)
            }
        )
        dialog.setOnDismissListener {
            updateDialog = null
            if (serverVersionLocked && !isFinishing && !isDestroyed) {
                showVersionLockedDialog()
            }
        }
        updateDialog = dialog
        dialog.show()
    }

    /** Tampilkan dialog update kaca iOS (biasa, paksa, atau signer mismatch). */
    private fun showUpdateDialog(decision: UpdateCheck.Decision) {
        if (updateDialog?.isShowing == true) return
        // v1.1.24: dialog update lebih penting — tutup dialog keluar bila
        // sedang tampil supaya tidak menumpuk (penandanya tetap, jadi
        // dialog keluar tampil lagi setelah dialog update ditutup).
        exitDialog?.dismiss()
        val (release, kind) = when (decision) {
            is UpdateCheck.Decision.Soft -> decision.release to "soft"
            is UpdateCheck.Decision.Force -> decision.release to "force"
            is UpdateCheck.Decision.SignerMismatch -> decision.release to "mismatch"
            else -> return
        }
        val forced = kind != "soft"
        val title = when (kind) {
            "force" -> "Update wajib"
            "mismatch" -> "Aplikasi tidak resmi"
            else -> "Versi baru tersedia"
        }
        val message = when (kind) {
            "force" -> "Cerpen Hozin v${release.version} sudah tersedia dan versi kamu " +
                "sudah tertinggal 3 rilis. Perbarui dulu untuk lanjut memakai aplikasi."
            "mismatch" -> "Aplikasi yang terpasang tidak ditandatangani oleh " +
                "pengembang resmi Cerpen Hozin. Instal ulang dari rilis resmi " +
                "agar tetap aman dan bisa menerima update. Jika pemasangan " +
                "ditolak, hapus dulu aplikasi ini lalu pasang yang baru."
            else -> "Cerpen Hozin v${release.version} sudah tersedia " +
                "(versi kamu v${BuildConfig.VERSION_NAME}). " +
                "Perbarui untuk fitur terbaru dan perbaikan."
        }
        // Simpan penanda agar dialog tampil lagi setelah rotasi / proses mati.
        updatePrefs.edit()
            .putString("pending_update_tag", release.tag)
            .putString("pending_update_version", release.version)
            .putString("pending_update_url", release.apkUrl)
            .putString("pending_update_kind", kind)
            .apply()
        val dialog = GlassDialog.create(
            context = this,
            title = title,
            message = message,
            negative = if (forced) null else GlassDialog.Button("Nanti", accent = false) {
                updatePrefs.edit().putString("dismissed_tag", release.tag).apply()
                clearPendingUpdate()
            },
            positive = GlassDialog.Button(if (forced) "Update Sekarang" else "Update", accent = true) {
                clearPendingUpdate()
                startApkDownload(release)
            }
        )
        dialog.setOnDismissListener { updateDialog = null }
        updateDialog = dialog
        dialog.show()
    }

    /**
     * Unduh APK di dalam aplikasi dengan dialog progres. Bila APK tag ini
     * sudah terunduh, langsung instal tanpa unduh ulang.
     */
    private fun startApkDownload(release: UpdateCheck.ReleaseInfo) {
        val tag = release.tag
        val existing = AppUpdate.apkFileFor(this, tag)
        if (existing.exists() && existing.length() > 0) {
            installDownloadedApk(release, existing)
            return
        }
        val url = release.apkUrl
        if (url.isNullOrEmpty()) {
            // API tidak menemukan aset .apk — fallback browser.
            Toast.makeText(this, "Link APK tidak ditemukan — dibuka lewat browser", Toast.LENGTH_LONG).show()
            AppUpdate.openInBrowser(this, null)
            return
        }
        updateDownloadCancelled = false
        val density = resources.displayMetrics.density
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        }
        val statusText = TextView(this).apply { text = "Mengunduh… 0%" }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = true
        }
        layout.addView(statusText)
        layout.addView(bar)
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("Mengunduh update v${release.version}")
            .setView(layout)
            .setNegativeButton("Batal") { _, _ -> updateDownloadCancelled = true }
            .setCancelable(false)
            .create()
        updateProgressDialog = progressDialog
        progressDialog.show()
        Thread {
            val file = AppUpdate.downloadApk(this, tag, url, onProgress = { p ->
                runOnUiThread {
                    if (p >= 0) {
                        bar.isIndeterminate = false
                        bar.progress = p
                        statusText.text = "Mengunduh… $p%"
                    }
                }
            }, isCancelled = { updateDownloadCancelled })
            runOnUiThread {
                updateProgressDialog?.dismiss()
                updateProgressDialog = null
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (file != null) {
                    installDownloadedApk(release, file)
                } else if (!updateDownloadCancelled) {
                    Toast.makeText(this, "Unduh gagal — dibuka lewat browser", Toast.LENGTH_LONG).show()
                    AppUpdate.openInBrowser(this, url)
                }
            }
        }.start()
    }

    /** Instal APK terunduh; bila belum diizinkan, arahkan ke Settings. */
    private fun installDownloadedApk(release: UpdateCheck.ReleaseInfo, apk: File) {
        if (!AppUpdate.canInstall(this)) {
            updatePrefs.edit().putString("pending_install_tag", release.tag).apply()
            Toast.makeText(
                this,
                "Izinkan 'Instal aplikasi tak dikenal' untuk Cerpen Hozin, lalu kembali ke aplikasi",
                Toast.LENGTH_LONG
            ).show()
            AppUpdate.openUnknownSourcesSettings(this)
            return
        }
        updatePrefs.edit().remove("pending_install_tag").apply()
        if (!AppUpdate.installApk(this, apk)) {
            Toast.makeText(this, "Tidak bisa membuka installer — dibuka lewat browser", Toast.LENGTH_LONG).show()
            AppUpdate.openInBrowser(this, release.apkUrl)
        }
    }

    /**
     * Setelah pengguna kembali dari Settings izin instal: APK sudah
     * terunduh, tawarkan instalasi langsung tanpa unduh ulang.
     */
    private fun showPendingInstallIfReady() {
        if (updateDialog?.isShowing == true) return
        val tag = updatePrefs.getString("pending_install_tag", null) ?: return
        val apk = AppUpdate.apkFileFor(this, tag)
        if (!apk.exists() || apk.length() == 0L) {
            updatePrefs.edit().remove("pending_install_tag").apply()
            return
        }
        val release = UpdateCheck.ReleaseInfo(tag, tag.removePrefix("v").removePrefix("V"), null)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Update sudah terunduh")
            .setMessage("APK Cerpen Hozin ${release.version} sudah terunduh. Instal sekarang?")
            .setPositiveButton("Instal Sekarang") { _, _ -> installDownloadedApk(release, apk) }
            .setNegativeButton("Nanti") { _, _ ->
                updatePrefs.edit().remove("pending_install_tag").apply()
            }
            .setCancelable(true)
            .create()
        dialog.setOnDismissListener { updateDialog = null }
        updateDialog = dialog
        dialog.show()
    }
}
