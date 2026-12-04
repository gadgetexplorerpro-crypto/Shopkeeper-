package com.example.domain.pdf

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.local.entity.BusinessEntity
import com.example.data.local.entity.CustomerLedgerEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.SaleItemEntity
import com.example.data.local.entity.SupplierLedgerEntity
import com.example.domain.accounting.MoneyUtils
import com.example.domain.accounting.PeriodFinancialSummary
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PdfDocumentManager(private val context: Context) {

    private val dateFormatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    private val shortDateFormatter = SimpleDateFormat("dd MMM yyyy", Locale.US)

    fun generateSaleInvoicePdf(
        business: BusinessEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>,
        customerPhone: String = "",
        customerAddress: String = ""
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 width in PostScript points
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val brandGreen = Color.parseColor("#0F5132")
        val darkInk = Color.parseColor("#111C17")
        val mutedInk = Color.parseColor("#4A5D54")
        val lineGray = Color.parseColor("#DCE3DF")
        val lightSurface = Color.parseColor("#F2F7F4")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brandGreen
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkInk
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkInk
            textSize = 10.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 9.5f
        }
        val rightPaint = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBoldPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint().apply {
            color = lineGray
            strokeWidth = 1f
        }
        val fillPaint = Paint().apply { color = lightSurface }

        var y = 42f
        val left = 36f
        val right = pageWidth - 36f

        // Optional business logo
        var textStartX = left
        if (!business.logoUri.isNullOrBlank()) {
            try {
                context.contentResolver.openInputStream(Uri.parse(business.logoUri))?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    if (bmp != null) {
                        val dest = RectF(left, y - 12f, left + 46f, y + 34f)
                        canvas.drawBitmap(bmp, null, dest, null)
                        textStartX = left + 56f
                    }
                }
            } catch (_: Exception) {
                // Skip unreadable logo URI cleanly
            }
        }

        // Business Header
        canvas.drawText(business.name.ifBlank { "ShopKeeper" }, textStartX, y + 6f, titlePaint)
        canvas.drawText("INVOICE", right, y + 4f, Paint(titlePaint).apply { textAlign = Paint.Align.RIGHT; textSize = 16f })
        y += 22f
        if (business.phone.isNotBlank()) {
            canvas.drawText("Phone: ${business.phone}", textStartX, y, mutedPaint)
            y += 14f
        }
        if (business.address.isNotBlank()) {
            canvas.drawText(business.address.take(65), textStartX, y, mutedPaint)
            y += 14f
        }
        y = maxOf(y, 92f)

        // Invoice metadata strip
        canvas.drawRoundRect(RectF(left, y, right, y + 54f), 6f, 6f, fillPaint)
        val metaY = y + 18f
        canvas.drawText("Invoice #: ${sale.invoiceNumber}", left + 12f, metaY, boldPaint)
        canvas.drawText("Date: ${dateFormatter.format(Date(sale.createdAt))}", left + 12f, metaY + 18f, mutedPaint)
        canvas.drawText("Customer: ${sale.customerNameSnapshot}", right - 12f, metaY, rightBoldPaint)
        val custSub = listOfNotNull(
            customerPhone.takeIf { it.isNotBlank() },
            "Payment: ${sale.paymentMethod}"
        ).joinToString(" | ")
        canvas.drawText(custSub, right - 12f, metaY + 18f, Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT })
        y += 72f

        // Table Header
        val headerBg = Paint().apply { color = brandGreen }
        val headerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRight = Paint(headerText).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawRect(left, y, right, y + 24f, headerBg)
        canvas.drawText("Item / Description", left + 8f, y + 16f, headerText)
        canvas.drawText("Qty", left + 280f, y + 16f, headerRight)
        canvas.drawText("Rate", left + 365f, y + 16f, headerRight)
        canvas.drawText("Disc", left + 435f, y + 16f, headerRight)
        canvas.drawText("Total", right - 8f, y + 16f, headerRight)
        y += 38f

        val currency = business.currencyCode
        for (item in items) {
            if (y > pageHeight - 170f) break
            val nameText = if (item.itemNameSnapshot.length > 36) item.itemNameSnapshot.take(35) + "…" else item.itemNameSnapshot
            canvas.drawText(nameText, left + 8f, y, regularPaint)
            canvas.drawText("${MoneyUtils.formatQtyMilli(item.quantityMilli)} ${item.unitSnapshot}", left + 280f, y, rightPaint)
            canvas.drawText(MoneyUtils.formatMinor(item.unitPriceMinor, currency), left + 365f, y, rightPaint)
            canvas.drawText(
                if (item.discountMinor > 0L) MoneyUtils.formatMinor(item.discountMinor, currency) else "-",
                left + 435f,
                y,
                rightPaint
            )
            canvas.drawText(MoneyUtils.formatMinor(item.lineTotalMinor, currency), right - 8f, y, rightBoldPaint)
            y += 10f
            canvas.drawLine(left, y, right, y, linePaint)
            y += 18f
        }

        // Totals Box
        y += 10f
        val summaryX = left + 300f
        fun drawTotalRow(label: String, amount: String, isEmphasis: Boolean = false) {
            val lPaint = if (isEmphasis) boldPaint else mutedPaint
            val rPaint = if (isEmphasis) rightBoldPaint else rightPaint
            canvas.drawText(label, summaryX, y, lPaint)
            canvas.drawText(amount, right - 8f, y, rPaint)
            y += 18f
        }

        drawTotalRow("Subtotal", MoneyUtils.formatMinor(sale.subtotalMinor, currency))
        if (sale.discountMinor > 0L) {
            drawTotalRow("Discount", "-${MoneyUtils.formatMinor(sale.discountMinor, currency)}")
        }
        if (sale.taxMinor > 0L) {
            drawTotalRow("Tax (${MoneyUtils.formatBpsAsPercent(sale.taxRateBps)})", MoneyUtils.formatMinor(sale.taxMinor, currency))
        }
        canvas.drawLine(summaryX, y - 6f, right, y - 6f, linePaint)
        y += 6f
        drawTotalRow("Grand Total", MoneyUtils.formatMinor(sale.totalMinor, currency), isEmphasis = true)
        drawTotalRow("Amount Paid", MoneyUtils.formatMinor(sale.paidMinor, currency))
        if (sale.dueMinor > 0L) {
            drawTotalRow("Balance Due", MoneyUtils.formatMinor(sale.dueMinor, currency), isEmphasis = true)
        }
        if (sale.returnedMinor > 0L) {
            drawTotalRow("Returned", MoneyUtils.formatMinor(sale.returnedMinor, currency))
        }

        // Footer
        val footerY = pageHeight - 48f
        canvas.drawLine(left, footerY - 16f, right, footerY - 16f, linePaint)
        val centerMuted = Paint(mutedPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(
            business.invoiceFooter.ifBlank { "Thank you for your business!" },
            pageWidth / 2f,
            footerY,
            centerMuted
        )

        doc.finishPage(page)
        val outDir = File(context.filesDir, "invoices").apply { mkdirs() }
        val safeInvoice = sale.invoiceNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(outDir, "Invoice_${safeInvoice}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateKhataStatementPdf(
        business: BusinessEntity,
        partyName: String,
        partyType: String,
        openingBalanceMinor: Long,
        closingBalanceMinor: Long,
        customerEntries: List<CustomerLedgerEntity> = emptyList(),
        supplierEntries: List<SupplierLedgerEntity> = emptyList()
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val brandGreen = Color.parseColor("#0F5132")
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brandGreen
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C17")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C17")
            textSize = 9.5f
        }
        val rightPaint = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint().apply { color = Color.parseColor("#DCE3DF"); strokeWidth = 1f }

        val currency = business.currencyCode
        var y = 44f
        val left = 36f
        val right = 559f

        canvas.drawText("${business.name} — Khata Statement", left, y, titlePaint)
        y += 20f
        canvas.drawText("$partyType: $partyName", left, y, boldPaint)
        canvas.drawText("Generated: ${shortDateFormatter.format(Date())}", right, y, rightPaint)
        y += 18f
        canvas.drawText("Opening Balance: ${MoneyUtils.formatMinor(openingBalanceMinor, currency)}", left, y, regularPaint)
        canvas.drawText("Closing Balance: ${MoneyUtils.formatMinor(closingBalanceMinor, currency)}", right, y, Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT })
        y += 18f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 18f

        canvas.drawText("Date", left, y, boldPaint)
        canvas.drawText("Description / Ref", left + 90f, y, boldPaint)
        canvas.drawText("Type", left + 360f, y, boldPaint)
        canvas.drawText("Amount", right, y, Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT })
        y += 14f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 16f

        if (customerEntries.isNotEmpty()) {
            for (entry in customerEntries) {
                if (y > 790f) break
                canvas.drawText(shortDateFormatter.format(Date(entry.entryDate)), left, y, regularPaint)
                val desc = listOfNotNull(entry.description, entry.referenceInvoice.takeIf { it.isNotBlank() }).joinToString(" • ").take(42)
                canvas.drawText(desc, left + 90f, y, regularPaint)
                canvas.drawText(entry.entryType, left + 360f, y, regularPaint)
                canvas.drawText(MoneyUtils.formatMinor(entry.amountMinor, currency), right, y, rightPaint)
                y += 18f
            }
        } else {
            for (entry in supplierEntries) {
                if (y > 790f) break
                canvas.drawText(shortDateFormatter.format(Date(entry.entryDate)), left, y, regularPaint)
                val desc = listOfNotNull(entry.description, entry.referenceInvoice.takeIf { it.isNotBlank() }).joinToString(" • ").take(42)
                canvas.drawText(desc, left + 90f, y, regularPaint)
                canvas.drawText(entry.entryType, left + 360f, y, regularPaint)
                canvas.drawText(MoneyUtils.formatMinor(entry.amountMinor, currency), right, y, rightPaint)
                y += 18f
            }
        }

        doc.finishPage(page)
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = partyName.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(outDir, "Khata_${safeName}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateFinancialReportPdf(
        business: BusinessEntity,
        periodLabel: String,
        summary: PeriodFinancialSummary,
        inventoryValuationMinor: Long,
        customerReceivableMinor: Long,
        supplierPayableMinor: Long
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val brandGreen = Color.parseColor("#0F5132")
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brandGreen
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C17")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C17")
            textSize = 10.5f
        }
        val rightPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint().apply { color = Color.parseColor("#DCE3DF"); strokeWidth = 1f }

        val currency = business.currencyCode
        val left = 36f
        val right = 559f
        var y = 46f

        canvas.drawText("${business.name} — Financial Report", left, y, titlePaint)
        y += 20f
        canvas.drawText("Period: $periodLabel  |  Generated: ${dateFormatter.format(Date())}", left, y, regularPaint)
        y += 18f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 24f

        val rows = listOf(
            "Gross Sales" to MoneyUtils.formatMinor(summary.grossSalesMinor, currency),
            "Sales Returns" to MoneyUtils.formatMinor(summary.salesReturnsMinor, currency),
            "Net Sales (Excl. Tax)" to MoneyUtils.formatMinor(summary.netSalesExclTaxMinor, currency),
            "Tax Collected" to MoneyUtils.formatMinor(summary.taxCollectedMinor, currency),
            "Cost of Goods Sold (COGS)" to MoneyUtils.formatMinor(summary.cogsMinor, currency),
            "Gross Profit (Net Sales - COGS)" to MoneyUtils.formatMinor(summary.grossProfitMinor, currency),
            "Operating Expenses" to MoneyUtils.formatMinor(summary.operatingExpensesMinor, currency),
            "Net Profit (Gross Profit - Expenses)" to MoneyUtils.formatMinor(summary.netProfitMinor, currency),
            "Net Purchases" to MoneyUtils.formatMinor(summary.netPurchasesMinor, currency),
            "Current Inventory Valuation" to MoneyUtils.formatMinor(inventoryValuationMinor, currency),
            "Customer Outstanding Credit" to MoneyUtils.formatMinor(customerReceivableMinor, currency),
            "Supplier Outstanding Payable" to MoneyUtils.formatMinor(supplierPayableMinor, currency)
        )

        for ((label, value) in rows) {
            canvas.drawText(label, left, y, regularPaint)
            canvas.drawText(value, right, y, rightPaint)
            y += 10f
            canvas.drawLine(left, y, right, y, linePaint)
            y += 20f
        }

        doc.finishPage(page)
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(outDir, "ShopKeeper_Report_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun shareFile(file: File, mimeType: String, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, subject).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printPdfFile(activityContext: Context, file: File, jobName: String) {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
