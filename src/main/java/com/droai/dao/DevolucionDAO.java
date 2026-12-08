package com.droai.dao;

import com.droai.config.DatabaseConfig;
import com.droai.model.DevolucionVendedorRow;
import com.droai.model.ProductoDevueltoRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/**
 * DAO para consultar las Devoluciones de Clientes agrupadas por Vendedor,
 * replicando el reporte oficial "Devoluciones de Clientes por Vendedor" de Profit Plus
 * y enriqueciéndolo con Número de Factura origen, Fecha de Factura y Unidades devueltas.
 *
 * <p>Soporta automáticamente las 3 épocas históricas de Droguería Activa:
 * <ul>
 *   <li>{@code < 06/10/2025} → {@code DACTIVA} (Profit Plus 2K8: {@code dev_cli} / {@code reng_dvc})</li>
 *   <li>{@code 06/10/2025 .. 26/07/2026} → {@code DROA2_A} (Profit Plus 2K12 Histórico)</li>
 *   <li>{@code >= 27/07/2026} → {@code DROA_A} (Profit Plus 2K12 Producción Actual)</li>
 * </ul>
 */
public class DevolucionDAO {

    private static final Logger logger = LoggerFactory.getLogger(DevolucionDAO.class);

    /**
     * Consulta para Profit Plus 2K12 (DROA_A y DROA2_A).
     * Incluye cruce cross-DB a DROA2_A para resolver la fecha de facturas emitidas antes del 27/07/2026
     * cuya devolución se registró en DROA_A.
     */
    private static final String SQL_DEVOLUCIONES_2K12 = """
            SELECT
                ISNULL(RTRIM(d.co_ven), '') AS coVen,
                ISNULL(RTRIM(v.ven_des), ISNULL(RTRIM(d.co_ven), '')) AS venDes,
                ISNULL(RTRIM(d.doc_num), '') AS numero,
                CONVERT(varchar(10), d.fec_emis, 103) AS fechaEmision,
                CONVERT(varchar(10), d.fec_emis, 23) AS fechaEmisionIso,
                ISNULL(RTRIM(d.co_cli), '') AS coCli,
                ISNULL(RTRIM(c.cli_des), ISNULL(RTRIM(d.co_cli), '')) AS cliDes,
                ISNULL(RTRIM(d.n_control), '') AS numControl,
                ISNULL(CONVERT(varchar(10), d.fec_venc, 103), '') AS fechaVencimiento,
                ISNULL(orig.tipoDocOrigen, '') AS tipoDocOrigen,
                ISNULL(orig.numFactura, '') AS numFactura,
                ISNULL(orig.fechaFactura, '') AS fechaFactura,
                ISNULL(orig.unidades, 0) AS unidades,
                ISNULL(orig.renglones, 0) AS renglones,
                ISNULL(d.tasa, 1.0) AS tasa,
                ISNULL(d.total_bruto, 0) - ISNULL(d.monto_desc_glob, 0) AS montoBaseBs,
                ISNULL(d.monto_imp, 0) AS montoIvaBs,
                ISNULL(d.total_neto, 0) AS montoNetoBs
            FROM saDevolucionCliente d
            LEFT JOIN saVendedor v ON d.co_ven = v.co_ven
            LEFT JOIN saCliente c ON d.co_cli = c.co_cli
            OUTER APPLY (
                SELECT
                    MIN(RTRIM(ISNULL(r.tipo_doc, ''))) AS tipoDocOrigen,
                    MIN(RTRIM(ISNULL(r.num_doc, ''))) AS numFactura,
                    CONVERT(varchar(10),
                        COALESCE(MIN(f1.fec_emis), MIN(f2.fec_emis), MIN(ne1.fec_emis), MIN(ne2.fec_emis)),
                        103) AS fechaFactura,
                    SUM(ISNULL(r.total_art, 0)) AS unidades,
                    COUNT(*) AS renglones
                FROM saDevolucionClienteReng r
                LEFT JOIN saFacturaVenta f1 ON r.tipo_doc = 'FACT' AND r.num_doc = f1.doc_num
                LEFT JOIN DROA2_A.dbo.saFacturaVenta f2 ON r.tipo_doc = 'FACT' AND r.num_doc = f2.doc_num
                LEFT JOIN saNotaEntregaVenta ne1 ON r.tipo_doc = 'NENT' AND r.num_doc = ne1.doc_num
                LEFT JOIN DROA2_A.dbo.saNotaEntregaVenta ne2 ON r.tipo_doc = 'NENT' AND r.num_doc = ne2.doc_num
                WHERE r.doc_num = d.doc_num
            ) orig
            WHERE ISNULL(d.anulado, 0) = 0
              AND CONVERT(date, d.fec_emis) BETWEEN ? AND ?
            ORDER BY d.co_ven ASC, d.doc_num ASC
            """;

