package com.billtill.app.util

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Prints a full-page HTML document through Android's built-in Print
 * Framework — the same system dialog every other Android app uses. This
 * is deliberately NOT tied to any one printer brand or connection type:
 * it works with whatever the phone has a print service for (Mopria,
 * HP/Epson/Canon/Brother apps, a Wi-Fi/network printer, or just
 * "Save as PDF" if no physical printer is set up), which is the only
 * practical way to support "every kind of printer" without writing a
 * driver for each one. Thermal receipt printers still go through
 * [EscPos] + [BtPrinter] instead, since they don't understand this at all.
 */
object A4Printer {
    // Held onto until the print job is handed off, so it isn't garbage
    // collected mid-render (loadDataWithBaseURL + printing both happen
    // asynchronously on the WebView's own thread).
    private var activeWebView: WebView? = null

    fun printHtml(context: Context, jobName: String, html: String) {
        val webView = WebView(context)
        activeWebView = webView
        // The printed invoice follows the phone's text size, not the app's Text size setting.
        webView.settings.textZoom =
            (context.applicationContext.resources.configuration.fontScale * 100).toInt()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                if (printManager == null) {
                    activeWebView = null
                    return
                }
                val adapter = view.createPrintDocumentAdapter(jobName)
                val attributes = PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
                printManager.print(jobName, adapter, attributes)
                activeWebView = null
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }
}
