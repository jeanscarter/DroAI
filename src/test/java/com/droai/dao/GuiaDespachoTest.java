package com.droai.dao;

import com.droai.export.GuiaDespachoExporter;
import com.droai.model.FlotaDespachoStore;
import com.droai.model.FlotaDespachoStore.Chofer;
import com.droai.model.FlotaDespachoStore.FlotaData;
import com.droai.model.FlotaDespachoStore.Vehiculo;
import com.droai.model.GuiaDespachoFacturaRow;
import com.droai.ui.print.GuiaDespachoPrintRenderer;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas integrales del módulo Guía de Despacho:
 * 1. Verificación contra BD real (DROA_A) de las facturas del 02/12/2026 frente a la guía impresa de referencia.
 * 2. Persistencia CRUD de flota (choferes y camionetas/placas).
 * 3. Exportación Excel editable (.xlsx) de 2 hojas con 0 errores de fórmula.
 * 4. Paginación del renderizador de impresión.
 */
class GuiaDespachoTest {

    @Test
    void testFetchFacturasRealesCoincidenConGuiaDeReferencia() throws Exception {
        GuiaDespachoDAO dao = new GuiaDespachoDAO();
        LocalDate fecha = LocalDate.of(2026, 12, 2);
        List<GuiaDespachoFacturaRow> todas = dao.fetchFacturasPorFecha(fecha, fecha);

        assertFalse(todas.isEmpty(), "Debe retornar facturas del 02/12/2026 en DROA_A");

        Map<String, GuiaDespachoFacturaRow> porDoc = new HashMap<>();
        for (GuiaDespachoFacturaRow r : todas) {
            porDoc.put(r.getDocNum(), r);
        }

        // Facturas exactas verificadas en la foto impresa de referencia (GUIA DE DESPACHO DE PLAZA 02/12/2026)
        GuiaDespachoFacturaRow f161 = porDoc.get("0000051161");
        assertNotNull(f161, "Debe existir factura 0000051161");
        assertEquals("310431558", f161.getCoCli());
        assertEquals(21.77, f161.getNeto(false), 0.02);
        assertEquals(21.77, f161.getSaldo(false), 0.02);

        GuiaDespachoFacturaRow f162 = porDoc.get("0000051162");
        assertNotNull(f162, "Debe existir factura 0000051162");
        assertEquals(259.18, f162.getNeto(false), 0.02);
        assertTrue(f162.isFactorIndexado(), "0000051162 contiene *FI*");

        GuiaDespachoFacturaRow f163 = porDoc.get("0000051163");
        assertNotNull(f163, "Debe existir factura 0000051163");
        assertEquals("501541795", f163.getCoCli());
        assertEquals(142.38, f163.getNeto(false), 0.02);
        assertEquals(0.00, f163.getSaldo(false), 0.02, "Factura pagada debe mostrar saldo 0,00");

        GuiaDespachoFacturaRow f177 = porDoc.get("0000051177");
        assertNotNull(f177, "Debe existir factura 0000051177");
        assertEquals(405.06, f177.getNeto(false), 0.02);

        GuiaDespachoFacturaRow f199 = porDoc.get("0000051199");
        assertNotNull(f199, "Debe existir factura 0000051199");
        assertEquals(542.75, f199.getNeto(false), 0.02);

        // Filtrado multi-zona (Plaza = Mcbo + San Francisco)
        Set<String> plazaZonas = Set.of("000001", "000008", "000035", "000036", "000037");
        List<GuiaDespachoFacturaRow> plaza = GuiaDespachoDAO.filtrarFacturas(todas, plazaZonas, true, "TODAS", "Todos", "");
        assertFalse(plaza.isEmpty());
        for (GuiaDespachoFacturaRow r : plaza) {
            assertTrue(plazaZonas.contains(r.getCoZon()));
            assertFalse(r.isEmpleado());
        }
    }

    @Test
    void testFlotaDespachoStoreRoundTrip(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("despacho_flota.properties");

        FlotaData original = new FlotaData(
                List.of(
                        new Chofer("CH1", "NESTOR PERDOMO", "V-9.797.040"),
                        new Chofer("CH2", "CARLOS SUPLENTE", "V-15.123.456")
                ),
                List.of(
                        new Vehiculo("VH1", "Camioneta 1", "A32AD7I"),
                        new Vehiculo("VH2", "Camioneta 2", "B99XY2Z"),
                        new Vehiculo("VH3", "Camioneta 3", "C11ZZ8K")
                )
        );

        FlotaDespachoStore.guardarEn(original, file);
        FlotaData loaded = FlotaDespachoStore.cargarDesde(file);

        assertEquals(2, loaded.choferes().size());
        assertEquals("NESTOR PERDOMO", loaded.choferes().get(0).nombre());
        assertEquals("V-9.797.040", loaded.choferes().get(0).cedula());
        assertEquals("CARLOS SUPLENTE", loaded.choferes().get(1).nombre());

        assertEquals(3, loaded.vehiculos().size());
        assertEquals("A32AD7I", loaded.vehiculos().get(0).placa());
        assertEquals("C11ZZ8K", loaded.vehiculos().get(2).placa());
    }

