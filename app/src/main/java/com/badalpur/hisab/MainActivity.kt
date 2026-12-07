package com.badalpur.hisab

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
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
import java.util.Calendar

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
            rows.add(newBlankRow())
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
        val deleteColumnWidth = dp(42)
        val columnWidth = maxOf(
            dp(72),
            (availableWidth - deleteColumnWidth) / columns.size.coerceAtLeast(1)
        )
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
                LinearLayout.LayoutParams(columnWidth, dp(60))
            )
        }

        val actionHeader = TextView(this).apply {
            text = ""
            gravity = Gravity.CENTER
            background = cellBackground(0xFFEEF6F1.toInt())
        }
        headerRow.addView(
            actionHeader,
            LinearLayout.LayoutParams(deleteColumnWidth, dp(60))
        )
        tableContainer.addView(
            headerRow,
            LinearLayout.LayoutParams(tableWidth, dp(60))
        )

        rows.forEachIndexed { rowIndex, values ->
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

                if (columnIndex == dateColumnIndex()) {
                    field.inputType = InputType.TYPE_NULL
                    field.isFocusable = false
                    field.isFocusableInTouchMode = false
                    field.setOnClickListener { showDatePicker(field) }
                }

                inputs.add(field)
                rowLayout.addView(
                    field,
                    LinearLayout.LayoutParams(columnWidth, dp(52))
                )
            }

            val deleteButton = Button(this).apply {
                text = "×"
                textSize = 22f
                isAllCaps = false
                setTextColor(0xFFC62828.toInt())
                background = cellBackground(0xFFFFF5F5.toInt())
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { confirmDeleteRow(rowIndex) }
            }
            rowLayout.addView(
                deleteButton,
                LinearLayout.LayoutParams(deleteColumnWidth, dp(52))
            )

            rowInputs.add(inputs)
            tableContainer.addView(
                rowLayout,
                LinearLayout.LayoutParams(tableWidth, dp(52))
            )
        }

        updateTotalAmount()
    }

    private fun confirmDeleteRow(rowIndex: Int) {
        AlertDialog.Builder(this)
            .setTitle("সারি মুছে ফেলবেন?")
            .setMessage("এই সারির তথ্য মুছে যাবে। আপনি কি নিশ্চিত?")
            .setNegativeButton("না", null)
            .setPositiveButton("হ্যাঁ, মুছুন") { _, _ ->
                collectVisibleData()
                if (rowIndex in rows.indices) {
                    rows.removeAt(rowIndex)
                    renderTable()
                    saveLedger()
                    toast("সারিটি মুছে ফেলা হয়েছে")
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
        repeat(count) { index ->
            rows.add(newBlankRow(withDate = index == 0))
        }
    }

    private fun dateColumnIndex(): Int = columns.indexOfFirst {
        it.contains("তারিখ")
    }

    private fun newBlankRow(withDate: Boolean = true): MutableList<String> {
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
        val calendar = Calendar.getInstance()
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
            val month = parts[1].toIntOrNull()
            val year = parts[2].toIntOrNull()
            if (day != null && month != null && year != null &&
                month in 1..12 && day in 1..31 && year in 1900..2100
            ) {
                calendar.set(year, month - 1, day)
            }
        }

        DatePickerDialog(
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
        ).show()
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
        // PDF canvas units are points; 25.5 points is approximately 9 mm.
        val landscape = columns.size > 4
        val pageWidth = if (landscape) 842 else 595
        val pageHeight = if (landscape) 595 else 842
        val margin = 25.5f
        val contentWidth = pageWidth - margin * 2f
        val titleArea = 88f
        val headerHeight = 54f
        val bodyTop = margin + titleArea + headerHeight
        val footerReserve = 42f
        val bodyBottom = pageHeight - margin - footerReserve
        val availableBodyHeight = bodyBottom - bodyTop
        val columnCount = columns.size.coerceAtLeast(1)
        val columnWidth = contentWidth / columnCount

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
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 13.5f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 12f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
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
            textSize = 13.5f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val amountColumn = amountColumnIndex()
        val total = if (amountColumn >= 0) {
            rows.sumOf { parseAmount(it.getOrElse(amountColumn) { "" }) }
        } else 0.0

        // Measure each row first. Row height grows with wrapped text, so no cell text
        // is silently clipped just because another cell contains a longer value.
        val rowPaints = mutableListOf<Paint>()
        val wrappedRows = mutableListOf<List<List<String>>>()
        val rowHeights = mutableListOf<Float>()
        rows.forEach { values ->
            val paint = Paint(bodyPaint)
            var cellLines = columns.indices.map { columnIndex ->
                wrapPdfText(
                    values.getOrElse(columnIndex) { "" },
                    columnWidth - 12f,
                    paint
                )
            }
            var maxLines = (cellLines.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
            var lineHeight = paint.textSize * 1.28f
            var rowHeight = maxOf(44f, maxLines * lineHeight + 14f)

            // A single unusually long entry should still fit on a page.
            while (rowHeight > availableBodyHeight && paint.textSize > 8f) {
                paint.textSize -= 0.5f
                cellLines = columns.indices.map { columnIndex ->
                    wrapPdfText(
                        values.getOrElse(columnIndex) { "" },
                        columnWidth - 12f,
                        paint
                    )
                }
                maxLines = (cellLines.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                lineHeight = paint.textSize * 1.28f
                rowHeight = maxOf(38f, maxLines * lineHeight + 14f)
            }

            rowPaints.add(paint)
            wrappedRows.add(cellLines)
            rowHeights.add(rowHeight)
        }

        // Paginate by actual row heights. A row is never split between pages.
        val pageRows = mutableListOf<MutableList<Int>>()
        var currentPageRows = mutableListOf<Int>()
        var usedHeight = 0f
        rowHeights.forEachIndexed { index, height ->
            if (currentPageRows.isNotEmpty() && usedHeight + height > availableBodyHeight) {
                pageRows.add(currentPageRows)
                currentPageRows = mutableListOf()
                usedHeight = 0f
            }
            currentPageRows.add(index)
            usedHeight += height
        }
        if (currentPageRows.isNotEmpty() || pageRows.isEmpty()) {
            pageRows.add(currentPageRows)
        }
        val pageCount = pageRows.size
        val document = PdfDocument()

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

            var y = margin + titleArea
            canvas.drawRect(margin, y, pageWidth - margin, y + headerHeight, headerFill)
            for (columnIndex in columns.indices) {
                val left = margin + columnIndex * columnWidth
                val rect = android.graphics.RectF(left, y, left + columnWidth, y + headerHeight)
                canvas.drawRect(rect, borderPaint)
                val lines = wrapPdfText(columns[columnIndex], columnWidth - 12f, headerPaint)
                drawPdfLines(
                    canvas,
                    lines,
                    left + columnWidth / 2f,
                    y,
                    headerHeight,
                    headerPaint
                )
            }
            y += headerHeight

            pageRows[pageIndex].forEach { rowIndex ->
                val rowHeight = rowHeights[rowIndex]
                val values = rows[rowIndex]
                val paint = rowPaints[rowIndex]
                for (columnIndex in columns.indices) {
                    val left = margin + columnIndex * columnWidth
                    canvas.drawRect(
                        left,
                        y,
                        left + columnWidth,
                        y + rowHeight,
                        borderPaint
                    )
                    drawPdfLines(
                        canvas,
                        wrappedRows[rowIndex][columnIndex],
                        left + columnWidth / 2f,
                        y,
                        rowHeight,
                        paint
                    )
                }
                y += rowHeight
            }

            if (pageIndex == pageCount - 1) {
                val totalLabel = "মোট টাকা: ${toBanglaDigits(formatAmount(total))} টাকা"
                val totalY = minOf(y + 22f, pageHeight - margin - 5f)
                canvas.drawText(totalLabel, pageWidth / 2f, totalY, totalPaint)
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

    private fun wrapPdfText(rawText: String, maxWidth: Float, paint: Paint): List<String> {
        val text = rawText.replace("\\n", " ").trim()
        if (text.isEmpty()) return listOf("")

        val result = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty()) {
            val measured = paint.breakText(remaining, true, maxWidth, null)
            if (measured <= 0) {
                // Keep progress even for a glyph wider than the available cell width.
                result.add(remaining.take(1))
                remaining = remaining.drop(1).trimStart()
                continue
            }

            var end = measured
            if (measured < remaining.length) {
                val space = remaining.lastIndexOf(' ', measured - 1)
                if (space > 0) end = space
            }

            val line = remaining.substring(0, end).trim()
            if (line.isNotEmpty()) result.add(line)
            remaining = remaining.substring(end).trimStart()
        }
        return result.ifEmpty { listOf("") }
    }

    private fun drawPdfLines(
        canvas: Canvas,
        lines: List<String>,
        centerX: Float,
        top: Float,
        cellHeight: Float,
        paint: Paint
    ) {
        val lineHeight = paint.textSize * 1.28f
        val safeLines = lines.ifEmpty { listOf("") }
        val totalTextHeight = safeLines.size * lineHeight
        var baseline = top + (cellHeight - totalTextHeight) / 2f +
            (lineHeight - paint.textSize) / 2f + paint.textSize * 0.82f

        safeLines.forEach { line ->
            if (line.isNotEmpty()) canvas.drawText(line, centerX, baseline, paint)
            baseline += lineHeight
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
