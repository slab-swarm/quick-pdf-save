package com.example.print

import android.print.PrintAttributes
import android.print.PrintJobId
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import com.example.QuickPdfApplication
import com.example.R
import com.example.model.AcquisitionMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Official Android PrintService ("QuickPDF – Save to Downloads").
 * Enables saving authenticated, JavaScript-rendered, or blob-backed Chrome documents
 * directly into Downloads with A4 Portrait defaults and zero extra file-picker dialogs.
 */
class QuickPdfPrintService : PrintService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activePrintJobs = ConcurrentHashMap<PrintJobId, Job>()

  override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
    return QuickPdfPrinterDiscoverySession(this)
  }

  override fun onPrintJobQueued(printJob: PrintJob) {
    if (!printJob.isQueued) return
    printJob.start()

    val jobId = printJob.id
    val docInfo = printJob.document.info
    val jobLabel = printJob.info.label.takeIf { it.isNotBlank() } ?: docInfo.name
    val pfd = printJob.document.data

    if (pfd == null) {
      printJob.fail("No PDF data was provided by the printing app.")
      return
    }

    val app = applicationContext as? QuickPdfApplication
    if (app == null) {
      runCatching { pfd.close() }
      printJob.fail("QuickPDF print container unavailable.")
      return
    }

    val container = app.container
    val operationDir = container.tempFileManager.createOperationDir("print_${System.nanoTime()}")
    val stagedPdf = container.tempFileManager.createTempFile(operationDir, "print_job", ".pdf")

    val coroutineJob = serviceScope.launch {
      try {
        pfd.use { descriptor ->
          FileInputStream(descriptor.fileDescriptor).use { input ->
            FileOutputStream(stagedPdf).use { output ->
              val buffer = ByteArray(16_384)
              var total = 0L
              while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                output.write(buffer, 0, read)
              }
              output.flush()
              if (total <= 0L) {
                throw IllegalStateException("Printed document stream was empty.")
              }
            }
          }
        }

        val publishResult = container.conversionJobManager.publishStagedPdfDirect(
          stagedFile = stagedPdf,
          operationDir = operationDir,
          suggestedName = jobLabel,
          sourceUrl = null,
          method = AcquisitionMethod.METHOD_F_VIRTUAL_PRINTER,
          isNewlyGeneratedPdf = false,
        )

        withContext(Dispatchers.Main) {
          publishResult.onSuccess {
            if (!printJob.isCancelled && !printJob.isFailed) {
              printJob.complete()
            }
          }.onFailure { err ->
            if (!printJob.isCancelled) {
              printJob.fail(err.message ?: "Could not save printed PDF.")
            }
          }
        }
      } catch (_: CancellationException) {
        container.tempFileManager.deleteOperationDir(operationDir)
        withContext(Dispatchers.Main) {
          if (!printJob.isCancelled && !printJob.isCompleted) {
            printJob.cancel()
          }
        }
      } catch (e: Exception) {
        container.tempFileManager.deleteOperationDir(operationDir)
        withContext(Dispatchers.Main) {
          if (!printJob.isCancelled) {
            printJob.fail(e.message ?: "Failed to save print job to Downloads.")
          }
        }
      } finally {
        activePrintJobs.remove(jobId)
      }
    }
    activePrintJobs[jobId] = coroutineJob
  }

  override fun onRequestCancelPrintJob(printJob: PrintJob) {
    activePrintJobs.remove(printJob.id)?.cancel()
    if (!printJob.isCompleted && !printJob.isFailed) {
      printJob.cancel()
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    serviceScope.cancel()
  }

  private class QuickPdfPrinterDiscoverySession(
    private val service: QuickPdfPrintService,
  ) : PrinterDiscoverySession() {

    private val virtualPrinterId: PrinterId = service.generatePrinterId("quickpdf_downloads_printer")

    private fun buildPrinterInfo(includeCapabilities: Boolean): PrinterInfo {
      val builder = PrinterInfo.Builder(
        virtualPrinterId,
        service.getString(R.string.print_service_label),
        PrinterInfo.STATUS_IDLE
      ).setDescription("Saves printed documents directly to Downloads (A4 Portrait default)")

      if (includeCapabilities) {
        val caps = PrinterCapabilitiesInfo.Builder(virtualPrinterId)
          .addMediaSize(PrintAttributes.MediaSize.ISO_A4, true)
          .addMediaSize(PrintAttributes.MediaSize.ISO_A3, false)
          .addMediaSize(PrintAttributes.MediaSize.ISO_A5, false)
          .addMediaSize(PrintAttributes.MediaSize.NA_LETTER, false)
          .addMediaSize(PrintAttributes.MediaSize.NA_LEGAL, false)
          .addMediaSize(PrintAttributes.MediaSize.NA_TABLOID, false)
          .addResolution(PrintAttributes.Resolution("300dpi", "High (300 DPI)", 300, 300), true)
          .addResolution(PrintAttributes.Resolution("600dpi", "Ultra (600 DPI)", 600, 600), false)
          .setColorModes(
            PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME,
            PrintAttributes.COLOR_MODE_COLOR
          )
          .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
          .build()
        builder.setCapabilities(caps)
      }
      return builder.build()
    }

    override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
      addPrinters(listOf(buildPrinterInfo(includeCapabilities = true)))
    }

    override fun onStopPrinterDiscovery() = Unit

    override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
      if (printerIds.contains(virtualPrinterId)) {
        addPrinters(listOf(buildPrinterInfo(includeCapabilities = true)))
      }
    }

    override fun onStartPrinterStateTracking(printerId: PrinterId) {
      if (printerId == virtualPrinterId) {
        addPrinters(listOf(buildPrinterInfo(includeCapabilities = true)))
      }
    }

    override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit

    override fun onDestroy() = Unit
  }
}
