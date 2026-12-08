package com.droai.dao;

import com.droai.config.DatabaseConfig;
import com.droai.model.AuditoriaPedidoRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

/**
 * DAO especializado para validar y anular facturas de venta duplicadas en Profit Plus (DROA_A)
 * desde el módulo de Auditoría de Pedidos Web vs. Facturación SIAD.
 *
 * <p>Regla obligatoria de negocio: solo permite anular una factura si existe otro pedido activo
 * con el mismo número base y exactamente una letra de diferencia (ej. {@code 110176} vs {@code 110176B}
 * o {@code 110176A} vs {@code 110176B}), y siempre que la factura no tenga cobros, devoluciones ni
 * notas de crédito/débito activas asociadas.</p>
 */
public class AnularFacturaDuplicadaDAO {

    private static final Logger logger = LoggerFactory.getLogger(AnularFacturaDuplicadaDAO.class);
    private static final String DB_PRODUCCION = "DROA_A";

    /**
     * Usuarios autorizados para ejecutar anulaciones de facturas duplicadas (además de Nivel 0).
     */
    public static final Set<String> USUARIOS_AUTORIZADOS = Set.of("JG", "NB", "JR", "ND", "CN");

    public record PedidoHermanoInfo(String pedidoWeb, String notaEntrega, String facturas, double totalNetoBs) {}

    public record PrevalidacionAnulacion(
            boolean puedeAnular,
            List<String> bloqueos,
            List<String> advertencias,
            String facturaNum,
            String numControl,
            boolean impresa,
            String fecEmis,
            String coCli,
            String cliDes,
            double totalNetoBs,
            double saldoBs,
            double tasa,
            List<PedidoHermanoInfo> pedidosHermanos,
            List<String> notasAsociadasFactura,
            boolean puedeAnularNotaSeleccionada,
            String motivoNoAnularNota
    ) {
        public double getTotalNetoUsd() {
            return tasa > 0.0001 ? totalNetoBs / tasa : totalNetoBs;
        }
        public double getSaldoUsd() {
            return tasa > 0.0001 ? saldoBs / tasa : saldoBs;
        }
    }

    public record ResultadoAnulacion(
            boolean exito,
            String mensaje,
            int notasRestauradas,
            boolean notaOrigenAnulada,
            int renglonesStockReintegrado,
            int lotesReintegrados
    ) {}

    // ═══════════════════════════════════════════════════════════════
    //  REGLA DE DETECCIÓN: MISMO NÚMERO CON 1 LETRA DE DIFERENCIA
    // ═══════════════════════════════════════════════════════════════

    /**
     * Determina si dos códigos de pedido web representan el mismo número base
     * diferenciándose únicamente por UNA sola letra (ej. {@code 110176} vs {@code 110176B},
     * {@code 110176B} vs {@code 110176}, o {@code 110176A} vs {@code 110176B}).
     */
    public static boolean sonPedidosConUnaLetraDiferencia(String pedidoA, String pedidoB) {
        String a = normalizarPedido(pedidoA);
        String b = normalizarPedido(pedidoB);
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) {
            return false;
        }

        // Ambos deben contener solo letras y dígitos
        if (!a.matches("[A-Z0-9]+") || !b.matches("[A-Z0-9]+")) {
            return false;
        }

        String digitsA = a.replaceAll("[^0-9]", "");
        String digitsB = b.replaceAll("[^0-9]", "");
        if (digitsA.isEmpty() || !digitsA.equals(digitsB)) {
            return false;
        }

        // Caso 1: misma longitud, exactamente 1 posición distinta y ambos caracteres son letras (ej. 110176A vs 110176B)
        if (a.length() == b.length()) {
            int diffs = 0;
            for (int i = 0; i < a.length(); i++) {
                if (a.charAt(i) != b.charAt(i)) {
                    if (!Character.isLetter(a.charAt(i)) || !Character.isLetter(b.charAt(i))) {
                        return false;
                    }
                    diffs++;
                }
            }
            return diffs == 1;
        }

        // Caso 2: difieren en longitud por exactamente 1 carácter y ese carácter extra es una letra (ej. 110176 vs 110176B)
        if (Math.abs(a.length() - b.length()) == 1) {
            String longer = a.length() > b.length() ? a : b;
            String shorter = a.length() > b.length() ? b : a;
            int i = 0, j = 0;
            int extraLetters = 0;
            while (i < longer.length() && j < shorter.length()) {
                if (longer.charAt(i) == shorter.charAt(j)) {
                    i++;
                    j++;
                } else {
                    if (!Character.isLetter(longer.charAt(i))) {
                        return false;
                    }
                    extraLetters++;
                    if (extraLetters > 1) return false;
                    i++;
                }
            }
            while (i < longer.length()) {
                if (!Character.isLetter(longer.charAt(i))) {
                    return false;
                }
                extraLetters++;
                i++;
            }
            return extraLetters == 1;
        }

