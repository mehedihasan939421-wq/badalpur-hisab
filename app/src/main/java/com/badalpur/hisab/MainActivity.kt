package com.badalpur.hisab

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.drawable.ColorDrawable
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
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : Activity() {
    private val months = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )
    private val yearOptions = (2000..2100).map { it.toString() }

    private lateinit var monthSpinner: Spinner
    private lateinit var yearSpinner: Spinner
    private lateinit var tableContainer: LinearLayout
    private lateinit var totalAmountView: TextView

    private val headerInputs = mutableListOf<EditText>()
    private val rowInputs = mutableListOf<MutableList<EditText>>()
    private var columns = defaultColumns()
    private var rows = mutableListOf<MutableList<String>>()
    private var activeMonthIndex = 0
    private var activeYear = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        monthSpinner = findViewById(R.id.spMonth)
        yearSpinner = findViewById(R.id.spYear)
        tableContainer = findViewById(R.id.tableContainer)
        totalAmountView = findViewById(R.id.tvTotalAmount)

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
        val currentMonth = java.util.Calendar.getInstance()
            .get(java.util.Calendar.MONTH)
        monthSpinner.setSelection(currentMonth)
        yearSpinner.setSelection((currentYear.toInt() - 2000).coerceIn(0, 100))

        activeMonthIndex = currentMonth
        activeYear = currentYear

        findViewById<Button>(R.id.btnAddRow).setOnClickListener {
            collectVisibleData()
            rows.add(MutableList(columns.size) { "" })
            renderTable()
        }

        findViewById<Button>(R.id.btnAddColumn).setOnClickListener {
            collectVisibleData()
            columns.add("নতুন কলাম")
            rows.forEach { it.add("") }
            renderTable()
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            collectVisibleData()
            saveLedger()
            toast("এই মাসের হিসাব সেভ হয়েছে")
        }

        findViewById<Button>(R.id.btnPdf).setOnClickListener {
            collectVisibleData()
            try {
                val file = createPdf()
                saveToDownloads(file)
            } catch (error: Exception) {
                toast("PDF তৈরি করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }

        findViewById<Button>(R.id.btnShare).setOnClickListener {
            collectVisibleData()
            try {
                sharePdf(createPdf())
            } catch (error: Exception) {
                toast("PDF শেয়ার করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }

        if (!restoreLedger()) addBlankRows()
        renderTable()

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

    private fun switchLedger(monthIndex: Int, year: String) {
        collectVisibleData()
        saveLedger()

        activeMonthIndex = monthIndex
        activeYear = year
        columns = defaultColumns()
        rows = mutableListOf()

        if (!restoreLedger()) addBlankRows()
        renderTable()
    }

    private fun renderTable() {
        tableContainer.removeAllViews()
        headerInputs.clear()
        rowInputs.clear()

        val availableWidth = resources.displayMetrics.widthPixels - dp(20)
        val columnWidth = maxOf(dp(82), availableWidth / columns.size.coerceAtLeast(1))
        val tableWidth = columnWidth * columns.size.coerceAtLeast(1)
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
            headerInputs.add(titleInput)
            headerCell.addView(
                titleInput,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )

            val deleteButton = Button(this).apply {
                text = "×"
                isAllCaps = false
                textSize = 25f
                setTextColor(0xFFC62828.toInt())
                background = ColorDrawable(android.graphics.Color.TRANSPARENT)
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(28)
                minimumHeight = dp(28)
                setPadding(0, 0, 0, dp(3))
                setOnClickListener { deleteColumn(columnIndex) }
            }
            headerCell.addView(
                deleteButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(30)
                )
            )

            headerRow.addView(
                headerCell,
                LinearLayout.LayoutParams(columnWidth, dp(82))
            )
        }
        tableContainer.addView(
            headerRow,
            LinearLayout.LayoutParams(tableWidth, dp(82))
        )

        rows.forEach { values ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val inputs = mutableListOf<EditText>()

            columns.forEachIndexed { columnIndex, _ ->
                val field = EditText(this).apply {
                    setText(values.getOrElse(columnIndex) { "" })
                    hint = ""
                    textSize = 16f
                    setTextColor(0xFF171717.toInt())
                    setHintTextColor(0xFF888888.toInt())
                    setPadding(dp(6), 0, dp(5), 0)
                    gravity = Gravity.CENTER_VERTICAL
                    setSingleLine(true)
                    inputType = InputType.TYPE_CLASS_TEXT
                    background = cellBackground(0xFFFFFFFF.toInt())
                }

                field.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateTotalAmount()
                    override fun afterTextChanged(s: Editable?) = Unit
                })

                inputs.add(field)
                rowLayout.addView(
                    field,
                    LinearLayout.LayoutParams(columnWidth, dp(52))
                )
            }

            rowInputs.add(inputs)
            tableContainer.addView(
                rowLayout,
                LinearLayout.LayoutParams(tableWidth, dp(52))
            )
        }

        updateTotalAmount()
    }

    private fun deleteColumn(index: Int) {
        if (columns.size <= 1) {
            toast("কমপক্ষে একটি কলাম রাখতে হবে")
            return
        }

        collectVisibleData()
        columns.removeAt(index)
        rows.forEach { row ->
            if (index in row.indices) row.removeAt(index)
        }
        renderTable()
    }

    private fun cellBackground(fillColor: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fillColor)
            setStroke(dp(1), 0xFFC8CECB.toInt())
        }

    private fun addBlankRows(count: Int = 5) {
        repeat(count) {
            rows.add(MutableList(columns.size) { "" })
        }
    }

    private fun collectVisibleData() {
        if (!::tableContainer.isInitialized) return

        columns = headerInputs.map {
            it.text.toString().trim().ifBlank { "নতুন কলাম" }
        }.toMutableList()

        rows = rowInputs.map { row ->
            row.map { it.text.toString().trim() }.toMutableList()
        }.toMutableList()

        updateTotalAmount()
    }

    private fun defaultColumns() = mutableListOf(
        "তারিখ", "নাম", "টাকার পরিমাণ", "বিকাশ শেষের চার"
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

    private fun saveLedger() {
        val record = JSONObject().apply {
            put("month", activeMonthIndex)
            put("year", activeYear)
            put("columns", JSONArray(columns))
            put("rows", JSONArray().apply {
                rows.forEach { put(JSONArray(it)) }
            })
        }
        getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
            .edit()
            .putString(ledgerKey(), record.toString())
            .apply()
    }

    private fun restoreLedger(): Boolean {
        val raw = getSharedPreferences("badalpur_hisab", MODE_PRIVATE)
            .getString(ledgerKey(), null) ?: return false

        return try {
            val record = JSONObject(raw)
            val savedColumns = record.optJSONArray("columns") ?: JSONArray()
            if (savedColumns.length() > 0) {
                columns = MutableList(savedColumns.length()) { savedColumns.optString(it) }
            }

            val savedRows = record.optJSONArray("rows") ?: JSONArray()
            rows = MutableList(savedRows.length()) { rowIndex ->
                val savedRow = savedRows.optJSONArray(rowIndex) ?: JSONArray()
                MutableList(columns.size) { columnIndex ->
                    savedRow.optString(columnIndex, "")
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun createPdf(): File {
        // PDF canvas units are points: 25.5 points are approximately 9 mm.
        val landscape = columns.size > 4
        val pageWidth = if (landscape) 842 else 595
        val pageHeight = if (landscape) 595 else 842
        val margin = 25.5f
        val contentWidth = pageWidth - margin * 2f
        val titleArea = 88f
        val headerHeight = 48f
        val rowHeight = 34f
        val footerReserve = 36f
        val rowsPerPage = ((pageHeight - margin - titleArea - headerHeight - footerReserve) / rowHeight)
            .toInt().coerceAtLeast(1)
        val pageCount = ((rows.size.coerceAtLeast(1) + rowsPerPage - 1) / rowsPerPage)
        val document = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 17f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF222222.toInt()
            textSize = 11f
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = if (columns.size > 5) 7f else 8.5f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val boldPaint = Paint(bodyPaint).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDBDBD.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 0.65f
        }
        val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEEF6F1.toInt()
            style = Paint.Style.FILL
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 11f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

        val amountColumn = amountColumnIndex()
        val total = if (amountColumn >= 0) {
            rows.sumOf { parseAmount(it.getOrElse(amountColumn) { "" }) }
        } else 0.0

        for (pageIndex in 0 until pageCount) {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
            )
            val canvas = page.canvas
            canvas.drawText(
                "বদলপুর কান্দাপাড়া সমাজসেবক সংগঠন",
                pageWidth / 2f,
                margin + 17f,
                titlePaint
            )
            val yearText = "${toBanglaDigits(activeYear)} ইং"
            canvas.drawText(
                "${months[activeMonthIndex]}  $yearText",
                pageWidth / 2f,
                margin + 39f,
                subTitlePaint
            )
            if (pageCount > 1) {
                canvas.drawText(
                    "পৃষ্ঠা ${toBanglaDigits((pageIndex + 1).toString())} / ${toBanglaDigits(pageCount.toString())}",
                    pageWidth / 2f,
                    margin + 56f,
                    subTitlePaint
                )
            }

            val columnWidth = contentWidth / columns.size.coerceAtLeast(1)
            var y = margin + titleArea
            canvas.drawRect(margin, y, pageWidth - margin, y + headerHeight, headerFill)
            for (columnIndex in columns.indices) {
                val left = margin + columnIndex * columnWidth
                val rect = android.graphics.RectF(left, y, left + columnWidth, y + headerHeight)
                canvas.drawRect(rect, borderPaint)
                drawWrappedText(
                    canvas,
                    columns[columnIndex],
                    left + 4f,
                    y + 13f,
                    columnWidth - 8f,
                    headerHeight - 6f,
                    boldPaint,
                    2
                )
            }
            y += headerHeight

            val firstRow = pageIndex * rowsPerPage
            val lastRow = minOf(firstRow + rowsPerPage, rows.size)
            if (rows.isEmpty()) {
                canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, borderPaint)
            } else {
                for (rowIndex in firstRow until lastRow) {
                    val values = rows[rowIndex]
                    for (columnIndex in columns.indices) {
                        val left = margin + columnIndex * columnWidth
                        canvas.drawRect(
                            left,
                            y,
                            left + columnWidth,
                            y + rowHeight,
                            borderPaint
                        )
                        drawWrappedText(
                            canvas,
                            values.getOrElse(columnIndex) { "" },
                            left + 4f,
                            y + 13f,
                            columnWidth - 8f,
                            rowHeight - 5f,
                            bodyPaint,
                            2
                        )
                    }
                    y += rowHeight
                }
            }

            if (pageIndex == pageCount - 1) {
                val totalLabel = "মোট টাকা: ${toBanglaDigits(formatAmount(total))} টাকা"
                val totalY = minOf(y + 23f, pageHeight - margin - 4f)
                canvas.drawText(totalLabel, margin, totalY, totalPaint)
            }
            document.finishPage(page)
        }

        val reportDirectory = File(cacheDir, "reports").apply { mkdirs() }
        val file = File(
            reportDirectory,
            "Badalpur-Hisab-$activeYear-${activeMonthIndex + 1}-${System.currentTimeMillis()}.pdf"
        )
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun drawWrappedText(
        canvas: Canvas,
        rawText: String,
        x: Float,
        firstBaseline: Float,
        maxWidth: Float,
        maxHeight: Float,
        paint: Paint,
        maxLines: Int
    ) {
        val text = rawText.replace("\n", " ").trim()
        if (text.isEmpty()) return

        var remaining = text
        var baseline = firstBaseline
        val lineHeight = paint.textSize + 2f
        var line = 0

        while (
            remaining.isNotEmpty() &&
            line < maxLines &&
            (line + 1) * lineHeight <= maxHeight + lineHeight
        ) {
            val count = paint.breakText(remaining, true, maxWidth, null)
            if (count <= 0) break

            var end = count
            if (count < remaining.length) {
                val space = remaining.lastIndexOf(' ', count - 1)
                if (space > 0) end = space
            }

            val segment = remaining.substring(0, end).trim()
            canvas.drawText(segment, x, baseline, paint)
            remaining = remaining.substring(end).trimStart()
            baseline += lineHeight
            line++
        }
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

    private fun saveToDownloads(source: File) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, source.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/BadalpurHisab"
                )
            }
            val destination = contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values
            ) ?: throw IllegalStateException("Downloads ফোল্ডারে PDF তৈরি করা যায়নি")

            contentResolver.openOutputStream(destination)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("PDF ফাইলে লেখা যায়নি")

            toast("PDF Downloads/BadalpurHisab ফোল্ডারে সেভ হয়েছে")
        } else {
            val directory = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                ?: throw IllegalStateException("Documents ফোল্ডার পাওয়া যায়নি")
            val destination = File(directory, source.name)
            source.copyTo(destination, overwrite = true)
            toast("PDF অ্যাপের Documents ফোল্ডারে সেভ হয়েছে")
        }
    }

    private fun sharePdf(file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            this,
            "$packageName.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "PDF শেয়ার করুন"))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