    @Test
    void testExcelExporterAndPrintPagination(@TempDir Path tempDir) throws Exception {
        List<GuiaDespachoFacturaRow> sample = List.of(
                crearFila("310431558", "FARMACIA DR. GALUE, COMPAÑIA ANONIMA", "0000051161", "00-053318", 21.77, 21.77, 12),
                crearFila("310431558", "FARMACIA DR. GALUE, COMPAÑIA ANONIMA", "0000051162", "00-053319", 259.18, 259.18, 45),
                crearFila("501541795", "MULTITIENDAS FARMAPLUS, C.A.", "0000051163", "00-053320", 142.38, 0.00, 30)
        );

        File out = tempDir.resolve("GuiaDespacho_Test.xlsx").toFile();
        GuiaDespachoExporter.exportar(
                out, sample, "PLAZA",
                LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 2),
                "NESTOR PERDOMO", "V-9.797.040", "Camioneta 1", "A32AD7I",
                false, "Manuel Vera"
        );

        assertTrue(out.exists() && out.length() > 0, "El archivo Excel debe haberse generado");

        try (FileInputStream fis = new FileInputStream(out);
             XSSFWorkbook wb = new XSSFWorkbook(fis)) {

            assertEquals(2, wb.getNumberOfSheets());
            assertEquals("Guia de Despacho", wb.getSheetAt(0).getSheetName());
            assertEquals("Resumen por Cliente", wb.getSheetAt(1).getSheetName());

            // Verificar 0 errores de fórmula y verificar que el Gran Total suma exactamente 423.33 / 280.95
            boolean foundGrandTotal = false;
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sh = wb.getSheetAt(s);
                for (Row row : sh) {
                    for (Cell cell : row) {
                        if (cell.getCellType() == CellType.ERROR) {
                            fail("Error de fórmula en " + sh.getSheetName() + " fila " + row.getRowNum());
                        }
                        if (cell.getCellType() == CellType.FORMULA) {
                            assertNotEquals(CellType.ERROR, cell.getCachedFormulaResultType(),
                                    "Fórmula evaluó a ERROR en " + sh.getSheetName() + " fila " + row.getRowNum());
                        }
                    }
                    Cell c0 = row.getCell(0);
                    if (s == 0 && c0 != null && c0.getCellType() == CellType.STRING
                            && c0.getStringCellValue().startsWith("TOTAL GENERAL")) {
                        foundGrandTotal = true;
                        assertEquals(423.33, row.getCell(6).getNumericCellValue(), 0.01);
                        assertEquals(280.95, row.getCell(7).getNumericCellValue(), 0.01);
                    }
                }
            }
            assertTrue(foundGrandTotal, "Debe existir fila TOTAL GENERAL en Hoja 1");
        }

        // Verificar paginación del renderizador de impresión
        GuiaDespachoPrintRenderer renderer = new GuiaDespachoPrintRenderer(
                sample, "PLAZA",
                LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 2),
                "NESTOR PERDOMO", "V-9.797.040", "Camioneta 1", "A32AD7I",
                false, "Manuel Vera"
        );
        PageFormat pf = new PageFormat();
        Paper paper = new Paper();
        paper.setSize(612, 792);
        paper.setImageableArea(24, 24, 564, 744);
        pf.setPaper(paper);
        pf.setOrientation(PageFormat.PORTRAIT);
        assertEquals(1, renderer.calcularTotalPaginas(pf));
    }

    private static GuiaDespachoFacturaRow crearFila(String coCli, String cliDes, String docNum,
                                                    String ctrl, double netoUsd, double saldoUsd, double uds) {
        GuiaDespachoFacturaRow r = new GuiaDespachoFacturaRow();
        r.setCoCli(coCli);
        r.setCliDes(cliDes);
        r.setCoZon("000001");
        r.setZonDes("MCBO");
        r.setDocNum(docNum);
        r.setFechaEmision("02/12/2026");
        r.setFechaEmisionIso("2026-12-02");
        r.setFechaVencimiento("23/12/2026");
        r.setDescrip("PEDIDO WEB TEST*FI*");
        r.setCoVen("OZ");
        r.setVenDes("OMAR ZEA");
        r.setNumControl(ctrl);
        r.setTasa(100.0);
        r.setTotalNetoBs(netoUsd * 100.0);
        r.setSaldoBs(saldoUsd * 100.0);
        r.setUnidades(uds);
        return r;
    }
}
