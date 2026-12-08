package com.badalpur.hisab

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.Calendar

class MainActivity : Activity() {
    private val months = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )
    private val yearOptions = (2000..2100).map { it.toString() }

    private lateinit var monthSpinner: Spinner
    private lateinit var yearSpinner: Spinner
    private lateinit var ledgerSpinner: TextView
    private lateinit var tableContainer: LinearLayout
    private lateinit var totalAmountView: TextView
    private lateinit var cashierNameInput: EditText
    private var cashierName = ""

    private val headerInputs = mutableListOf<EditText>()
    private val rowInputs = mutableListOf<MutableList<EditText>>()
    private val rowDeleteButtons = mutableListOf<Button>()
    private var activeLedgerId = ""
    private var activeLedgerName = "হিসাব ১"
    private var isLedgerSaved = false
    private var columns = defaultColumns()
    private var rows = mutableListOf<MutableList<String>>()
    private var activeMonthIndex = 0
    private var activeYear = ""
    private var renderingLedger = false
    private var hasUnsavedChanges = false
    private lateinit var saveStatus: TextView
    private var ledgerInitialized = false
    private var unlocked = false
    private var lockScreen: View? = null
    private var failedPinAttempts = 0
    private var retryAfter = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        configureKeyboardScrolling()
        showPinLock()
    }

    private fun initializeLedgerUi() {
        monthSpinner = findViewById(R.id.spMonth)
        yearSpinner = findViewById(R.id.spYear)
        ledgerSpinner = findViewById(R.id.spLedger)
        tableContainer = findViewById(R.id.tableContainer)
        totalAmountView = findViewById(R.id.tvTotalAmount)
        saveStatus = findViewById(R.id.tvSaveStatus)
        cashierNameInput = findViewById(R.id.etCashierName)
        cashierNameInput.typeface = Typeface.createFromAsset(assets, "fonts/Kalpurush.ttf")
        findViewById<TextView>(R.id.tvCashierLabel).typeface = cashierNameInput.typeface
        cashierNameInput.setOnFocusChangeListener { _, focused ->
            if (focused) revealFocusedCell(cashierNameInput)
        }
        cashierNameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val name = s?.toString()?.trim().orEmpty()
                if (name != cashierName) {
                    cashierName = name
                    markLedgerDirty()
                    autoSaveVisibleLedger()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        monthSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            months
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        yearSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            yearOptions.map { "${toBanglaDigits(it)} ইং" }
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        val currentYear = java.text.SimpleDateFormat("yyyy", Locale.US)
            .format(java.util.Date())
        val currentMonth = Calendar.getInstance().get(Calendar.MONTH)
        activeMonthIndex = currentMonth
        activeYear = currentYear

        initializeLedgerStore()
        monthSpinner.setSelection(activeMonthIndex)
        yearSpinner.setSelection((activeYear.toIntOrNull()?.minus(2000) ?: 0).coerceIn(0, 100))
        refreshLedgerSpinner()
        renderTable()

        findViewById<Button>(R.id.btnAddRow).setOnClickListener {
            collectVisibleData()
            rows.add(newBlankRow())
            markLedgerDirty()
            renderTable()
            autoSaveVisibleLedger()
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            collectVisibleData()
            if (saveLedger()) {
                renderTable()
                toast("এই হিসাব সেভ হয়েছে")
            }
        }

        findViewById<Button>(R.id.btnNewLedger).setOnClickListener {
            collectVisibleData()
            if (saveLedger()) {
                createNewLedger()
                refreshLedgerSpinner()
                renderTable()
                toast("নতুন হিসাব খোলা হয়েছে। আগের হিসাব সংরক্ষিত আছে।")
            }
        }

        ledgerSpinner.setOnClickListener { showLedgerMenu() }

        findViewById<Button>(R.id.btnPdf).setOnClickListener {
            collectVisibleData()
            try {
                val file = createPng()
                savePngToDownloads(file)
            } catch (error: Exception) {
                toast("PNG ছবি তৈরি করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }

        findViewById<Button>(R.id.btnShare).setOnClickListener {
            collectVisibleData()
            try {
                sharePng(createPng())
            } catch (error: Exception) {
                toast("PNG ছবি শেয়ার করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }

        monthSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit

            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (position == activeMonthIndex) return
                switchLedger(monthIndex = position, year = activeYear)
            }
        }

        yearSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit

            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val selectedYear = yearOptions[position]
                if (selectedYear == activeYear) return
                switchLedger(monthIndex = activeMonthIndex, year = selectedYear)
            }
        }

    }

    private fun showPinLock() {
        if (lockScreen != null) return
        unlocked = false
        val root = findViewById<android.widget.FrameLayout>(R.id.ledgerRoot)
        findViewById<ScrollView>(R.id.ledgerPageScroll).visibility = View.GONE
        val lock = layoutInflater.inflate(R.layout.activity_pin_lock, root, false)
        val pin = lock.findViewById<EditText>(R.id.pinInput)
        val error = lock.findViewById<TextView>(R.id.pinError)
        val submit = lock.findViewById<Button>(R.id.btnUnlock)
        fun unlock() {
            if (android.os.SystemClock.elapsedRealtime() < retryAfter) {
                error.text = "অনেকবার ভুল হয়েছে। ৩০ সেকেন্ড পর চেষ্টা করুন।"
                return
            }
            val value = pin.text.toString().map { ch ->
                val digit = Character.digit(ch, 10)
                if (digit >= 0) ('0'.code + digit).toChar() else ch
            }.joinToString("")
            if (value.length != 6 || !value.all { it in '0'..'9' }) {
                error.text = "৬ সংখ্যার পাসওয়ার্ড দিন"
                return
            }
            if (!verifyPin(value)) {
                failedPinAttempts++
                pin.text.clear()
                error.text = "ভুল পাসওয়ার্ড। আবার চেষ্টা করুন।"
                if (failedPinAttempts >= 5) {
                    failedPinAttempts = 0
                    retryAfter = android.os.SystemClock.elapsedRealtime() + 30_000L
                    error.text = "অনেকবার ভুল হয়েছে। ৩০ সেকেন্ড পর চেষ্টা করুন।"
                }
                return
            }
            failedPinAttempts = 0
            retryAfter = 0L
            val keyboard = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            keyboard.hideSoftInputFromWindow(pin.windowToken, 0)
            pin.text.clear()
            root.removeView(lock)
            lockScreen = null
            findViewById<ScrollView>(R.id.ledgerPageScroll).visibility = View.VISIBLE
            unlocked = true
            if (!ledgerInitialized) {
                initializeLedgerUi()
                ledgerInitialized = true
                root.requestFocus()
                val page = findViewById<ScrollView>(R.id.ledgerPageScroll)
                page.post { page.scrollTo(0, 0) }
            }
        }
        submit.setOnClickListener { unlock() }
        pin.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                unlock()
                true
            } else false
        }
        root.addView(lock)
        lockScreen = lock
        lock.isFocusableInTouchMode = true
        lock.requestFocus()
    }

    // A fixed offline PIN is a convenience lock, not encrypted ledger storage.
    // Store a salted verifier rather than the plaintext PIN in source.
    private fun verifyPin(value: String): Boolean {
        val salt = "1c9d571f4636f071d83e11f6e7d937dd".chunked(2)
            .map { it.toInt(16).toByte() }.toByteArray()
        val expected = "77837c916fd4b0d637c4798d3a215c14666a5d861ae75293ae93cbdfc2b8d886"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val spec = javax.crypto.spec.PBEKeySpec(value.toCharArray(), salt, 120000, 256)
        return try {
            val actual = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            java.security.MessageDigest.isEqual(actual, expected)
        } catch (_: java.security.GeneralSecurityException) {
            false
        } finally {
            spec.clearPassword()
        }
    }

    override fun onStop() {
        super.onStop()
        if (unlocked && !isFinishing && !isChangingConfigurations) showPinLock()
    }

    // The IME and system bars reduce the real scroll viewport, including
    // on Android 15+ where edge-to-edge is enforced.
    private fun configureKeyboardScrolling() {
        val root = findViewById<View>(R.id.ledgerRoot)
        val page = findViewById<ScrollView>(R.id.ledgerPageScroll)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val left = maxOf(bars.left, ime.left)
            val top = maxOf(bars.top, ime.top)
            val right = maxOf(bars.right, ime.right)
            val bottom = maxOf(bars.bottom, ime.bottom)
            if (view.paddingLeft != left || view.paddingTop != top ||
                view.paddingRight != right || view.paddingBottom != bottom
            ) {
                view.setPadding(left, top, right, bottom)
            }
            WindowInsetsCompat.CONSUMED
        }
        page.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            // Once the keyboard has shrunk the viewport, bring the active
            // cell into view. Manual scrolling remains available everywhere.
            if (bottom - top < oldBottom - oldTop) {
                (currentFocus as? EditText)?.let { revealFocusedCell(it) }
            }
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun revealFocusedCell(field: EditText) {
        field.post {
            if (field.hasFocus() && field.isAttachedToWindow) {
                field.requestRectangleOnScreen(
                    Rect(0, 0, field.width, field.height), false
                )
            }
        }
    }

    override fun onPause() {
        if (ledgerInitialized && hasUnsavedChanges && activeLedgerId.isNotBlank()) {
            autoSaveVisibleLedger()
        }
        super.onPause()
    }

    private fun switchLedger(monthIndex: Int, year: String) {
        collectVisibleData()
        if (!saveLedger()) {
            monthSpinner.setSelection(activeMonthIndex)
            yearSpinner.setSelection(yearOptions.indexOf(activeYear).coerceAtLeast(0))
            return
        }

        activeMonthIndex = monthIndex
        activeYear = year
        migrateLegacyLedger(monthIndex, year)

        val matchingLedger = readLedgerIndex().lastOrNull {
            it.optInt("month", -1) == monthIndex &&
                it.optString("year") == year
        }

        if (matchingLedger != null) {
            openLedgerEntry(matchingLedger)
        } else {
            createNewLedger()
        }

        refreshLedgerSpinner()
        renderTable()
    }

    private fun switchToLedger(ledgerId: String) {
        collectVisibleData()
        if (!saveLedger()) return

        val entry = readLedgerIndex().firstOrNull {
            it.optString("id") == ledgerId
        } ?: return

        openLedgerEntry(entry)
        monthSpinner.setSelection(activeMonthIndex)
        yearSpinner.setSelection((activeYear.toIntOrNull()?.minus(2000) ?: 0).coerceIn(0, 100))
        refreshLedgerSpinner()
        renderTable()
    }

    private fun initializeLedgerStore() {
        migrateLegacyLedger(activeMonthIndex, activeYear)
        val entries = readLedgerIndex()
        val preferences = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
        val preferredId = preferences.getString("active_ledger_id", null)

        val selectedEntry = entries.firstOrNull {
            it.optString("id") == preferredId
        } ?: entries.lastOrNull {
            it.optInt("month", -1) == activeMonthIndex &&
                it.optString("year") == activeYear
        }

        if (selectedEntry != null) {
            openLedgerEntry(selectedEntry)
        } else {
            createNewLedger()
        }
    }

    private fun openLedgerEntry(entry: JSONObject) {
        activeLedgerId = entry.optString("id")
        activeLedgerName = entry.optString("name", "সংরক্ষিত হিসাব")
        activeMonthIndex = entry.optInt("month", activeMonthIndex).coerceIn(0, 11)
        activeYear = entry.optString("year", activeYear)

        if (activeLedgerId.isBlank() || !restoreLedger()) {
            createNewLedger()
        }
    }

    private fun createNewLedger() {
        val existing = readLedgerIndex().filter {
            it.optInt("month", -1) == activeMonthIndex &&
                it.optString("year") == activeYear
        }
        val usedNames = existing.map { it.optString("name") }.toSet()
        var number = 1
        while ("হিসাব ${toBanglaDigits(number.toString())}" in usedNames) number++
        activeLedgerName = "হিসাব ${toBanglaDigits(number.toString())}"
        activeLedgerId = java.util.UUID.randomUUID().toString()
        columns = defaultColumns()
        cashierName = ""
        rows = mutableListOf()
        addBlankRows()
        isLedgerSaved = false
        persistLedgerRecord(saved = false)
    }

    private fun showLedgerMenu() {
        val entries = readLedgerIndex().filter {
            it.optInt("month", -1) == activeMonthIndex &&
                it.optString("year") == activeYear
        }
        if (entries.isEmpty()) return
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        val scroll = ScrollView(this).apply {
            addView(list, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val popup = PopupWindow(
            scroll, ledgerSpinner.width.coerceAtLeast(dp(120)),
            minOf(entries.size * dp(50), dp(300)), true
        ).apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFFFFFFFF.toInt()))
            elevation = dp(6).toFloat()
            isOutsideTouchable = true
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        }
        entries.forEach { entry ->
            val id = entry.optString("id")
            val name = entry.optString("name", "সংরক্ষিত হিসাব")
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (id == activeLedgerId) 0xFFF1F6F2.toInt() else 0xFFFFFFFF.toInt())
            }
            val label = TextView(this).apply {
                text = name
                textSize = 17f
                setTextColor(0xFF171717.toInt())
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(12), 0, dp(4), 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setOnClickListener {
                    popup.dismiss()
                    if (id != activeLedgerId) switchToLedger(id)
                }
            }
            val delete = TextView(this).apply {
                text = "×"
                textSize = 26f
                gravity = Gravity.CENTER
                setTextColor(0xFFC62828.toInt())
                typeface = Typeface.DEFAULT_BOLD
                contentDescription = "$name মুছুন"
                isFocusable = true
                setOnClickListener {
                    popup.dismiss()
                    confirmDeleteLedger(id)
                }
            }
            row.addView(label, LinearLayout.LayoutParams(0, dp(50), 1f))
            row.addView(delete, LinearLayout.LayoutParams(dp(48), dp(50)))
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
            ))
        }
        popup.showAsDropDown(ledgerSpinner)
    }

    private fun confirmDeleteLedger(targetId: String) {
        val entry = readLedgerIndex().firstOrNull { it.optString("id") == targetId } ?: return
        val targetName = entry.optString("name", "হিসাব")
        val month = entry.optInt("month", activeMonthIndex).coerceIn(0, 11)
        val year = entry.optString("year", activeYear)
        val period = "${months[month]} ${toBanglaDigits(year)} ইং"
        AlertDialog.Builder(this)
            .setTitle("হিসাব মুছে ফেলবেন?")
            .setMessage("$targetName ($period) এবং এর সব সারি স্থায়ীভাবে মুছে যাবে। অন্য হিসাব অক্ষত থাকবে।")
            .setNegativeButton("বাতিল", null)
            .setPositiveButton("হ্যাঁ, মুছুন") { _, _ ->
                deleteLedger(targetId)
            }
            .show()
    }

    private fun deleteLedger(targetId: String) {
        val entries = readLedgerIndex()
        val target = entries.firstOrNull { it.optString("id") == targetId }
        if (target == null) {
            toast("হিসাবটি পাওয়া যায়নি")
            return
        }
        val deletingActive = targetId == activeLedgerId
        if (!deletingActive && hasUnsavedChanges) {
            autoSaveVisibleLedger()
            if (hasUnsavedChanges) return
        }
        val remaining = entries.filterNot { it.optString("id") == targetId }
        val remainingIndex = JSONArray().apply { remaining.forEach { put(it) } }
        val preferences = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
        val editor = preferences.edit()
            .remove("ledger_data_$targetId")
            .putString("ledger_index_v2", remainingIndex.toString())

        if (deletingActive) editor.remove("active_ledger_id")
        val targetMonth = target.optInt("month", -1)
        val targetYear = target.optString("year")
        if (targetId == "legacy_${targetMonth}_$targetYear") {
            editor.remove("ledger_${targetMonth}_$targetYear")
        }
        if (!editor.commit()) {
            toast("হিসাব মুছে ফেলা নিশ্চিত হয়নি")
            return
        }

        // Deleting another page must not replace or discard the current editor.
        if (deletingActive) {
            activeLedgerId = ""
            val next = remaining.lastOrNull {
                it.optInt("month", -1) == activeMonthIndex &&
                    it.optString("year") == activeYear
            }
            if (next != null) {
                openLedgerEntry(next)
                preferences.edit().putString("active_ledger_id", activeLedgerId).apply()
            } else {
                createNewLedger()
            }
            renderTable()
        }
        refreshLedgerSpinner()
        toast("হিসাবটি মুছে ফেলা হয়েছে")
    }

    private fun refreshLedgerSpinner() {
        ledgerSpinner.text = "$activeLedgerName  ▾"
        ledgerSpinner.contentDescription = "$activeLedgerName, হিসাবের তালিকা"
    }

    private fun readLedgerIndex(): MutableList<JSONObject> {
        val preferences = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
        val entries = linkedMapOf<String, JSONObject>()
        val raw = preferences.getString("ledger_index_v2", null)
        if (raw != null) {
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isNotBlank()) entries[id] = item
                }
            } catch (_: Exception) {
                // Recover metadata below from individual intact saved records.
            }
        }
        for ((key, value) in preferences.all) {
            if (!key.startsWith("ledger_data_") || value !is String) continue
            val id = key.removePrefix("ledger_data_")
            if (entries.containsKey(id)) continue
            try {
                val record = JSONObject(value)
                val month = record.optInt("month", -1)
                val year = record.optString("year")
                if (month !in 0..11 || year !in yearOptions) continue
                entries[id] = JSONObject()
                    .put("id", id)
                    .put("name", record.optString("name", "সংরক্ষিত হিসাব"))
                    .put("month", month)
                    .put("year", year)
            } catch (_: Exception) {
                // Never remove unreadable records automatically.
            }
        }
        return entries.values.toMutableList()
    }

    private fun writeLedgerIndex(entries: List<JSONObject>) {
        val array = JSONArray().apply {
            entries.forEach { put(it) }
        }
        getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
            .edit()
            .putString("ledger_index_v2", array.toString())
            .apply()
    }

    private fun migrateLegacyLedger(monthIndex: Int, year: String) {
        val preferences = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
        val entries = readLedgerIndex()
        if (entries.any {
                it.optInt("month", -1) == monthIndex &&
                    it.optString("year") == year
            }
        ) return

        val legacyKey = "ledger_${monthIndex}_$year"
        val raw = preferences.getString(legacyKey, null) ?: return

        try {
            val oldRecord = JSONObject(raw)
            val id = "legacy_${monthIndex}_$year"
            val migrated = JSONObject(oldRecord.toString()).apply {
                put("id", id)
                put("name", "পুরোনো হিসাব")
                put("saved", true)
            }
            preferences.edit()
                .putString("ledger_data_$id", migrated.toString())
                .apply()

            val updatedEntries = readLedgerIndex()
            updatedEntries.add(
                JSONObject()
                    .put("id", id)
                    .put("name", "পুরোনো হিসাব")
                    .put("month", monthIndex)
                    .put("year", year)
            )
            writeLedgerIndex(updatedEntries)
        } catch (_: Exception) {
            // Keep the original legacy entry untouched if migration fails.
        }
    }

    private fun renderTable() {
        renderingLedger = true
        if (::cashierNameInput.isInitialized && cashierNameInput.text.toString() != cashierName) {
            cashierNameInput.setText(cashierName)
        }
        tableContainer.removeAllViews()
        headerInputs.clear()
        rowInputs.clear()
        rowDeleteButtons.clear()

        // Keep each table cell wide; the HorizontalScrollView lets the
        // user move across columns on narrow phone screens.
        val deleteColumnWidth = dp(48)
        val root = findViewById<View>(R.id.ledgerRoot)
        val available = (root.width - root.paddingLeft - root.paddingRight - dp(20))
            .takeIf { it > 0 } ?: dp(resources.configuration.screenWidthDp - 20)
        val columnWidth = ((available - deleteColumnWidth) / columns.size.coerceAtLeast(1))
            .coerceIn(dp(140), dp(220))
        val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val headerHeight = (dp(60) * fontScale).toInt()
        val rowHeight = (dp(56) * fontScale).toInt()
        val tableWidth = columnWidth * columns.size.coerceAtLeast(1) + deleteColumnWidth
        tableContainer.layoutParams = tableContainer.layoutParams.apply {
            width = tableWidth
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        columns.forEachIndexed { columnIndex, title ->
            val headerCell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = cellBackground(0xFFEEF6F1.toInt())
            }

            val titleInput = EditText(this).apply {
                setText(title)
                hint = "কলামের নাম"
                setTextColor(0xFF171717.toInt())
                setHintTextColor(0xFF777777.toInt())
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setSingleLine(false)
                maxLines = 2
                minLines = 1
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(3), dp(5), 0)
                background = null
            }
            titleInput.setOnFocusChangeListener { _, focused ->
                if (focused) revealFocusedCell(titleInput)
            }
            titleInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    markLedgerDirty()
                    autoSaveVisibleLedger()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            headerInputs.add(titleInput)
            headerCell.addView(
                titleInput,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )

            headerRow.addView(
                headerCell,
                LinearLayout.LayoutParams(columnWidth, headerHeight)
            )
        }

        val actionHeader = TextView(this).apply {
            text = ""
            gravity = Gravity.CENTER
            background = cellBackground(0xFFEEF6F1.toInt())
        }
        headerRow.addView(
            actionHeader,
            LinearLayout.LayoutParams(deleteColumnWidth, headerHeight)
        )
        tableContainer.addView(
            headerRow,
            LinearLayout.LayoutParams(tableWidth, headerHeight)
        )

        rows.forEachIndexed { rowIndex, values ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val inputs = mutableListOf<EditText>()

            columns.forEachIndexed { columnIndex, _ ->
                val field = EditText(this).apply {
                    setText(values.getOrElse(columnIndex) { "" })
                    hint = if (columnIndex == dateColumnIndex()) "তারিখ" else ""
                    textSize = 16f
                    setTextColor(0xFF171717.toInt())
                    setHintTextColor(0xFF888888.toInt())
                    setPadding(dp(8), 0, dp(8), 0)
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    setSingleLine(true)
                    setHorizontallyScrolling(true)
                    inputType = InputType.TYPE_CLASS_TEXT
                    background = cellBackground(0xFFFFFFFF.toInt())
                }

                field.setOnFocusChangeListener { _, focused ->
                    if (focused) revealFocusedCell(field)
                }
                field.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        markLedgerDirty()
                        autoSaveVisibleLedger()
                    }
                    override fun afterTextChanged(s: Editable?) = Unit
                })

                if (columnIndex == dateColumnIndex()) {
                    field.inputType = InputType.TYPE_NULL
                    field.isFocusable = false
                    field.isFocusableInTouchMode = false
                    field.setOnClickListener { showDatePicker(field) }
                }

                inputs.add(field)
                rowLayout.addView(
                    field,
                    LinearLayout.LayoutParams(columnWidth, rowHeight)
                )
            }

            val deleteButton = Button(this).apply {
                text = if (isLedgerSaved) "" else "×"
                textSize = 22f
                isAllCaps = false
                setTextColor(0xFFC62828.toInt())
                background = cellBackground(0xFFFFF5F5.toInt())
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
                visibility = View.VISIBLE
                isEnabled = !isLedgerSaved
                contentDescription = "সারি মুছুন"
                setOnClickListener { confirmDeleteRow(rowIndex) }
            }
            rowDeleteButtons.add(deleteButton)
            rowLayout.addView(
                deleteButton,
                LinearLayout.LayoutParams(deleteColumnWidth, rowHeight)
            )

            rowInputs.add(inputs)
            tableContainer.addView(
                rowLayout,
                LinearLayout.LayoutParams(tableWidth, rowHeight)
            )
        }

        updateTotalAmount()
        renderingLedger = false
        updateSaveStatus()
    }

    private fun confirmDeleteRow(rowIndex: Int) {
        AlertDialog.Builder(this)
            .setTitle("সারি মুছে ফেলবেন?")
            .setMessage("এই সারির তথ্য মুছে যাবে। আপনি কি নিশ্চিত?")
            .setNegativeButton("না", null)
            .setPositiveButton("হ্যাঁ, মুছুন") { _, _ ->
                collectVisibleData()
                if (rowIndex in rows.indices) {
                    val removed = rows.removeAt(rowIndex)
                    markLedgerDirty()
                    if (persistLedgerRecord(saved = false)) {
                        renderTable()
                        toast("সারিটি মুছে ফেলা হয়েছে")
                    } else {
                        rows.add(rowIndex, removed)
                        renderTable()
                    }
                }
            }
            .show()
    }

    private fun cellBackground(fillColor: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fillColor)
            setStroke(dp(1), 0xFFC8CECB.toInt())
        }

    private fun addBlankRows(count: Int = 5) {
        repeat(count) {
            rows.add(newBlankRow(withDate = false))
        }
    }

    private fun dateColumnIndex(): Int = columns.indexOfFirst {
        it.contains("তারিখ")
    }

    private fun newBlankRow(withDate: Boolean = false): MutableList<String> {
        val values = MutableList(columns.size) { "" }
        val dateIndex = dateColumnIndex()
        if (withDate && dateIndex >= 0) {
            values[dateIndex] = formatBanglaDate(Calendar.getInstance())
        }
        return values
    }

    private fun formatBanglaDate(calendar: Calendar): String {
        val day = calendar.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val month = (calendar.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val year = calendar.get(Calendar.YEAR).toString()
        return toBanglaDigits("$day/$month/$year")
    }

    private fun showDatePicker(field: EditText) {
        val selectedYear = activeYear.toIntOrNull()
            ?: Calendar.getInstance().get(Calendar.YEAR)

        // The date picker always opens in the month and year selected above.
        val calendar = Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, activeMonthIndex)
            set(Calendar.DAY_OF_MONTH, 1)
        }

        val normalized = field.text.toString().map { character ->
            when {
                character in '০'..'৯' -> ('0'.code + character.code - '০'.code).toChar()
                character in '٠'..'٩' -> ('0'.code + character.code - '٠'.code).toChar()
                else -> character
            }
        }.joinToString("")

        val parts = normalized.split("/", "-", ".")
        if (parts.size == 3) {
            val day = parts[0].toIntOrNull()
            if (day != null && day in 1..31) {
                calendar.set(
                    Calendar.DAY_OF_MONTH,
                    day.coerceAtMost(calendar.getActualMaximum(Calendar.DAY_OF_MONTH))
                )
            }
        }

        val dialog = DatePickerDialog(
            this,
            { _, year, month, day ->
                val selected = Calendar.getInstance().apply {
                    set(year, month, day)
                }
                field.setText(formatBanglaDate(selected))
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )

        val monthStart = Calendar.getInstance().apply {
            set(selectedYear, activeMonthIndex, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val monthEnd = Calendar.getInstance().apply {
            set(selectedYear, activeMonthIndex, 1, 23, 59, 59)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.MILLISECOND, 999)
        }
        dialog.datePicker.minDate = monthStart.timeInMillis
        dialog.datePicker.maxDate = monthEnd.timeInMillis
        dialog.show()
    }

    private fun collectVisibleData() {
        if (!::tableContainer.isInitialized) return
        if (::cashierNameInput.isInitialized) {
            cashierName = cashierNameInput.text.toString().trim()
        }

        columns = headerInputs.map {
            it.text.toString().trim().ifBlank { "নতুন কলাম" }
        }.toMutableList()

        rows = rowInputs.map { row ->
            row.map { it.text.toString().trim() }.toMutableList()
        }.toMutableList()

        updateTotalAmount()
    }

    private fun defaultColumns() = mutableListOf(
        "তারিখ", "নাম", "টাকার পরিমাণ", "বিকাশ নাম্বার"
    )

    private fun amountColumnIndex(): Int = columns.indexOfFirst {
        it.contains("টাকা") ||
            it.contains("পরিমাণ") ||
            it.contains("amount", ignoreCase = true)
    }

    private fun updateTotalAmount() {
        if (!::totalAmountView.isInitialized) return
        val amountIndex = amountColumnIndex()
        val total = if (amountIndex < 0) {
            0.0
        } else {
            rowInputs.sumOf { row ->
                parseAmount(row.getOrNull(amountIndex)?.text?.toString().orEmpty())
            }
        }
        totalAmountView.text = "মোট টাকা: ${toBanglaDigits(formatAmount(total))} টাকা"
    }

    private fun ledgerKey(): String = "ledger_${activeMonthIndex}_$activeYear"

    private fun markLedgerDirty() {
        if (renderingLedger) return
        hasUnsavedChanges = true
        isLedgerSaved = false
        rowDeleteButtons.forEach {
            it.text = "×"
            it.isEnabled = true
        }
    }

    private fun updateSaveStatus() {
        if (::saveStatus.isInitialized) {
            saveStatus.text = if (hasUnsavedChanges) "সেভ হয়নি — আবার সেভ করুন" else "✓ তথ্য স্বয়ংক্রিয়ভাবে সেভ হয়েছে"
            saveStatus.setTextColor(if (hasUnsavedChanges) 0xFFB91C1C.toInt() else 0xFF086B3D.toInt())
        }
    }

    private fun autoSaveVisibleLedger() {
        if (renderingLedger || activeLedgerId.isBlank()) return
        collectVisibleData()
        persistLedgerRecord(saved = isLedgerSaved)
    }

    private fun saveLedger(): Boolean = persistLedgerRecord(saved = true)

    private fun persistLedgerRecord(saved: Boolean): Boolean {
        if (activeLedgerId.isBlank()) return false
        val record = JSONObject().apply {
            put("id", activeLedgerId)
            put("name", activeLedgerName)
            put("month", activeMonthIndex)
            put("year", activeYear)
            put("saved", saved)
            put("cashierName", cashierName)
            put("columns", JSONArray(columns))
            put("rows", JSONArray().apply {
                rows.forEach { put(JSONArray(it)) }
            })
        }
        val preferences = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
        val entries = readLedgerIndex()
        val metadata = JSONObject()
            .put("id", activeLedgerId)
            .put("name", activeLedgerName)
            .put("month", activeMonthIndex)
            .put("year", activeYear)
        val existingIndex = entries.indexOfFirst { it.optString("id") == activeLedgerId }
        if (existingIndex >= 0) entries[existingIndex] = metadata else entries.add(metadata)
        val index = JSONArray().apply { entries.forEach { put(it) } }
        // Persist data and its index in a single transaction on each edit.
        val ok = preferences.edit()
            .putString("ledger_data_$activeLedgerId", record.toString())
            .putString("active_ledger_id", activeLedgerId)
            .putString("ledger_index_v2", index.toString())
            .commit()
        hasUnsavedChanges = !ok
        if (ok) isLedgerSaved = saved
        updateSaveStatus()
        return ok
    }

    private fun restoreLedger(): Boolean {
        if (activeLedgerId.isBlank()) return false
        val raw = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
            .getString("ledger_data_$activeLedgerId", null) ?: return false

        return try {
            val record = JSONObject(raw)
            activeLedgerName = record.optString("name", activeLedgerName)
            cashierName = record.optString("cashierName", "")
            val savedColumns = record.optJSONArray("columns") ?: JSONArray()
            if (savedColumns.length() > 0) {
                columns = MutableList(savedColumns.length()) { index ->
                    val title = savedColumns.optString(index)
                    if (title.trim() == "বিকাশ শেষের চার") "বিকাশ নাম্বার" else title
                }
            } else {
                columns = defaultColumns()
            }

            val savedRows = record.optJSONArray("rows") ?: JSONArray()
            rows = MutableList(savedRows.length()) { rowIndex ->
                val savedRow = savedRows.optJSONArray(rowIndex) ?: JSONArray()
                MutableList(columns.size) { columnIndex ->
                    savedRow.optString(columnIndex, "")
                }
            }
            if (rows.isEmpty()) addBlankRows()
            isLedgerSaved = record.optBoolean("saved", true)
            hasUnsavedChanges = false
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun createPng(): File {
        // One tall PNG keeps the complete monthly ledger in a single image.
        // Layout uses A4-like proportions and a 9 mm logical margin.
        val logicalWidth = 595
        val margin = 25.5f
        val contentWidth = logicalWidth - margin * 2f
        val titleArea = 88f
        val headerHeight = 54f
        val rowHeight = 46f
        val footerReserve = 48f
        val logicalHeight = (
            margin + titleArea + headerHeight +
                rows.size * rowHeight + footerReserve + margin
            ).toInt().coerceAtLeast(360)

        val imageWidth = 1600
        val scale = imageWidth.toFloat() / logicalWidth
        val imageHeight = (logicalHeight * scale).toInt()
        val maxImageHeight = 12000
        if (imageHeight > maxImageHeight) {
            throw IllegalStateException(
                "এই মাসে অনেক বেশি সারি আছে। PNG তৈরি করতে সারিগুলো কয়েকটি ভাগে কমিয়ে নিন।"
            )
        }

        val kalpurush = Typeface.createFromAsset(assets, "fonts/Kalpurush.ttf")

        val bitmap = Bitmap.createBitmap(
            imageWidth,
            imageHeight,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFFFFFFF.toInt())
        canvas.save()
        canvas.scale(scale, scale)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 23f
            typeface = Typeface.create(kalpurush, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF222222.toInt()
            textSize = 14.5f
            typeface = kalpurush
            textAlign = Paint.Align.CENTER
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 16.5f
            typeface = Typeface.create(kalpurush, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 15f
            typeface = kalpurush
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDBDBD.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 0.75f
        }
        val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEEF6F1.toInt()
            style = Paint.Style.FILL
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 16f
            typeface = Typeface.create(kalpurush, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val columnCount = columns.size.coerceAtLeast(1)
        val columnWidth = contentWidth / columnCount
        val amountColumn = amountColumnIndex()
        val total = if (amountColumn >= 0) {
            rows.sumOf { parseAmount(it.getOrElse(amountColumn) { "" }) }
        } else 0.0

        drawSingleLineFit(
            canvas,
            "বদলপুর কান্দাপাড়া সমাজসেবক সংগঠন",
            logicalWidth / 2f,
            margin + 17f,
            contentWidth - 8f,
            titlePaint,
            minTextSize = 14f
        )
        drawSingleLineFit(
            canvas,
            "${months[activeMonthIndex]}  ${toBanglaDigits(activeYear)} ইং",
            logicalWidth / 2f,
            margin + 43f,
            contentWidth - 8f,
            subTitlePaint,
            minTextSize = 10f
        )

        var y = margin + titleArea
        canvas.drawRect(margin, y, logicalWidth - margin, y + headerHeight, headerFill)
        for (columnIndex in columns.indices) {
            val left = margin + columnIndex * columnWidth
            canvas.drawRect(
                android.graphics.RectF(left, y, left + columnWidth, y + headerHeight),
                borderPaint
            )
            drawSingleLineFit(
                canvas,
                columns[columnIndex],
                left + columnWidth / 2f,
                y + headerHeight / 2f,
                columnWidth - 12f,
                headerPaint,
                minTextSize = 8f
            )
        }
        y += headerHeight

        rows.forEach { values ->
            for (columnIndex in columns.indices) {
                val left = margin + columnIndex * columnWidth
                canvas.drawRect(
                    android.graphics.RectF(left, y, left + columnWidth, y + rowHeight),
                    borderPaint
                )
                drawSingleLineFit(
                    canvas,
                    values.getOrElse(columnIndex) { "" },
                    left + columnWidth / 2f,
                    y + rowHeight / 2f,
                    columnWidth - 12f,
                    bodyPaint,
                    minTextSize = 8f
                )
            }
            y += rowHeight
        }

        val totalLabel = "মোট টাকা: ${toBanglaDigits(formatAmount(total))} টাকা"
        val preferredTotalCenter = if (amountColumn >= 0) {
            margin + amountColumn * columnWidth + columnWidth / 2f
        } else {
            logicalWidth / 2f
        }

        // Keep the cashier outside the table, left of the total on the same line.
        // Reserve disjoint areas so long names and large totals never overlap.
        val footerY = y + 24f
        val hasCashier = cashierName.isNotBlank()
        val cashierWidth = contentWidth * 0.40f
        val totalLeft = if (hasCashier) margin + cashierWidth + 8f else margin
        val totalRight = logicalWidth - margin
        val totalCenterX = preferredTotalCenter.coerceIn(
            totalLeft + (totalRight - totalLeft) * 0.30f,
            totalRight - (totalRight - totalLeft) * 0.30f
        )
        if (hasCashier) {
            drawSingleLineFit(
                canvas,
                "ক্যাশিয়ার: $cashierName",
                margin + cashierWidth / 2f,
                footerY,
                cashierWidth - 8f,
                totalPaint,
                minTextSize = 9f
            )
        }
        val totalMaxWidth = (
            2f * minOf(totalCenterX - totalLeft, totalRight - totalCenterX) - 8f
        ).coerceAtLeast(40f)
        drawSingleLineFit(
            canvas,
            totalLabel,
            totalCenterX,
            footerY,
            totalMaxWidth,
            totalPaint,
            minTextSize = 9f
        )
        canvas.restore()

        val reportDirectory = File(cacheDir, "reports").apply { mkdirs() }
        val file = File(
            reportDirectory,
            "Badalpur-Hisab-$activeYear-${activeMonthIndex + 1}-${System.currentTimeMillis()}.png"
        )
        FileOutputStream(file).use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw IllegalStateException("PNG ফাইল লেখা যায়নি")
            }
        }
        bitmap.recycle()
        return file
    }

    // Keep every cell value on one centered line. Reduce font size first;
    // compress horizontal scale only when a very long value still cannot fit.
    private fun drawSingleLineFit(
        canvas: Canvas,
        rawText: String,
        centerX: Float,
        centerY: Float,
        maxWidth: Float,
        basePaint: Paint,
        minTextSize: Float
    ) {
        val text = rawText.replace("\\n", " ").replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return

        val paint = Paint(basePaint).apply {
            textAlign = Paint.Align.CENTER
            textScaleX = 1f
        }
        while (paint.textSize > minTextSize && paint.measureText(text) > maxWidth) {
            paint.textSize = maxOf(minTextSize, paint.textSize - 0.5f)
        }

        val measuredWidth = paint.measureText(text)
        if (measuredWidth > maxWidth && measuredWidth > 0f) {
            paint.textScaleX = maxWidth / measuredWidth
        }

        val baseline = centerY - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(text, centerX, baseline, paint)
    }

    private fun parseAmount(raw: String): Double {
        val normalized = raw.map { character ->
            when {
                character in '০'..'৯' -> ('0'.code + character.code - '০'.code).toChar()
                character in '٠'..'٩' -> ('0'.code + character.code - '٠'.code).toChar()
                else -> character
            }
        }.joinToString("")

        return normalized
            .replace(",", "")
            .replace("٬", "")
            .replace("৳", "")
            .trim()
            .toDoubleOrNull() ?: 0.0
    }

    private fun formatAmount(value: Double): String =
        String.format(Locale.US, "%,.2f", value).removeSuffix(".00")

    private fun toBanglaDigits(value: String): String {
        val banglaDigits = "০১২৩৪৫৬৭৮৯"
        return value.map { character ->
            if (character in '0'..'9') {
                banglaDigits[character - '0']
            } else {
                character
            }
        }.joinToString("")
    }

    private fun savePngToDownloads(source: File) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, source.name)
                put(MediaStore.Downloads.MIME_TYPE, "image/png")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/BadalpurHisab"
                )
            }
            val destination = contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values
            ) ?: throw IllegalStateException("Downloads ফোল্ডারে PNG তৈরি করা যায়নি")

            contentResolver.openOutputStream(destination)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("PNG ফাইলে লেখা যায়নি")

            toast("PNG ছবি Downloads/BadalpurHisab ফোল্ডারে সেভ হয়েছে")
        } else {
            val directory = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: throw IllegalStateException("Pictures ফোল্ডার পাওয়া যায়নি")
            val destination = File(directory, source.name)
            source.copyTo(destination, overwrite = true)
            toast("PNG ছবি অ্যাপের Pictures ফোল্ডারে সেভ হয়েছে")
        }
    }

    private fun sharePng(file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            this,
            "$packageName.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "PNG ছবি শেয়ার করুন"))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
