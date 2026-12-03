package com.droai.export;

import com.droai.model.ClienteNotasResumenRow;
import com.droai.model.NotaEntregaRutaRow;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Exportador Excel (.xlsx) para el reporte de Notas de Entrega por Cliente / Rutas.
 * Genera dos hojas:
 *  1) Resumen por Cliente (agrupado por cliente con cantidad de notas y listado de números)
 *  2) Detalle Notas de Entrega (listado completo ordenado por Zona -> Cliente -> Nota)
 */
public class NotaEntregaRutaExporter {

    private static final SimpleDateFormat SDF_FECHA = new SimpleDateFormat("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public File exportar(List<ClienteNotasResumenRow> clientes,
                         List<NotaEntregaRutaRow> notas,
                         String rutaDescripcion,
                         LocalDate desde,
                         LocalDate hasta,
                         String statusTexto,
                         boolean isBs) throws IOException {

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        File file = new File(System.getProperty("user.dir"), "NotasEntregaRuta_" + timestamp + ".xlsx");
        return exportarAArchivo(clientes, notas, rutaDescripcion, desde, hasta, statusTexto, isBs, file);
    }

    public File exportarAArchivo(List<ClienteNotasResumenRow> clientes,
                                 List<NotaEntregaRutaRow> notas,
                                 String rutaDescripcion,
                                 LocalDate desde,
                                 LocalDate hasta,
                                 String statusTexto,
                                 boolean isBs,
                                 File destino) throws IOException {

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            CellStyle titleStyle = createTitleStyle(wb);
            CellStyle subtitleStyle = createSubtitleStyle(wb);
            CellStyle headerStyle = createHeaderStyle(wb);
            CellStyle textStyle = createTextStyle(wb, HorizontalAlignment.LEFT);
            CellStyle centerStyle = createTextStyle(wb, HorizontalAlignment.CENTER);
            CellStyle intStyle = createNumericStyle(wb, "#,##0", false);
            CellStyle intBoldStyle = createNumericStyle(wb, "#,##0", true);
            CellStyle moneyStyle = createNumericStyle(wb, "#,##0.00", false);
            CellStyle moneyBoldStyle = createNumericStyle(wb, "#,##0.00", true);
            CellStyle totalLabelStyle = createTotalLabelStyle(wb);

            String moneda = isBs ? "Bs" : "USD ($)";
            String periodo = (desde != null ? desde.format(DTF_DATE) : "") + " al "
                    + (hasta != null ? hasta.format(DTF_DATE) : "");
            String subtitulo = "Ruta/Zonas: " + (rutaDescripcion != null && !rutaDescripcion.isBlank() ? rutaDescripcion : "Todas")
                    + "   |   Periodo: " + periodo
                    + "   |   Estatus: " + (statusTexto != null ? statusTexto : "Pendientes")
                    + "   |   Moneda: " + moneda;

            // ═══════════════════════════════════════════════════════════
            // HOJA 1: Resumen por Cliente
            // ═══════════════════════════════════════════════════════════
            Sheet sResumen = wb.createSheet("Resumen por Cliente");
            sResumen.setDisplayGridlines(true);
            ExcelExporter.insertarLogoDroActiva(wb, sResumen, 0, 0, 2, 4);

            Row t1 = sResumen.createRow(1);
            Cell tc1 = t1.createCell(2);
            tc1.setCellValue("NOTAS DE ENTREGA POR CLIENTE — RESUMEN POR RUTA");
            tc1.setCellStyle(titleStyle);

            Row st1 = sResumen.createRow(2);
            Cell stc1 = st1.createCell(2);
            stc1.setCellValue(subtitulo);
            stc1.setCellStyle(subtitleStyle);

            String[] headersRes = {
                    "Cod. Cliente", "Cliente", "RIF", "Zona", "Cant. Notas", "Indexación (*FI*)",
                    "Renglones", "Unidades", "Monto Neto (" + moneda + ")",
                    "Vendedor(es)", "N° Notas de Entrega"
            };
            int[] widthsRes = {3800, 9500, 4000, 5200, 3200, 4200, 3200, 3400, 4800, 6200, 10000};
            for (int i = 0; i < widthsRes.length; i++) {
                sResumen.setColumnWidth(i, widthsRes[i]);
            }

            Row hr1 = sResumen.createRow(5);
            hr1.setHeightInPoints(24);
            for (int i = 0; i < headersRes.length; i++) {
                Cell c = hr1.createCell(i);
                c.setCellValue(headersRes[i]);
                c.setCellStyle(headerStyle);
            }

            int rIdx = 6;
            int sumNotas = 0;
            int sumReng = 0;
            double sumUnid = 0;
            double sumMonto = 0;

            if (clientes != null) {
                for (ClienteNotasResumenRow c : clientes) {
                    Row row = sResumen.createRow(rIdx++);
                    row.setHeightInPoints(19);
                    double monto = c.getMontoPorMoneda(isBs);
                    sumNotas += c.getCantNotas();
                    sumReng += c.getCantRenglones();
                    sumUnid += c.getTotalUnidades();
                    sumMonto += monto;

                    createCell(row, 0, c.getCoCli(), textStyle);
                    createCell(row, 1, c.getCliDes(), textStyle);
                    createCell(row, 2, c.getRif(), textStyle);
                    createCell(row, 3, c.getZonDes(), textStyle);
                    createNumCell(row, 4, c.getCantNotas(), intBoldStyle);
                    createCell(row, 5, c.getResumenFiLabel(), centerStyle);
                    createNumCell(row, 6, c.getCantRenglones(), intStyle);
                    createNumCell(row, 7, c.getTotalUnidades(), intStyle);
                    createNumCell(row, 8, monto, moneyStyle);
                    createCell(row, 9, c.getVendedoresResumen(), textStyle);
                    createCell(row, 10, c.getNumerosNotasResumen(), textStyle);
                }
            }

            // Fila de totales al final
            Row tot1 = sResumen.createRow(rIdx);
            tot1.setHeightInPoints(22);
            createCell(tot1, 0, "TOTALES", totalLabelStyle);
            createCell(tot1, 1, (clientes != null ? clientes.size() : 0) + " Clientes", totalLabelStyle);
            createNumCell(tot1, 4, sumNotas, intBoldStyle);
            createNumCell(tot1, 6, sumReng, intBoldStyle);
            createNumCell(tot1, 7, sumUnid, intBoldStyle);
            createNumCell(tot1, 8, sumMonto, moneyBoldStyle);

            sResumen.createFreezePane(0, 6);
            if (rIdx > 6) {
                sResumen.setAutoFilter(new CellRangeAddress(5, rIdx - 1, 0, headersRes.length - 1));
            }

            // ═══════════════════════════════════════════════════════════
            // HOJA 2: Detalle Notas de Entrega
            // ═══════════════════════════════════════════════════════════
            Sheet sDet = wb.createSheet("Detalle Notas de Entrega");
            sDet.setDisplayGridlines(true);
            ExcelExporter.insertarLogoDroActiva(wb, sDet, 0, 0, 2, 4);

            Row t2 = sDet.createRow(1);
            Cell tc2 = t2.createCell(2);
            tc2.setCellValue("NOTAS DE ENTREGA POR CLIENTE — DETALLE DE DOCUMENTOS");
            tc2.setCellStyle(titleStyle);

            Row st2 = sDet.createRow(2);
            Cell stc2 = st2.createCell(2);
            stc2.setCellValue(subtitulo);
            stc2.setCellStyle(subtitleStyle);

            String[] headersDet = {
                    "N° Nota", "Factor Indexado", "Pedido Web", "Fecha Emisión", "Cod. Cliente", "Cliente", "RIF",
                    "Zona", "Ruta SIDES", "Vendedor", "Cond. Pago", "Estatus", "Renglones", "Unidades",
                    "Tasa", "Monto Neto (" + moneda + ")", "Origen", "Usuario Web"
            };
            int[] widthsDet = {
                    3800, 3600, 3400, 4600, 3600, 9000, 3800,
                    5000, 5600, 5600, 4800, 3400, 3000, 3200,
                    3200, 4800, 4200, 6500
            };
            for (int i = 0; i < widthsDet.length; i++) {
                sDet.setColumnWidth(i, widthsDet[i]);
            }

            Row hr2 = sDet.createRow(5);
            hr2.setHeightInPoints(24);
            for (int i = 0; i < headersDet.length; i++) {
                Cell c = hr2.createCell(i);
                c.setCellValue(headersDet[i]);
                c.setCellStyle(headerStyle);
            }

            int dIdx = 6;
            int detReng = 0;
            double detUnid = 0;
            double detMonto = 0;

            if (notas != null) {
                for (NotaEntregaRutaRow n : notas) {
                    Row row = sDet.createRow(dIdx++);
                    row.setHeightInPoints(19);
                    double monto = n.getMontoPorMoneda(isBs);
                    detReng += n.getCantRenglones();
                    detUnid += n.getTotalUnidades();
                    detMonto += monto;

                    createCell(row, 0, n.getDocNum(), textStyle);
                    createCell(row, 1, n.getFactorIndexadoLabel(), centerStyle);
                    createCell(row, 2, n.getPedidoWeb(), centerStyle);
                    createCell(row, 3, n.getFecEmis() != null ? SDF_FECHA.format(n.getFecEmis()) : "", centerStyle);
                    createCell(row, 4, n.getCoCli(), textStyle);
                    createCell(row, 5, n.getCliDes(), textStyle);
                    createCell(row, 6, n.getRif(), textStyle);
                    createCell(row, 7, n.getZonDes(), textStyle);
                    createCell(row, 8, n.getRutaCampo5(), textStyle);
                    createCell(row, 9, n.getVenDes().isEmpty() ? n.getCoVen() : n.getVenDes(), textStyle);
                    createCell(row, 10, n.getCondDes(), textStyle);
                    createCell(row, 11, n.getStatusLabel(), centerStyle);
                    createNumCell(row, 12, n.getCantRenglones(), intStyle);
                    createNumCell(row, 13, n.getTotalUnidades(), intStyle);
                    createNumCell(row, 14, n.getTasa(), moneyStyle);
                    createNumCell(row, 15, monto, moneyStyle);
                    createCell(row, 16, n.getOrigen(), textStyle);
                    createCell(row, 17, n.getUsuarioWeb(), textStyle);
                }
            }

            Row tot2 = sDet.createRow(dIdx);
            tot2.setHeightInPoints(22);
            createCell(tot2, 0, "TOTALES", totalLabelStyle);
            createCell(tot2, 1, (notas != null ? notas.size() : 0) + " Notas", totalLabelStyle);
            createNumCell(tot2, 12, detReng, intBoldStyle);
            createNumCell(tot2, 13, detUnid, intBoldStyle);
            createNumCell(tot2, 15, detMonto, moneyBoldStyle);

            sDet.createFreezePane(0, 6);
            if (dIdx > 6) {
                sDet.setAutoFilter(new CellRangeAddress(5, dIdx - 1, 0, headersDet.length - 1));
            }

            try (FileOutputStream fos = new FileOutputStream(destino)) {
                wb.write(fos);
            }
        }
        return destino;
    }

    private void createCell(Row row, int col, String val, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(val != null ? val : "");
        c.setCellStyle(style);
    }

    private void createNumCell(Row row, int col, double val, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(val);
        c.setCellStyle(style);
    }

    private CellStyle createTitleStyle(XSSFWorkbook wb) {
        CellStyle s = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setBold(true);
        f.setFontHeightInPoints((short) 14);
        f.setColor(new XSSFColor(new java.awt.Color(0, 51, 102), null));
        s.setFont(f);
        return s;
    }

    private CellStyle createSubtitleStyle(XSSFWorkbook wb) {
        CellStyle s = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setFontHeightInPoints((short) 10);
        f.setColor(new XSSFColor(new java.awt.Color(71, 85, 105), null));
        s.setFont(f);
        return s;
    }

    private CellStyle createHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setBold(true);
        f.setFontHeightInPoints((short) 10);
        f.setColor(IndexedColors.WHITE.getIndex());
        s.setFont(f);
        s.setFillForegroundColor(new XSSFColor(new java.awt.Color(0, 168, 157), null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        return s;
    }

    private CellStyle createTextStyle(XSSFWorkbook wb, HorizontalAlignment align) {
        CellStyle s = wb.createCellStyle();
        s.setAlignment(align);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        return s;
    }

    private CellStyle createNumericStyle(XSSFWorkbook wb, String format, boolean bold) {
        CellStyle s = wb.createCellStyle();
        s.setDataFormat(wb.createDataFormat().getFormat(format));
        s.setAlignment(HorizontalAlignment.RIGHT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        if (bold) {
            Font f = wb.createFont();
            f.setBold(true);
            s.setFont(f);
        }
        return s;
    }

    private CellStyle createTotalLabelStyle(XSSFWorkbook wb) {
        CellStyle s = wb.createCellStyle();
        Font f = wb.createFont();
        f.setBold(true);
        s.setFont(f);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        return s;
    }
}
