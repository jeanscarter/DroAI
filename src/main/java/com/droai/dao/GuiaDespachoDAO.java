package com.droai.dao;

import com.droai.config.DatabaseConfig;
import com.droai.model.GuiaDespachoFacturaRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/**
 * DAO para el módulo de Guía de Despacho.
 * Consulta las facturas emitidas (saFacturaVenta) en un rango de fechas, enrutando
 * automáticamente entre DROA_A (>= 27/07/2026) y DROA2_A (< 27/07/2026) cuando el
 * período abarca la BD anterior, y provee filtrado multi-zona y agrupación por cliente.
 */
public class GuiaDespachoDAO {

    private static final Logger logger = LoggerFactory.getLogger(GuiaDespachoDAO.class);

    private static final String SQL_FACTURAS_GUIA = """
            SELECT
                RTRIM(f.doc_num) AS doc_num,
                CONVERT(varchar, f.fec_emis, 103) AS fec_emis_fmt,
                CONVERT(varchar, f.fec_emis, 23) AS fec_emis_iso,
                CONVERT(varchar, f.fec_venc, 103) AS fec_venc_fmt,
                RTRIM(f.co_cli) AS co_cli,
                RTRIM(ISNULL(c.cli_des, '')) AS cli_des,
                RTRIM(ISNULL(c.rif, '')) AS rif,
                RTRIM(ISNULL(c.co_zon, '')) AS co_zon,
                RTRIM(ISNULL(z.zon_des, 'SIN ZONA')) AS zon_des,
                RTRIM(ISNULL(c.co_seg, '')) AS co_seg,
                RTRIM(ISNULL(f.co_ven, '')) AS co_ven,
                RTRIM(ISNULL(v.ven_des, '')) AS ven_des,
                RTRIM(ISNULL(f.n_control, '')) AS n_control,
                RTRIM(ISNULL(f.descrip, '')) AS descrip,
                ISNULL(f.tasa, 0) AS tasa,
                ISNULL(f.total_neto, 0) AS total_neto,
                ISNULL(dv.saldo, ISNULL(f.saldo, 0)) AS saldo,
                ISNULL(agg.unidades, 0) AS unidades
            FROM saFacturaVenta f
            LEFT JOIN saCliente c ON f.co_cli = c.co_cli
            LEFT JOIN saZona z ON c.co_zon = z.co_zon
            LEFT JOIN saVendedor v ON f.co_ven = v.co_ven
            LEFT JOIN saDocumentoVenta dv ON dv.co_tipo_doc = 'FACT' AND dv.nro_doc = f.doc_num
            OUTER APPLY (
                SELECT SUM(r.total_art) AS unidades
                FROM saFacturaVentaReng r
                WHERE r.doc_num = f.doc_num
            ) agg
            WHERE CONVERT(date, f.fec_emis) BETWEEN ? AND ?
              AND ISNULL(f.anulado, 0) = 0
            ORDER BY RTRIM(f.co_cli) ASC, RTRIM(f.doc_num) ASC
            """;