    /**
     * Consulta equivalente para Profit Plus 2K8 (DACTIVA: 16/08/2024 – 03/10/2025).
     */
    private static final String SQL_DEVOLUCIONES_2K8 = """
            SELECT
                ISNULL(RTRIM(d.co_ven), '') AS coVen,
                ISNULL(RTRIM(v.ven_des), ISNULL(RTRIM(d.co_ven), '')) AS venDes,
                CAST(d.fact_num AS VARCHAR(20)) AS numero,
                CONVERT(varchar(10), d.fec_emis, 103) AS fechaEmision,
                CONVERT(varchar(10), d.fec_emis, 23) AS fechaEmisionIso,
                ISNULL(RTRIM(d.co_cli), '') AS coCli,
                ISNULL(RTRIM(c.cli_des), ISNULL(RTRIM(d.nombre), '')) AS cliDes,
                ISNULL(RTRIM(d.numcon), '') AS numControl,
                ISNULL(CONVERT(varchar(10), d.fec_venc, 103), '') AS fechaVencimiento,
                ISNULL(orig.tipoDocOrigen, '') AS tipoDocOrigen,
                ISNULL(orig.numFactura, '') AS numFactura,
                ISNULL(orig.fechaFactura, '') AS fechaFactura,
                ISNULL(orig.unidades, 0) AS unidades,
                ISNULL(orig.renglones, 0) AS renglones,
                CASE WHEN ISNULL(d.tasa, 0) > 1 THEN d.tasa ELSE 1.0 END AS tasa,
                ISNULL(d.tot_bruto, 0) - ISNULL(d.glob_desc, 0) AS montoBaseBs,
                ISNULL(d.iva, 0) AS montoIvaBs,
                ISNULL(d.tot_neto, 0) AS montoNetoBs
            FROM dev_cli d
            LEFT JOIN vendedor v ON d.co_ven = v.co_ven
            LEFT JOIN clientes c ON d.co_cli = c.co_cli
            OUTER APPLY (
                SELECT
                    MIN(RTRIM(ISNULL(r.tipo_doc, ''))) AS tipoDocOrigen,
                    CASE WHEN MIN(r.num_doc) > 0 THEN CAST(MIN(r.num_doc) AS VARCHAR(20)) ELSE '' END AS numFactura,
                    CONVERT(varchar(10), COALESCE(MIN(f.fec_emis), MIN(ne.fec_emis)), 103) AS fechaFactura,
                    SUM(ISNULL(r.total_art, 0)) AS unidades,
                    COUNT(*) AS renglones
                FROM reng_dvc r
                LEFT JOIN factura f ON r.tipo_doc = 'F' AND r.num_doc = f.fact_num
                LEFT JOIN not_ent ne ON r.tipo_doc = 'E' AND r.num_doc = ne.fact_num
                WHERE r.fact_num = d.fact_num
            ) orig
            WHERE ISNULL(d.anulada, 0) = 0
              AND CONVERT(date, d.fec_emis) BETWEEN ? AND ?
            ORDER BY d.co_ven ASC, d.fact_num ASC
            """;