        return false;
    }

    /**
     * Extrae el código limpio del pedido (sin ceros a la izquierda si es tipo doc_num 000110176B -> 110176B).
     */
    public static String normalizarPedido(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toUpperCase();
        // Si viene con ceros a la izquierda (como doc_num de nota), quitar ceros iniciales conservando dígitos
        s = s.replaceFirst("^0+(?=[0-9])", "");
        return s;
    }

    /**
     * Busca en la lista en memoria de la tabla si existe otro pedido no anulado con exactamente
     * 1 letra de diferencia respecto al pedido seleccionado.
     */
    public static List<AuditoriaPedidoRow> buscarHermanosEnLista(AuditoriaPedidoRow seleccionado,
                                                                 List<AuditoriaPedidoRow> todos) {
        List<AuditoriaPedidoRow> hermanos = new ArrayList<>();
        if (seleccionado == null || todos == null || todos.isEmpty()) return hermanos;

        String pedSel = seleccionado.getPedidoWeb();
        String notaSel = seleccionado.getNotaEntrega() != null ? seleccionado.getNotaEntrega().trim() : "";

        for (AuditoriaPedidoRow otro : todos) {
            if (otro == seleccionado || otro.isAnulado()) continue;
            String notaOtro = otro.getNotaEntrega() != null ? otro.getNotaEntrega().trim() : "";
            if (!notaSel.isEmpty() && notaSel.equalsIgnoreCase(notaOtro)) continue;

            if (sonPedidosConUnaLetraDiferencia(pedSel, otro.getPedidoWeb())
                    || sonPedidosConUnaLetraDiferencia(notaSel, notaOtro)) {
                hermanos.add(otro);
            }
        }
        return hermanos;
    }

    // ═══════════════════════════════════════════════════════════════
    //  PREVALIDACIÓN EN VIVO CONTRA PROFIT PLUS (DROA_A)
    // ═══════════════════════════════════════════════════════════════

    public PrevalidacionAnulacion prevalidarAnulacion(String facturaNum,
                                                      String pedidoWebActual,
                                                      String notaSeleccionada) throws SQLException {
        List<String> bloqueos = new ArrayList<>();
        List<String> advertencias = new ArrayList<>();
        List<PedidoHermanoInfo> hermanos = new ArrayList<>();
        List<String> notasAsociadas = new ArrayList<>();

        String facLimpia = facturaNum != null ? facturaNum.trim() : "";
        String notaLimpia = notaSeleccionada != null ? notaSeleccionada.trim() : "";

        if (facLimpia.isEmpty()) {
            bloqueos.add("No se especificó un número de factura válido.");
            return new PrevalidacionAnulacion(false, bloqueos, advertencias, "", "", false, "", "", "",
                    0, 0, 1, hermanos, notasAsociadas, false, "Sin factura");
        }

        try (Connection conn = DatabaseConfig.getConnection(DB_PRODUCCION)) {
            // 1. Verificar cabecera de factura
            String numControl = "";
            boolean impresa = false;
            boolean yaAnulada = false;
            String fecEmis = "";
            String coCli = "";
            String cliDes = "";
            double totalNetoBs = 0;
            double saldoBs = 0;
            double tasa = 1;

            String sqlFact = """
                    SELECT RTRIM(f.doc_num) AS doc_num,
                           RTRIM(ISNULL(f.n_control, '')) AS n_control,
                           ISNULL(f.impresa, 0) AS impresa,
                           ISNULL(f.anulado, 0) AS anulado,
                           CONVERT(varchar, f.fec_emis, 103) + ' ' + CONVERT(varchar(5), f.fec_emis, 108) AS fec_emis,
                           RTRIM(f.co_cli) AS co_cli,
                           RTRIM(ISNULL(c.cli_des, '')) AS cli_des,
                           ISNULL(f.total_neto, 0) AS total_neto,
                           ISNULL(dv.saldo, ISNULL(f.saldo, 0)) AS saldo,
                           ISNULL(f.tasa, 1) AS tasa
                    FROM saFacturaVenta f
                    LEFT JOIN saCliente c ON f.co_cli = c.co_cli
                    LEFT JOIN saDocumentoVenta dv ON dv.co_tipo_doc = 'FACT' AND dv.nro_doc = f.doc_num
                    WHERE RTRIM(f.doc_num) = ?
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sqlFact)) {
                ps.setString(1, facLimpia);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        bloqueos.add("La factura " + facLimpia + " no existe en saFacturaVenta (DROA_A).");
                        return new PrevalidacionAnulacion(false, bloqueos, advertencias, facLimpia, "", false, "", "", "",
                                0, 0, 1, hermanos, notasAsociadas, false, "Factura no encontrada");
                    }
                    numControl = rs.getString("n_control");
                    impresa = rs.getBoolean("impresa");
                    yaAnulada = rs.getBoolean("anulado");
                    fecEmis = rs.getString("fec_emis");
                    coCli = rs.getString("co_cli");
                    cliDes = rs.getString("cli_des");
                    totalNetoBs = rs.getDouble("total_neto");
                    saldoBs = rs.getDouble("saldo");
                    tasa = rs.getDouble("tasa");
                }
            }

            if (yaAnulada) {
                bloqueos.add("La factura " + facLimpia + " ya se encuentra ANULADA en Profit Plus.");
            }

            // 2. Validar existencia de pedido hermano con exactamente 1 letra de diferencia en BD
            hermanos = buscarPedidosHermanosEnBD(conn, pedidoWebActual, notaLimpia);
            if (hermanos.isEmpty()) {
                bloqueos.add("No cumple la condición obligatoria: no existe otro pedido activo en Profit Plus con el mismo número base de '"
                        + normalizarPedido(pedidoWebActual) + "' y exactamente 1 letra de diferencia.");
            }

            // 3. Verificar Cobros activos
            List<String> cobrosActivos = consultarCobrosActivos(conn, facLimpia);
            if (!cobrosActivos.isEmpty()) {
                bloqueos.add("La factura tiene cobro(s) activo(s) aplicado(s): " + String.join(", ", cobrosActivos)
                        + ". Debe anular primero el cobro en Profit Plus.");
            }

            // 4. Verificar Devoluciones activas
            List<String> devolucionesActivas = consultarDevolucionesActivas(conn, facLimpia);
            if (!devolucionesActivas.isEmpty()) {
                bloqueos.add("La factura tiene devolución(es) activa(s): " + String.join(", ", devolucionesActivas)
                        + ". No se puede anular una factura con devoluciones vigentes.");
            }

            // 5. Verificar Notas de Crédito / Débito activas vinculadas directamente a la factura
            List<String> docsAsociados = consultarNotasCreditoDebitoActivas(conn, facLimpia);
            if (!docsAsociados.isEmpty()) {
                bloqueos.add("La factura tiene documento(s) de venta activo(s) asociado(s): " + String.join(", ", docsAsociados) + ".");
            }

            // 6. Consultar todas las Notas de Entrega asociadas a esta factura
            notasAsociadas = consultarNotasAsociadasAFactura(conn, facLimpia);
            if (notasAsociadas.size() > 1) {
                advertencias.add("Esta factura consolida " + notasAsociadas.size() + " Notas de Entrega ("
                        + String.join(", ", notasAsociadas)
                        + "). Al anular la factura, todas volverán a estado Pendiente por Facturar.");
            }
            if (impresa) {
                advertencias.add("La factura ya fue marcada como IMPRESA en Profit Plus"
                        + (!numControl.isEmpty() ? " (N° Control: " + numControl + ")" : "")
                        + ". Recuerde registrar la anulación en el libro de ventas / control físico.");
            }

            // 7. Evaluar si la Nota de Entrega seleccionada puede anularse opcionalmente
            boolean puedeAnularNota = false;
            String motivoNoNota = "";
            if (notaLimpia.isEmpty()) {
                motivoNoNota = "No hay Nota de Entrega seleccionada.";
            } else {
                String checkNota = validarSiPuedeAnularNota(conn, notaLimpia, facLimpia);
                if (checkNota == null) {
                    puedeAnularNota = true;
                } else {
                    motivoNoNota = checkNota;
                }
            }

            return new PrevalidacionAnulacion(
                    bloqueos.isEmpty(),
                    bloqueos,
                    advertencias,
                    facLimpia,
                    numControl,
                    impresa,
                    fecEmis,
                    coCli,
                    cliDes,
                    totalNetoBs,
                    saldoBs,
                    tasa,
                    hermanos,
                    notasAsociadas,
                    puedeAnularNota,
                    motivoNoNota
            );
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  EJECUCIÓN ATÓMICA DE ANULACIÓN EN PROFIT PLUS (DROA_A)
    // ═══════════════════════════════════════════════════════════════

    public ResultadoAnulacion anularFacturaDuplicada(String facturaNum,
                                                     String pedidoWebActual,
                                                     String notaSeleccionada,
                                                     boolean anularNotaOrigen,
                                                     String motivo,
                                                     String coUsuario,
                                                     String maquina) throws SQLException {
        String facLimpia = facturaNum != null ? facturaNum.trim() : "";
        String notaLimpia = notaSeleccionada != null ? notaSeleccionada.trim() : "";
        String usr = (coUsuario != null && !coUsuario.isBlank()) ? coUsuario.trim().toUpperCase() : "DROAI";
        if (usr.length() > 6) usr = usr.substring(0, 6);
        String maq = (maquina != null && !maquina.isBlank()) ? maquina.trim() : "DROAI";
        if (maq.length() > 60) maq = maq.substring(0, 60);
        String motLimpio = (motivo != null && !motivo.isBlank()) ? motivo.trim() : "Factura duplicada (pedido con 1 letra de diferencia)";

        // Prevalidar antes de abrir transacción
        PrevalidacionAnulacion pre = prevalidarAnulacion(facLimpia, pedidoWebActual, notaLimpia);
        if (!pre.puedeAnular()) {
            return new ResultadoAnulacion(false, String.join("\n", pre.bloqueos()), 0, false, 0, 0);
        }
        if (anularNotaOrigen && !pre.puedeAnularNotaSeleccionada()) {
            return new ResultadoAnulacion(false, "No se puede anular la Nota de Entrega " + notaLimpia + ": " + pre.motivoNoAnularNota(),
                    0, false, 0, 0);
        }

        int notasRestauradas = 0;
        boolean notaAnuladaOk = false;
        int stockReintegrado = 0;
        int lotesReintegrados = 0;

        try (Connection conn = DatabaseConfig.getConnection(DB_PRODUCCION)) {
            conn.setAutoCommit(false);
            try {
                // 1. Bloquear y re-verificar factura dentro de la transacción
                String factRowguid = null;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT CAST(rowguid AS VARCHAR(40)) AS rg, ISNULL(anulado, 0) AS anulado "
                                + "FROM saFacturaVenta WITH (UPDLOCK, ROWLOCK) WHERE RTRIM(doc_num) = ?")) {
                    ps.setString(1, facLimpia);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("La factura " + facLimpia + " no existe.");
                        }
                        if (rs.getBoolean("anulado")) {
                            throw new SQLException("La factura " + facLimpia + " ya fue anulada por otro usuario.");
                        }
                        factRowguid = rs.getString("rg");
                    }
                }

                // Re-verificar integridad crítica dentro de la transacción
                if (!consultarCobrosActivos(conn, facLimpia).isEmpty()) {
                    throw new SQLException("Se detectó un cobro activo sobre la factura " + facLimpia + ". Operación cancelada.");
                }
                if (!consultarDevolucionesActivas(conn, facLimpia).isEmpty()) {
                    throw new SQLException("Se detectó una devolución activa sobre la factura " + facLimpia + ". Operación cancelada.");
                }
                if (!consultarNotasCreditoDebitoActivas(conn, facLimpia).isEmpty()) {
                    throw new SQLException("Se detectó una Nota de Crédito/Débito activa sobre la factura " + facLimpia + ". Operación cancelada.");
                }

                // 2. Leer renglones de la factura (para restaurar NENT o stock directo)
                record FactReng(String rowguid, String tipoDoc, String numDoc, String rowguidDoc,
                                String coAlma, String coArt, String coUni, BigDecimal totalArt) {}
                List<FactReng> rengs = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement("""
                        SELECT CAST(rowguid AS VARCHAR(40)) AS rg,
                               RTRIM(ISNULL(tipo_doc, '')) AS tipo_doc,
                               RTRIM(ISNULL(num_doc, '')) AS num_doc,
                               CAST(rowguid_doc AS VARCHAR(40)) AS rg_doc,
                               RTRIM(co_alma) AS co_alma,
                               RTRIM(co_art) AS co_art,
                               RTRIM(co_uni) AS co_uni,
                               ISNULL(total_art, 0) AS total_art
                        FROM saFacturaVentaReng
                        WHERE RTRIM(doc_num) = ?
                        """)) {
                    ps.setString(1, facLimpia);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rengs.add(new FactReng(
                                    rs.getString("rg"),
                                    rs.getString("tipo_doc"),
                                    rs.getString("num_doc"),
                                    rs.getString("rg_doc"),
                                    rs.getString("co_alma"),
                                    rs.getString("co_art"),
                                    rs.getString("co_uni"),
                                    rs.getBigDecimal("total_art")
                            ));
                        }
                    }
                }

                // 3. Anular cabecera saFacturaVenta (dispara TrigEstado_saFacturaVenta -> saHistoricoEstado)
                String notaComentario = " | ANULADA DROAI [" + usr + "]: " + motLimpio;
                try (PreparedStatement ps = conn.prepareStatement("""
                        UPDATE saFacturaVenta
                        SET anulado = 1,
                            saldo = 0,
                            status = '0',
                            co_us_mo = ?,
                            fe_us_mo = GETDATE(),
                            comentario = CASE
                                WHEN ISNULL(comentario, '') = '' THEN ?
                                ELSE comentario + ?
                            END
                        WHERE RTRIM(doc_num) = ? AND ISNULL(anulado, 0) = 0
                        """)) {
                    ps.setString(1, usr);
                    ps.setString(2, "ANULADA DROAI [" + usr + "]: " + motLimpio);
                    ps.setString(3, notaComentario);
                    ps.setString(4, facLimpia);
                    if (ps.executeUpdate() == 0) {
                        throw new SQLException("No se pudo actualizar saFacturaVenta para " + facLimpia);
                    }
                }

                insertarPista(conn, usr, "saFacturaVenta", factRowguid, maq,
                        "[doc_num]=" + facLimpia + "; [anulado]=False->True; [motivo]=" + motLimpio);

                // 4. Anular saDocumentoVenta asociado (dispara TrigEstado_saDocumentoVenta -> saHistoricoEstado)
                String docVentaRowguid = null;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT CAST(rowguid AS VARCHAR(40)) FROM saDocumentoVenta WHERE RTRIM(co_tipo_doc) = 'FACT' AND RTRIM(nro_doc) = ?")) {
                    ps.setString(1, facLimpia);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) docVentaRowguid = rs.getString(1);
                    }
                }
                if (docVentaRowguid != null) {
                    try (PreparedStatement ps = conn.prepareStatement("""
                            UPDATE saDocumentoVenta
                            SET anulado = 1,
                                saldo = 0,
                                co_us_mo = ?,
                                fe_us_mo = GETDATE()
                            WHERE RTRIM(co_tipo_doc) = 'FACT' AND RTRIM(nro_doc) = ?
                            """)) {
                        ps.setString(1, usr);
                        ps.setString(2, facLimpia);
                        ps.executeUpdate();
                    }
                    insertarPista(conn, usr, "saDocumentoVenta", docVentaRowguid, maq,
                            "[FACT-" + facLimpia + "]; [anulado]=False->True; [Saldo]->0.00");
                }

                // 5. Restaurar pendiente en Notas de Entrega origen (o devolver stock si fueron renglones directos)
                Set<String> notasAfectadas = new LinkedHashSet<>();
                boolean tuvoRenglonesDirectos = false;

                for (FactReng fr : rengs) {
                    if ("NENT".equalsIgnoreCase(fr.tipoDoc()) && fr.rowguidDoc() != null && !fr.rowguidDoc().isBlank()) {
                        try (PreparedStatement ps = conn.prepareStatement("""
                                UPDATE saNotaEntregaVentaReng
                                SET pendiente = CASE WHEN pendiente + ? > total_art THEN total_art ELSE pendiente + ? END
                                WHERE rowguid = CAST(? AS UNIQUEIDENTIFIER)
                                """)) {
                            ps.setBigDecimal(1, fr.totalArt());
                            ps.setBigDecimal(2, fr.totalArt());
                            ps.setString(3, fr.rowguidDoc());
                            ps.executeUpdate();
                        }
                        if (!fr.numDoc().isEmpty()) {
                            notasAfectadas.add(fr.numDoc());
                        }
                    } else if (fr.tipoDoc().isEmpty()) {
                        tuvoRenglonesDirectos = true;
                        reintegrarStock(conn, fr.coAlma(), fr.coArt(), fr.coUni(), fr.totalArt());
                        stockReintegrado++;
                    }
                }

                // Si hubo renglones directos con lotes en saLoteSalida (tipo_doc='FACT'), reintegrar lotes
                if (tuvoRenglonesDirectos) {
                    lotesReintegrados += reintegrarLotesDeDocumento(conn, factRowguid, "FACT");
                }

                // Recalcular status y saldo de cada Nota de Entrega afectada
                for (String nDoc : notasAfectadas) {
                    recalcularEstadoNotaEntrega(conn, nDoc, usr);
                    notasRestauradas++;
                }

                // 6. OPCIONAL: si el usuario marcó también anular la Nota de Entrega seleccionada (ej. 000110176B)
                if (anularNotaOrigen && !notaLimpia.isEmpty()) {
                    int[] resNota = anularNotaEntregaYReintegrarStock(conn, notaLimpia, usr, maq, motLimpio);
                    stockReintegrado += resNota[0];
                    lotesReintegrados += resNota[1];
                    notaAnuladaOk = true;
                }

                conn.commit();
                logger.info("Factura {} anulada exitosamente por {} (anularNotaOrigen={}, notasRestauradas={}, stockRengs={}, lotes={})",
                        facLimpia, usr, anularNotaOrigen, notasRestauradas, stockReintegrado, lotesReintegrados);

                String msg = "Factura " + facLimpia + " anulada correctamente en Profit Plus.";
                if (notaAnuladaOk) {
                    msg += "\nNota de Entrega " + notaLimpia + " también anulada (stock y lotes reintegrados al almacén).";
                } else if (notasRestauradas > 0) {
                    msg += "\nNota(s) de Entrega restaurada(s) a Pendiente por Facturar: " + String.join(", ", notasAfectadas) + ".";
                }
                return new ResultadoAnulacion(true, msg, notasRestauradas, notaAnuladaOk, stockReintegrado, lotesReintegrados);

            } catch (Exception ex) {
                try {
                    conn.rollback();
                } catch (SQLException rbEx) {
                    logger.error("Error haciendo rollback de anulación de factura {}", facLimpia, rbEx);
                }
                logger.error("Error anulando factura {}: {}", facLimpia, ex.getMessage(), ex);
                throw (ex instanceof SQLException se) ? se : new SQLException(ex.getMessage(), ex);
            } finally {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException ignored) {}
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  HELPERS SQL INTERNOS
    // ═══════════════════════════════════════════════════════════════

    private List<PedidoHermanoInfo> buscarPedidosHermanosEnBD(Connection conn,
                                                              String pedidoWebActual,
                                                              String notaActual) throws SQLException {
        String pedNorm = normalizarPedido(pedidoWebActual);
        String digits = pedNorm.replaceAll("[^0-9]", "");
        if (digits.isEmpty() && notaActual != null) {
            digits = normalizarPedido(notaActual).replaceAll("[^0-9]", "");
        }
        if (digits.isEmpty()) {
            return List.of();
        }

        String likePattern = "%" + digits + "%";
        String sql = """
                SELECT RTRIM(n.doc_num) AS doc_num,
                       RTRIM(ISNULL(n.campo1, '')) AS campo1,
                       RTRIM(ISNULL(n.descrip, '')) AS descrip,
                       ISNULL(n.total_neto, 0) AS total_neto,
                       ISNULL((
                           SELECT STUFF((
                               SELECT DISTINCT ', ' + RTRIM(fr.doc_num)
                               FROM saFacturaVentaReng fr
                               INNER JOIN saFacturaVenta f ON fr.doc_num = f.doc_num
                               WHERE fr.tipo_doc = 'NENT' AND RTRIM(fr.num_doc) = RTRIM(n.doc_num) AND ISNULL(f.anulado, 0) = 0
                               FOR XML PATH('')
                           ), 1, 2, '')
                       ), '') AS facturas
                FROM saNotaEntregaVenta n
                WHERE ISNULL(n.anulado, 0) = 0
                  AND (n.campo1 LIKE ? OR n.doc_num LIKE ? OR n.descrip LIKE ?)
                """;

        List<PedidoHermanoInfo> res = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, likePattern);
            ps.setString(2, likePattern);
            ps.setString(3, likePattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String nDoc = rs.getString("doc_num");
                    if (notaActual != null && !notaActual.isEmpty() && nDoc.equalsIgnoreCase(notaActual.trim())) {
                        continue;
                    }
                    String ped = extraerPedidoWeb(rs.getString("campo1"), rs.getString("descrip"), nDoc);
                    if (sonPedidosConUnaLetraDiferencia(pedidoWebActual, ped)
                            || (notaActual != null && sonPedidosConUnaLetraDiferencia(notaActual, nDoc))) {
                        res.add(new PedidoHermanoInfo(ped, nDoc, rs.getString("facturas"), rs.getDouble("total_neto")));
                    }
                }
            }
        }
        return res;
    }

    private static String extraerPedidoWeb(String campo1, String descrip, String docNum) {
        if (campo1 != null && !campo1.isBlank()) return campo1.trim();
        if (descrip != null && descrip.toUpperCase().contains("PEDIDO WEB ")) {
            String[] parts = descrip.trim().split("\\s+");
            for (int i = 0; i < parts.length - 1; i++) {
                if ("WEB".equalsIgnoreCase(parts[i])) {
                    return parts[i + 1].trim();
                }
            }
        }
        return normalizarPedido(docNum);
    }

    private List<String> consultarCobrosActivos(Connection conn, String facturaNum) throws SQLException {
        List<String> list = new ArrayList<>();
        String sql = """
                SELECT DISTINCT RTRIM(cd.cob_num) AS cob_num
                FROM saCobroDocReng cd
                INNER JOIN saCobro c ON cd.cob_num = c.cob_num
                WHERE RTRIM(cd.co_tipo_doc) = 'FACT'
                  AND RTRIM(cd.nro_doc) = ?
                  AND ISNULL(c.anulado, 0) = 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, facturaNum);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("cob_num"));
            }
        }
        return list;
    }

    private List<String> consultarDevolucionesActivas(Connection conn, String facturaNum) throws SQLException {
        List<String> list = new ArrayList<>();
        String sql = """
                SELECT DISTINCT RTRIM(d.doc_num) AS doc_num
                FROM saDevolucionClienteReng r
                INNER JOIN saDevolucionCliente d ON r.doc_num = d.doc_num
                WHERE RTRIM(r.tipo_doc) = 'FACT'
                  AND RTRIM(r.num_doc) = ?
                  AND ISNULL(d.anulado, 0) = 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, facturaNum);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("doc_num"));
            }
        }
        return list;
    }

    private List<String> consultarNotasCreditoDebitoActivas(Connection conn, String facturaNum) throws SQLException {
        List<String> list = new ArrayList<>();
        String sql = """
                SELECT RTRIM(co_tipo_doc) + '-' + RTRIM(nro_doc) AS doc
                FROM saDocumentoVenta
                WHERE RTRIM(doc_orig) = 'FACT'
                  AND RTRIM(nro_orig) = ?
                  AND RTRIM(co_tipo_doc) IN ('N/CR', 'N/DB')
                  AND ISNULL(anulado, 0) = 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, facturaNum);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("doc"));
            }
        }
        return list;
    }

    private List<String> consultarNotasAsociadasAFactura(Connection conn, String facturaNum) throws SQLException {
        List<String> list = new ArrayList<>();
        String sql = """
                SELECT DISTINCT RTRIM(num_doc) AS num_doc
                FROM saFacturaVentaReng
                WHERE RTRIM(doc_num) = ? AND RTRIM(tipo_doc) = 'NENT' AND ISNULL(RTRIM(num_doc), '') <> ''
                ORDER BY RTRIM(num_doc)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, facturaNum);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("num_doc"));
            }
        }
        return list;
    }

    private String validarSiPuedeAnularNota(Connection conn, String notaNum, String facturaQueSeAnula) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT ISNULL(anulado, 0) AS anulado FROM saNotaEntregaVenta WHERE RTRIM(doc_num) = ?")) {
            ps.setString(1, notaNum);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return "La Nota de Entrega " + notaNum + " no existe.";
                if (rs.getBoolean("anulado")) return "La Nota de Entrega " + notaNum + " ya está anulada.";
            }
        }
        // Verificar que la nota no tenga OTRAS facturas activas distintas a la que estamos anulando
        String sqlOtras = """
                SELECT DISTINCT RTRIM(fr.doc_num) AS otra_fact
                FROM saFacturaVentaReng fr
                INNER JOIN saFacturaVenta f ON fr.doc_num = f.doc_num
                WHERE RTRIM(fr.tipo_doc) = 'NENT'
                  AND RTRIM(fr.num_doc) = ?
                  AND RTRIM(fr.doc_num) <> ?
                  AND ISNULL(f.anulado, 0) = 0
                """;
        List<String> otras = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sqlOtras)) {
            ps.setString(1, notaNum);
            ps.setString(2, facturaQueSeAnula);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) otras.add(rs.getString("otra_fact"));
            }
        }
        if (!otras.isEmpty()) {
            return "La Nota " + notaNum + " sigue vinculada a otra(s) factura(s) activa(s): " + String.join(", ", otras);
        }
        return null;
    }

    private void recalcularEstadoNotaEntrega(Connection conn, String notaNum, String usr) throws SQLException {
        BigDecimal sumTotal = BigDecimal.ZERO;
        BigDecimal sumPend = BigDecimal.ZERO;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT ISNULL(SUM(total_art), 0), ISNULL(SUM(pendiente), 0) FROM saNotaEntregaVentaReng WHERE RTRIM(doc_num) = ?")) {
            ps.setString(1, notaNum);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    sumTotal = rs.getBigDecimal(1);
                    sumPend = rs.getBigDecimal(2);
                }
            }
        }

        String nuevoStatus;
        if (sumPend.doubleValue() >= sumTotal.doubleValue() - 0.0001) {
            nuevoStatus = "0"; // Sin procesar (pendiente total)
        } else if (sumPend.doubleValue() <= 0.0001) {
            nuevoStatus = "2"; // Procesada total
        } else {
            nuevoStatus = "1"; // Parcialmente procesada
        }

        double ratio = sumTotal.doubleValue() > 0 ? Math.min(1.0, sumPend.doubleValue() / sumTotal.doubleValue()) : 0.0;
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE saNotaEntregaVenta
                SET status = ?,
                    saldo = ROUND(total_neto * ?, 2),
                    co_us_mo = ?,
                    fe_us_mo = GETDATE()
                WHERE RTRIM(doc_num) = ? AND ISNULL(anulado, 0) = 0
                """)) {
            ps.setString(1, nuevoStatus);
            ps.setDouble(2, ratio);
            ps.setString(3, usr);
            ps.setString(4, notaNum);
            ps.executeUpdate();
        }
    }

    private int[] anularNotaEntregaYReintegrarStock(Connection conn, String notaNum, String usr, String maq, String motivo) throws SQLException {
        String notaRowguid;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT CAST(rowguid AS VARCHAR(40)) AS rg, ISNULL(anulado, 0) AS anulado "
                        + "FROM saNotaEntregaVenta WITH (UPDLOCK, ROWLOCK) WHERE RTRIM(doc_num) = ?")) {
            ps.setString(1, notaNum);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Nota de Entrega " + notaNum + " no encontrada.");
                if (rs.getBoolean("anulado")) throw new SQLException("Nota de Entrega " + notaNum + " ya está anulada.");
                notaRowguid = rs.getString("rg");
            }
        }

        // Reintegrar stock de cada renglón de la Nota de Entrega
        int stockCount = 0;
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT RTRIM(co_alma) AS co_alma, RTRIM(co_art) AS co_art,
                       RTRIM(co_uni) AS co_uni, ISNULL(total_art, 0) AS total_art
                FROM saNotaEntregaVentaReng
                WHERE RTRIM(doc_num) = ?
                """)) {
            ps.setString(1, notaNum);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    reintegrarStock(conn, rs.getString("co_alma"), rs.getString("co_art"),
                            rs.getString("co_uni"), rs.getBigDecimal("total_art"));
                    stockCount++;
                }
            }
        }

        // Reintegrar lotes en saLoteEntrada y eliminar registros de saLoteSalida ('NENT')
        int lotesCount = reintegrarLotesDeDocumento(conn, notaRowguid, "NENT");

        // Marcar saNotaEntregaVenta como anulada (dispara TrigEstado_saNotaEntregaVenta)
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE saNotaEntregaVenta
                SET anulado = 1,
                    saldo = 0,
                    status = '0',
                    co_us_mo = ?,
                    fe_us_mo = GETDATE()
                WHERE RTRIM(doc_num) = ?
                """)) {
            ps.setString(1, usr);
            ps.setString(2, notaNum);
            ps.executeUpdate();
        }

        insertarPista(conn, usr, "saNotaEntregaVenta", notaRowguid, maq,
                "[doc_num]=" + notaNum + "; [anulado]=False->True; [motivo]=" + motivo);

        return new int[]{stockCount, lotesCount};
    }

    private void reintegrarStock(Connection conn, String coAlma, String coArt, String coUni, BigDecimal cantidad) throws SQLException {
        if (cantidad == null || cantidad.doubleValue() <= 0) return;
        try (CallableStatement cs = conn.prepareCall("{call pStockActualizar(?, ?, ?, ?, ?, ?, ?)}")) {
            cs.setString(1, coAlma);
            cs.setString(2, coArt);
            cs.setString(3, coUni);
            cs.setBigDecimal(4, cantidad);
            cs.setString(5, "ACT");
            cs.setBoolean(6, true);  // @bSumarStock = 1 (devolver al almacén)
            cs.setBoolean(7, true);  // @bPermiteStockNegativo = 1
            cs.execute();
        }
    }

    private int reintegrarLotesDeDocumento(Connection conn, String headerRowguid, String tipoDoc) throws SQLException {
        String sqlLotes = "NENT".equalsIgnoreCase(tipoDoc)
                ? """
                  SELECT CAST(ls.Rowguid_Lote AS VARCHAR(40)) AS rg_lote,
                         RTRIM(ls.numero_lote) AS num_lote,
                         ISNULL(ls.cantidad, 0) AS cant
                  FROM saLoteSalida ls
                  INNER JOIN saNotaEntregaVentaReng r ON ls.rowguid_reng = r.rowguid
                  INNER JOIN saNotaEntregaVenta h ON r.doc_num = h.doc_num
                  WHERE h.rowguid = CAST(? AS UNIQUEIDENTIFIER) AND RTRIM(ls.tipo_doc) = 'NENT'
                  """
                : """
                  SELECT CAST(ls.Rowguid_Lote AS VARCHAR(40)) AS rg_lote,
                         RTRIM(ls.numero_lote) AS num_lote,
                         ISNULL(ls.cantidad, 0) AS cant
                  FROM saLoteSalida ls
                  INNER JOIN saFacturaVentaReng r ON ls.rowguid_reng = r.rowguid
                  INNER JOIN saFacturaVenta h ON r.doc_num = h.doc_num
                  WHERE h.rowguid = CAST(? AS UNIQUEIDENTIFIER) AND RTRIM(ls.tipo_doc) = 'FACT'
                  """;

        record LoteSal(String rgLote, String numLote, BigDecimal cant) {}
        List<LoteSal> lotes = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sqlLotes)) {
            ps.setString(1, headerRowguid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lotes.add(new LoteSal(rs.getString("rg_lote"), rs.getString("num_lote"), rs.getBigDecimal("cant")));
                }
            }
        }

        for (LoteSal l : lotes) {
            if (l.rgLote() == null || l.cant().doubleValue() <= 0) continue;
            try (CallableStatement cs = conn.prepareCall("{call pActualizarLote(?, ?, ?, ?, ?)}")) {
                cs.setString(1, l.rgLote());
                cs.setString(2, l.numLote());
                cs.setBigDecimal(3, l.cant());
                cs.setBoolean(4, true); // @bPermiteStockNegativo = 1
                cs.setBoolean(5, true); // @bSumarStock = 1 (reintegrar lote)
                cs.execute();
            }
        }

        if (!lotes.isEmpty()) {
            try (CallableStatement cs = conn.prepareCall("{call pEliminarLoteSalida(?, ?)}")) {
                cs.setString(1, headerRowguid);
                cs.setString(2, tipoDoc);
                cs.execute();
            }
        }
        return lotes.size();
    }

    private void insertarPista(Connection conn, String usr, String tablaOri, String rowguidOri, String maq, String campos) {
        try (CallableStatement cs = conn.prepareCall("{call pInsertarPista(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)}")) {
            cs.setString(1, usr);
            cs.setNull(2, Types.TIMESTAMP);
            cs.setString(3, "01");
            cs.setString(4, tablaOri);
            cs.setString(5, rowguidOri);
            cs.setString(6, "M");
            cs.setString(7, maq);
            cs.setString(8, campos);
            cs.setNull(9, Types.CHAR);
            cs.setNull(10, Types.CHAR);
            cs.setNull(11, Types.DECIMAL);
            cs.setNull(12, Types.VARCHAR);
            cs.execute();
        } catch (SQLException e) {
            logger.warn("No se pudo insertar registro en saPista para {}: {}", tablaOri, e.getMessage());
        }
    }
}