    /**
     * Consulta todas las facturas vigentes en el rango de fechas solicitado.
     * Enruta automáticamente a DROA2_A / DROA_A según la fecha de corte de MatrizVentasDAO.
     */
    public List<GuiaDespachoFacturaRow> fetchFacturasPorFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            return new ArrayList<>();
        }
        LocalDate cutoff = MatrizVentasDAO.CUTOFF_DATE;
        List<GuiaDespachoFacturaRow> combined = new ArrayList<>();

        if (!hasta.isBefore(cutoff) && !desde.isBefore(cutoff)) {
            combined.addAll(fetchFacturasEnDb(desde, hasta, null));
        } else if (hasta.isBefore(cutoff)) {
            combined.addAll(fetchFacturasEnDb(desde, hasta, MatrizVentasDAO.HISTORICAL_DB));
        } else {
            // Rango mixto: DROA2_A hasta cutoff-1, y DROA_A desde cutoff
            combined.addAll(fetchFacturasEnDb(desde, cutoff.minusDays(1), MatrizVentasDAO.HISTORICAL_DB));
            combined.addAll(fetchFacturasEnDb(cutoff, hasta, null));
            combined.sort(Comparator.comparing(GuiaDespachoFacturaRow::getCoCli)
                    .thenComparing(GuiaDespachoFacturaRow::getDocNum));
        }
        return combined;
    }

    public List<GuiaDespachoFacturaRow> fetchFacturasEnDb(LocalDate desde, LocalDate hasta, String targetDb) throws SQLException {
        List<GuiaDespachoFacturaRow> rows = new ArrayList<>();
        logger.info("Consultando Facturas para Guía de Despacho en BD [{}] del {} al {}",
                targetDb != null ? targetDb : "DEFAULT", desde, hasta);

        Connection conn = DatabaseConfig.getConnection(targetDb);
        try (PreparedStatement ps = conn.prepareStatement(SQL_FACTURAS_GUIA)) {
            ps.setDate(1, java.sql.Date.valueOf(desde));
            ps.setDate(2, java.sql.Date.valueOf(hasta));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    GuiaDespachoFacturaRow r = new GuiaDespachoFacturaRow();
                    r.setDocNum(rs.getString("doc_num"));
                    r.setFechaEmision(rs.getString("fec_emis_fmt"));
                    r.setFechaEmisionIso(rs.getString("fec_emis_iso"));
                    r.setFechaVencimiento(rs.getString("fec_venc_fmt"));
                    r.setCoCli(rs.getString("co_cli"));
                    r.setCliDes(rs.getString("cli_des"));
                    r.setRif(rs.getString("rif"));
                    r.setCoZon(rs.getString("co_zon"));
                    r.setZonDes(rs.getString("zon_des"));
                    r.setCoSeg(rs.getString("co_seg"));
                    r.setCoVen(rs.getString("co_ven"));
                    r.setVenDes(rs.getString("ven_des"));
                    r.setNumControl(rs.getString("n_control"));
                    r.setDescrip(rs.getString("descrip"));
                    r.setTasa(rs.getDouble("tasa"));
                    r.setTotalNetoBs(rs.getDouble("total_neto"));
                    r.setSaldoBs(rs.getDouble("saldo"));
                    r.setUnidades(rs.getDouble("unidades"));
                    r.setSeleccionada(true);
                    rows.add(r);
                }
            }
        } finally {
            if (targetDb != null && !targetDb.isBlank()) {
                String defaultDb = DatabaseConfig.getDefaultDatabase();
                if (defaultDb != null && !defaultDb.isBlank() && !defaultDb.equalsIgnoreCase(targetDb)) {
                    try {
                        conn.setCatalog(defaultDb);
                    } catch (SQLException e) {
                        logger.warn("No se pudo restaurar el catálogo a {}: {}", defaultDb, e.getMessage());
                    }
                }
            }
            conn.close();
        }
        return rows;
    }

    /**
     * Filtra facturas en memoria por conjunto de zonas, exclusión de empleados,
     * Factor Indexado (*FI*), vendedor y texto libre.
     */
    public static List<GuiaDespachoFacturaRow> filtrarFacturas(List<GuiaDespachoFacturaRow> todas,
                                                               Set<String> zonasSeleccionadas,
                                                               boolean excluirEmpleados,
                                                               String filtroFi,
                                                               String filtroVendedor,
                                                               String busqueda) {
        if (todas == null || todas.isEmpty()) return new ArrayList<>();
        String q = busqueda != null ? busqueda.trim().toLowerCase() : "";
        boolean filtrarZonas = zonasSeleccionadas != null && !zonasSeleccionadas.isEmpty();
        boolean filtrarVen = filtroVendedor != null && !filtroVendedor.isBlank() && !"Todos".equalsIgnoreCase(filtroVendedor);

        List<GuiaDespachoFacturaRow> res = new ArrayList<>();
        for (GuiaDespachoFacturaRow r : todas) {
            if (filtrarZonas && !zonasSeleccionadas.contains(r.getCoZon())) {
                continue;
            }
            if (excluirEmpleados && r.isEmpleado()) {
                continue;
            }
            if ("SOLO_FI".equalsIgnoreCase(filtroFi) && !r.isFactorIndexado()) {
                continue;
            } else if ("SIN_FI".equalsIgnoreCase(filtroFi) && r.isFactorIndexado()) {
                continue;
            }
            if (filtrarVen) {
                String venTag = r.getCoVen() + " - " + r.getVenDes();
                if (!venTag.equalsIgnoreCase(filtroVendedor) && !r.getCoVen().equalsIgnoreCase(filtroVendedor)) {
                    continue;
                }
            }
            if (!q.isEmpty()) {
                String haystack = (r.getCoCli() + " " + r.getCliDes() + " " + r.getDocNum() + " "
                        + r.getNumControl() + " " + r.getDescrip() + " " + r.getCoVen() + " "
                        + r.getVenDes() + " " + r.getZonDes()).toLowerCase();
                if (!haystack.contains(q)) {
                    continue;
                }
            }
            res.add(r);
        }

        res.sort(Comparator.comparing(GuiaDespachoFacturaRow::getCoCli)
                .thenComparing(GuiaDespachoFacturaRow::getDocNum));
        return res;
    }

    /**
     * Agrupa las facturas por código de cliente en el orden ascendente de código de cliente
     * y número de factura (idéntico al reporte de referencia).
     */
    public static Map<String, List<GuiaDespachoFacturaRow>> agruparPorCliente(List<GuiaDespachoFacturaRow> filas) {
        List<GuiaDespachoFacturaRow> ordenadas = new ArrayList<>(filas != null ? filas : List.of());
        ordenadas.sort(Comparator.comparing(GuiaDespachoFacturaRow::getCoCli)
                .thenComparing(GuiaDespachoFacturaRow::getDocNum));

        Map<String, List<GuiaDespachoFacturaRow>> grupos = new LinkedHashMap<>();
        for (GuiaDespachoFacturaRow r : ordenadas) {
            grupos.computeIfAbsent(r.getCoCli(), k -> new ArrayList<>()).add(r);
        }
        return grupos;
    }
}
