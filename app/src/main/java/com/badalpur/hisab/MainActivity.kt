package com.badalpur.hisab

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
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
    private lateinit var monthSpinner: Spinner
    private lateinit var yearInput: EditText
    private lateinit var tableContainer: LinearLayout
    private val headerInputs = mutableListOf<EditText>()
    private val rowInputs = mutableListOf<MutableList<EditText>>()
    private var columns = mutableListOf("তারিখ", "নাম", "টাকার পরিমাণ", "বিকাশ শেষের ৪ সংখ্যা")
    private var rows = mutableListOf<MutableList<String>>()
    private var activeMonthIndex = 0
    private var activeYear = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        monthSpinner = findViewById(R.id.spMonth)
        yearInput = findViewById(R.id.etYear)
        tableContainer = findViewById(R.id.tableContainer)

        monthSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            months
        )
        yearInput.setText(java.text.SimpleDateFormat("yyyy", Locale.US).format(java.util.Date()))
        monthSpinner.setSelection(java.util.Calendar.getInstance().get(java.util.Calendar.MONTH))
        activeMonthIndex = monthSpinner.selectedItemPosition
        activeYear = yearInput.text.toString().trim()

        findViewById<Button>(R.id.btnAddColumn).setOnClickListener {
            collectVisibleData()
            columns.add("নতুন কলাম")
            rows.forEach { it.add("") }
            renderTable()
        }
        findViewById<Button>(R.id.btnAddRow).setOnClickListener {
            collectVisibleData()
            rows.add(MutableList(columns.size) { "" })
            renderTable()
        }
        findViewById<Button>(R.id.btnSave).setOnClickListener {
            collectVisibleData()
            if (yearInput.text.toString().isBlank()) {
                toast("অনুগ্রহ করে সন লিখুন")
            } else {
                saveLedger()
                toast("এই মাসের হিসাব সেভ হয়েছে")
            }
        }
        findViewById<Button>(R.id.btnPdf).setOnClickListener {
            collectVisibleData()
            try {
                if (yearInput.text.toString().isBlank()) {
                    toast("PDF তৈরির আগে সন লিখুন")
                } else {
                    val file = createPdf()
                    saveToDownloads(file)
                }
            } catch (error: Exception) {
                toast("PDF তৈরি করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }
        findViewById<Button>(R.id.btnShare).setOnClickListener {
            collectVisibleData()
            try {
                if (yearInput.text.toString().isBlank()) {
                    toast("PDF তৈরির আগে সন লিখুন")
                } else {
                    sharePdf(createPdf())
                }
            } catch (error: Exception) {
                toast("PDF শেয়ার করা যায়নি: ${error.localizedMessage ?: "অজানা সমস্যা"}")
            }
        }

        if (!restoreLedger()) rows.add(MutableList(columns.size) { "" })
        renderTable()

        monthSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            private var ignoreInitialSelection = true
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                if (ignoreInitialSelection) {
                    ignoreInitialSelection = false
                    return
                }
                if (position == activeMonthIndex) return
                collectVisibleData()
                saveLedger()
                activeMonthIndex = position
                columns = defaultColumns()
                rows = mutableListOf()
                if (!restoreLedger()) rows.add(MutableList(columns.size) { "" })
                renderTable()
            }
        }

        yearInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val newYear = yearInput.text.toString().trim()
                if (newYear.isNotEmpty() && newYear != activeYear) {
                    collectVisibleData()
                    saveLedger()
                    activeYear = newYear
                    columns = defaultColumns()
                    rows = mutableListOf()
                    if (!restoreLedger()) rows.add(MutableList(columns.size) { "" })
                    renderTable()
                }
            }
        }
    }

    private fun renderTable() {
        tableContainer.removeAllViews()
        headerInputs.clear()
        rowInputs.clear()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        columns.forEachIndexed { index, title ->
            val field = makeCell(title, "কলামের নাম", true)
            headerInputs.add(field)
            headerRow.addView(field, cellParams())
            if (index < columns.lastIndex) addVerticalLine(headerRow)
        }
        tableContainer.addView(headerRow)

        rows.forEachIndexed { rowIndex, values ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val inputs = mutableListOf<EditText>()
            columns.forEachIndexed { columnIndex, _ ->
                val field = makeCell(values.getOrElse(columnIndex) { "" }, "তথ্য লিখুন", false)
                inputs.add(field)
                rowLayout.addView(field, cellParams())
                if (columnIndex < columns.lastIndex) addVerticalLine(rowLayout)
            }
            rowInputs.add(inputs)
            tableContainer.addView(rowLayout)
            if (rowIndex < rows.lastIndex) {
                val line = android.view.View(this).apply {
                    setBackgroundColor(0xFFDDDDDD.toInt())
                }
                tableContainer.addView(
                    line,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                )
            }
        }
    }

    private fun makeCell(value: String, hintText: String, bold: Boolean): EditText {
        return EditText(this).apply {
            setText(value)
            hint = hintText
            textSize = 15f
            setTextColor(0xFF171717.toInt())
            setHintTextColor(0xFF888888.toInt())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            gravity = Gravity.CENTER_VERTICAL
            setSingleLine(true)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                setStroke(dp(1), 0xFFDDDDDD.toInt())
            }
        }
    }

    private fun cellParams() = LinearLayout.LayoutParams(dp(158), dp(54))

    private fun addVerticalLine(parent: LinearLayout) {
        val line = android.view.View(this).apply {
            setBackgroundColor(0xFFDDDDDD.toInt())
        }
        parent.addView(line, LinearLayout.LayoutParams(dp(1), dp(54)))
    }

    private fun collectVisibleData() {
        if (!::tableContainer.isInitialized) return
        columns = headerInputs.map {
            it.text.toString().trim().ifBlank { "নতুন কলাম" }
        }.toMutableList()
        rows = rowInputs.map { row ->
            row.map { it.text.toString().trim() }.toMutableList()
        }.toMutableList()
    }

    private fun defaultColumns() = mutableListOf(
        "তারিখ", "নাম", "টাকার পরিমাণ", "বিকাশ শেষের ৪ সংখ্যা"
    )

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
        // PDF canvas units are points: 26 points = approximately 9.17 mm.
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
            color = 0xFFF0F0F0.toInt()
            style = Paint.Style.FILL
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 11f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

        val amountColumn = columns.indexOfFirst {
            it.contains("টাকা") || it.contains("পরিমাণ") || it.contains("amount", ignoreCase = true)
        }
        val total = if (amountColumn >= 0) {
            rows.sumOf { parseAmount(it.getOrElse(amountColumn) { "" }) }
        } else 0.0

        for (pageIndex in 0 until pageCount) {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
            )
            val canvas = page.canvas
            canvas.drawText("বদলপুর কান্দাপাড়া সমাজসেবক সংগঠন", pageWidth / 2f, margin + 17f, titlePaint)
            val yearText = yearInput.text.toString().trim() + "ইং"
            canvas.drawText(
                "${months[monthSpinner.selectedItemPosition]}  $yearText",
                pageWidth / 2f,
                margin + 39f,
                subTitlePaint
            )
            if (pageCount > 1) {
                canvas.drawText("পৃষ্ঠা ${pageIndex + 1} / $pageCount", pageWidth / 2f, margin + 56f, subTitlePaint)
            }

            val columnWidth = contentWidth / columns.size.coerceAtLeast(1)
            var y = margin + titleArea
            canvas.drawRect(margin, y, pageWidth - margin, y + headerHeight, headerFill)
            for (columnIndex in columns.indices) {
                val left = margin + columnIndex * columnWidth
                val rect = android.graphics.RectF(left, y, left + columnWidth, y + headerHeight)
                canvas.drawRect(rect, borderPaint)
                drawWrappedText(
                    canvas, columns[columnIndex], left + 4f, y + 13f,
                    columnWidth - 8f, headerHeight - 6f, boldPaint, 2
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
                            left, y, left + columnWidth, y + rowHeight, borderPaint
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
                val totalLabel = if (amountColumn >= 0) {
                    "সর্বমোট টাকা: ${formatAmount(total)}"
                } else {
                    "সর্বমোট টাকা: 0"
                }
                val totalY = minOf(y + 23f, pageHeight - margin - 4f)
                canvas.drawText(totalLabel, margin, totalY, totalPaint)
            }
            document.finishPage(page)
        }

        val reportDirectory = File(cacheDir, "reports").apply { mkdirs() }
        val year = yearInput.text.toString().trim()
        val file = File(
            reportDirectory,
            "Badalpur-Hisab-$year-${monthSpinner.selectedItemPosition + 1}-${System.currentTimeMillis()}.pdf"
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
        while (remaining.isNotEmpty() && line < maxLines && (line + 1) * lineHeight <= maxHeight + lineHeight) {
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
            val digit = "০১২৩৪৫৬৭৮৯".indexOf(character)
            if (digit >= 0) ('0' + digit) else character
        }.joinToString("")
        return normalized.replace(",", "")
            .replace("৳", "")
            .trim()
            .toDoubleOrNull() ?: 0.0
    }

    private fun formatAmount(value: Double): String =
        String.format(Locale.US, "%,.2f", value).removeSuffix(".00")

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
