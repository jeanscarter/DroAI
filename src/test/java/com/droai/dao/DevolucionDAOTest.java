package com.droai.dao;

import com.droai.export.DevolucionVendedorExporter;
import com.droai.model.DevolucionVendedorRow;
import com.droai.model.ProductoDevueltoRow;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas en vivo y de exportación para Devoluciones de Clientes por Vendedor.
 */
class DevolucionDAOTest {

    @Test
    void testCuadreExactoContraReporteProfitNovDic2026() throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        List<DevolucionVendedorRow> rows = dao.fetchDevolucionesPorVendedor(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 3));

        assertFalse(rows.isEmpty(), "Debe retornar devoluciones de Nov-Dic 2026");

        Map<String, Double> netoPorVendedor = new HashMap<>();
        for (DevolucionVendedorRow r : rows) {
            netoPorVendedor.merge(r.getCoVen(), r.getMontoNetoBs(), Double::sum);
            assertFalse(r.getNumero().isEmpty(), "N° Devolución requerido");
            assertFalse(r.getFechaEmision().isEmpty(), "Fecha emisión requerida");
            assertFalse(r.getDocumentoOrigenDisplay().isEmpty(), "N° Factura / NE origen requerido en " + r.getNumero());
            assertFalse(r.getFechaFactura().isEmpty(), "Fecha de factura requerida en " + r.getNumero());
            assertTrue(r.getUnidades() > 0, "Unidades deben ser > 0 en " + r.getNumero());
        }

        // Validación exacta al centavo contra la captura oficial de Profit Plus (01/11/2026 - 03/12/2026)
        assertEquals(461_527.75, netoPorVendedor.getOrDefault("AB", 0.0), 0.01, "Total AB ANSONY BETANCOURT");
        assertEquals(9_134_624.96, netoPorVendedor.getOrDefault("AR", 0.0), 0.01, "Total AR ALYELICK REVEROL");
        assertEquals(323_018.54, netoPorVendedor.getOrDefault("EC", 0.0), 0.01, "Total EC EULER CHACON");
        assertEquals(34_819.53, netoPorVendedor.getOrDefault("EM", 0.0), 0.01, "Total EM EMPLEADOS");
        assertEquals(161_070.65, netoPorVendedor.getOrDefault("ES", 0.0), 0.01, "Total ES EDWARD SALAZAR");
        assertEquals(136_276.73, netoPorVendedor.getOrDefault("MO", 0.0), 0.01, "Total MO MARYCARMEN OCHOA");
    }

    @Test
    void testConsultaHistorica2024EnDactiva2K8() throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        List<DevolucionVendedorRow> rows = dao.fetchDevolucionesPorVendedor(
                LocalDate.of(2024, 8, 1), LocalDate.of(2024, 12, 31));

        assertEquals(5, rows.size(), "DACTIVA 2024 debe tener exactamente 5 devoluciones válidas");
        double totalUds = rows.stream().mapToDouble(DevolucionVendedorRow::getUnidades).sum();
        assertEquals(99.0, totalUds, 0.01, "DACTIVA 2024 debe sumar 99 unidades devueltas");
    }

    @Test
    void testExportacionExcelDevolucionesPorVendedor(@TempDir Path tempDir) throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        LocalDate d1 = LocalDate.of(2026, 11, 1);
        LocalDate d2 = LocalDate.of(2026, 12, 3);
        List<DevolucionVendedorRow> rows = dao.fetchDevolucionesPorVendedor(d1, d2);

        File out = tempDir.resolve("test_devoluciones.xlsx").toFile();
        new DevolucionVendedorExporter().exportarAArchivo(rows, d1, d2, true, out);

        assertTrue(out.exists() && out.length() > 4000, "Excel generado debe existir y tener contenido");

        try (FileInputStream fis = new FileInputStream(out); XSSFWorkbook wb = new XSSFWorkbook(fis)) {
            assertEquals(2, wb.getNumberOfSheets(), "Debe tener 2 hojas (Detalle + Resumen)");
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sh = wb.getSheetAt(s);
                for (Row r : sh) {
                    for (Cell c : r) {
                        if (c.getCellType() == CellType.FORMULA) {
                            CellValue cv = ev.evaluate(c);
                            assertNotNull(cv);
                            assertNotEquals(CellType.ERROR, cv.getCellType(),
                                    "Fórmula con error en " + sh.getSheetName() + "!" + c.getAddress());
                        }
                    }
                }
            }
        }
    }

    @Test
    void testProductosDevueltosCuadraConDevolucionesY2024() throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        LocalDate d1 = LocalDate.of(2026, 11, 1);
        LocalDate d2 = LocalDate.of(2026, 12, 3);

        List<DevolucionVendedorRow> devs = dao.fetchDevolucionesPorVendedor(d1, d2);
        List<ProductoDevueltoRow> prods = dao.fetchProductosDevueltos(d1, d2);

        assertFalse(prods.isEmpty(), "Debe retornar renglones de productos devueltos");
        double udsDevs = devs.stream().mapToDouble(DevolucionVendedorRow::getUnidades).sum();
        double udsProds = prods.stream().mapToDouble(ProductoDevueltoRow::getCantidad).sum();
        assertEquals(udsDevs, udsProds, 0.01, "Las unidades en Productos Devueltos deben cuadrar exacto con Devoluciones");

        for (ProductoDevueltoRow p : prods) {
            assertFalse(p.getCoArt().isEmpty(), "Cód. artículo requerido");
            assertFalse(p.getArtDes().isEmpty(), "Descripción artículo requerida");
            assertFalse(p.getDocumentoOrigenDisplay().isEmpty(), "N° Factura/NE requerido");
            assertFalse(p.getFechaFactura().isEmpty(), "Fecha de factura requerida");
            assertTrue(p.getCantidad() > 0, "Cantidad debe ser > 0");
        }

        // Verificar 2024 en DACTIVA (2K8) -> 99 unidades exactas
        List<ProductoDevueltoRow> prods2024 = dao.fetchProductosDevueltos(
                LocalDate.of(2024, 8, 1), LocalDate.of(2024, 12, 31));
        double uds2024 = prods2024.stream().mapToDouble(ProductoDevueltoRow::getCantidad).sum();
        assertEquals(99.0, uds2024, 0.01, "Productos devueltos 2024 en DACTIVA debe sumar 99 unidades");
    }

    @Test
    void testExportacionExcelProductosDevueltos(@TempDir Path tempDir) throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        LocalDate d1 = LocalDate.of(2026, 11, 1);
        LocalDate d2 = LocalDate.of(2026, 12, 3);
        List<ProductoDevueltoRow> prods = dao.fetchProductosDevueltos(d1, d2);

        File out = tempDir.resolve("test_prod_devueltos.xlsx").toFile();
        new DevolucionVendedorExporter().exportarProductosDevueltosAArchivo(prods, d1, d2, true, out);

        assertTrue(out.exists() && out.length() > 5000, "Excel de productos devueltos debe existir");
        try (FileInputStream fis = new FileInputStream(out); XSSFWorkbook wb = new XSSFWorkbook(fis)) {
            assertEquals(2, wb.getNumberOfSheets(), "Debe tener 2 hojas (Detalle + Resumen por Producto)");
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sh = wb.getSheetAt(s);
                for (Row r : sh) {
                    for (Cell c : r) {
                        if (c.getCellType() == CellType.FORMULA) {
                            CellValue cv = ev.evaluate(c);
                            assertNotNull(cv);
                            assertNotEquals(CellType.ERROR, cv.getCellType(),
                                    "Fórmula con error en " + sh.getSheetName() + "!" + c.getAddress());
                        }
                    }
                }
            }
        }
    }

    @Test
    void testDeteccionRefacturacionesBR() throws Exception {
        DevolucionDAO dao = new DevolucionDAO();
        LocalDate d1 = LocalDate.of(2026, 11, 1);
        LocalDate d2 = LocalDate.of(2026, 12, 3);

        List<DevolucionVendedorRow> devs = dao.fetchDevolucionesPorVendedor(d1, d2);
        List<ProductoDevueltoRow> prods = dao.fetchProductosDevueltos(d1, d2);

        java.util.Map<String, DevolucionVendedorRow> byDoc = new java.util.HashMap<>();
        for (DevolucionVendedorRow r : devs) byDoc.put(r.getNumero(), r);

        // Los 3 casos de refacturación administrativa (pedido con letra B/R) deben detectarse como refacturacion=true
        for (String refDoc : List.of("0000001208", "0000001207", "0000001165")) {
            DevolucionVendedorRow row = byDoc.get(refDoc);
            assertNotNull(row, "Debe existir devolución " + refDoc);
            assertTrue(row.isRefacturacion(), "Devolución " + refDoc + " debe marcarse como refacturación B/R");
            assertFalse(row.getPedidoReemplazo().isEmpty(), "Debe registrar pedido/factura de reemplazo para " + refDoc);

            List<ProductoDevueltoRow> pRows = prods.stream()
                    .filter(p -> refDoc.equals(p.getNumDevolucion()))
                    .toList();
            assertFalse(pRows.isEmpty());
            assertTrue(pRows.stream().allMatch(ProductoDevueltoRow::isRefacturacion),
                    "Productos de " + refDoc + " también deben marcarse como refacturación B/R");
        }

        // Las devoluciones reales de clientes NO deben marcarse como refacturación
        for (String realDoc : List.of("0000001204", "0000001190", "0000001175")) {
            DevolucionVendedorRow row = byDoc.get(realDoc);
            if (row != null) {
                assertFalse(row.isRefacturacion(), "Devolución real " + realDoc + " NO debe marcarse como refacturación");
            }
        }
    }
}
