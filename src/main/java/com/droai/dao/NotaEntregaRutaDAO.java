package com.droai.dao;

import com.droai.config.DatabaseConfig;
import com.droai.model.ClienteNotasResumenRow;
import com.droai.model.ClienteNotasResumenRow.RutaPredefinida;
import com.droai.model.ClienteNotasResumenRow.ZonaItem;
import com.droai.model.NotaEntregaRutaRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/**
 * DAO para el reporte de Notas de Entrega por Cliente agrupadas por múltiples zonas y rutas.
 * Supera la limitación de rango contiguo (Desde/Hasta zona) de Profit Plus,
 * detecta pedidos con Factor Indexado (*FI*) y permite persistir rutas rápidas personalizadas.
 */
public class NotaEntregaRutaDAO {

    private static final Logger logger = LoggerFactory.getLogger(NotaEntregaRutaDAO.class);

    /**
     * Rutas operativas predefinidas de Droguería Activa (combinaciones de zonas no contiguas en saZona).
     * La Sierrita (000043) pertenece a Mara + El Moján.
     */
    public static List<RutaPredefinida> getRutasPredefinidas() {
        return List.of(
                new RutaPredefinida(
                        "PLAZA",
                        "🏙️ Plaza (Mcbo + San Fco)",
                        "Maracaibo + San Francisco (incl. Sur/Oeste/Norte)",
                        new LinkedHashSet<>(List.of("000001", "000008", "000035", "000036", "000037"))
                ),
                new RutaPredefinida(
                        "MARA_MOJAN",
                        "🌴 Mara + Moján + Sierrita",
                        "Mara + El Moján + La Sierrita",
                        new LinkedHashSet<>(List.of("000015", "000026", "000043"))
                ),
                new RutaPredefinida(
                        "COL",
                        "🌉 COL (Cabimas + Ojeda)",
                        "Cabimas + Ciudad Ojeda",
                        new LinkedHashSet<>(List.of("000020", "000024", "000032"))
                ),
                new RutaPredefinida(
                        "COSTA_ORIENTAL",
                        "🌊 Costa Oriental",
                        "Cabimas, Ojeda, Lagunillas, Santa Rita, Los Puertos, Bachaquero, Tía Juana, Mene Grande",
                        new LinkedHashSet<>(List.of("000020", "000024", "000032", "000004", "000029", "000038", "000013", "000047", "000053"))
                ),
                new RutaPredefinida(
                        "PERIJA",
                        "⛰️ Perijá",
                        "Machiques + Villa del Rosario",
                        new LinkedHashSet<>(List.of("000003", "000010"))
                ),
                new RutaPredefinida(
                        "FALCON",
                        "🏖️ Falcón",
                        "Coro, Punto Fijo, Cumarebo, Mene Mauroa, Dabajuro y demás zonas de Falcón",
                        new LinkedHashSet<>(List.of("000006", "000009", "000057", "000049", "000055", "000058",
                                "000056", "000060", "000051", "000059", "000061"))
                )
        );
    }

    /**
     * Archivo de configuración local del usuario para persistir sus Rutas Rápidas personalizadas.
     */
    public static Path getArchivoRutasUsuario() {
        return Path.of(System.getProperty("user.home"), ".droai", "rutas_notas.properties");
    }

    public static List<RutaPredefinida> cargarRutasGuardadas() {
        return cargarRutasDesde(getArchivoRutasUsuario());
    }

