package com.droai.dao;

import com.droai.config.DatabaseConfig;
import com.droai.model.MatrizVentasRow;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class MatrizVentasDAO {

    private static final String SQL_MATRIZ_VENTAS = """
            SELECT
                f.doc_num AS numero,
                CONVERT(varchar, f.fec_emis, 23) AS fecha,
                ISNULL(RTRIM(c.co_cli), ISNULL(RTRIM(f.co_cli), '')) AS codCliente,
                c.rif AS ciRif,
                c.cli_des AS nombreRazonSocial,
                ISNULL(sg.seg_des, ISNULL(c.co_seg, '')) AS grupoCliente,
                ISNULL(RTRIM(cp.cond_des), ISNULL(RTRIM(f.co_cond), '')) AS condicionPago,
                v.co_ven AS coVen,
                v.ven_des AS nombreVendedor,
                f.tasa AS tasa,
                r.co_art AS codigoArt,
                a.art_des AS descripcion,
                r.total_art AS cantidad,
                r.prec_vta AS precio,
                r.porc_desc AS rawDiscounts,
                (r.prec_vta * r.total_art) AS totalRenglon,
                ISNULL(f.porc_desc_glob, 0) AS descPctGlobal,
                r.reng_neto AS renglonDg,
                r.monto_imp AS montoIva,
                r.porc_imp AS ivaPct,
                (r.reng_neto + r.monto_imp) AS totRenglonIva,
                ISNULL(ce.costo, 0) AS costoVenta,
                (ISNULL(ce.costo, 0) * r.total_art) AS totalCostoVenta,
                0 AS totCvDp,
                (r.reng_neto - (ISNULL(ce.costo, 0) * r.total_art)) AS montoUtilidad,
                0 AS utilPct,
                ISNULL(ce.costo, 0) AS costoActual,
                ISNULL(sa.stock, 0) AS stockActual,
                a.co_lin AS codLinea,
                l.lin_des AS linea,
                a.co_subl AS codSub,
                sl.subl_des AS subLinea,
                p.co_prov AS codProveedor,
                p.prov_des AS nombreProveedor,
                ISNULL(z.zon_des, c.co_zon) AS zona,
                ISNULL(c.ciudad, '') AS ciudad,
                ISNULL(a.campo1, '') AS codProv,
                r.co_alma AS almacen,
                f.campo1 AS pedidoWeb,
                f.campo2 AS origen,
                f.campo3 AS usuarioWeb,
                ISNULL(dev.cant_devuelta, 0) AS cantidadDevuelta,
                ISNULL(devf.total_dev_fact, 0) AS totalDevFact
            FROM saFacturaVenta f
            JOIN saFacturaVentaReng r ON f.doc_num = r.doc_num
            LEFT JOIN saCliente c ON f.co_cli = c.co_cli
            LEFT JOIN saSegmento sg ON c.co_seg = sg.co_seg
            LEFT JOIN saCondicionPago cp ON f.co_cond = cp.co_cond
            LEFT JOIN saZona z ON c.co_zon = z.co_zon
            LEFT JOIN saVendedor v ON f.co_ven = v.co_ven
            LEFT JOIN saArticulo a ON r.co_art = a.co_art
            LEFT JOIN (SELECT co_art, MIN(co_prov) AS co_prov FROM saArtProveedorReng GROUP BY co_art) ap ON a.co_art = ap.co_art
            LEFT JOIN saProveedor p ON ap.co_prov = p.co_prov
            LEFT JOIN saLineaArticulo l ON a.co_lin = l.co_lin
            LEFT JOIN saSubLinea sl ON a.co_lin = sl.co_lin AND a.co_subl = sl.co_subl
            LEFT JOIN (
                SELECT co_art, co_alma, SUM(stock) AS stock
                FROM saStockAlmacen
                GROUP BY co_art, co_alma
            ) sa ON a.co_art = sa.co_art AND r.co_alma = sa.co_alma
            LEFT JOIN (
                SELECT cod_articulo_rowguid, costo
                FROM (
                    SELECT cod_articulo_rowguid, costo,
                           ROW_NUMBER() OVER (
                               PARTITION BY cod_articulo_rowguid
                               ORDER BY CASE WHEN tipo_doc = 'PROV' THEN 1 ELSE 2 END, fecha_emision DESC
                           ) AS rn
                    FROM saCostoHistoricoEntrada
                    WHERE costo > 0
                ) ranked
                WHERE rn = 1
            ) ce ON a.rowguid = ce.cod_articulo_rowguid
            LEFT JOIN (
                SELECT dr.rowguid_doc, SUM(ISNULL(dr.total_art, 0)) AS cant_devuelta
                FROM saDevolucionClienteReng dr
                INNER JOIN saDevolucionCliente d ON dr.doc_num = d.doc_num
                WHERE ISNULL(d.anulado, 0) = 0 AND RTRIM(dr.tipo_doc) = 'FACT' AND dr.rowguid_doc IS NOT NULL
                GROUP BY dr.rowguid_doc
            ) dev ON r.rowguid = dev.rowguid_doc
            LEFT JOIN (
                SELECT RTRIM(dr.num_doc) AS fact_num, SUM(ISNULL(dr.total_art, 0)) AS total_dev_fact
                FROM saDevolucionClienteReng dr
                INNER JOIN saDevolucionCliente d ON dr.doc_num = d.doc_num
                WHERE ISNULL(d.anulado, 0) = 0 AND RTRIM(dr.tipo_doc) = 'FACT'
                GROUP BY RTRIM(dr.num_doc)
            ) devf ON RTRIM(f.doc_num) = devf.fact_num
            WHERE CONVERT(date, f.fec_emis) BETWEEN ? AND ? AND ISNULL(f.anulado, 0) = 0
            ORDER BY f.fec_emis DESC, f.doc_num DESC
            """;

    /**
     * Consulta equivalente para Profit Plus 2K8 (BD histórica DACTIVA: 16/08/2024 – 03/10/2025).
     * Devuelve exactamente las mismas columnas que {@link #SQL_MATRIZ_VENTAS} (2K12) para que
     * Reporte de Ventas, Unidades y Valores y Productos Facturados funcionen en el mismo formato.
     * Incluye corrección de tasa del 12/03/2025 (65.629939) para la única factura registrada en BS con tasa=1.
     */
    private static final String SQL_MATRIZ_VENTAS_2K8 = """
            SELECT
                CAST(f.fact_num AS VARCHAR(20)) AS numero,
                CONVERT(varchar, f.fec_emis, 23) AS fecha,
                ISNULL(RTRIM(c.co_cli), ISNULL(RTRIM(f.co_cli), '')) AS codCliente,
                ISNULL(RTRIM(c.rif), ISNULL(RTRIM(f.rif), '')) AS ciRif,
                ISNULL(RTRIM(c.cli_des), ISNULL(RTRIM(f.nombre), '')) AS nombreRazonSocial,
                ISNULL(RTRIM(sg.seg_des), ISNULL(RTRIM(c.co_seg), '')) AS grupoCliente,
                ISNULL(RTRIM(cp.cond_des), ISNULL(RTRIM(f.forma_pag), '')) AS condicionPago,
                ISNULL(RTRIM(v.co_ven), ISNULL(RTRIM(f.co_ven), '')) AS coVen,
                ISNULL(RTRIM(v.ven_des), ISNULL(RTRIM(f.co_ven), '')) AS nombreVendedor,
                CASE WHEN ISNULL(f.tasa, 0) > 5 THEN f.tasa ELSE 65.629939 END AS tasa,
                ISNULL(RTRIM(r.co_art), '') AS codigoArt,
                ISNULL(RTRIM(a.art_des), '') AS descripcion,
                ISNULL(r.total_art, 0) AS cantidad,
                ISNULL(r.prec_vta, 0) AS precio,
                ISNULL(r.porc_desc, '') AS rawDiscounts,
                (ISNULL(r.prec_vta, 0) * ISNULL(r.total_art, 0)) AS totalRenglon,
                CASE WHEN ISNUMERIC(LTRIM(RTRIM(ISNULL(f.porc_gdesc, '0')))) = 1
                     THEN CAST(LTRIM(RTRIM(f.porc_gdesc)) AS FLOAT) ELSE 0 END AS descPctGlobal,
                ISNULL(r.reng_neto, 0) AS renglonDg,
                CASE r.tipo_imp
                     WHEN '1' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag, 16.0) / 100.0, 2)
                     WHEN '2' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag10, 8.0) / 100.0, 2)
                     WHEN '3' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag20, 31.0) / 100.0, 2)
                     ELSE 0
                END AS montoIva,
                CASE r.tipo_imp
                     WHEN '1' THEN ISNULL(f.tasag, 16.0)
                     WHEN '2' THEN ISNULL(f.tasag10, 8.0)
                     WHEN '3' THEN ISNULL(f.tasag20, 31.0)
                     ELSE 0
                END AS ivaPct,
                ISNULL(r.reng_neto, 0) + CASE r.tipo_imp
                     WHEN '1' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag, 16.0) / 100.0, 2)
                     WHEN '2' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag10, 8.0) / 100.0, 2)
                     WHEN '3' THEN ROUND(ISNULL(r.reng_neto, 0) * ISNULL(f.tasag20, 31.0) / 100.0, 2)
                     ELSE 0
                END AS totRenglonIva,
                COALESCE(NULLIF(r.ult_cos_un, 0), NULLIF(r.cos_pro_un, 0), NULLIF(a.ult_cos_un, 0), ISNULL(a.cos_pro_un, 0)) AS costoVenta,
                (COALESCE(NULLIF(r.ult_cos_un, 0), NULLIF(r.cos_pro_un, 0), NULLIF(a.ult_cos_un, 0), ISNULL(a.cos_pro_un, 0)) * ISNULL(r.total_art, 0)) AS totalCostoVenta,
                0 AS totCvDp,
                (ISNULL(r.reng_neto, 0) - (COALESCE(NULLIF(r.ult_cos_un, 0), NULLIF(r.cos_pro_un, 0), NULLIF(a.ult_cos_un, 0), ISNULL(a.cos_pro_un, 0)) * ISNULL(r.total_art, 0))) AS montoUtilidad,
                0 AS utilPct,
                COALESCE(NULLIF(a.ult_cos_un, 0), ISNULL(a.cos_pro_un, 0)) AS costoActual,
                ISNULL(sa.stock, ISNULL(a.stock_act, 0)) AS stockActual,
                ISNULL(RTRIM(a.co_lin), '') AS codLinea,
                ISNULL(RTRIM(l.lin_des), '') AS linea,
                ISNULL(RTRIM(a.co_subl), '') AS codSub,
                ISNULL(RTRIM(sl.subl_des), '') AS subLinea,
                ISNULL(RTRIM(p.co_prov), '') AS codProveedor,
                ISNULL(RTRIM(p.prov_des), '') AS nombreProveedor,
                ISNULL(RTRIM(z.zon_des), ISNULL(RTRIM(c.co_zon), '')) AS zona,
                ISNULL(RTRIM(c.ciudad), '') AS ciudad,
                ISNULL(RTRIM(a.campo1), '') AS codProv,
                ISNULL(RTRIM(r.co_alma), '') AS almacen,
                ISNULL(RTRIM(f.campo1), '') AS pedidoWeb,
                ISNULL(RTRIM(f.campo2), '') AS origen,
                ISNULL(RTRIM(f.campo3), '') AS usuarioWeb,
                0 AS cantidadDevuelta,
                ISNULL(devf.total_dev_fact, 0) AS totalDevFact
            FROM factura f
            JOIN reng_fac r ON f.fact_num = r.fact_num
            LEFT JOIN clientes c ON f.co_cli = c.co_cli
            LEFT JOIN segmento sg ON c.co_seg = sg.co_seg
            LEFT JOIN condicio cp ON f.forma_pag = cp.co_cond
            LEFT JOIN zona z ON c.co_zon = z.co_zon
            LEFT JOIN vendedor v ON f.co_ven = v.co_ven
            LEFT JOIN art a ON r.co_art = a.co_art
            LEFT JOIN prov p ON a.co_prov = p.co_prov
            LEFT JOIN lin_art l ON a.co_lin = l.co_lin
            LEFT JOIN sub_lin sl ON a.co_lin = sl.co_lin AND a.co_subl = sl.co_subl
            LEFT JOIN (
                SELECT co_art, co_alma, SUM(stock_act) AS stock
                FROM st_almac
                GROUP BY co_art, co_alma
            ) sa ON a.co_art = sa.co_art AND r.co_alma = sa.co_alma
            LEFT JOIN (
                SELECT r2.num_doc AS fact_num, SUM(ISNULL(r2.total_art, 0)) AS total_dev_fact
                FROM reng_dvc r2
                INNER JOIN dev_cli d2 ON r2.fact_num = d2.fact_num
                WHERE ISNULL(d2.anulada, 0) = 0 AND RTRIM(r2.tipo_doc) = 'F'
                GROUP BY r2.num_doc
            ) devf ON f.fact_num = devf.fact_num
            WHERE CONVERT(date, f.fec_emis) BETWEEN ? AND ? AND ISNULL(f.anulada, 0) = 0
            ORDER BY f.fec_emis DESC, f.fact_num DESC
            """;

    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(MatrizVentasDAO.class);

    /** Corte Profit 2K8 (DACTIVA: 16/08/2024 – 03/10/2025) → Profit 2K12 (DROA2_A: desde 06/10/2025) */
    public static final LocalDate CUTOFF_2K8_TO_2K12 = LocalDate.of(2025, 10, 6);
    public static final String LEGACY_2K8_DB = "DACTIVA";

    /** Corte Profit 2K12 Histórico (DROA2_A: hasta 24/07/2026) → Producción Actual (DROA_A: desde 27/07/2026) */
    public static final LocalDate CUTOFF_DATE = LocalDate.of(2026, 7, 27);
    public static final String HISTORICAL_DB = "DROA2_A";

    /**
     * Describe de forma legible qué bases de datos se consultan para el rango dado.
     */
    public static String describeDatabasesForRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "DROA_A";
        List<String> dbs = new ArrayList<>();
        if (from.isBefore(CUTOFF_2K8_TO_2K12)) {
            dbs.add("DACTIVA (2K8)");
        }
        if (!to.isBefore(CUTOFF_2K8_TO_2K12) && from.isBefore(CUTOFF_DATE)) {
            dbs.add("DROA2_A");
        }
        if (!to.isBefore(CUTOFF_DATE)) {
            String defDb = DatabaseConfig.getDefaultDatabase();
            dbs.add(defDb != null && !defDb.isBlank() ? defDb : "DROA_A");
        }
        return String.join(" + ", dbs);
    }

    /**
     * Consulta la matriz de ventas enrutando automáticamente a las bases de datos necesarias
     * según el rango de fechas:
     * <ul>
     *   <li>{@code < 06/10/2025} → {@code DACTIVA} (Profit 2K8: Ago 2024 – Oct 3 2025)</li>
     *   <li>{@code 06/10/2025 .. 26/07/2026} → {@code DROA2_A} (Profit 2K12 Histórico)</li>
     *   <li>{@code >= 27/07/2026} → {@code DROA_A} (Producción Actual)</li>
     * </ul>
     * Si el rango cruza múltiples períodos, combina los resultados en orden cronológico descendente.
     */
    public List<MatrizVentasRow> fetchMatrizVentas(LocalDate from, LocalDate to) throws SQLException {
        List<MatrizVentasRow> combined = new ArrayList<>();

        // Consultar de más reciente a más antigua para preservar el orden DESC natural
        if (!to.isBefore(CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(CUTOFF_DATE) ? CUTOFF_DATE : from;
            combined.addAll(fetchMatrizVentasForDb(subFrom, to, null));
        }
        if (!to.isBefore(CUTOFF_2K8_TO_2K12) && from.isBefore(CUTOFF_DATE)) {
            LocalDate subFrom = from.isBefore(CUTOFF_2K8_TO_2K12) ? CUTOFF_2K8_TO_2K12 : from;
            LocalDate subTo = to.isBefore(CUTOFF_DATE) ? to : CUTOFF_DATE.minusDays(1);
            combined.addAll(fetchMatrizVentasForDb(subFrom, subTo, HISTORICAL_DB));
        }
        if (from.isBefore(CUTOFF_2K8_TO_2K12)) {
            LocalDate subTo = to.isBefore(CUTOFF_2K8_TO_2K12) ? to : CUTOFF_2K8_TO_2K12.minusDays(1);
            combined.addAll(fetchMatrizVentasForDb(from, subTo, LEGACY_2K8_DB));
        }

        return combined;
    }

    public List<MatrizVentasRow> fetchMatrizVentasForDb(LocalDate from, LocalDate to, String targetDb) throws SQLException {
        boolean isLegacy2k8 = LEGACY_2K8_DB.equalsIgnoreCase(targetDb);
        String sql = isLegacy2k8 ? SQL_MATRIZ_VENTAS_2K8 : SQL_MATRIZ_VENTAS;
        List<MatrizVentasRow> rows = new ArrayList<>();
        java.util.Map<String, Double> totalFactUdsByDoc = new java.util.HashMap<>();
        java.util.Map<String, Double> totalDevFactByDoc = new java.util.HashMap<>();
        logger.info("Consultando Matriz de Ventas en BD [{}] ({}) del {} al {}",
                targetDb != null ? targetDb : "DEFAULT", isLegacy2k8 ? "2K8" : "2K12", from, to);

        Connection conn = DatabaseConfig.getConnection(targetDb);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MatrizVentasRow row = new MatrizVentasRow();
                    String docNum = rs.getString("numero");
                    row.setNumero(docNum);
                    row.setFecha(rs.getString("fecha"));
                    row.setCodCliente(rs.getString("codCliente"));
                    row.setCiRif(rs.getString("ciRif"));
                    row.setNombreRazonSocial(rs.getString("nombreRazonSocial"));
                    row.setGrupoCliente(rs.getString("grupoCliente"));
                    row.setCondicionPago(rs.getString("condicionPago"));
                    row.setCoVen(rs.getString("coVen"));
                    row.setNombreVendedor(rs.getString("nombreVendedor"));
                    row.setTasa(getSafeDouble(rs, "tasa", docNum));
                    row.setCodigoArt(rs.getString("codigoArt"));
                    row.setDescripcion(rs.getString("descripcion"));
                    row.setCantidad(getSafeDouble(rs, "cantidad", docNum));
                    row.setPrecio(getSafeDouble(rs, "precio", docNum));
                    parseCompositeDiscounts(rs.getString("rawDiscounts"), row);
                    row.setTotalRenglon(getSafeDouble(rs, "totalRenglon", docNum));
                    row.setDescPctGlobal(getSafeDouble(rs, "descPctGlobal", docNum));
                    row.setRenglonDg(getSafeDouble(rs, "renglonDg", docNum));
                    row.setMontoIva(getSafeDouble(rs, "montoIva", docNum));
                    row.setIvaPct(getSafeDouble(rs, "ivaPct", docNum));
                    row.setTotRenglonIva(getSafeDouble(rs, "totRenglonIva", docNum));
                    row.setCostoVenta(getSafeDouble(rs, "costoVenta", docNum));
                    row.setTotalCostoVenta(getSafeDouble(rs, "totalCostoVenta", docNum));
                    row.setTotCvDp(getSafeDouble(rs, "totCvDp", docNum));
                    row.setMontoUtilidad(getSafeDouble(rs, "montoUtilidad", docNum));
                    row.setUtilPct(getSafeDouble(rs, "utilPct", docNum));
                    row.setCostoActual(getSafeDouble(rs, "costoActual", docNum));
                    row.setStockActual(getSafeDouble(rs, "stockActual", docNum));
                    row.setCodLinea(rs.getString("codLinea"));
                    row.setLinea(rs.getString("linea"));
                    row.setCodSub(rs.getString("codSub"));
                    row.setSubLinea(rs.getString("subLinea"));
                    row.setCodProveedor(rs.getString("codProveedor"));
                    row.setNombreProveedor(rs.getString("nombreProveedor"));
                    row.setZona(rs.getString("zona"));
                    row.setCiudad(rs.getString("ciudad"));
                    row.setCodProv(rs.getString("codProv"));
                    row.setAlmacen(rs.getString("almacen"));
                    row.setPedidoWeb(rs.getString("pedidoWeb"));
                    row.setOrigen(rs.getString("origen"));
                    row.setUsuarioWeb(rs.getString("usuarioWeb"));
                    row.setCantidadDevuelta(getSafeDouble(rs, "cantidadDevuelta", docNum));

                    String docKey = docNum != null ? docNum.trim() : "";
                    totalFactUdsByDoc.merge(docKey, row.getCantidad(), Double::sum);
                    totalDevFactByDoc.putIfAbsent(docKey, getSafeDouble(rs, "totalDevFact", docNum));

                    rows.add(row);
                }
            }
            for (MatrizVentasRow row : rows) {
                String docKey = row.getNumero() != null ? row.getNumero().trim() : "";
                double totFact = totalFactUdsByDoc.getOrDefault(docKey, 0.0);
                double totDev = totalDevFactByDoc.getOrDefault(docKey, 0.0);
                if (totFact > 0.0001 && totDev >= totFact - 0.0001) {
                    row.setFacturaDevueltaTotal(true);
                }
            }
        } finally {
            // Restaurar siempre el catálogo por defecto antes de devolver la conexión al pool HikariCP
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
    /**
     * Parses a composite discount string like "3+0+4+10+6", "5+0+2+15", or "5+10" into its components:
     * When 5 or more discounts are present:
     *   Index 0: DP (Descuento Producto)
     *   Index 1: DA (Descuento Adicional)
     *   Index 2: DCT (Descuento CT / Web)
     *   Index 3: DC (Descuento Cliente)
     *   Index 4: DV (Descuento Volumen)
     *
     * When fewer than 5 discounts (1, 2, 3 or 4) are present (legacy / DB DROA2_A):
     *   Index 0: DP (Descuento Producto)
     *   Index 1: DV (Descuento Volumen)
     *   Index 2: DCT (Descuento CT / Web)
     *   Index 3: DC (Descuento Cliente)
     *   (DA = 0)
     */
    private void parseCompositeDiscounts(String raw, MatrizVentasRow row) {
        if (raw == null || raw.isBlank()) {
            row.setDp(0);
            row.setDa(0);
            row.setDct(0);
            row.setDc(0);
            row.setDv(0);
            row.setDescPct(0);
            return;
        }

        String[] parts = raw.split("\\+");
        if (parts.length >= 5) {
            row.setDp(parsePart(parts, 0));
            row.setDa(parsePart(parts, 1));
            row.setDct(parsePart(parts, 2));
            row.setDc(parsePart(parts, 3));
            row.setDv(parsePart(parts, 4));
        } else {
            row.setDp(parsePart(parts, 0));
            row.setDv(parsePart(parts, 1));
            row.setDct(parsePart(parts, 2));
            row.setDc(parsePart(parts, 3));
            row.setDa(0);
        }

        applyOctober2026DiscountRule(row);

        row.setDescPct(row.getDp());
    }

    private static final LocalDate OCT_START_2026 = LocalDate.of(2026, 10, 1);
    private static final LocalDate OCT_CUTOFF_2026 = LocalDate.of(2026, 10, 23);

    /**
     * Regla de negocio para el periodo de transicion (01 al 22 de Octubre de 2026):
     * 1. Si fecha < 2026-10-01 o fecha >= 2026-10-23: no aplica ajuste (valores reales).
     * 2. Si fecha esta entre el 01/10/2026 y el 22/10/2026:
     *    - Si DV > 0:
     *      - Si DA > 0: existe valor en DA y en DV (y son distintos). Si DCT == 0,
     *        el porcentaje de DV corresponde a DCT (Centro de Transferencia) y DV queda en 0.
     *      - Si DA == 0: el valor de DV pasa a DA y DV queda en 0.
     */
    private void applyOctober2026DiscountRule(MatrizVentasRow row) {
        if (row.getFecha() == null || row.getFecha().isBlank()) {
            return;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(row.getFecha().trim());
        } catch (Exception e) {
            return;
        }

        if (!date.isBefore(OCT_START_2026) && date.isBefore(OCT_CUTOFF_2026)) {
            if (row.getDv() > 0) {
                if (row.getDa() > 0) {
                    if (row.getDct() == 0) {
                        row.setDct(row.getDv());
                        row.setDv(0);
                    } else {
                        row.setDa(row.getDa() + row.getDv());
                        row.setDv(0);
                    }
                } else {
                    row.setDa(row.getDv());
                    row.setDv(0);
                }
            }
        }
    }

    private double parsePart(String[] parts, int index) {
        if (index >= parts.length) return 0.0;
        try {
            return Double.parseDouble(parts[index].trim());
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    /**
     * Reads a column as String and safely parses it to double.
     * Returns 0.0 if the value is null, empty, or not a valid number.
     * Logs a warning for non-numeric values to help identify corrupt data.
     */
    private double getSafeDouble(ResultSet rs, String column, String docNum) {
        try {
            String raw = rs.getString(column);
            if (raw == null || raw.isBlank()) {
                return 0.0;
            }
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            System.err.println("[WARN] doc_num=" + docNum + " columna '" + column
                    + "' valor no numérico: \"" + e.getMessage() + "\" → usando 0.0");
            return 0.0;
        } catch (SQLException e) {
            System.err.println("[WARN] doc_num=" + docNum + " error leyendo columna '" + column
                    + "': " + e.getMessage() + " → usando 0.0");
            return 0.0;
        }
    }
}