package com.droai.export;

import com.droai.model.DevolucionVendedorRow;
import com.droai.model.ProductoDevueltoRow;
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
 * Exportador Excel (.xlsx) para el reporte "Devoluciones de Clientes por Vendedor".
 * Genera 2 hojas:
 *  1) Devoluciones por Vendedor (agrupado por vendedor con subtotales, N° Factura, Fecha Factura y Unidades)
 *  2) Resumen por Vendedor (totales consolidados y % de participación por vendedor)
 */
public class DevolucionVendedorExporter {

    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public File exportar(List<DevolucionVendedorRow> rows,
                         LocalDate desde,
                         LocalDate hasta,
                         boolean isBs) throws IOException {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        File file = new File(System.getProperty("user.dir"), "Devoluciones_Por_Vendedor_" + timestamp + ".xlsx");
        return exportarAArchivo(rows, desde, hasta, isBs, file);
    }

    public File exportarAArchivo(List<DevolucionVendedorRow> rows,
                                 LocalDate desde,
                                 LocalDate hasta,
                                 boolean isBs,
                                 File file) throws IOException {

        // Agrupar manteniendo el orden por vendedor
        Map<String, List<DevolucionVendedorRow>> porVendedor = new LinkedHashMap<>();
        for (DevolucionVendedorRow r : rows) {
            porVendedor.computeIfAbsent(r.getVendedorDisplay(), k -> new ArrayList<>()).add(r);
        }

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            DataFormat df = wb.createDataFormat();
            short fmtInt = df.getFormat("#,##0");
            short fmtDec = df.getFormat("#,##0.00");
            short fmtPct = df.getFormat("0.0%");

            XSSFColor cNavy = new XSSFColor(new byte[]{(byte) 15, (byte) 41, (byte) 66}, null);
            XSSFColor cSteel = new XSSFColor(new byte[]{(byte) 31, (byte) 78, (byte) 120}, null);
            XSSFColor cTeal = new XSSFColor(new byte[]{(byte) 15, (byte) 118, (byte) 110}, null);
            XSSFColor cVenBg = new XSSFColor(new byte[]{(byte) 219, (byte) 234, (byte) 254}, null);
            XSSFColor cSubBg = new XSSFColor(new byte[]{(byte) 226, (byte) 232, (byte) 240}, null);
            XSSFColor cBorder = new XSSFColor(new byte[]{(byte) 203, (byte) 213, (byte) 225}, null);
            XSSFColor cWhite = new XSSFColor(new byte[]{(byte) 255, (byte) 255, (byte) 255}, null);
            XSSFColor cDark = new XSSFColor(new byte[]{(byte) 15, (byte) 23, (byte) 42}, null);

            CellStyle stBanner = mkStyle(wb, 13, true, cWhite, cNavy, HorizontalAlignment.LEFT, false, null, (short) 0);
            CellStyle stSub = mkStyle(wb, 10, false, new XSSFColor(new byte[]{(byte) 203, (byte) 213, (byte) 225}, null),
                    cSteel, HorizontalAlignment.LEFT, false, null, (short) 0);
            CellStyle stHdr = mkStyle(wb, 10, true, cWhite, cSteel, HorizontalAlignment.CENTER, true, cNavy, (short) 0);
            stHdr.setWrapText(true);
            CellStyle stHdrAcc = mkStyle(wb, 10, true, cWhite, cTeal, HorizontalAlignment.CENTER, true, cNavy, (short) 0);
            stHdrAcc.setWrapText(true);
            CellStyle stVenHdr = mkStyle(wb, 10, true, cNavy, cVenBg, HorizontalAlignment.LEFT, true, cBorder, (short) 0);

            CellStyle stTxt = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.LEFT, true, cBorder, (short) 0);
            CellStyle stCenter = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.CENTER, true, cBorder, (short) 0);
            CellStyle stInt = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtInt);
            CellStyle stDec = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtDec);
            CellStyle stPct = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtPct);

            CellStyle stSubTxt = mkStyle(wb, 10, true, cNavy, cSubBg, HorizontalAlignment.RIGHT, true, cBorder, (short) 0);
            CellStyle stSubInt = mkStyle(wb, 10, true, cNavy, cSubBg, HorizontalAlignment.RIGHT, true, cBorder, fmtInt);
            CellStyle stSubDec = mkStyle(wb, 10, true, cNavy, cSubBg, HorizontalAlignment.RIGHT, true, cBorder, fmtDec);

            CellStyle stTotTxt = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, (short) 0);
            CellStyle stTotInt = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtInt);
            CellStyle stTotDec = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtDec);
            CellStyle stTotPct = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtPct);

            String rango = (desde != null ? desde.format(DTF_DATE) : "—")
                    + " al " + (hasta != null ? hasta.format(DTF_DATE) : "—");
            String monMain = isBs ? "Bs" : "USD";
            String monAlt = isBs ? "USD" : "Bs";

            // ═══════════════════════════════════════════════════════════
            // HOJA 1: DEVOLUCIONES POR VENDEDOR (FORMATO PROFIT + EXTRA)
            // ═══════════════════════════════════════════════════════════
            XSSFSheet sh1 = wb.createSheet("Devoluciones por Vendedor");
            configureLandscape(sh1);

            int r = 0;
            Row b1 = sh1.createRow(r++); b1.setHeightInPoints(28);
            for (int c = 0; c <= 11; c++) { Cell cell = b1.createCell(c); cell.setCellStyle(stBanner); if (c == 0) cell.setCellValue("DROGUERÍA ACTIVA, C.A. — DEVOLUCIONES DE CLIENTES POR VENDEDOR"); }
            sh1.addMergedRegion(new CellRangeAddress(0, 0, 0, 11));

            Row b2 = sh1.createRow(r++); b2.setHeightInPoints(20);
            for (int c = 0; c <= 11; c++) { Cell cell = b2.createCell(c); cell.setCellStyle(stSub); if (c == 0) cell.setCellValue("Período: " + rango + "   |   Moneda Principal: " + monMain + "   |   Documentos: " + rows.size() + "   |   Generado: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))); }
            sh1.addMergedRegion(new CellRangeAddress(1, 1, 0, 11));

            r++; // fila en blanco

            String[] hdrs = {
                    "Número", "Emisión", "Cód. Cliente", "Cliente",
                    "N° Control", "Venc.", "N° Factura", "Fecha Factura",
                    "Unidades", "Neto (" + monMain + ")", "Tasa", "Neto (" + monAlt + ")"
            };
            Row hr = sh1.createRow(r++); hr.setHeightInPoints(26);
            for (int c = 0; c < hdrs.length; c++) {
                Cell cell = hr.createCell(c);
                cell.setCellValue(hdrs[c]);
                cell.setCellStyle(c == 8 || c == 9 ? stHdrAcc : stHdr);
            }

            List<Integer> subRows1 = new ArrayList<>();
            for (Map.Entry<String, List<DevolucionVendedorRow>> entry : porVendedor.entrySet()) {
                // Fila encabezado de vendedor
                Row vr = sh1.createRow(r++); vr.setHeightInPoints(22);
                for (int c = 0; c <= 11; c++) {
                    Cell cell = vr.createCell(c);
                    cell.setCellStyle(stVenHdr);
                    if (c == 0) cell.setCellValue("Vendedor: " + entry.getKey() + "  (" + entry.getValue().size() + " devoluciones)");
                }
                sh1.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, 11));

                int first = r + 1;
                for (DevolucionVendedorRow d : entry.getValue()) {
                    Row row = sh1.createRow(r++); row.setHeightInPoints(19);
                    setStr(row, 0, d.getNumero(), stCenter);
                    setStr(row, 1, d.getFechaEmision(), stCenter);
                    setStr(row, 2, d.getCoCli(), stCenter);
                    setStr(row, 3, d.getCliDes(), stTxt);
                    setStr(row, 4, d.getNumControl(), stCenter);
                    setStr(row, 5, d.getFechaVencimiento(), stCenter);
                    setStr(row, 6, d.getDocumentoOrigenDisplay(), stCenter);
                    setStr(row, 7, d.getFechaFactura(), stCenter);
                    setNum(row, 8, d.getUnidades(), stInt);
                    setNum(row, 9, isBs ? d.getMontoNetoBs() : d.getMontoNetoUsd(), stDec);
                    setNum(row, 10, d.getTasa(), stDec);
                    setNum(row, 11, isBs ? d.getMontoNetoUsd() : d.getMontoNetoBs(), stDec);
                }
                int last = r;

                // Fila Subtotal del Vendedor
                Row sr = sh1.createRow(r++); sr.setHeightInPoints(22);
                subRows1.add(r);
                for (int c = 0; c <= 7; c++) {
                    Cell cell = sr.createCell(c);
                    cell.setCellStyle(stSubTxt);
                    if (c == 0) cell.setCellValue("Total del Vendedor (" + entry.getKey() + "):");
                }
                sh1.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, 7));
                setFormula(sr, 8, "SUM(I" + first + ":I" + last + ")", stSubInt);
                setFormula(sr, 9, "SUM(J" + first + ":J" + last + ")", stSubDec);
                setStr(sr, 10, "", stSubTxt);
                setFormula(sr, 11, "SUM(L" + first + ":L" + last + ")", stSubDec);
            }

            // Gran Total
            Row gt = sh1.createRow(r++); gt.setHeightInPoints(25);
            for (int c = 0; c <= 7; c++) {
                Cell cell = gt.createCell(c);
                cell.setCellStyle(stTotTxt);
                if (c == 0) cell.setCellValue("TOTAL GENERAL DEVOLUCIONES (" + rows.size() + " documentos):");
            }
            sh1.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, 7));
            if (subRows1.isEmpty()) {
                setNum(gt, 8, 0, stTotInt);
                setNum(gt, 9, 0, stTotDec);
                setStr(gt, 10, "", stTotTxt);
                setNum(gt, 11, 0, stTotDec);
            } else {
                setFormula(gt, 8, sumRefs("I", subRows1), stTotInt);
                setFormula(gt, 9, sumRefs("J", subRows1), stTotDec);
                setStr(gt, 10, "", stTotTxt);
                setFormula(gt, 11, sumRefs("L", subRows1), stTotDec);
            }

            int[] w1 = {14, 12, 14, 40, 14, 12, 15, 13, 11, 17, 11, 16};
            for (int c = 0; c < w1.length; c++) sh1.setColumnWidth(c, w1[c] * 256);
            sh1.createFreezePane(0, 4);

            // ═══════════════════════════════════════════════════════════
            // HOJA 2: RESUMEN POR VENDEDOR
            // ═══════════════════════════════════════════════════════════
            XSSFSheet sh2 = wb.createSheet("Resumen por Vendedor");
            configureLandscape(sh2);

            int r2 = 0;
            Row rb1 = sh2.createRow(r2++); rb1.setHeightInPoints(28);
            for (int c = 0; c <= 6; c++) { Cell cell = rb1.createCell(c); cell.setCellStyle(stBanner); if (c == 0) cell.setCellValue("RESUMEN DE DEVOLUCIONES POR VENDEDOR — " + rango); }
            sh2.addMergedRegion(new CellRangeAddress(0, 0, 0, 6));
            r2++;

            String[] hdrs2 = {"Cód.", "Vendedor", "Cant. Devoluciones", "Unidades Devueltas",
                    "Total Neto (" + monMain + ")", "Total Neto (" + monAlt + ")", "% Part. Neto"};
            Row hr2 = sh2.createRow(r2++); hr2.setHeightInPoints(25);
            for (int c = 0; c < hdrs2.length; c++) {
                Cell cell = hr2.createCell(c);
                cell.setCellValue(hdrs2[c]);
                cell.setCellStyle(c == 4 ? stHdrAcc : stHdr);
            }

            int first2 = r2 + 1;
            int totRow2 = first2 + porVendedor.size();
            for (Map.Entry<String, List<DevolucionVendedorRow>> entry : porVendedor.entrySet()) {
                List<DevolucionVendedorRow> list = entry.getValue();
                DevolucionVendedorRow firstItem = list.get(0);
                double uds = list.stream().mapToDouble(DevolucionVendedorRow::getUnidades).sum();
                double bs = list.stream().mapToDouble(DevolucionVendedorRow::getMontoNetoBs).sum();
                double usd = list.stream().mapToDouble(DevolucionVendedorRow::getMontoNetoUsd).sum();

                Row row = sh2.createRow(r2++); row.setHeightInPoints(20);
                setStr(row, 0, firstItem.getCoVen(), stCenter);
                setStr(row, 1, firstItem.getVenDes(), stTxt);
                setNum(row, 2, list.size(), stInt);
                setNum(row, 3, uds, stInt);
                setNum(row, 4, isBs ? bs : usd, stDec);
                setNum(row, 5, isBs ? usd : bs, stDec);
                setFormula(row, 6, "IFERROR(E" + r2 + "/$E$" + totRow2 + ",0)", stPct);
            }
            int last2 = r2;
            Row tot2 = sh2.createRow(r2++); tot2.setHeightInPoints(24);
            setStr(tot2, 0, "TOTAL", stTotTxt);
            setStr(tot2, 1, porVendedor.size() + " Vendedor(es)", stTotTxt);
            if (porVendedor.isEmpty()) {
                setNum(tot2, 2, 0, stTotInt);
                setNum(tot2, 3, 0, stTotInt);
                setNum(tot2, 4, 0, stTotDec);
                setNum(tot2, 5, 0, stTotDec);
                setNum(tot2, 6, 0, stTotPct);
            } else {
                setFormula(tot2, 2, "SUM(C" + first2 + ":C" + last2 + ")", stTotInt);
                setFormula(tot2, 3, "SUM(D" + first2 + ":D" + last2 + ")", stTotInt);
                setFormula(tot2, 4, "SUM(E" + first2 + ":E" + last2 + ")", stTotDec);
                setFormula(tot2, 5, "SUM(F" + first2 + ":F" + last2 + ")", stTotDec);
                setFormula(tot2, 6, "SUM(G" + first2 + ":G" + last2 + ")", stTotPct);
            }

            int[] w2 = {10, 34, 18, 18, 20, 20, 14};
            for (int c = 0; c < w2.length; c++) sh2.setColumnWidth(c, w2[c] * 256);
            sh2.createFreezePane(0, 3);

            XSSFFormulaEvaluator.evaluateAllFormulaCells(wb);
            wb.setForceFormulaRecalculation(true);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                wb.write(fos);
            }
        }
        return file;
    }

    private static String sumRefs(String col, List<Integer> rows) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append("+");
            sb.append(col).append(rows.get(i));
        }
        return sb.toString();
    }

    private static void setStr(Row row, int col, String v, CellStyle st) {
        Cell c = row.createCell(col);
        c.setCellValue(v != null ? v : "");
        c.setCellStyle(st);
    }

    private static void setNum(Row row, int col, double v, CellStyle st) {
        Cell c = row.createCell(col);
        c.setCellValue(v);
        c.setCellStyle(st);
    }

    private static void setFormula(Row row, int col, String f, CellStyle st) {
        Cell c = row.createCell(col);
        c.setCellFormula(f);
        c.setCellStyle(st);
    }

    private static CellStyle mkStyle(XSSFWorkbook wb, int sz, boolean bold, XSSFColor fg, XSSFColor bg,
                                     HorizontalAlignment ha, boolean border, XSSFColor bColor, short dataFmt) {
        XSSFCellStyle st = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setFontName("Calibri");
        f.setFontHeightInPoints((short) sz);
        f.setBold(bold);
        f.setColor(fg);
        st.setFont(f);
        if (bg != null) {
            st.setFillForegroundColor(bg);
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        st.setAlignment(ha);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        if (border) {
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
            if (bColor != null) {
                st.setTopBorderColor(bColor);
                st.setBottomBorderColor(bColor);
                st.setLeftBorderColor(bColor);
                st.setRightBorderColor(bColor);
            }
        }
        if (dataFmt != 0) st.setDataFormat(dataFmt);
        return st;
    }

    private static void configureLandscape(XSSFSheet sh) {
        sh.setFitToPage(true);
        PrintSetup ps = sh.getPrintSetup();
        ps.setLandscape(true);
        ps.setFitWidth((short) 1);
        ps.setFitHeight((short) 0);
    }

    // ═══════════════════════════════════════════════════════════════════
    //  EXPORTACIÓN DE PRODUCTOS DEVUELTOS (DETALLE + RESUMEN POR ARTÍCULO)
    // ═══════════════════════════════════════════════════════════════════

    public File exportarProductosDevueltos(List<ProductoDevueltoRow> rows,
                                           LocalDate desde,
                                           LocalDate hasta,
                                           boolean isBs) throws IOException {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        File file = new File(System.getProperty("user.dir"), "Productos_Devueltos_" + timestamp + ".xlsx");
        return exportarProductosDevueltosAArchivo(rows, desde, hasta, isBs, file);
    }

    public File exportarProductosDevueltosAArchivo(List<ProductoDevueltoRow> rows,
                                                   LocalDate desde,
                                                   LocalDate hasta,
                                                   boolean isBs,
                                                   File file) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            DataFormat df = wb.createDataFormat();
            short fmtInt = df.getFormat("#,##0");
            short fmtDec = df.getFormat("#,##0.00");
            short fmtPct = df.getFormat("0.0%");

            XSSFColor cNavy = new XSSFColor(new byte[]{(byte) 15, (byte) 41, (byte) 66}, null);
            XSSFColor cSteel = new XSSFColor(new byte[]{(byte) 31, (byte) 78, (byte) 120}, null);
            XSSFColor cTeal = new XSSFColor(new byte[]{(byte) 15, (byte) 118, (byte) 110}, null);
            XSSFColor cBorder = new XSSFColor(new byte[]{(byte) 203, (byte) 213, (byte) 225}, null);
            XSSFColor cWhite = new XSSFColor(new byte[]{(byte) 255, (byte) 255, (byte) 255}, null);
            XSSFColor cAlt = new XSSFColor(new byte[]{(byte) 248, (byte) 250, (byte) 252}, null);
            XSSFColor cDark = new XSSFColor(new byte[]{(byte) 15, (byte) 23, (byte) 42}, null);

            CellStyle stBanner = mkStyle(wb, 13, true, cWhite, cNavy, HorizontalAlignment.LEFT, false, null, (short) 0);
            CellStyle stSub = mkStyle(wb, 10, false, new XSSFColor(new byte[]{(byte) 203, (byte) 213, (byte) 225}, null),
                    cSteel, HorizontalAlignment.LEFT, false, null, (short) 0);
            CellStyle stHdr = mkStyle(wb, 10, true, cWhite, cSteel, HorizontalAlignment.CENTER, true, cNavy, (short) 0);
            stHdr.setWrapText(true);
            CellStyle stHdrAcc = mkStyle(wb, 10, true, cWhite, cTeal, HorizontalAlignment.CENTER, true, cNavy, (short) 0);
            stHdrAcc.setWrapText(true);

            CellStyle stTxt = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.LEFT, true, cBorder, (short) 0);
            CellStyle stTxtAlt = mkStyle(wb, 10, false, cDark, cAlt, HorizontalAlignment.LEFT, true, cBorder, (short) 0);
            CellStyle stCenter = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.CENTER, true, cBorder, (short) 0);
            CellStyle stCenterAlt = mkStyle(wb, 10, false, cDark, cAlt, HorizontalAlignment.CENTER, true, cBorder, (short) 0);
            CellStyle stInt = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtInt);
            CellStyle stIntAlt = mkStyle(wb, 10, false, cDark, cAlt, HorizontalAlignment.RIGHT, true, cBorder, fmtInt);
            CellStyle stDec = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtDec);
            CellStyle stDecAlt = mkStyle(wb, 10, false, cDark, cAlt, HorizontalAlignment.RIGHT, true, cBorder, fmtDec);
            CellStyle stPct = mkStyle(wb, 10, false, cDark, cWhite, HorizontalAlignment.RIGHT, true, cBorder, fmtPct);
            CellStyle stPctAlt = mkStyle(wb, 10, false, cDark, cAlt, HorizontalAlignment.RIGHT, true, cBorder, fmtPct);

            CellStyle stTotTxt = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, (short) 0);
            CellStyle stTotInt = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtInt);
            CellStyle stTotDec = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtDec);
            CellStyle stTotPct = mkStyle(wb, 10, true, cWhite, cNavy, HorizontalAlignment.RIGHT, true, cNavy, fmtPct);

            String rango = (desde != null ? desde.format(DTF_DATE) : "—")
                    + " al " + (hasta != null ? hasta.format(DTF_DATE) : "—");
            String monMain = isBs ? "Bs" : "USD";
            String monAlt = isBs ? "USD" : "Bs";

            // ── HOJA 1: DETALLE PRODUCTOS DEVUELTOS ──
            XSSFSheet sh1 = wb.createSheet("Detalle Productos Devueltos");
            configureLandscape(sh1);

            int r = 0;
            Row b1 = sh1.createRow(r++); b1.setHeightInPoints(28);
            for (int c = 0; c <= 19; c++) { Cell cell = b1.createCell(c); cell.setCellStyle(stBanner); if (c == 0) cell.setCellValue("DROGUERÍA ACTIVA, C.A. — REPORTE DE PRODUCTOS DEVUELTOS"); }
            sh1.addMergedRegion(new CellRangeAddress(0, 0, 0, 19));

            Row b2 = sh1.createRow(r++); b2.setHeightInPoints(20);
            for (int c = 0; c <= 19; c++) { Cell cell = b2.createCell(c); cell.setCellStyle(stSub); if (c == 0) cell.setCellValue("Período: " + rango + "   |   Moneda Principal: " + monMain + "   |   Renglones: " + rows.size() + "   |   Generado: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))); }
            sh1.addMergedRegion(new CellRangeAddress(1, 1, 0, 19));
            r++;

            String[] hdrs = {
                    "Vendedor", "N° Devolución", "Emisión", "N° Control",
                    "Cód. Cliente", "Cliente", "N° Factura", "Fecha Factura",
                    "Cód. Art.", "Descripción Producto", "Proveedor", "Línea", "Alm.",
                    "Cantidad", "Precio (" + monMain + ")", "Desc.%",
                    "Neto s/IVA (" + monMain + ")", "IVA (" + monMain + ")",
                    "Total (" + monMain + ")", "Total (" + monAlt + ")"
            };
            Row hr = sh1.createRow(r++); hr.setHeightInPoints(26);
            for (int c = 0; c < hdrs.length; c++) {
                Cell cell = hr.createCell(c);
                cell.setCellValue(hdrs[c]);
                cell.setCellStyle(c == 13 || c == 18 ? stHdrAcc : stHdr);
            }

            int first = r + 1;
            for (int i = 0; i < rows.size(); i++) {
                ProductoDevueltoRow d = rows.get(i);
                boolean alt = i % 2 == 1;
                Row row = sh1.createRow(r++); row.setHeightInPoints(19);
                setStr(row, 0, d.getVendedorDisplay(), alt ? stTxtAlt : stTxt);
                setStr(row, 1, d.getNumDevolucion(), alt ? stCenterAlt : stCenter);
                setStr(row, 2, d.getFechaDevolucion(), alt ? stCenterAlt : stCenter);
                setStr(row, 3, d.getNumControl(), alt ? stCenterAlt : stCenter);
                setStr(row, 4, d.getCoCli(), alt ? stCenterAlt : stCenter);
                setStr(row, 5, d.getCliDes(), alt ? stTxtAlt : stTxt);
                setStr(row, 6, d.getDocumentoOrigenDisplay(), alt ? stCenterAlt : stCenter);
                setStr(row, 7, d.getFechaFactura(), alt ? stCenterAlt : stCenter);
                setStr(row, 8, d.getCoArt(), alt ? stCenterAlt : stCenter);
                setStr(row, 9, d.getArtDes(), alt ? stTxtAlt : stTxt);
                setStr(row, 10, d.getProveedor(), alt ? stTxtAlt : stTxt);
                setStr(row, 11, d.getLinea(), alt ? stTxtAlt : stTxt);
                setStr(row, 12, d.getAlmacen(), alt ? stCenterAlt : stCenter);
                setNum(row, 13, d.getCantidad(), alt ? stIntAlt : stInt);
                setNum(row, 14, d.getPrecio(isBs), alt ? stDecAlt : stDec);
                setStr(row, 15, d.getPorcDesc(), alt ? stCenterAlt : stCenter);
                setNum(row, 16, d.getRengNeto(isBs), alt ? stDecAlt : stDec);
                setNum(row, 17, d.getMontoIva(isBs), alt ? stDecAlt : stDec);
                setNum(row, 18, d.getTotalConIva(isBs), alt ? stDecAlt : stDec);
                setNum(row, 19, isBs ? d.getTotalConIvaUsd() : d.getTotalConIvaBs(), alt ? stDecAlt : stDec);
            }
            int last = r;

            Row tot = sh1.createRow(r++); tot.setHeightInPoints(24);
            for (int c = 0; c <= 12; c++) {
                Cell cell = tot.createCell(c);
                cell.setCellStyle(stTotTxt);
                if (c == 0) cell.setCellValue("TOTAL GENERAL (" + rows.size() + " renglones):");
            }
            sh1.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, 12));
            if (rows.isEmpty()) {
                setNum(tot, 13, 0, stTotInt);
                setStr(tot, 14, "", stTotTxt);
                setStr(tot, 15, "", stTotTxt);
                setNum(tot, 16, 0, stTotDec);
                setNum(tot, 17, 0, stTotDec);
                setNum(tot, 18, 0, stTotDec);
                setNum(tot, 19, 0, stTotDec);
            } else {
                setFormula(tot, 13, "SUM(N" + first + ":N" + last + ")", stTotInt);
                setStr(tot, 14, "", stTotTxt);
                setStr(tot, 15, "", stTotTxt);
                setFormula(tot, 16, "SUM(Q" + first + ":Q" + last + ")", stTotDec);
                setFormula(tot, 17, "SUM(R" + first + ":R" + last + ")", stTotDec);
                setFormula(tot, 18, "SUM(S" + first + ":S" + last + ")", stTotDec);
                setFormula(tot, 19, "SUM(T" + first + ":T" + last + ")", stTotDec);
            }

            int[] w1 = {24, 13, 11, 13, 13, 34, 14, 12, 11, 38, 28, 22, 7, 10, 13, 12, 15, 13, 15, 15};
            for (int c = 0; c < w1.length; c++) sh1.setColumnWidth(c, w1[c] * 256);
            sh1.createFreezePane(0, 4);

            // ── HOJA 2: RESUMEN POR PRODUCTO ──
            record ProdAgg(String coArt, String artDes, String proveedor, String linea,
                           Set<String> devDocs, double unidades, double totalBs, double totalUsd) {}
            Map<String, double[]> sums = new LinkedHashMap<>();
            Map<String, String[]> meta = new LinkedHashMap<>();
            Map<String, Set<String>> docsSet = new LinkedHashMap<>();
            for (ProductoDevueltoRow d : rows) {
                String key = d.getCoArt().isEmpty() ? d.getArtDes() : d.getCoArt();
                meta.putIfAbsent(key, new String[]{d.getCoArt(), d.getArtDes(), d.getProveedor(), d.getLinea()});
                docsSet.computeIfAbsent(key, k -> new HashSet<>()).add(d.getNumDevolucion());
                double[] a = sums.computeIfAbsent(key, k -> new double[3]);
                a[0] += d.getCantidad();
                a[1] += d.getTotalConIvaBs();
                a[2] += d.getTotalConIvaUsd();
            }
            List<ProdAgg> resumen = new ArrayList<>();
            for (String k : sums.keySet()) {
                String[] m = meta.get(k);
                double[] a = sums.get(k);
                resumen.add(new ProdAgg(m[0], m[1], m[2], m[3], docsSet.get(k), a[0], a[1], a[2]));
            }
            resumen.sort((a, b) -> Double.compare(b.unidades, a.unidades));

            XSSFSheet sh2 = wb.createSheet("Resumen por Producto");
            configureLandscape(sh2);

            int r2 = 0;
            Row rb1 = sh2.createRow(r2++); rb1.setHeightInPoints(28);
            for (int c = 0; c <= 8; c++) { Cell cell = rb1.createCell(c); cell.setCellStyle(stBanner); if (c == 0) cell.setCellValue("RESUMEN DE PRODUCTOS DEVUELTOS (RANKING POR UNIDADES) — " + rango); }
            sh2.addMergedRegion(new CellRangeAddress(0, 0, 0, 8));
            r2++;

            String[] hdrs2 = {"Cód. Art.", "Descripción Producto", "Proveedor", "Línea",
                    "Cant. Devol.", "Unidades Devueltas", "Total (" + monMain + ")", "Total (" + monAlt + ")", "% Part. Uds."};
            Row hr2 = sh2.createRow(r2++); hr2.setHeightInPoints(25);
            for (int c = 0; c < hdrs2.length; c++) {
                Cell cell = hr2.createCell(c);
                cell.setCellValue(hdrs2[c]);
                cell.setCellStyle(c == 5 || c == 6 ? stHdrAcc : stHdr);
            }

            int first2 = r2 + 1;
            int totRow2 = first2 + resumen.size();
            for (int i = 0; i < resumen.size(); i++) {
                ProdAgg p = resumen.get(i);
                boolean alt = i % 2 == 1;
                Row row = sh2.createRow(r2++); row.setHeightInPoints(20);
                setStr(row, 0, p.coArt, alt ? stCenterAlt : stCenter);
                setStr(row, 1, p.artDes, alt ? stTxtAlt : stTxt);
                setStr(row, 2, p.proveedor, alt ? stTxtAlt : stTxt);
                setStr(row, 3, p.linea, alt ? stTxtAlt : stTxt);
                setNum(row, 4, p.devDocs.size(), alt ? stIntAlt : stInt);
                setNum(row, 5, p.unidades, alt ? stIntAlt : stInt);
                setNum(row, 6, isBs ? p.totalBs : p.totalUsd, alt ? stDecAlt : stDec);
                setNum(row, 7, isBs ? p.totalUsd : p.totalBs, alt ? stDecAlt : stDec);
                setFormula(row, 8, "IFERROR(F" + r2 + "/$F$" + totRow2 + ",0)", alt ? stPctAlt : stPct);
            }
            int last2 = r2;
            Row tot2 = sh2.createRow(r2++); tot2.setHeightInPoints(24);
            for (int c = 0; c <= 3; c++) {
                Cell cell = tot2.createCell(c);
                cell.setCellStyle(stTotTxt);
                if (c == 0) cell.setCellValue("TOTAL (" + resumen.size() + " artículos distintos):");
            }
            sh2.addMergedRegion(new CellRangeAddress(r2 - 1, r2 - 1, 0, 3));
            if (resumen.isEmpty()) {
                setNum(tot2, 4, 0, stTotInt);
                setNum(tot2, 5, 0, stTotInt);
                setNum(tot2, 6, 0, stTotDec);
                setNum(tot2, 7, 0, stTotDec);
                setNum(tot2, 8, 0, stTotPct);
            } else {
                setFormula(tot2, 4, "SUM(E" + first2 + ":E" + last2 + ")", stTotInt);
                setFormula(tot2, 5, "SUM(F" + first2 + ":F" + last2 + ")", stTotInt);
                setFormula(tot2, 6, "SUM(G" + first2 + ":G" + last2 + ")", stTotDec);
                setFormula(tot2, 7, "SUM(H" + first2 + ":H" + last2 + ")", stTotDec);
                setFormula(tot2, 8, "SUM(I" + first2 + ":I" + last2 + ")", stTotPct);
            }

            int[] w2 = {12, 42, 30, 22, 13, 18, 18, 18, 13};
            for (int c = 0; c < w2.length; c++) sh2.setColumnWidth(c, w2[c] * 256);
            sh2.createFreezePane(0, 3);

            XSSFFormulaEvaluator.evaluateAllFormulaCells(wb);
            wb.setForceFormulaRecalculation(true);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                wb.write(fos);
            }
        }
        return file;
    }
}
