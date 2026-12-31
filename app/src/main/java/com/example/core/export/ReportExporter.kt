package com.example.core.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.model.Asset
import com.example.domain.model.DashboardMetrics
import com.example.domain.model.Ticket
import java.io.File
import java.io.FileOutputStream

class ReportExporter(private val context: Context) {

    fun exportTicketsCsv(tickets: List<Ticket>): Uri {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "relatorio_chamados_4dsup_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.appendLine("Protocolo;Titulo;Categoria;Prioridade;Status;Setor;Solicitante;Tecnico;Abertura;Encerramento")
        tickets.forEach { t ->
            sb.appendLine(
                listOf(
                    t.protocol,
                    t.title,
                    t.category.label,
                    t.priority.label,
                    t.status.label,
                    t.sector,
                    t.requesterName,
                    t.assignedTechnicianName.orEmpty(),
                    t.openedAt,
                    t.closedAt.orEmpty()
                ).joinToString(";") { sanitizeCsvCell(it) }
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    internal fun buildSummaryLines(metrics: DashboardMetrics): List<String> = listOf(
        "Total de Chamados: ${metrics.totalTickets}  |  Abertos: ${metrics.openTickets}  |  Em Andamento: ${metrics.inProgressTickets}",
        "Aguardando: ${metrics.waitingTickets}  |  Resolvidos: ${metrics.resolvedTickets}  |  Atrasados: ${metrics.overdueTickets}",
        "Equipamentos Cadastrados: ${metrics.totalAssets}  |  Em Manutenção: ${metrics.assetsInMaintenance}",
        "Usuários Ativos: ${metrics.activeUsers}  |  Técnicos STI: ${metrics.availableTechnicians}"
    )

    fun exportSummaryPdf(
        metrics: DashboardMetrics,
        tickets: List<Ticket>,
        assets: List<Asset>
    ): Uri {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "relatorio_sti_4dsup_${System.currentTimeMillis()}.pdf")

        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = Paint().apply {
                color = Color.rgb(10, 25, 47)
                style = Paint.Style.FILL
            }
            val titlePaint = Paint().apply {
                color = Color.WHITE
                textSize = 18f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val subtitlePaint = Paint().apply {
                color = Color.rgb(56, 189, 248)
                textSize = 11f
                isAntiAlias = true
            }
            val sectionPaint = Paint().apply {
                color = Color.rgb(10, 25, 47)
                textSize = 13f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val bodyPaint = Paint().apply {
                color = Color.rgb(30, 41, 59)
                textSize = 10.5f
                isAntiAlias = true
            }

            // Institutional header band
            canvas.drawRect(0f, 0f, 595f, 82f, headerPaint)
            canvas.drawText("HELP DESK — 4º DSup", 32f, 38f, titlePaint)
            canvas.drawText("Relatório Gerencial STI — Chamados e Inventário Patrimonial", 32f, 60f, subtitlePaint)

            var y = 114f
            canvas.drawText("1. Indicadores Consolidados", 32f, y, sectionPaint)
            y += 22f
            buildSummaryLines(metrics).forEach { line ->
                canvas.drawText(line, 32f, y, bodyPaint)
                y += 18f
            }

            y += 14f
            canvas.drawText("2. Chamados por Categoria", 32f, y, sectionPaint)
            y += 20f
            if (metrics.byCategory.isEmpty()) {
                canvas.drawText("Sem registros no período filtrado.", 32f, y, bodyPaint)
                y += 18f
            } else {
                metrics.byCategory.entries.take(8).forEach { (cat, count) ->
                    canvas.drawText("• $cat: $count chamado(s)", 40f, y, bodyPaint)
                    y += 16f
                }
            }

            y += 14f
            canvas.drawText("3. Últimos Chamados (${tickets.size} total)", 32f, y, sectionPaint)
            y += 20f
            if (tickets.isEmpty()) {
                canvas.drawText("Nenhum chamado encontrado para os filtros selecionados.", 32f, y, bodyPaint)
                y += 16f
            } else {
                tickets.take(12).forEach { ticket ->
                    if (y < 780f) {
                        val row = "${ticket.protocol} | [${ticket.priority.label}] ${ticket.title.take(42)} — ${ticket.status.label}"
                        canvas.drawText(row, 32f, y, bodyPaint)
                        y += 16f
                    }
                }
            }

            y += 12f
            if (y < 780f) {
                canvas.drawText("4. Resumo de Inventário (${assets.size} equipamentos)", 32f, y, sectionPaint)
                y += 18f
                if (assets.isEmpty()) {
                    canvas.drawText("Nenhum equipamento cadastrado.", 32f, y, bodyPaint)
                } else {
                    assets.take(6).forEach { asset ->
                        if (y < 810f) {
                            canvas.drawText(
                                "${asset.displayPatrimony} — ${asset.identification.take(36)} (${asset.status.apiValue})",
                                32f,
                                y,
                                bodyPaint
                            )
                            y += 15f
                        }
                    }
                }
            }

            document.finishPage(page)
            FileOutputStream(file).use { out -> document.writeTo(out) }
        } finally {
            runCatching { document.close() }
        }

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun sanitizeCsvCell(value: String): String {
        val cleaned = value.replace("\r", " ").replace("\n", " ").replace("\"", "\"\"")
        val neutralized = if (cleaned.startsWith("=") || cleaned.startsWith("+") || cleaned.startsWith("-") || cleaned.startsWith("@")) {
            "'$cleaned"
        } else {
            cleaned
        }
        return "\"$neutralized\""
    }
}