    /**
     * Obtiene las devoluciones de clientes para el rango dado, consultando automáticamente
     * las bases de datos correspondientes (DACTIVA 2K8, DROA2_A y/o DROA_A) y ordenando
     * por Vendedor (código) y Número de Devolución ascendente, igual al reporte Profit.
     */
    public List<DevolucionVendedorRow> fetchDevolucionesPorVendedor(LocalDate from, LocalDate to) throws SQLException {
        if (from == null || to == null) {
            return new ArrayList<>();
        }
        List<DevolucionVendedorRow> combined = new ArrayList<>();

        if (from.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)) {
            LocalDate subTo = to.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)
                    ? to : MatrizVentasDAO.CUTOFF_2K8_TO_2K12.minusDays(1);
            combined.addAll(fetchForDb(from, subTo, MatrizVentasDAO.LEGACY_2K8_DB));
        }
        if (!to.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12) && from.isBefore(MatrizVentasDAO.CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)
                    ? MatrizVentasDAO.CUTOFF_2K8_TO_2K12 : from;
            LocalDate subTo = to.isBefore(MatrizVentasDAO.CUTOFF_DATE)
                    ? to : MatrizVentasDAO.CUTOFF_DATE.minusDays(1);
            combined.addAll(fetchForDb(subFrom, subTo, MatrizVentasDAO.HISTORICAL_DB));
        }
        if (!to.isBefore(MatrizVentasDAO.CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(MatrizVentasDAO.CUTOFF_DATE)
                    ? MatrizVentasDAO.CUTOFF_DATE : from;
            combined.addAll(fetchForDb(subFrom, to, null));
        }

        // Orden consistente por código de vendedor, luego fecha emisión y número ascendente
        combined.sort(Comparator
                .comparing(DevolucionVendedorRow::getCoVen, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(DevolucionVendedorRow::getFechaEmisionIso)
                .thenComparing(DevolucionVendedorRow::getNumero));

        return combined;
    }

    private List<DevolucionVendedorRow> fetchForDb(LocalDate from, LocalDate to, String targetDb) throws SQLException {
        boolean isLegacy2k8 = MatrizVentasDAO.LEGACY_2K8_DB.equalsIgnoreCase(targetDb);
        String sql = isLegacy2k8 ? SQL_DEVOLUCIONES_2K8 : SQL_DEVOLUCIONES_2K12;
        List<DevolucionVendedorRow> rows = new ArrayList<>();
        logger.info("Consultando Devoluciones por Vendedor en BD [{}] ({}) del {} al {}",
                targetDb != null ? targetDb : "DEFAULT", isLegacy2k8 ? "2K8" : "2K12", from, to);

        Connection conn = DatabaseConfig.getConnection(targetDb);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(from));
            ps.setDate(2, java.sql.Date.valueOf(to));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DevolucionVendedorRow row = new DevolucionVendedorRow();
                    row.setCoVen(rs.getString("coVen"));
                    row.setVenDes(rs.getString("venDes"));
                    row.setNumero(rs.getString("numero"));
                    row.setFechaEmision(rs.getString("fechaEmision"));
                    row.setFechaEmisionIso(rs.getString("fechaEmisionIso"));
                    row.setCoCli(rs.getString("coCli"));
                    row.setCliDes(rs.getString("cliDes"));
                    row.setNumControl(rs.getString("numControl"));
                    row.setFechaVencimiento(rs.getString("fechaVencimiento"));
                    row.setTipoDocOrigen(rs.getString("tipoDocOrigen"));
                    row.setNumFactura(rs.getString("numFactura"));
                    row.setFechaFactura(rs.getString("fechaFactura"));
                    row.setUnidades(rs.getDouble("unidades"));
                    row.setRenglones(rs.getInt("renglones"));
                    row.setTasa(rs.getDouble("tasa"));
                    row.setMontoBaseBs(rs.getDouble("montoBaseBs"));
                    row.setMontoIvaBs(rs.getDouble("montoIvaBs"));
                    row.setMontoNetoBs(rs.getDouble("montoNetoBs"));
                    rows.add(row);
                }
            }
            if (!isLegacy2k8 && !rows.isEmpty()) {
                Set<String> facts = new LinkedHashSet<>();
                for (DevolucionVendedorRow r : rows) {
                    if ("FACT".equalsIgnoreCase(r.getTipoDocOrigen()) && !r.getNumFactura().isEmpty()) {
                        facts.add(r.getNumFactura());
                    }
                }
                Map<String, String> refactMap = detectarRefacturaciones2K12(conn, facts);
                for (DevolucionVendedorRow r : rows) {
                    if ("FACT".equalsIgnoreCase(r.getTipoDocOrigen())) {
                        String rep = refactMap.get(r.getNumFactura());
                        if (rep != null) {
                            r.setRefacturacion(true);
                            r.setPedidoReemplazo(rep);
                        }
                    }
                }
            }
        } finally {
            restaurarCatalogo(conn, targetDb);
            conn.close();
        }
        return rows;
    }

    // ═══════════════════════════════════════════════════════════════
    //  PRODUCTOS DEVUELTOS (DETALLE POR RENGLÓN — MULTI-BD)
    // ═══════════════════════════════════════════════════════════════

    private static final String SQL_PROD_DEVUELTOS_2K12 = """
            SELECT
                ISNULL(RTRIM(d.co_ven), '') AS coVen,
                ISNULL(RTRIM(v.ven_des), ISNULL(RTRIM(d.co_ven), '')) AS venDes,
                ISNULL(RTRIM(d.doc_num), '') AS numDevolucion,
                CONVERT(varchar(10), d.fec_emis, 103) AS fechaDevolucion,
                CONVERT(varchar(10), d.fec_emis, 23) AS fechaDevolucionIso,
                ISNULL(RTRIM(d.n_control), '') AS numControl,
                ISNULL(RTRIM(d.co_cli), '') AS coCli,
                ISNULL(RTRIM(c.cli_des), ISNULL(RTRIM(d.co_cli), '')) AS cliDes,
                ISNULL(RTRIM(r.tipo_doc), '') AS tipoDocOrigen,
                ISNULL(RTRIM(r.num_doc), '') AS numFactura,
                ISNULL(CONVERT(varchar(10),
                    COALESCE(f1.fec_emis, f2.fec_emis, ne1.fec_emis, ne2.fec_emis), 103), '') AS fechaFactura,
                ISNULL(r.reng_num, 0) AS rengNum,
                ISNULL(RTRIM(r.co_art), '') AS coArt,
                ISNULL(RTRIM(a.art_des), ISNULL(RTRIM(r.des_art), '')) AS artDes,
                ISNULL(RTRIM(a.co_lin), '') AS coLin,
                ISNULL(RTRIM(l.lin_des), '') AS linea,
                ISNULL(RTRIM(p.co_prov), '') AS coProv,
                ISNULL(RTRIM(p.prov_des), '') AS proveedor,
                ISNULL(RTRIM(r.co_alma), '') AS almacen,
                ISNULL(r.total_art, 0) AS cantidad,
                ISNULL(r.prec_vta, 0) AS precioBs,
                ISNULL(RTRIM(r.porc_desc), '') AS porcDesc,
                ISNULL(r.reng_neto, 0) AS rengNetoBs,
                ISNULL(r.monto_imp, 0) AS montoIvaBs,
                ISNULL(d.tasa, 1.0) AS tasa,
                ISNULL(NULLIF(RTRIM(r.comentario), ''), ISNULL(RTRIM(d.descrip), '')) AS motivo
            FROM saDevolucionCliente d
            JOIN saDevolucionClienteReng r ON d.doc_num = r.doc_num
            LEFT JOIN saVendedor v ON d.co_ven = v.co_ven
            LEFT JOIN saCliente c ON d.co_cli = c.co_cli
            LEFT JOIN saArticulo a ON r.co_art = a.co_art
            LEFT JOIN saLineaArticulo l ON a.co_lin = l.co_lin
            LEFT JOIN (SELECT co_art, MIN(co_prov) AS co_prov FROM saArtProveedorReng GROUP BY co_art) ap ON a.co_art = ap.co_art
            LEFT JOIN saProveedor p ON ap.co_prov = p.co_prov
            LEFT JOIN saFacturaVenta f1 ON r.tipo_doc = 'FACT' AND r.num_doc = f1.doc_num
            LEFT JOIN DROA2_A.dbo.saFacturaVenta f2 ON r.tipo_doc = 'FACT' AND r.num_doc = f2.doc_num
            LEFT JOIN saNotaEntregaVenta ne1 ON r.tipo_doc = 'NENT' AND r.num_doc = ne1.doc_num
            LEFT JOIN DROA2_A.dbo.saNotaEntregaVenta ne2 ON r.tipo_doc = 'NENT' AND r.num_doc = ne2.doc_num
            WHERE ISNULL(d.anulado, 0) = 0
              AND CONVERT(date, d.fec_emis) BETWEEN ? AND ?
            ORDER BY d.co_ven ASC, d.doc_num ASC, r.reng_num ASC
            """;

    private static final String SQL_PROD_DEVUELTOS_2K8 = """
            SELECT
                ISNULL(RTRIM(d.co_ven), '') AS coVen,
                ISNULL(RTRIM(v.ven_des), ISNULL(RTRIM(d.co_ven), '')) AS venDes,
                CAST(d.fact_num AS VARCHAR(20)) AS numDevolucion,
                CONVERT(varchar(10), d.fec_emis, 103) AS fechaDevolucion,
                CONVERT(varchar(10), d.fec_emis, 23) AS fechaDevolucionIso,
                ISNULL(RTRIM(d.numcon), '') AS numControl,
                ISNULL(RTRIM(d.co_cli), '') AS coCli,
                ISNULL(RTRIM(c.cli_des), ISNULL(RTRIM(d.nombre), '')) AS cliDes,
                ISNULL(RTRIM(r.tipo_doc), '') AS tipoDocOrigen,
                CASE WHEN ISNULL(r.num_doc, 0) > 0 THEN CAST(r.num_doc AS VARCHAR(20)) ELSE '' END AS numFactura,
                ISNULL(CONVERT(varchar(10), COALESCE(f.fec_emis, ne.fec_emis), 103), '') AS fechaFactura,
                ISNULL(r.reng_num, 0) AS rengNum,
                ISNULL(RTRIM(r.co_art), '') AS coArt,
                ISNULL(RTRIM(a.art_des), RTRIM(CAST(ISNULL(r.des_art, '') AS VARCHAR(200)))) AS artDes,
                ISNULL(RTRIM(a.co_lin), '') AS coLin,
                ISNULL(RTRIM(l.lin_des), '') AS linea,
                ISNULL(RTRIM(p.co_prov), '') AS coProv,
                ISNULL(RTRIM(p.prov_des), '') AS proveedor,
                ISNULL(RTRIM(r.co_alma), '') AS almacen,
                ISNULL(r.total_art, 0) AS cantidad,
                ISNULL(r.prec_vta, 0) AS precioBs,
                ISNULL(RTRIM(r.porc_desc), '') AS porcDesc,
                ISNULL(r.reng_neto, 0) AS rengNetoBs,
                CASE r.tipo_imp
                     WHEN '1' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(d.tasag, 16.0) / 100.0, 2)
                     WHEN '2' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(d.tasag10, 8.0) / 100.0, 2)
                     WHEN '3' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(d.tasag20, 31.0) / 100.0, 2)
                     ELSE 0
                END AS montoIvaBs,
                CASE WHEN ISNULL(d.tasa, 0) > 1 THEN d.tasa ELSE 1.0 END AS tasa,
                ISNULL(NULLIF(RTRIM(CAST(ISNULL(r.comentario, '') AS VARCHAR(300))), ''), ISNULL(RTRIM(d.descrip), '')) AS motivo
            FROM dev_cli d
            JOIN reng_dvc r ON d.fact_num = r.fact_num
            LEFT JOIN vendedor v ON d.co_ven = v.co_ven
            LEFT JOIN clientes c ON d.co_cli = c.co_cli
            LEFT JOIN art a ON r.co_art = a.co_art
            LEFT JOIN lin_art l ON a.co_lin = l.co_lin
            LEFT JOIN prov p ON a.co_prov = p.co_prov
            LEFT JOIN factura f ON r.tipo_doc = 'F' AND r.num_doc = f.fact_num
            LEFT JOIN not_ent ne ON r.tipo_doc = 'E' AND r.num_doc = ne.fact_num
            WHERE ISNULL(d.anulada, 0) = 0
              AND CONVERT(date, d.fec_emis) BETWEEN ? AND ?
            ORDER BY d.co_ven ASC, d.fact_num ASC, r.reng_num ASC
            """;

    /**
     * Obtiene todos los renglones de productos devueltos para el rango dado, consultando
     * automáticamente DACTIVA (2K8), DROA2_A (2K12 Histórico) y/o DROA_A (Producción Actual).
     */
    public List<ProductoDevueltoRow> fetchProductosDevueltos(LocalDate from, LocalDate to) throws SQLException {
        if (from == null || to == null) {
            return new ArrayList<>();
        }
        List<ProductoDevueltoRow> combined = new ArrayList<>();

        if (from.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)) {
            LocalDate subTo = to.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)
                    ? to : MatrizVentasDAO.CUTOFF_2K8_TO_2K12.minusDays(1);
            combined.addAll(fetchProductosForDb(from, subTo, MatrizVentasDAO.LEGACY_2K8_DB));
        }
        if (!to.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12) && from.isBefore(MatrizVentasDAO.CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(MatrizVentasDAO.CUTOFF_2K8_TO_2K12)
                    ? MatrizVentasDAO.CUTOFF_2K8_TO_2K12 : from;
            LocalDate subTo = to.isBefore(MatrizVentasDAO.CUTOFF_DATE)
                    ? to : MatrizVentasDAO.CUTOFF_DATE.minusDays(1);
            combined.addAll(fetchProductosForDb(subFrom, subTo, MatrizVentasDAO.HISTORICAL_DB));
        }
        if (!to.isBefore(MatrizVentasDAO.CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(MatrizVentasDAO.CUTOFF_DATE)
                    ? MatrizVentasDAO.CUTOFF_DATE : from;
            combined.addAll(fetchProductosForDb(subFrom, to, null));
        }

        combined.sort(Comparator
                .comparing(ProductoDevueltoRow::getCoVen, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ProductoDevueltoRow::getFechaDevolucionIso)
                .thenComparing(ProductoDevueltoRow::getNumDevolucion)
                .thenComparingInt(ProductoDevueltoRow::getRengNum));

        return combined;
    }

    private List<ProductoDevueltoRow> fetchProductosForDb(LocalDate from, LocalDate to, String targetDb) throws SQLException {
        boolean isLegacy2k8 = MatrizVentasDAO.LEGACY_2K8_DB.equalsIgnoreCase(targetDb);
        String sql = isLegacy2k8 ? SQL_PROD_DEVUELTOS_2K8 : SQL_PROD_DEVUELTOS_2K12;
        List<ProductoDevueltoRow> rows = new ArrayList<>();
        logger.info("Consultando Productos Devueltos en BD [{}] ({}) del {} al {}",
                targetDb != null ? targetDb : "DEFAULT", isLegacy2k8 ? "2K8" : "2K12", from, to);

        Connection conn = DatabaseConfig.getConnection(targetDb);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(from));
            ps.setDate(2, java.sql.Date.valueOf(to));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ProductoDevueltoRow row = new ProductoDevueltoRow();
                    row.setCoVen(rs.getString("coVen"));
                    row.setVenDes(rs.getString("venDes"));
                    row.setNumDevolucion(rs.getString("numDevolucion"));
                    row.setFechaDevolucion(rs.getString("fechaDevolucion"));
                    row.setFechaDevolucionIso(rs.getString("fechaDevolucionIso"));
                    row.setNumControl(rs.getString("numControl"));
                    row.setCoCli(rs.getString("coCli"));
                    row.setCliDes(rs.getString("cliDes"));
                    row.setTipoDocOrigen(rs.getString("tipoDocOrigen"));
                    row.setNumFactura(rs.getString("numFactura"));
                    row.setFechaFactura(rs.getString("fechaFactura"));
                    row.setRengNum(rs.getInt("rengNum"));
                    row.setCoArt(rs.getString("coArt"));
                    row.setArtDes(rs.getString("artDes"));
                    row.setCoLin(rs.getString("coLin"));
                    row.setLinea(rs.getString("linea"));
                    row.setCoProv(rs.getString("coProv"));
                    row.setProveedor(rs.getString("proveedor"));
                    row.setAlmacen(rs.getString("almacen"));
                    row.setCantidad(rs.getDouble("cantidad"));
                    row.setPrecioBs(rs.getDouble("precioBs"));
                    row.setPorcDesc(rs.getString("porcDesc"));
                    row.setRengNetoBs(rs.getDouble("rengNetoBs"));
                    row.setMontoIvaBs(rs.getDouble("montoIvaBs"));
                    row.setTasa(rs.getDouble("tasa"));
                    row.setMotivo(rs.getString("motivo"));
                    rows.add(row);
                }
            }
            if (!isLegacy2k8 && !rows.isEmpty()) {
                Set<String> facts = new LinkedHashSet<>();
                for (ProductoDevueltoRow r : rows) {
                    if ("FACT".equalsIgnoreCase(r.getTipoDocOrigen()) && !r.getNumFactura().isEmpty()) {
                        facts.add(r.getNumFactura());
                    }
                }
                Map<String, String> refactMap = detectarRefacturaciones2K12(conn, facts);
                for (ProductoDevueltoRow r : rows) {
                    if ("FACT".equalsIgnoreCase(r.getTipoDocOrigen())) {
                        String rep = refactMap.get(r.getNumFactura());
                        if (rep != null) {
                            r.setRefacturacion(true);
                            r.setPedidoReemplazo(rep);
                        }
                    }
                }
            }
        } finally {
            restaurarCatalogo(conn, targetDb);
            conn.close();
        }
        return rows;
    }

    /**
     * Detecta qué facturas devueltas corresponden a una REFACTURACIÓN administrativa
     * (devolución al 100% de la factura original + existencia de otro pedido activo con
     * el mismo número base y exactamente 1 letra de diferencia —ej. 115988 → 115988B,
     * 110176 → 110176B, 115753 → 115753R— ya facturado en una nueva factura vigente).
     *
     * @return mapa {@code numFactura -> "pedidoHermano -> nuevaFactura"}.
     */
    private Map<String, String> detectarRefacturaciones2K12(Connection conn, Set<String> facturasOrigen) {
        Map<String, String> refacturadas = new HashMap<>();
        if (facturasOrigen == null || facturasOrigen.isEmpty()) return refacturadas;

        try {
            List<String> factList = new ArrayList<>(facturasOrigen);
            // 1. Obtener para cada factura origen: unidades facturadas, unidades devueltas y pedidos/notas origen
            Map<String, Double> factUds = new HashMap<>();
            Map<String, Double> devUds = new HashMap<>();
            Map<String, List<String[]>> factNotasPeds = new HashMap<>(); // fact -> list of [nota, ped]
            Set<String> basesNumericas = new LinkedHashSet<>();

            int chunkSize = 150;
            for (int start = 0; start < factList.size(); start += chunkSize) {
                List<String> chunk = factList.subList(start, Math.min(factList.size(), start + chunkSize));
                String placeholders = String.join(",", Collections.nCopies(chunk.size(), "?"));

                String sqlFactStats = "SELECT RTRIM(fr.doc_num) AS fact_num, SUM(ISNULL(fr.total_art, 0)) AS uds "
                        + "FROM saFacturaVentaReng fr WHERE RTRIM(fr.doc_num) IN (" + placeholders + ") "
                        + "GROUP BY RTRIM(fr.doc_num)";
                try (PreparedStatement ps = conn.prepareStatement(sqlFactStats)) {
                    for (int i = 0; i < chunk.size(); i++) ps.setString(i + 1, chunk.get(i));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) factUds.put(rs.getString("fact_num"), rs.getDouble("uds"));
                    }
                }

                String sqlDevStats = "SELECT RTRIM(dr.num_doc) AS fact_num, SUM(ISNULL(dr.total_art, 0)) AS uds "
                        + "FROM saDevolucionClienteReng dr INNER JOIN saDevolucionCliente d ON dr.doc_num = d.doc_num "
                        + "WHERE ISNULL(d.anulado, 0) = 0 AND RTRIM(dr.tipo_doc) = 'FACT' "
                        + "AND RTRIM(dr.num_doc) IN (" + placeholders + ") GROUP BY RTRIM(dr.num_doc)";
                try (PreparedStatement ps = conn.prepareStatement(sqlDevStats)) {
                    for (int i = 0; i < chunk.size(); i++) ps.setString(i + 1, chunk.get(i));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) devUds.put(rs.getString("fact_num"), rs.getDouble("uds"));
                    }
                }

                String sqlNotas = "SELECT DISTINCT RTRIM(fr.doc_num) AS fact_num, RTRIM(n.doc_num) AS nota_num, "
                        + "RTRIM(ISNULL(n.campo1, '')) AS campo1, RTRIM(ISNULL(n.descrip, '')) AS descrip "
                        + "FROM saFacturaVentaReng fr "
                        + "INNER JOIN saNotaEntregaVenta n ON fr.tipo_doc = 'NENT' AND fr.num_doc = n.doc_num "
                        + "WHERE RTRIM(fr.doc_num) IN (" + placeholders + ")";
                try (PreparedStatement ps = conn.prepareStatement(sqlNotas)) {
                    for (int i = 0; i < chunk.size(); i++) ps.setString(i + 1, chunk.get(i));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String fNum = rs.getString("fact_num");
                            double fU = factUds.getOrDefault(fNum, 0.0);
                            double dU = devUds.getOrDefault(fNum, 0.0);
                            // Solo considerar facturas devueltas al 100% (evita falsos positivos con notas complementarias parciales)
                            if (fU <= 0.0001 || dU < fU - 0.001) continue;

                            String nota = rs.getString("nota_num");
                            String ped = extraerPedidoWebSimple(rs.getString("campo1"), rs.getString("descrip"), nota);
                            String digits = AnularFacturaDuplicadaDAO.normalizarPedido(ped).replaceAll("[^0-9]", "");
                            if (!digits.isEmpty()) {
                                factNotasPeds.computeIfAbsent(fNum, k -> new ArrayList<>()).add(new String[]{nota, ped, digits});
                                basesNumericas.add(digits);
                            }
                        }
                    }
                }
            }

            if (basesNumericas.isEmpty()) return refacturadas;

            // 2. Buscar notas hermanas activas que ya tengan una factura vigente diferente
            record NotaHermana(String nota, String ped, String nuevaFact) {}
            Map<String, List<NotaHermana>> candidatosPorBase = new HashMap<>();

            for (String base : basesNumericas) {
                String pat = "%" + base + "%";
                String sqlHerm = """
                        SELECT DISTINCT RTRIM(n.doc_num) AS nota_num,
                               RTRIM(ISNULL(n.campo1, '')) AS campo1,
                               RTRIM(ISNULL(n.descrip, '')) AS descrip,
                               RTRIM(f.doc_num) AS nueva_fact
                        FROM saNotaEntregaVenta n
                        INNER JOIN saFacturaVentaReng fr ON fr.tipo_doc = 'NENT' AND fr.num_doc = n.doc_num
                        INNER JOIN saFacturaVenta f ON fr.doc_num = f.doc_num
                        WHERE ISNULL(n.anulado, 0) = 0
                          AND ISNULL(f.anulado, 0) = 0
                          AND (n.campo1 LIKE ? OR n.doc_num LIKE ?)
                        """;
                try (PreparedStatement ps = conn.prepareStatement(sqlHerm)) {
                    ps.setString(1, pat);
                    ps.setString(2, pat);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String nDoc = rs.getString("nota_num");
                            String ped = extraerPedidoWebSimple(rs.getString("campo1"), rs.getString("descrip"), nDoc);
                            String nf = rs.getString("nueva_fact");
                            candidatosPorBase.computeIfAbsent(base, k -> new ArrayList<>())
                                    .add(new NotaHermana(nDoc, ped, nf));
                        }
                    }
                }
            }

            // 3. Cruzar cada factura devuelta 100% contra los candidatos de su misma base numérica
            for (Map.Entry<String, List<String[]>> entry : factNotasPeds.entrySet()) {
                String factOrig = entry.getKey();
                for (String[] np : entry.getValue()) {
                    String notaOrig = np[0];
                    String pedOrig = np[1];
                    String base = np[2];
                    List<NotaHermana> cands = candidatosPorBase.getOrDefault(base, List.of());
                    for (NotaHermana cand : cands) {
                        if (cand.nuevaFact().equalsIgnoreCase(factOrig) || cand.nota().equalsIgnoreCase(notaOrig)) {
                            continue;
                        }
                        if (AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia(pedOrig, cand.ped())
                                || AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia(notaOrig, cand.nota())) {
                            refacturadas.put(factOrig, cand.ped() + " → " + cand.nuevaFact());
                            break;
                        }
                    }
                    if (refacturadas.containsKey(factOrig)) break;
                }
            }
        } catch (Exception ex) {
            logger.warn("No se pudieron detectar refacturaciones (B/R): {}", ex.getMessage());
        }
        return refacturadas;
    }

    private static String extraerPedidoWebSimple(String campo1, String descrip, String docNum) {
        if (campo1 != null && !campo1.isBlank()) return campo1.trim();
        if (descrip != null && descrip.toUpperCase().contains("PEDIDO WEB ")) {
            String[] parts = descrip.trim().split("\\s+");
            for (int i = 0; i < parts.length - 1; i++) {
                if ("WEB".equalsIgnoreCase(parts[i])) return parts[i + 1].trim();
            }
        }
        return AnularFacturaDuplicadaDAO.normalizarPedido(docNum);
    }

    private void restaurarCatalogo(Connection conn, String targetDb) {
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
    }
}
