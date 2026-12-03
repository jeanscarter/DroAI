package com.droai.dao;

import com.droai.export.NotaEntregaRutaExporter;
import com.droai.model.ClienteNotasResumenRow;
import com.droai.model.ClienteNotasResumenRow.RutaPredefinida;
import com.droai.model.NotaEntregaRutaRow;
import com.droai.ui.print.NotaEntregaRutaPrintRenderer;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class NotaEntregaRutaTest {

    private NotaEntregaRutaRow nota(String doc, String descrip, String cli, String cliDes, String coZon, String zonDes,
                                    String coVen, String venDes, int reng, double unid, double netoBs, double tasa) {
        NotaEntregaRutaRow r = new NotaEntregaRutaRow();
        r.setDocNum(doc);
        r.setDescrip(descrip);
        r.setPedidoWeb(doc.replaceFirst("^0+", ""));
        r.setFecEmis(Timestamp.valueOf("2026-12-02 10:00:00"));
        r.setCoCli(cli);
        r.setCliDes(cliDes);
        r.setRif("J-" + cli);
        r.setCoZon(coZon);
        r.setZonDes(zonDes);
        r.setCoVen(coVen);
        r.setVenDes(venDes);
        r.setCondDes("CREDITO 15 DIAS");
        r.setStatus("0");
        r.setAnulado(false);
        r.setCantRenglones(reng);
        r.setTotalUnidades(unid);
        r.setTotalNeto(netoBs);
        r.setTasa(tasa);
        r.setOrigen("C-WEB");
        r.setUsuarioWeb("farmacia@test.com");
        return r;
    }

    @Test
    public void testFiltrarZonasNoContiguasFiYLaSierritaEnMaraMojan() {
        // Verificar que La Sierrita (000043) está en Mara + Moján y NO en Perijá
        RutaPredefinida maraMojan = NotaEntregaRutaDAO.getRutasPredefinidas().stream()
                .filter(r -> "MARA_MOJAN".equals(r.id())).findFirst().orElseThrow();
        assertTrue(maraMojan.codigosZona().contains("000015"));
        assertTrue(maraMojan.codigosZona().contains("000026"));
        assertTrue(maraMojan.codigosZona().contains("000043"));

        RutaPredefinida perija = NotaEntregaRutaDAO.getRutasPredefinidas().stream()
                .filter(r -> "PERIJA".equals(r.id())).findFirst().orElseThrow();
        assertFalse(perija.codigosZona().contains("000043"));

        List<NotaEntregaRutaRow> todas = List.of(
                nota("0000115995", "PEDIDO WEB 115995 fveritas1@gmail.com*FI*", "070300299", "FARMACIA VERITAS EL MOJAN", "000026", "MOJAN", "AR", "ALYELICK REVEROL", 5, 20, 10000, 100),
                nota("0000115996", "PEDIDO WEB 115996 fveritas1@gmail.com", "070300299", "FARMACIA VERITAS EL MOJAN", "000026", "MOJAN", "AR", "ALYELICK REVEROL", 3, 12, 5000, 100),
                nota("0000115997", "PEDIDO WEB 115997 sierrita@gmail.com*FI*", "111111111", "FARMACIA SIERRITA", "000043", "LA SIERRITA", "EC", "ELVIS", 2, 10, 4000, 100),
                nota("0000115998", "PEDIDO WEB 115998 cabimas@gmail.com*FI*", "222222222", "FARMACIA CABIMAS", "000020", "CABIMAS", "ES", "EDWARD SALAZAR", 4, 30, 12000, 100)
        );

        // Filtrar Mara + Moján + La Sierrita
        List<NotaEntregaRutaRow> filtradas = NotaEntregaRutaDAO.filtrarNotas(
                todas, maraMojan.codigosZona(), null, "TODOS", "");
        assertEquals(3, filtradas.size());

        // Filtrar solo *FI*
        List<NotaEntregaRutaRow> soloFi = NotaEntregaRutaDAO.filtrarNotas(
                todas, maraMojan.codigosZona(), null, "SOLO_FI", "");
        assertEquals(2, soloFi.size());

        // Filtrar solo No Indexadas
        List<NotaEntregaRutaRow> sinFi = NotaEntregaRutaDAO.filtrarNotas(
                todas, maraMojan.codigosZona(), null, "SIN_FI", "");
        assertEquals(1, sinFi.size());
        assertEquals("0000115996", sinFi.get(0).getDocNum());

        List<ClienteNotasResumenRow> clientes = NotaEntregaRutaDAO.agruparPorCliente(filtradas);
        assertEquals(2, clientes.size());
        ClienteNotasResumenRow veritas = clientes.get(1);
        assertEquals(2, veritas.getCantNotas());
        assertEquals(1, veritas.getCantNotasFi());
        assertEquals("1 *FI* / 1 Norm.", veritas.getResumenFiLabel());
        assertEquals("115995 (*FI*), 115996", veritas.getNumerosNotasResumen());
    }

    @Test
    public void testPersistenciaRutasPersonalizadas() throws Exception {
        Path tmp = Files.createTempFile("droai_rutas_test_", ".properties");
        try {
            List<RutaPredefinida> custom = List.of(
                    new RutaPredefinida("COL_CUSTOM", "COL Solo Cabimas-Ojeda", "Cabimas, Ciudad Ojeda",
                            new LinkedHashSet<>(List.of("000020", "000032"))),
                    new RutaPredefinida("TRUJ_BACH", "Bachaquero + Trujillo", "Bachaquero, Trujillo",
                            new LinkedHashSet<>(List.of("000038", "000005")))
            );
            NotaEntregaRutaDAO.guardarRutasEn(custom, tmp);
            List<RutaPredefinida> cargadas = NotaEntregaRutaDAO.cargarRutasDesde(tmp);

            assertEquals(2, cargadas.size());
            assertEquals("COL Solo Cabimas-Ojeda", cargadas.get(0).nombre());
            assertEquals(Set.of("000020", "000032"), cargadas.get(0).codigosZona());
            assertEquals("Bachaquero + Trujillo", cargadas.get(1).nombre());
            assertEquals(Set.of("000038", "000005"), cargadas.get(1).codigosZona());
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Test
    public void testExportExcelYRenderImpresionConFi() throws Exception {
        List<NotaEntregaRutaRow> notas = List.of(
                nota("0000115995", "PEDIDO WEB 115995 test*FI*", "070300299", "FARMACIA VERITAS EL MOJAN", "000026", "MOJAN", "AR", "ALYELICK REVEROL", 5, 20, 10000, 100),
                nota("0000115996", "PEDIDO WEB 115996 test", "070300299", "FARMACIA VERITAS EL MOJAN", "000026", "MOJAN", "AR", "ALYELICK REVEROL", 3, 12, 5000, 100)
        );
        List<ClienteNotasResumenRow> clientes = NotaEntregaRutaDAO.agruparPorCliente(notas);

        File tmp = File.createTempFile("test_notas_ruta_", ".xlsx");
        try {
            new NotaEntregaRutaExporter().exportarAArchivo(
                    clientes, notas, "Mara + Moján + Sierrita",
                    LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 2),
                    "Pendientes (Por Facturar)", false, tmp
            );

            assertTrue(tmp.exists() && tmp.length() > 0);
            try (FileInputStream fis = new FileInputStream(tmp);
                 Workbook wb = new XSSFWorkbook(fis)) {
                Sheet s1 = wb.getSheet("Resumen por Cliente");
                Sheet s2 = wb.getSheet("Detalle Notas de Entrega");
                assertNotNull(s1);
                assertNotNull(s2);

                Row rCli = s1.getRow(6);
                assertEquals("070300299", rCli.getCell(0).getStringCellValue());
                assertEquals(2.0, rCli.getCell(4).getNumericCellValue(), 0.001);
                assertEquals("1 *FI* / 1 Norm.", rCli.getCell(5).getStringCellValue());
                assertEquals(150.0, rCli.getCell(8).getNumericCellValue(), 0.001);
                assertEquals("115995 (*FI*), 115996", rCli.getCell(10).getStringCellValue());

                Row rDet1 = s2.getRow(6);
                assertEquals("0000115995", rDet1.getCell(0).getStringCellValue());
                assertEquals("*FI*", rDet1.getCell(1).getStringCellValue());
                Row rDet2 = s2.getRow(7);
                assertEquals("0000115996", rDet2.getCell(0).getStringCellValue());
                assertEquals("", rDet2.getCell(1).getStringCellValue());
            }
        } finally {
            tmp.delete();
        }

        NotaEntregaRutaPrintRenderer renderer = new NotaEntregaRutaPrintRenderer(
                clientes, "Mara + Moján + Sierrita",
                LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 2),
                "Pendientes", false
        );
        PageFormat pf = new PageFormat();
        Paper paper = new Paper();
        paper.setSize(612, 792);
        paper.setImageableArea(28, 28, 556, 734);
        pf.setPaper(paper);

        assertEquals(1, renderer.getTotalPages(pf));
        BufferedImage img = new BufferedImage(612, 792, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        assertEquals(Printable.PAGE_EXISTS, renderer.print(g2, pf, 0));
        assertEquals(Printable.NO_SUCH_PAGE, renderer.print(g2, pf, 1));
        g2.dispose();
    }

    @Test
    public void testExcluirEmpleadosDeMaracaiboYFiltrarSoloEmpleados() {
        NotaEntregaRutaRow farmaciaMcbo = nota("0000116001", "PEDIDO WEB 116001 farma@test.com*FI*",
                "308460281", "FARMACIA MARACAIBO C.A.", "000001", "MCBO", "EC", "ELVIS", 4, 20, 8000, 100);
        farmaciaMcbo.setCoSeg("000002");
        farmaciaMcbo.setSegDes("SIN GRUPO");

        NotaEntregaRutaRow empleadoMcbo = nota("0000116112", "PEDIDO WEB 116112 vendedoroficina@droactiva.com",
                "12135946", "KARINA DEL CARMEN GARCIA SUAREZ", "000001", "MCBO", "99", "OFICINA", 1, 2, 1000, 100);
        empleadoMcbo.setCoSeg("EM");
        empleadoMcbo.setSegDes("EMPLEADOS");
        empleadoMcbo.setRutaCampo5("EMPLEADOS");

        assertFalse(farmaciaMcbo.isEmpleado());
        assertTrue(empleadoMcbo.isEmpleado());

        List<NotaEntregaRutaRow> todas = List.of(farmaciaMcbo, empleadoMcbo);

        // 1. Por defecto ("EXCLUIR"), al filtrar MCBO (000001) NO debe aparecer el empleado
        List<NotaEntregaRutaRow> mcboSinEmp = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of("000001"), null, "TODOS", "EXCLUIR", "");
        assertEquals(1, mcboSinEmp.size());
        assertEquals("0000116001", mcboSinEmp.get(0).getDocNum());

        // 2. Al filtrar "SOLO_EMPLEADOS", solo aparece el empleado
        List<NotaEntregaRutaRow> soloEmp = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of(), null, "TODOS", "SOLO_EMPLEADOS", "");
        assertEquals(1, soloEmp.size());
        assertEquals("0000116112", soloEmp.get(0).getDocNum());

        // 3. Al filtrar "INCLUIR", aparecen ambos
        List<NotaEntregaRutaRow> ambos = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of("000001"), null, "TODOS", "INCLUIR", "");
        assertEquals(2, ambos.size());
    }

    @Test
    public void testFiltrosEspecialesContadoYDrogueriaTodasLasZonas() {
        NotaEntregaRutaRow elPlacer = nota("0000116098", "PEDIDO WEB 116098 placer*FI*",
                "506218844", "EXPENDIO DE MEDICINA EL PLACER", "000016", "LARA", "EC", "EULER", 5, 10, 5000, 100);
        elPlacer.setCoCond("C15");
        elPlacer.setCondDes("CREDITO 15 DIAS");
        elPlacer.setRutaCampo5("CARORA(DROGUERIA)");

        NotaEntregaRutaRow contadoCabimas = nota("0000116100", "PEDIDO WEB 116100 cont*FI*",
                "501111111", "FARMACIA CONTADO CABIMAS", "000020", "CABIMAS", "ES", "EDWARD", 2, 6, 3000, 100);
        contadoCabimas.setCoCond("C00");
        contadoCabimas.setCondDes("CONTADO");
        contadoCabimas.setRutaCampo5("CABIMAS (CONTADO)");

        NotaEntregaRutaRow normalMcbo = nota("0000116101", "PEDIDO WEB 116101 norm*FI*",
                "502222222", "FARMACIA NORMAL MCBO", "000001", "MCBO", "EC", "EULER", 3, 8, 4000, 100);
        normalMcbo.setCoCond("C15");
        normalMcbo.setCondDes("CREDITO 15 DIAS");
        normalMcbo.setRutaCampo5("NORTE");

        assertTrue(elPlacer.isRetiroDrogueria());
        assertFalse(elPlacer.isContado());
        assertTrue(contadoCabimas.isContado());
        assertFalse(normalMcbo.isContado());
        assertFalse(normalMcbo.isRetiroDrogueria());

        List<NotaEntregaRutaRow> todas = List.of(elPlacer, contadoCabimas, normalMcbo);

        // Aunque zonasSeleccionadas sea solo MCBO, SOLO_DROGUERIA debe traer El Placer (de LARA)
        List<NotaEntregaRutaRow> soloDrog = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of("000001"), null, "TODOS", "EXCLUIR", "SOLO_DROGUERIA", "");
        assertEquals(1, soloDrog.size());
        assertEquals("0000116098", soloDrog.get(0).getDocNum());

        // SOLO_CONTADO debe traer la de Cabimas sin importar zona
        List<NotaEntregaRutaRow> soloCont = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of("000001"), null, "TODOS", "EXCLUIR", "SOLO_CONTADO", "");
        assertEquals(1, soloCont.size());
        assertEquals("0000116100", soloCont.get(0).getDocNum());

        // CONTADO_O_DROGUERIA trae ambas y excluye la normal de MCBO
        List<NotaEntregaRutaRow> ambosEsp = NotaEntregaRutaDAO.filtrarNotas(
                todas, Set.of("000001"), null, "TODOS", "EXCLUIR", "CONTADO_O_DROGUERIA", "");
        assertEquals(2, ambosEsp.size());
    }
}
