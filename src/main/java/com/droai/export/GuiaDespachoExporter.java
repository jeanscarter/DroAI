package com.droai.export;

import com.droai.dao.GuiaDespachoDAO;
import com.droai.model.GuiaDespachoFacturaRow;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Exportador Excel editable (.xlsx) de la Guía de Despacho.
 *
 * <p>Hoja 1 ("Guia de Despacho"): replica el formato oficial impreso de Droguería Activa
 * agrupado por cliente, con encabezado editable de Conductor/Cédula/Placa, subtotales
 * dinámicos ({@code =SUM(...)}) por cliente, gran total ({@code =SUMIF(...)}) y bloque de firmas.
 * Hoja 2 ("Resumen por Cliente"): tabla consolidada de 1 fila por cliente con lista de facturas,
 * unidades y montos para control rápido en ruta.</p>
 */
public final class GuiaDespachoExporter {

    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DTF_NOW = DateTimeFormatter.ofPattern("dd/MM/yyyy hh:mm a");

    private GuiaDespachoExporter() {}

    public static void exportar(File outputFile,
                                List<GuiaDespachoFacturaRow> facturas,
                                String tituloRuta,
                                LocalDate desde,
                                LocalDate hasta,
                                String conductorNombre,
                                String conductorCedula,
                                String vehiculoDesc,
                                String vehiculoPlaca,
                                boolean isBs,
                                String usuarioNombre) throws IOException {

        String monedaSym = isBs ? "Bs" : "$";
        String numFmt = isBs ? "#,##0.00" : "#,##0.00";
        String rutaNorm = (tituloRuta != null && !tituloRuta.isBlank())
                ? tituloRuta.trim().toUpperCase()
                : "DESPACHO";
        String conductorLine = construirLineaConductor(conductorNombre, conductorCedula, vehiculoDesc, vehiculoPlaca);
        String usuarioStr = (usuarioNombre != null && !usuarioNombre.isBlank()) ? usuarioNombre.trim() : "DroAI";

        Map<String, List<GuiaDespachoFacturaRow>> porCliente = GuiaDespachoDAO.agruparPorCliente(facturas);

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            // ── Estilos reutilizables ──
            XSSFCellStyle stCompany = createFontStyle(wb, 10, true, false, HorizontalAlignment.LEFT, null, null);
            XSSFCellStyle stMetaRight = createFontStyle(wb, 9, false, false, HorizontalAlignment.RIGHT, new byte[]{(byte) 71, (byte) 85, (byte) 105}, null);
            XSSFCellStyle stTitle = createFontStyle(wb, 13, true, false, HorizontalAlignment.CENTER, new byte[]{(byte) 15, (byte) 23, (byte) 42}, null);
            XSSFCellStyle stSubtitle = createFontStyle(wb, 10, true, false, HorizontalAlignment.CENTER, new byte[]{(byte) 51, (byte) 65, (byte) 85}, null);

            XSSFCellStyle stConductor = createFontStyle(wb, 10, true, false, HorizontalAlignment.LEFT,
                    new byte[]{(byte) 15, (byte) 23, (byte) 42}, new byte[]{(byte) 226, (byte) 232, (byte) 240});
            applyThinBorder(stConductor, BorderStyle.THIN);

            XSSFCellStyle stHeader = createFontStyle(wb, 9, true, false, HorizontalAlignment.LEFT,
                    new byte[]{(byte) 255, (byte) 255, (byte) 255}, new byte[]{(byte) 30, (byte) 41, (byte) 59});
            applyThinBorder(stHeader, BorderStyle.THIN);
            XSSFCellStyle stHeaderCenter = cloneAlign(wb, stHeader, HorizontalAlignment.CENTER);
            XSSFCellStyle stHeaderRight = cloneAlign(wb, stHeader, HorizontalAlignment.RIGHT);

            XSSFCellStyle stClientCode = createFontStyle(wb, 9, true, false, HorizontalAlignment.LEFT,
                    new byte[]{(byte) 15, (byte) 23, (byte) 42}, new byte[]{(byte) 241, (byte) 245, (byte) 249});
            stClientCode.setBorderTop(BorderStyle.THIN);
            XSSFCellStyle stClientName = createFontStyle(wb, 9, true, false, HorizontalAlignment.LEFT,
                    new byte[]{(byte) 15, (byte) 23, (byte) 42}, new byte[]{(byte) 241, (byte) 245, (byte) 249});
            stClientName.setBorderTop(BorderStyle.THIN);

            XSSFCellStyle stCellLeft = createFontStyle(wb, 9, false, false, HorizontalAlignment.LEFT, null, null);
            XSSFCellStyle stCellCenter = createFontStyle(wb, 9, false, false, HorizontalAlignment.CENTER, null, null);
            XSSFCellStyle stCellMoney = createFontStyle(wb, 9, false, false, HorizontalAlignment.RIGHT, null, null);
            stCellMoney.setDataFormat(wb.createDataFormat().getFormat(numFmt));
            XSSFCellStyle stCellInt = createFontStyle(wb, 9, false, false, HorizontalAlignment.RIGHT, null, null);
            stCellInt.setDataFormat(wb.createDataFormat().getFormat("#,##0"));

            XSSFCellStyle stSubLabel = createFontStyle(wb, 9, true, false, HorizontalAlignment.RIGHT,
                    new byte[]{(byte) 30, (byte) 41, (byte) 59}, null);
            stSubLabel.setBorderTop(BorderStyle.THIN);
            stSubLabel.setBorderBottom(BorderStyle.THIN);

            XSSFCellStyle stSubMoney = createFontStyle(wb, 9, true, false, HorizontalAlignment.RIGHT,
                    new byte[]{(byte) 15, (byte) 23, (byte) 42}, null);
            stSubMoney.setDataFormat(wb.createDataFormat().getFormat(numFmt));
            stSubMoney.setBorderTop(BorderStyle.THIN);
            stSubMoney.setBorderBottom(BorderStyle.THIN);

            XSSFCellStyle stGrandLabel = createFontStyle(wb, 10, true, false, HorizontalAlignment.RIGHT,
                    new byte[]{(byte) 255, (byte) 255, (byte) 255}, new byte[]{(byte) 15, (byte) 23, (byte) 42});
            XSSFCellStyle stGrandMoney = createFontStyle(wb, 10, true, false, HorizontalAlignment.RIGHT,
                    new byte[]{(byte) 255, (byte) 255, (byte) 255}, new byte[]{(byte) 15, (byte) 23, (byte) 42});
            stGrandMoney.setDataFormat(wb.createDataFormat().getFormat(numFmt));
            XSSFCellStyle stGrandInt = createFontStyle(wb, 10, true, false, HorizontalAlignment.RIGHT,
                    new byte[]{(byte) 255, (byte) 255, (byte) 255}, new byte[]{(byte) 15, (byte) 23, (byte) 42});
            stGrandInt.setDataFormat(wb.createDataFormat().getFormat("#,##0"));

            XSSFCellStyle stFirma = createFontStyle(wb, 9, false, false, HorizontalAlignment.CENTER,
                    new byte[]{(byte) 51, (byte) 65, (byte) 85}, null);
            stFirma.setBorderTop(BorderStyle.THIN);

            // ═══════════════════════════════════════════════════════════
            //  HOJA 1: GUÍA DE DESPACHO (Formato oficial editable)
            // ═══════════════════════════════════════════════════════════
            XSSFSheet sh1 = wb.createSheet("Guia de Despacho");
            sh1.setDisplayGridlines(true);

            int r = 0;
            // Fila 0: Empresa + Usuario
            Row row0 = sh1.createRow(r++);
            createCell(row0, 0, "DROGUERIA ACTIVA, C.A.", stCompany);
            sh1.addMergedRegion(new CellRangeAddress(0, 0, 0, 4));
            createCell(row0, 5, "Usuario: " + usuarioStr, stMetaRight);
            sh1.addMergedRegion(new CellRangeAddress(0, 0, 5, 7));

            // Fila 1: RIF + Fecha generación
            Row row1 = sh1.createRow(r++);
            createCell(row1, 0, "R.I.F.: J505094939", stCompany);
            sh1.addMergedRegion(new CellRangeAddress(1, 1, 0, 4));
            createCell(row1, 5, "Generado: " + LocalDateTime.now().format(DTF_NOW), stMetaRight);
            sh1.addMergedRegion(new CellRangeAddress(1, 1, 5, 7));

            // Fila 2: Título
            Row row2 = sh1.createRow(r++);
            row2.setHeightInPoints(22);
            createCell(row2, 0, "GUIA DE DESPACHO DE " + rutaNorm, stTitle);
            sh1.addMergedRegion(new CellRangeAddress(2, 2, 0, 7));

            // Fila 3: Rango de Fechas
            Row row3 = sh1.createRow(r++);
            String rangoTxt = "FECHA DESDE " + (desde != null ? desde.format(DTF_DATE) : "")
                    + " HASTA " + (hasta != null ? hasta.format(DTF_DATE) : "")
                    + "   (" + (isBs ? "Bolívares Bs" : "Dólares USD $") + ")";
            createCell(row3, 0, rangoTxt, stSubtitle);
            sh1.addMergedRegion(new CellRangeAddress(3, 3, 0, 7));

            // Fila 4: Línea de Conductor y Placa (editable)
            Row row4 = sh1.createRow(r++);
            row4.setHeightInPoints(20);
            for (int c = 0; c <= 7; c++) {
                createCell(row4, c, c == 0 ? conductorLine : "", stConductor);
            }
            sh1.addMergedRegion(new CellRangeAddress(4, 4, 0, 7));

            // Fila 5: Espacio
            r++;

            // Fila 6: Encabezados de tabla
            int headerRowIdx = r;
            Row hRow = sh1.createRow(r++);
            hRow.setHeightInPoints(20);
            String[] headers1 = {
                    "Número", "Emisión", "Venc.", "Descripción",
                    "Vendedor", "N° Control", "Neto (" + monedaSym + ")", "Saldo (" + monedaSym + ")"
            };
            for (int c = 0; c < headers1.length; c++) {
                XSSFCellStyle st = (c == 1 || c == 2 || c == 4 || c == 5) ? stHeaderCenter
                        : (c >= 6 ? stHeaderRight : stHeader);
                createCell(hRow, c, headers1[c], st);
            }

            int dataStartExcelRow = r + 1; // 1-based Excel row
            int totalFacturas = 0;

            for (Map.Entry<String, List<GuiaDespachoFacturaRow>> entry : porCliente.entrySet()) {
                List<GuiaDespachoFacturaRow> cliFacturas = entry.getValue();
                if (cliFacturas.isEmpty()) continue;

                GuiaDespachoFacturaRow first = cliFacturas.get(0);

                // Encabezado del Cliente
                Row cliRow = sh1.createRow(r++);
                cliRow.setHeightInPoints(18);
                createCell(cliRow, 0, first.getCoCli(), stClientCode);
                String cliLabel = first.getCliDes();
                if (!first.getZonDes().isEmpty() && !"SIN ZONA".equalsIgnoreCase(first.getZonDes())) {
                    cliLabel = cliLabel + "   [" + first.getZonDes() + "]";
                }
                for (int c = 1; c <= 7; c++) {
                    createCell(cliRow, c, c == 1 ? cliLabel : "", stClientName);
                }
                sh1.addMergedRegion(new CellRangeAddress(cliRow.getRowNum(), cliRow.getRowNum(), 1, 7));

                int grpStartExcel = r + 1;
                for (GuiaDespachoFacturaRow f : cliFacturas) {
                    Row fRow = sh1.createRow(r++);
                    createCell(fRow, 0, f.getDocNum(), stCellCenter);
                    createCell(fRow, 1, f.getFechaEmision(), stCellCenter);
                    createCell(fRow, 2, f.getFechaVencimiento(), stCellCenter);
                    createCell(fRow, 3, f.getDescrip(), stCellLeft);
                    createCell(fRow, 4, f.getCoVen(), stCellCenter);
                    createCell(fRow, 5, f.getNumControl(), stCellCenter);
                    createNumCell(fRow, 6, round2(f.getNeto(isBs)), stCellMoney);
                    createNumCell(fRow, 7, round2(f.getSaldo(isBs)), stCellMoney);
                    totalFacturas++;
                }
                int grpEndExcel = r;

                // Subtotal del Cliente con fórmula dinámica SUM
                Row subRow = sh1.createRow(r++);
                createCell(subRow, 5, "Total del Cliente:", stSubLabel);
                createFormulaCell(subRow, 6, "SUM(G" + grpStartExcel + ":G" + grpEndExcel + ")", stSubMoney);
                createFormulaCell(subRow, 7, "SUM(H" + grpStartExcel + ":H" + grpEndExcel + ")", stSubMoney);
            }

            int dataEndExcelRow = Math.max(dataStartExcelRow, r);

            // Gran Total usando SUMIF sobre las filas "Total del Cliente:" (100% dinámico al editar)
            r++;
            Row grandRow = sh1.createRow(r++);
            grandRow.setHeightInPoints(22);
            String grandTxt = "TOTAL GENERAL (" + porCliente.size() + " clientes — " + totalFacturas + " facturas):";
            for (int c = 0; c <= 5; c++) {
                createCell(grandRow, c, c == 0 ? grandTxt : "", stGrandLabel);
            }
            sh1.addMergedRegion(new CellRangeAddress(grandRow.getRowNum(), grandRow.getRowNum(), 0, 5));
            if (totalFacturas > 0) {
                createFormulaCell(grandRow, 6,
                        "SUMIF($F$" + dataStartExcelRow + ":$F$" + dataEndExcelRow + ",\"Total del Cliente:\",G$" + dataStartExcelRow + ":G$" + dataEndExcelRow + ")",
                        stGrandMoney);
                createFormulaCell(grandRow, 7,
                        "SUMIF($F$" + dataStartExcelRow + ":$F$" + dataEndExcelRow + ",\"Total del Cliente:\",H$" + dataStartExcelRow + ":H$" + dataEndExcelRow + ")",
                        stGrandMoney);
            } else {
                createNumCell(grandRow, 6, 0.0, stGrandMoney);
                createNumCell(grandRow, 7, 0.0, stGrandMoney);
            }

            // Bloque de firmas al pie
            r += 3;
            Row firmaRow = sh1.createRow(r);
            for (int c = 0; c <= 2; c++) {
                createCell(firmaRow, c, c == 0 ? "Firma Conductor: " + (conductorNombre != null ? conductorNombre : "") : "", stFirma);
            }
            sh1.addMergedRegion(new CellRangeAddress(r, r, 0, 2));
            for (int c = 4; c <= 7; c++) {
                createCell(firmaRow, c, c == 4 ? "Firma Despacho / Revisado Por" : "", stFirma);
            }
            sh1.addMergedRegion(new CellRangeAddress(r, r, 4, 7));

            // Anchos de columna calibrados para lectura e impresión limpia en 1 página de ancho
            int[] widths1 = {14, 12, 12, 48, 10, 14, 15, 15};
            for (int c = 0; c < widths1.length; c++) {
                sh1.setColumnWidth(c, widths1[c] * 256);
            }

            // Configuración de página de impresión
            sh1.setFitToPage(true);
            PrintSetup ps1 = sh1.getPrintSetup();
            ps1.setPaperSize(PrintSetup.LETTER_PAPERSIZE);
            ps1.setLandscape(false);
            ps1.setFitWidth((short) 1);
            ps1.setFitHeight((short) 0);
            sh1.setRepeatingRows(new CellRangeAddress(headerRowIdx, headerRowIdx, 0, 7));

            // ═══════════════════════════════════════════════════════════
            //  HOJA 2: RESUMEN POR CLIENTE (1 fila por farmacia)
            // ═══════════════════════════════════════════════════════════
            XSSFSheet sh2 = wb.createSheet("Resumen por Cliente");
            int r2 = 0;
            Row t2 = sh2.createRow(r2++);
            t2.setHeightInPoints(22);
            createCell(t2, 0, "RESUMEN DE DESPACHO POR CLIENTE — " + rutaNorm, stTitle);
            sh2.addMergedRegion(new CellRangeAddress(0, 0, 0, 8));

            Row s2 = sh2.createRow(r2++);
            createCell(s2, 0, conductorLine + "   |   " + rangoTxt, stSubtitle);
            sh2.addMergedRegion(new CellRangeAddress(1, 1, 0, 8));
            r2++;

            Row h2 = sh2.createRow(r2++);
            h2.setHeightInPoints(20);
            String[] headers2 = {
                    "Cód. Cliente", "Cliente", "Zona", "Cant. Fact.",
                    "Facturas", "Unidades", "Total Neto (" + monedaSym + ")",
                    "Total Saldo (" + monedaSym + ")", "Observaciones / Recibido"
            };
            for (int c = 0; c < headers2.length; c++) {
                XSSFCellStyle st = (c == 0 || c == 3) ? stHeaderCenter
                        : (c >= 5 && c <= 7 ? stHeaderRight : stHeader);
                createCell(h2, c, headers2[c], st);
            }

            int start2 = r2 + 1;
            for (Map.Entry<String, List<GuiaDespachoFacturaRow>> entry : porCliente.entrySet()) {
                List<GuiaDespachoFacturaRow> list = entry.getValue();
                if (list.isEmpty()) continue;
                GuiaDespachoFacturaRow first = list.get(0);

                StringBuilder nums = new StringBuilder();
                double uds = 0, neto = 0, saldo = 0;
                for (int i = 0; i < list.size(); i++) {
                    GuiaDespachoFacturaRow f = list.get(i);
                    if (i > 0) nums.append(", ");
                    nums.append(f.getDocNum());
                    uds += f.getUnidades();
                    neto += round2(f.getNeto(isBs));
                    saldo += round2(f.getSaldo(isBs));
                }

                Row row = sh2.createRow(r2++);
                createCell(row, 0, first.getCoCli(), stCellCenter);
                createCell(row, 1, first.getCliDes(), stCellLeft);
                createCell(row, 2, first.getZonDes(), stCellLeft);
                createNumCell(row, 3, list.size(), stCellInt);
                createCell(row, 4, nums.toString(), stCellLeft);
                createNumCell(row, 5, uds, stCellInt);
                createNumCell(row, 6, round2(neto), stCellMoney);
                createNumCell(row, 7, round2(saldo), stCellMoney);
                createCell(row, 8, "", stCellLeft);
            }
            int end2 = r2;

            Row tot2 = sh2.createRow(r2);
            tot2.setHeightInPoints(20);
            for (int c = 0; c <= 2; c++) {
                createCell(tot2, c, c == 0 ? "TOTALES (" + porCliente.size() + " clientes)" : "", stGrandLabel);
            }
            sh2.addMergedRegion(new CellRangeAddress(r2, r2, 0, 2));
            if (end2 >= start2) {
                createFormulaCell(tot2, 3, "SUM(D" + start2 + ":D" + end2 + ")", stGrandInt);
                createCell(tot2, 4, "", stGrandLabel);
                createFormulaCell(tot2, 5, "SUM(F" + start2 + ":F" + end2 + ")", stGrandInt);
                createFormulaCell(tot2, 6, "SUM(G" + start2 + ":G" + end2 + ")", stGrandMoney);
                createFormulaCell(tot2, 7, "SUM(H" + start2 + ":H" + end2 + ")", stGrandMoney);
                createCell(tot2, 8, "", stGrandLabel);
            } else {
                createNumCell(tot2, 3, 0, stGrandInt);
                createCell(tot2, 4, "", stGrandLabel);
                createNumCell(tot2, 5, 0, stGrandInt);
                createNumCell(tot2, 6, 0, stGrandMoney);
                createNumCell(tot2, 7, 0, stGrandMoney);
                createCell(tot2, 8, "", stGrandLabel);
            }

            int[] widths2 = {14, 38, 18, 11, 30, 11, 16, 16, 26};
            for (int c = 0; c < widths2.length; c++) {
                sh2.setColumnWidth(c, widths2[c] * 256);
            }
            sh2.setFitToPage(true);
            PrintSetup ps2 = sh2.getPrintSetup();
            ps2.setPaperSize(PrintSetup.LETTER_PAPERSIZE);
            ps2.setLandscape(true);
            ps2.setFitWidth((short) 1);
            ps2.setFitHeight((short) 0);

            // Evaluar todas las fórmulas antes de guardar
            XSSFFormulaEvaluator.evaluateAllFormulaCells(wb);

            if (outputFile.getParentFile() != null) {
                outputFile.getParentFile().mkdirs();
            }
            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                wb.write(fos);
            }
        }
    }

    public static String construirLineaConductor(String nombre, String cedula, String vehiculoDesc, String placa) {
        StringBuilder sb = new StringBuilder("CONDUCTOR");
        if (nombre != null && !nombre.isBlank()) {
            sb.append(" ").append(nombre.trim().toUpperCase());
        } else {
            sb.append(" (SIN ASIGNAR)");
        }
        if (cedula != null && !cedula.isBlank()) {
            sb.append(" ").append(cedula.trim().toUpperCase());
        }
        if (placa != null && !placa.isBlank()) {
            sb.append("   PLACA ").append(placa.trim().toUpperCase());
        }
        if (vehiculoDesc != null && !vehiculoDesc.isBlank()) {
            sb.append(" (").append(vehiculoDesc.trim()).append(")");
        }
        return sb.toString();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static XSSFCellStyle createFontStyle(XSSFWorkbook wb, int fontPt, boolean bold, boolean italic,
                                                 HorizontalAlignment align, byte[] fgRgb, byte[] bgRgb) {
        XSSFCellStyle st = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setFontName("Calibri");
        f.setFontHeightInPoints((short) fontPt);
        f.setBold(bold);
        f.setItalic(italic);
        if (fgRgb != null) {
            f.setColor(new XSSFColor(fgRgb, null));
        }
        st.setFont(f);
        st.setAlignment(align);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        if (bgRgb != null) {
            st.setFillForegroundColor(new XSSFColor(bgRgb, null));
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return st;
    }

    private static XSSFCellStyle cloneAlign(XSSFWorkbook wb, XSSFCellStyle base, HorizontalAlignment align) {
        XSSFCellStyle copy = wb.createCellStyle();
        copy.cloneStyleFrom(base);
        copy.setAlignment(align);
        return copy;
    }

    private static void applyThinBorder(XSSFCellStyle st, BorderStyle bs) {
        st.setBorderTop(bs);
        st.setBorderBottom(bs);
        st.setBorderLeft(bs);
        st.setBorderRight(bs);
    }

    private static void createCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        if (style != null) cell.setCellStyle(style);
    }

    private static void createNumCell(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private static void createFormulaCell(Row row, int col, String formula, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellFormula(formula);
        if (style != null) cell.setCellStyle(style);
    }
}