    public static List<RutaPredefinida> cargarRutasDesde(Path path) {
        if (path == null || !Files.exists(path)) {
            return new ArrayList<>(getRutasPredefinidas());
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);
            int count = Integer.parseInt(props.getProperty("ruta.count", "0").trim());
            if (count <= 0) {
                return new ArrayList<>(getRutasPredefinidas());
            }
            List<RutaPredefinida> rutas = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String id = props.getProperty("ruta." + i + ".id", "CUSTOM_" + i).trim();
                String nombre = props.getProperty("ruta." + i + ".nombre", "").trim();
                String desc = props.getProperty("ruta." + i + ".desc", "").trim();
                String zonasRaw = props.getProperty("ruta." + i + ".zonas", "").trim();
                if (nombre.isEmpty()) continue;
                Set<String> zonas = new LinkedHashSet<>();
                if (!zonasRaw.isEmpty()) {
                    for (String z : zonasRaw.split(",")) {
                        String zt = z.trim();
                        if (!zt.isEmpty()) zonas.add(zt);
                    }
                }
                rutas.add(new RutaPredefinida(id, nombre, desc.isEmpty() ? nombre : desc, zonas));
            }
            return rutas.isEmpty() ? new ArrayList<>(getRutasPredefinidas()) : rutas;
        } catch (Exception e) {
            logger.warn("No se pudieron cargar rutas personalizadas desde {}: {}", path, e.getMessage());
            return new ArrayList<>(getRutasPredefinidas());
        }
    }

    public static void guardarRutas(List<RutaPredefinida> rutas) throws IOException {
        guardarRutasEn(rutas, getArchivoRutasUsuario());
    }

    public static void guardarRutasEn(List<RutaPredefinida> rutas, Path path) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Properties props = new Properties();
        int count = rutas != null ? rutas.size() : 0;
        props.setProperty("ruta.count", String.valueOf(count));
        for (int i = 0; i < count; i++) {
            RutaPredefinida r = rutas.get(i);
            props.setProperty("ruta." + i + ".id", r.id() != null ? r.id() : "RUTA_" + i);
            props.setProperty("ruta." + i + ".nombre", r.nombre() != null ? r.nombre() : "");
            props.setProperty("ruta." + i + ".desc", r.descripcion() != null ? r.descripcion() : "");
            props.setProperty("ruta." + i + ".zonas", r.codigosZona() != null ? String.join(",", r.codigosZona()) : "");
        }
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            props.store(writer, "Rutas Rapidas personalizadas de Notas de Entrega (DroAI)");
        }
    }

    public static List<RutaPredefinida> restaurarRutasPorDefecto() throws IOException {
        List<RutaPredefinida> defaults = new ArrayList<>(getRutasPredefinidas());
        guardarRutas(defaults);
        return defaults;
    }

    /**
     * Obtiene el catálogo completo de zonas de saZona.
     */
    public List<ZonaItem> fetchZonas() throws SQLException {
        List<ZonaItem> zonas = new ArrayList<>();
        String sql = "SELECT RTRIM(co_zon) AS co_zon, RTRIM(ISNULL(zon_des, '')) AS zon_des FROM saZona ORDER BY co_zon";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                zonas.add(new ZonaItem(rs.getString("co_zon"), rs.getString("zon_des")));
            }
        }
        return zonas;
    }

    /**
     * Consulta las Notas de Entrega en el rango de fechas y estatus solicitado.
     */
    public List<NotaEntregaRutaRow> fetchNotasEntrega(LocalDate desde, LocalDate hasta,
                                                      String filtroStatus, boolean incluirAnuladas) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    RTRIM(n.doc_num) AS doc_num,
                    RTRIM(ISNULL(n.descrip, '')) AS descrip,
                    RTRIM(ISNULL(n.campo1, '')) AS pedido_web,
                    RTRIM(ISNULL(n.campo2, '')) AS origen,
                    RTRIM(ISNULL(n.campo3, '')) AS usuario_web,
                    n.fec_emis,
                    n.fec_venc,
                    RTRIM(n.co_cli) AS co_cli,
                    RTRIM(ISNULL(c.cli_des, '')) AS cli_des,
                    RTRIM(ISNULL(c.rif, '')) AS rif,
                    RTRIM(ISNULL(c.co_zon, '')) AS co_zon,
                    RTRIM(ISNULL(z.zon_des, 'SIN ZONA')) AS zon_des,
                    RTRIM(ISNULL(c.ciudad, '')) AS ciudad,
                    RTRIM(ISNULL(c.co_seg, '')) AS co_seg,
                    RTRIM(ISNULL(sg.seg_des, '')) AS seg_des,
                    RTRIM(ISNULL(n.campo5, '')) AS ruta_campo5,
                    LEFT(RTRIM(ISNULL(n.comentario, '')), 250) AS comentario_res,
                    RTRIM(ISNULL(n.co_ven, '')) AS co_ven,
                    RTRIM(ISNULL(v.ven_des, '')) AS ven_des,
                    RTRIM(ISNULL(n.co_cond, '')) AS co_cond,
                    RTRIM(ISNULL(cp.cond_des, ISNULL(n.co_cond, ''))) AS cond_des,
                    RTRIM(ISNULL(n.status, '')) AS status,
                    ISNULL(n.anulado, 0) AS anulado,
                    ISNULL(n.tasa, 0) AS tasa,
                    ISNULL(n.total_bruto, 0) AS total_bruto,
                    ISNULL(n.monto_imp, 0) AS monto_imp,
                    ISNULL(n.total_neto, 0) AS total_neto,
                    ISNULL(n.saldo, 0) AS saldo,
                    ISNULL(agg.cant_renglones, 0) AS cant_renglones,
                    ISNULL(agg.total_unidades, 0) AS total_unidades
                FROM saNotaEntregaVenta n
                LEFT JOIN saCliente c ON n.co_cli = c.co_cli
                LEFT JOIN saSegmento sg ON c.co_seg = sg.co_seg
                LEFT JOIN saZona z ON c.co_zon = z.co_zon
                LEFT JOIN saVendedor v ON n.co_ven = v.co_ven
                LEFT JOIN saCondicionPago cp ON n.co_cond = cp.co_cond
                LEFT JOIN (
                    SELECT doc_num,
                           COUNT(*) AS cant_renglones,
                           ISNULL(SUM(total_art), 0) AS total_unidades
                    FROM saNotaEntregaVentaReng
                    GROUP BY doc_num
                ) agg ON n.doc_num = agg.doc_num
                WHERE CONVERT(date, n.fec_emis) BETWEEN ? AND ?
                """);

        if (!incluirAnuladas) {
            sql.append(" AND ISNULL(n.anulado, 0) = 0");
        }

        if ("PENDIENTES".equalsIgnoreCase(filtroStatus)) {
            sql.append(" AND RTRIM(n.status) = '0'");
        } else if ("PENDIENTES_PARCIALES".equalsIgnoreCase(filtroStatus)) {
            sql.append(" AND RTRIM(n.status) IN ('0', '1')");
        } else if ("PROCESADAS".equalsIgnoreCase(filtroStatus)) {
            sql.append(" AND RTRIM(n.status) = '2'");
        }

        sql.append(" ORDER BY ISNULL(z.zon_des, ''), ISNULL(c.cli_des, ''), n.fec_emis ASC, n.doc_num ASC");

        List<NotaEntregaRutaRow> list = new ArrayList<>();
        logger.info("Consultando Notas de Entrega por Rutas del {} al {} (status={}, anuladas={})",
                desde, hasta, filtroStatus, incluirAnuladas);

        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {

            ps.setDate(1, java.sql.Date.valueOf(desde));
            ps.setDate(2, java.sql.Date.valueOf(hasta));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    NotaEntregaRutaRow r = new NotaEntregaRutaRow();
                    r.setDocNum(rs.getString("doc_num"));
                    r.setDescrip(rs.getString("descrip"));
                    r.setPedidoWeb(rs.getString("pedido_web"));
                    r.setOrigen(rs.getString("origen"));
                    r.setUsuarioWeb(rs.getString("usuario_web"));
                    r.setFecEmis(rs.getTimestamp("fec_emis"));
                    r.setFecVenc(rs.getTimestamp("fec_venc"));
                    r.setCoCli(rs.getString("co_cli"));
                    r.setCliDes(rs.getString("cli_des"));
                    r.setRif(rs.getString("rif"));
                    r.setCoZon(rs.getString("co_zon"));
                    r.setZonDes(rs.getString("zon_des"));
                    r.setCiudad(rs.getString("ciudad"));
                    r.setCoSeg(rs.getString("co_seg"));
                    r.setSegDes(rs.getString("seg_des"));
                    r.setRutaCampo5(rs.getString("ruta_campo5"));
                    r.setComentario(rs.getString("comentario_res"));
                    r.setCoVen(rs.getString("co_ven"));
                    r.setVenDes(rs.getString("ven_des"));
                    r.setCoCond(rs.getString("co_cond"));
                    r.setCondDes(rs.getString("cond_des"));
                    r.setStatus(rs.getString("status"));
                    r.setAnulado(rs.getBoolean("anulado"));
                    r.setTasa(rs.getDouble("tasa"));
                    r.setTotalBruto(rs.getDouble("total_bruto"));
                    r.setMontoImp(rs.getDouble("monto_imp"));
                    r.setTotalNeto(rs.getDouble("total_neto"));
                    r.setSaldo(rs.getDouble("saldo"));
                    r.setCantRenglones(rs.getInt("cant_renglones"));
                    r.setTotalUnidades(rs.getDouble("total_unidades"));
                    list.add(r);
                }
            }
        }
        return list;
    }

    public static List<NotaEntregaRutaRow> filtrarNotas(List<NotaEntregaRutaRow> todas,
                                                        Set<String> zonasSeleccionadas,
                                                        String coVenFiltro,
                                                        String query) {
        return filtrarNotas(todas, zonasSeleccionadas, coVenFiltro, "TODOS", query);
    }

    public static List<NotaEntregaRutaRow> filtrarNotas(List<NotaEntregaRutaRow> todas,
                                                        Set<String> zonasSeleccionadas,
                                                        String coVenFiltro,
                                                        String filtroFi,
                                                        String query) {
        return filtrarNotas(todas, zonasSeleccionadas, coVenFiltro, filtroFi, "EXCLUIR", query);
    }

    public static List<NotaEntregaRutaRow> filtrarNotas(List<NotaEntregaRutaRow> todas,
                                                        Set<String> zonasSeleccionadas,
                                                        String coVenFiltro,
                                                        String filtroFi,
                                                        String filtroEmpleados,
                                                        String query) {
        return filtrarNotas(todas, zonasSeleccionadas, coVenFiltro, filtroFi, filtroEmpleados, "NINGUNO", query);
    }

    /**
     * Filtra una lista de notas por:
     * - zonasSeleccionadas (se omite automáticamente cuando filtroEspecial es SOLO_CONTADO, SOLO_DROGUERIA, CONTADO_O_DROGUERIA o filtroEmpleados es SOLO_EMPLEADOS)
     * - coVenFiltro (vendedor opcional)
     * - filtroFi ("TODOS", "SOLO_FI", "SIN_FI")
     * - filtroEmpleados ("EXCLUIR", "SOLO_EMPLEADOS", "INCLUIR")
     * - filtroEspecial ("NINGUNO", "SOLO_CONTADO", "SOLO_DROGUERIA", "CONTADO_O_DROGUERIA")
     * - query (búsqueda libre)
     */
    public static List<NotaEntregaRutaRow> filtrarNotas(List<NotaEntregaRutaRow> todas,
                                                        Set<String> zonasSeleccionadas,
                                                        String coVenFiltro,
                                                        String filtroFi,
                                                        String filtroEmpleados,
                                                        String filtroEspecial,
                                                        String query) {
        if (todas == null || todas.isEmpty()) return List.of();
        String q = (query == null) ? "" : query.trim().toLowerCase(Locale.ROOT);
        boolean soloEmpleados = "SOLO_EMPLEADOS".equalsIgnoreCase(filtroEmpleados);
        boolean excluirEmpleados = "EXCLUIR".equalsIgnoreCase(filtroEmpleados) || filtroEmpleados == null || filtroEmpleados.isBlank();

        boolean soloContado = "SOLO_CONTADO".equalsIgnoreCase(filtroEspecial);
        boolean soloDrogueria = "SOLO_DROGUERIA".equalsIgnoreCase(filtroEspecial);
        boolean contadoODrogueria = "CONTADO_O_DROGUERIA".equalsIgnoreCase(filtroEspecial);
        boolean esModoEspecial = soloContado || soloDrogueria || contadoODrogueria;

        // En modos especiales (Contado / Droguería / Solo Empleados) se muestran de TODAS las zonas y vendedores
        boolean filterZonas = !soloEmpleados && !esModoEspecial
                && zonasSeleccionadas != null && !zonasSeleccionadas.isEmpty();
        boolean filterVen = coVenFiltro != null && !coVenFiltro.isBlank();

        List<NotaEntregaRutaRow> out = new ArrayList<>();
        for (NotaEntregaRutaRow r : todas) {
            if (excluirEmpleados && r.isEmpleado()) {
                continue;
            }
            if (soloEmpleados && !r.isEmpleado()) {
                continue;
            }
            if (soloContado && !r.isContado()) {
                continue;
            }
            if (soloDrogueria && !r.isRetiroDrogueria()) {
                continue;
            }
            if (contadoODrogueria && !r.isContado() && !r.isRetiroDrogueria()) {
                continue;
            }
            if (filterZonas && !zonasSeleccionadas.contains(r.getCoZon())) {
                continue;
            }
            if (filterVen && !r.getCoVen().equalsIgnoreCase(coVenFiltro.trim())) {
                continue;
            }
            if ("SOLO_FI".equalsIgnoreCase(filtroFi) && !r.isFactorIndexado()) {
                continue;
            }
            if ("SIN_FI".equalsIgnoreCase(filtroFi) && r.isFactorIndexado()) {
                continue;
            }
            if (!q.isEmpty()) {
                boolean match = r.getDocNum().toLowerCase(Locale.ROOT).contains(q)
                        || r.getPedidoWeb().toLowerCase(Locale.ROOT).contains(q)
                        || r.getCoCli().toLowerCase(Locale.ROOT).contains(q)
                        || r.getCliDes().toLowerCase(Locale.ROOT).contains(q)
                        || r.getRif().toLowerCase(Locale.ROOT).contains(q)
                        || r.getZonDes().toLowerCase(Locale.ROOT).contains(q)
                        || r.getVenDes().toLowerCase(Locale.ROOT).contains(q)
                        || r.getCoVen().toLowerCase(Locale.ROOT).contains(q)
                        || r.getUsuarioWeb().toLowerCase(Locale.ROOT).contains(q)
                        || r.getRutaCampo5().toLowerCase(Locale.ROOT).contains(q)
                        || r.getCondDes().toLowerCase(Locale.ROOT).contains(q)
                        || r.getDescrip().toLowerCase(Locale.ROOT).contains(q);
                if (!match) continue;
            }
            out.add(r);
        }
        return out;
    }

    /**
     * Agrupa las notas de entrega por Cliente, ordenando por Zona y Nombre de Cliente.
     */
    public static List<ClienteNotasResumenRow> agruparPorCliente(List<NotaEntregaRutaRow> notas) {
        if (notas == null || notas.isEmpty()) return List.of();

        Map<String, ClienteNotasResumenRow> map = new LinkedHashMap<>();
        for (NotaEntregaRutaRow n : notas) {
            String key = n.getCoCli() + "|" + n.getCoZon();
            ClienteNotasResumenRow resumen = map.computeIfAbsent(
                    key,
                    k -> new ClienteNotasResumenRow(n.getCoCli(), n.getCliDes(), n.getRif(), n.getCoZon(), n.getZonDes())
            );
            resumen.addNota(n);
        }

        List<ClienteNotasResumenRow> result = new ArrayList<>(map.values());
        result.sort(Comparator
                .comparing(ClienteNotasResumenRow::getZonDes, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ClienteNotasResumenRow::getCliDes, String.CASE_INSENSITIVE_ORDER));
        return result;
    }
}
