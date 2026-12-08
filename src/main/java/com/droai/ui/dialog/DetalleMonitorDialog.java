package com.droai.ui.dialog;

import com.droai.dao.DevolucionDAO;
import com.droai.export.DevolucionVendedorExporter;
import com.droai.export.ExcelExporter;
import com.droai.model.DevolucionVendedorRow;
import com.droai.model.MatrizVentasRow;
import com.droai.model.ProductoDevueltoRow;
import com.droai.service.MonitorService.MonitorResult;
import com.droai.ui.components.Toast;
import com.droai.ui.print.DevolucionVendedorPrintRenderer;
import com.droai.ui.print.ProductoDevueltoPrintRenderer;
import com.droai.ui.util.IconHelper;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.border.LineBorder;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.List;

/**
 * Diálogo «Detalle» del Monitor Situacional.
 *
 * <p>Se abre al pulsar «Ver Más» en la tarjeta KPI de Monto Total.
 * Muestra las filas brutas (rawRows) organizadas en 6 pestañas con
 * tabla detallada, footer de totales y panel lateral de resumen.
 *
 * <p>Pestañas:
 * <ul>
 *   <li>Facturas — agrupación por documento</li>
 *   <li>Productos Facturados — detalle por renglón (pestaña principal)</li>
 *   <li>Devoluciones — placeholder</li>
 *   <li>Productos Devueltos — placeholder</li>
 *   <li>Remisiones — placeholder</li>
 *   <li>Productos Remitidos — placeholder</li>
 * </ul>
 */
public class DetalleMonitorDialog extends JDialog {

    // ── Paleta de colores DroAI ──
    private static final Color BG_DARK        = new Color(17, 21, 28);
    private static final Color BG_PANEL       = new Color(24, 28, 38);
    private static final Color BG_SECTION     = new Color(30, 35, 46);
    private static final Color BORDER         = new Color(55, 62, 80);
    private static final Color ACCENT         = new Color(42, 107, 255);
    private static final Color GREEN_ACCENT   = new Color(0, 210, 158);
    private static final Color TEXT_PRIMARY   = new Color(248, 250, 252);
    private static final Color TEXT_SECONDARY = new Color(148, 163, 184);
    private static final Color TABLE_BG       = new Color(24, 28, 38);
    private static final Color TABLE_ALT      = new Color(28, 33, 44);
    private static final Color TABLE_HEADER   = new Color(34, 40, 54);
    private static final Color BTN_GREEN_BG   = new Color(0, 180, 130);

    private final List<MatrizVentasRow> rawRows;
    private final boolean isBs;
    private final LocalDate fechaDesde;
    private final LocalDate fechaHasta;

    private JTabbedPane mainTabs;
    private final List<MatrizVentasRow> currentUnidadesValoresRows = new ArrayList<>();
    private JLabel lblUnidadesValoresSummary;

    // ── Estado de la pestaña Devoluciones por Vendedor ──
    private final List<DevolucionVendedorRow> allDevoluciones = new ArrayList<>();
    private final List<DevolucionVendedorRow> currentDevolucionesRows = new ArrayList<>();
    private final Set<Integer> devHeaderRowIndices = new HashSet<>();
    private final Set<Integer> devSubtotalRowIndices = new HashSet<>();
    private JComboBox<String> cmbDevVendedor;
    private JTextField txtDevBuscar;
    private JCheckBox chkDevAgrupar;
    private JCheckBox chkDevExcluirRefact;
    private JLabel lblDevSummary;
    private DefaultTableModel modelDevoluciones;
    private JTable tblDevoluciones;
    private boolean devolucionesCargando = false;

    // ── Estado de la pestaña Productos Devueltos ──
    private final List<ProductoDevueltoRow> allProductosDevueltos = new ArrayList<>();
    private final List<ProductoDevueltoRow> currentProductosDevueltosRows = new ArrayList<>();
    private JComboBox<String> cmbProdDevVendedor;
    private JComboBox<String> cmbProdDevProveedor;
    private JTextField txtProdDevBuscar;
    private JCheckBox chkProdDevAgrupar;
    private JCheckBox chkProdDevExcluirRefact;
    private JLabel lblProdDevSummary;
    private JTable tblProductosDevueltos;
    private int currentProdDevAgrupadosCount = 0;

    // ── Labels del footer (se actualizan al cambiar pestaña) ──
    private JLabel lblRegistros;
    private JLabel lblTotalMonto;
    private JLabel lblTotalCosto;

    // ── Número formateador ──
    private static final NumberFormat NF;
    static {
        NF = NumberFormat.getNumberInstance(Locale.of("es", "VE"));
        NF.setMinimumFractionDigits(2);
        NF.setMaximumFractionDigits(2);
    }

    private static final NumberFormat NF_INT;
    static {
        NF_INT = NumberFormat.getNumberInstance(Locale.of("es", "VE"));
        NF_INT.setMaximumFractionDigits(0);
    }

    public DetalleMonitorDialog(Frame owner, MonitorResult result) {
        this(owner, result, true, null, null);
    }

    public DetalleMonitorDialog(Frame owner, MonitorResult result, boolean isBs) {
        this(owner, result, isBs, null, null);
    }

    public DetalleMonitorDialog(Frame owner, MonitorResult result, boolean isBs,
                                LocalDate fechaDesde, LocalDate fechaHasta) {
        super(owner, "Detalle", true);
        this.rawRows = result.rawRows();
        this.isBs = isBs;

        LocalDate[] inferred = inferDateRange(rawRows);
        this.fechaDesde = fechaDesde != null ? fechaDesde : inferred[0];
        this.fechaHasta = fechaHasta != null ? fechaHasta : inferred[1];

        IconHelper.applyAppIcon(this);

        setSize(1260, 760);
        setMinimumSize(new Dimension(940, 560));
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new MigLayout(
                "insets 0, fill, wrap",
                "[grow]",
                "[]0[grow]0[]"
        )) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                GradientPaint gp = new GradientPaint(0, 0, BG_DARK, 0, getHeight(), BG_PANEL);
                g2.setPaint(gp);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        root.setOpaque(false);

        root.add(buildTitleBar(), "growx, h 48!");
        root.add(buildCentralContent(), "grow");
        root.add(buildFooter(), "growx, h 52!");

        setContentPane(root);
        cargarDevolucionesAsync();
    }

    private static LocalDate[] inferDateRange(List<MatrizVentasRow> rows) {
        LocalDate min = null, max = null;
        if (rows != null) {
            for (MatrizVentasRow r : rows) {
                if (r.getFecha() != null && r.getFecha().length() >= 10) {
                    try {
                        LocalDate d = LocalDate.parse(r.getFecha().substring(0, 10));
                        if (min == null || d.isBefore(min)) min = d;
                        if (max == null || d.isAfter(max)) max = d;
                    } catch (Exception ignored) {}
                }
            }
        }
        if (min == null) min = LocalDate.now().withDayOfMonth(1);
        if (max == null) max = LocalDate.now();
        return new LocalDate[]{min, max};
    }

    // ═══════════════════════════════════════════════════════════════
    //  TITLE BAR
    // ═══════════════════════════════════════════════════════════════

    private JPanel buildTitleBar() {
        JPanel bar = new JPanel(new MigLayout("insets 10 20 10 20, fillx", "[]push[]", "[]"));
        bar.setBackground(ACCENT);

        JLabel icon = new JLabel("📋");
        icon.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 18));
        bar.add(icon, "split 2, gapright 8");

        JLabel title = new JLabel("Detalle");
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        title.setForeground(Color.WHITE);
        bar.add(title);

        JButton btnClose = new JButton("✕");
        btnClose.setFont(new Font("Segoe UI", Font.BOLD, 16));
        btnClose.setForeground(Color.WHITE);
        btnClose.setContentAreaFilled(false);
        btnClose.setBorderPainted(false);
        btnClose.setFocusPainted(false);
        btnClose.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnClose.addActionListener(e -> dispose());
        btnClose.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                btnClose.setForeground(new Color(255, 100, 100));
            }
            @Override
            public void mouseExited(MouseEvent e) {
                btnClose.setForeground(Color.WHITE);
            }
        });
        bar.add(btnClose);

        return bar;
    }

    // ═══════════════════════════════════════════════════════════════
    //  CENTRAL CONTENT: Tabs + Sidebar
    // ═══════════════════════════════════════════════════════════════

    private JPanel buildCentralContent() {
        JPanel central = new JPanel(new MigLayout(
                "insets 0, fill, gap 0",
                "[grow]0[140!]",
                "[grow]"
        ));
        central.setOpaque(false);

        // ── Left: Tabbed Pane ──
        JTabbedPane tabs = buildTabbedPane();
        central.add(tabs, "grow");

        // ── Right: Sidebar ──
        central.add(buildSidebar(), "grow");

        return central;
    }

    // ═══════════════════════════════════════════════════════════════
    //  TABBED PANE
    // ═══════════════════════════════════════════════════════════════

    private JTabbedPane buildTabbedPane() {
        mainTabs = new JTabbedPane(JTabbedPane.TOP);
        mainTabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        mainTabs.setOpaque(false);
        mainTabs.setBackground(BG_SECTION);
        mainTabs.setForeground(TEXT_PRIMARY);

        // Tab 1: Facturas
        mainTabs.addTab("Facturas", buildFacturasTab());

        // Tab 2: Productos Facturados (main)
        mainTabs.addTab("Productos Facturados", buildProductosFacturadosTab());

        // Tab 3: Unidades/Valores
        mainTabs.addTab("Unidades/Valores", buildUnidadesValoresTab());

        // Tab 4: Devoluciones por Vendedor
        mainTabs.addTab("Devoluciones", buildDevolucionesTab());

        // Tab 5: Productos Devueltos
        mainTabs.addTab("Productos Devueltos", buildProductosDevueltosTab());

        // Tab 6–7: Placeholders
        mainTabs.addTab("Remisiones", buildPlaceholderTab("Remisiones"));
        mainTabs.addTab("Productos Remitidos", buildPlaceholderTab("Productos Remitidos"));

        // Default: Productos Facturados
        mainTabs.setSelectedIndex(1);

        // Update footer counts on tab change
        mainTabs.addChangeListener(e -> updateFooterForTab(mainTabs.getSelectedIndex()));

        return mainTabs;
    }

    // ── Tab: Facturas ──

    private JScrollPane buildFacturasTab() {
        // Agrupa rawRows por número de factura
        Map<String, double[]> facturaMap = new LinkedHashMap<>();
        // value: [monto, costo, renglones]

        for (MatrizVentasRow row : rawRows) {
            String num = row.getNumero() != null ? row.getNumero().trim() : "—";
            double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
            facturaMap.computeIfAbsent(num, k -> new double[3]);
            double[] acum = facturaMap.get(num);
            acum[0] += row.getRenglonDg() / divFactor;   // monto neto
            acum[1] += (row.getCostoVenta() * row.getCantidad()) / divFactor; // costo
            acum[2] += 1;                                                    // renglones
        }

        String[] cols = {"Numero", "Renglones", "Monto Total", "Costo Total"};
        Object[][] data = new Object[facturaMap.size()][4];
        int i = 0;
        for (Map.Entry<String, double[]> entry : facturaMap.entrySet()) {
            data[i][0] = entry.getKey();
            data[i][1] = (int) entry.getValue()[2];
            data[i][2] = entry.getValue()[0];
            data[i][3] = entry.getValue()[1];
            i++;
        }

        DefaultTableModel model = new DefaultTableModel(data, cols) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
            @Override
            public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 1 -> Integer.class;
                    case 2, 3 -> Double.class;
                    default -> String.class;
                };
            }
        };

        JTable table = createStyledTable(model);
        table.getColumnModel().getColumn(0).setPreferredWidth(140);
        table.getColumnModel().getColumn(1).setPreferredWidth(80);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);
        table.getColumnModel().getColumn(3).setPreferredWidth(160);

        return wrapTableInScroll(table);
    }

    // ── Tab: Productos Facturados ──

    private JScrollPane buildProductosFacturadosTab() {
        String[] cols = {
                "Numero", "Mes", "Reng", "Codigo", "Descripcion", "Cantidad",
                "Precio", "Desc.%", "Total Reng.", "Costo", "Grupo", "Des.Grupo", "SubGr."
        };

        Object[][] data = new Object[rawRows.size()][13];
        for (int i = 0; i < rawRows.size(); i++) {
            MatrizVentasRow r = rawRows.get(i);
            double divFactor = isBs ? 1.0 : (r.getTasa() > 0 ? r.getTasa() : 1.0);
            data[i][0]  = r.getNumero() != null ? r.getNumero().trim() : "";
            data[i][1]  = r.getMes();
            data[i][2]  = i + 1;  // Renglón secuencial visible
            data[i][3]  = r.getCodigoArt() != null ? r.getCodigoArt().trim() : "";
            data[i][4]  = r.getDescripcion() != null ? r.getDescripcion().trim() : "";
            data[i][5]  = r.getCantidad();
            data[i][6]  = r.getPrecio() / divFactor;
            data[i][7]  = r.getDescPct();
            data[i][8]  = r.getRenglonDg() / divFactor;
            data[i][9]  = r.getCostoVenta() / divFactor;
            data[i][10] = r.getCodLinea() != null ? r.getCodLinea().trim() : "";
            data[i][11] = r.getLinea() != null ? r.getLinea().trim() : "";
            data[i][12] = r.getCodSub() != null ? r.getCodSub().trim() : "";
        }

        DefaultTableModel model = new DefaultTableModel(data, cols) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
            @Override
            public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 2 -> Integer.class;
                    case 5, 6, 7, 8, 9 -> Double.class;
                    default -> String.class;
                };
            }
        };

        JTable table = createStyledTable(model);
        // Ajustar anchos de columna
        int[] widths = {90, 85, 40, 60, 240, 55, 70, 55, 80, 65, 55, 120, 55};
        for (int c = 0; c < widths.length && c < table.getColumnCount(); c++) {
            table.getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        }

        return wrapTableInScroll(table);
    }

    // ── Tab: Unidades/Valores por Proveedor ──

    private JPanel buildUnidadesValoresTab() {
        JPanel panel = new JPanel(new MigLayout("insets 8, fill, wrap", "[grow]", "[]8[grow]"));
        panel.setBackground(BG_PANEL);

        // Panel de filtro superior
        JPanel filterPanel = new JPanel(new MigLayout("insets 4 8 4 8, fillx", "[]8[280!]16[]16[grow, right]", "[]"));
        filterPanel.setBackground(BG_SECTION);
        filterPanel.setBorder(BorderFactory.createLineBorder(BORDER, 1));

        JLabel lblProv = new JLabel("🏢 Proveedor:");
        lblProv.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblProv.setForeground(TEXT_PRIMARY);
        filterPanel.add(lblProv);

        // Obtener proveedores únicos de rawRows
        Map<String, String> provMap = new TreeMap<>(); // cod -> desc
        for (MatrizVentasRow r : rawRows) {
            String cod = r.getCodProveedor() != null ? r.getCodProveedor().trim() : "";
            String nom = r.getNombreProveedor() != null ? r.getNombreProveedor().trim() : "";
            if (!cod.isEmpty() || !nom.isEmpty()) {
                provMap.putIfAbsent(cod.isEmpty() ? nom : cod, nom.isEmpty() ? cod : nom);
            }
        }

        JComboBox<String> cmbProv = new JComboBox<>();
        cmbProv.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbProv.addItem("— Todos los Proveedores (" + provMap.size() + ") —");
        for (Map.Entry<String, String> entry : provMap.entrySet()) {
            cmbProv.addItem("[" + entry.getKey() + "] " + entry.getValue());
        }
        filterPanel.add(cmbProv, "w 280!");

        JTextField txtSearch = new JTextField();
        txtSearch.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        filterPanel.add(txtSearch, "w 220!");

        lblUnidadesValoresSummary = new JLabel("");
        lblUnidadesValoresSummary.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblUnidadesValoresSummary.setForeground(GREEN_ACCENT);
        filterPanel.add(lblUnidadesValoresSummary, "right");

        panel.add(filterPanel, "growx");

        // Columnas de la tabla de Unidades/Valores (19 columnas)
        String[] cols = {
                "Numero", "Mes", "Fecha", "Proveedor", "Cod Cliente", "Rif", "Razon Social",
                "Grupo", "Condicion de Pago", "Origen", "Nombre Vendedor", "Usuario Web", "Zona", "Ciudad", "Cod Prov", "Cod Art",
                "Descripcion Art", "Cantidad", "Total Renglon"
        };

        DefaultTableModel model = new DefaultTableModel(new Object[0][19], cols) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
            @Override
            public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 17, 18 -> Double.class;
                    default -> String.class;
                };
            }
        };

        JTable table = createStyledTable(model);
        int[] widths = {85, 95, 80, 160, 85, 95, 180, 120, 130, 110, 140, 180, 90, 90, 85, 75, 220, 65, 95};
        for (int c = 0; c < widths.length && c < table.getColumnCount(); c++) {
            table.getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        }

        JScrollPane scroll = wrapTableInScroll(table);
        panel.add(scroll, "grow");

        // Listener de filtrado
        Runnable applyFilter = () -> {
            String selProv = (String) cmbProv.getSelectedItem();
            String query = txtSearch.getText().trim().toLowerCase();

            String targetCod = null;
            if (selProv != null && selProv.startsWith("[")) {
                int endIdx = selProv.indexOf("]");
                if (endIdx > 1) {
                    targetCod = selProv.substring(1, endIdx).trim();
                }
            }

            currentUnidadesValoresRows.clear();
            double sumCant = 0;
            double sumVal = 0;

            for (MatrizVentasRow r : rawRows) {
                String rCodProv = r.getCodProveedor() != null ? r.getCodProveedor().trim() : "";
                String rNomProv = r.getNombreProveedor() != null ? r.getNombreProveedor().trim() : "";

                if (targetCod != null) {
                    boolean matchProv = rCodProv.equalsIgnoreCase(targetCod) || rNomProv.equalsIgnoreCase(targetCod);
                    if (!matchProv) continue;
                }

                if (!query.isEmpty()) {
                    String num = r.getNumero() != null ? r.getNumero().toLowerCase() : "";
                    String art = r.getCodigoArt() != null ? r.getCodigoArt().toLowerCase() : "";
                    String desc = r.getDescripcion() != null ? r.getDescripcion().toLowerCase() : "";
                    String prov = rNomProv.toLowerCase();
                    String codCli = r.getCodCliente() != null ? r.getCodCliente().toLowerCase() : "";
                    String condPago = r.getCondicionPago() != null ? r.getCondicionPago().toLowerCase() : "";
                    String client = r.getNombreRazonSocial() != null ? r.getNombreRazonSocial().toLowerCase() : "";
                    String grupo = r.getGrupoCliente() != null ? r.getGrupoCliente().toLowerCase() : "";
                    String origen = r.getOrigen() != null ? r.getOrigen().toLowerCase() : "";
                    String usuarioWeb = r.getUsuarioWeb() != null ? r.getUsuarioWeb().toLowerCase() : "";
                    if (!num.contains(query) && !art.contains(query) && !desc.contains(query)
                            && !prov.contains(query) && !client.contains(query)
                            && !codCli.contains(query) && !condPago.contains(query)
                            && !grupo.contains(query) && !origen.contains(query)
                            && !usuarioWeb.contains(query)) {
                        continue;
                    }
                }

                currentUnidadesValoresRows.add(r);
                double divFactor = isBs ? 1.0 : (r.getTasa() > 0 ? r.getTasa() : 1.0);
                sumCant += r.getCantidad();
                sumVal += r.getRenglonDg() / divFactor;
            }

            // Ordenar los registros por Fecha ascendente y Numero ascendente
            currentUnidadesValoresRows.sort((a, b) -> {
                int c = Objects.toString(a.getFecha(), "").compareTo(Objects.toString(b.getFecha(), ""));
                if (c != 0) return c;
                return Objects.toString(a.getNumero(), "").compareTo(Objects.toString(b.getNumero(), ""));
            });

            // Actualizar modelo de tabla
            model.setRowCount(0);
            for (MatrizVentasRow r : currentUnidadesValoresRows) {
                double divFactor = isBs ? 1.0 : (r.getTasa() > 0 ? r.getTasa() : 1.0);
                model.addRow(new Object[]{
                        r.getNumero() != null ? r.getNumero().trim() : "",
                        r.getMes(),
                        r.getFecha() != null ? r.getFecha().trim() : "",
                        r.getNombreProveedor() != null ? r.getNombreProveedor().trim() : "",
                        r.getCodCliente() != null ? r.getCodCliente().trim() : "",
                        r.getCiRif() != null ? r.getCiRif().trim() : "",
                        r.getNombreRazonSocial() != null ? r.getNombreRazonSocial().trim() : "",
                        r.getGrupoCliente() != null ? r.getGrupoCliente().trim() : "",
                        r.getCondicionPago() != null ? r.getCondicionPago().trim() : "",
                        r.getOrigen() != null ? r.getOrigen().trim() : "",
                        r.getNombreVendedor() != null ? r.getNombreVendedor().trim() : "",
                        r.getUsuarioWeb() != null ? r.getUsuarioWeb().trim() : "",
                        r.getZona() != null ? r.getZona().trim() : "",
                        r.getCiudad() != null ? r.getCiudad().trim() : "",
                        r.getCodProv() != null ? r.getCodProv().trim() : "",
                        r.getCodigoArt() != null ? r.getCodigoArt().trim() : "",
                        r.getDescripcion() != null ? r.getDescripcion().trim() : "",
                        r.getCantidad(),
                        r.getRenglonDg() / divFactor
                });
            }

            String prefix = isBs ? "Bs " : "$ ";
            lblUnidadesValoresSummary.setText(String.format("Unidades: %s  |  Valores: %s%s",
                    NF_INT.format(sumCant), prefix, NF.format(sumVal)));

            if (mainTabs != null && mainTabs.getSelectedIndex() == 2) {
                updateFooterForTab(2);
            }
        };

        cmbProv.addActionListener(e -> applyFilter.run());
        txtSearch.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { applyFilter.run(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { applyFilter.run(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { applyFilter.run(); }
        });

        // Ejecución inicial
        applyFilter.run();

        return panel;
    }

    // ── Tab: Devoluciones de Clientes por Vendedor ──

    private JPanel buildDevolucionesTab() {
        JPanel panel = new JPanel(new MigLayout("insets 8, fill, wrap", "[grow]", "[]8[grow]"));
        panel.setBackground(BG_PANEL);

        JPanel filterPanel = new JPanel(new MigLayout("insets 5 8 5 8, fillx", "[]6[200!]10[170!]10[]10[]10[grow, right]", "[]"));
        filterPanel.setBackground(BG_SECTION);
        filterPanel.setBorder(BorderFactory.createLineBorder(BORDER, 1));

        JLabel lblVen = new JLabel("👤 Vendedor:");
        lblVen.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        lblVen.setForeground(TEXT_PRIMARY);
        filterPanel.add(lblVen);

        cmbDevVendedor = new JComboBox<>();
        cmbDevVendedor.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbDevVendedor.addItem("— Todos los Vendedores —");
        filterPanel.add(cmbDevVendedor, "w 200!");

        txtDevBuscar = new JTextField();
        txtDevBuscar.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtDevBuscar.putClientProperty("JTextField.placeholderText", "Buscar N° dev, factura, control, cliente...");
        filterPanel.add(txtDevBuscar, "w 170!");

        chkDevAgrupar = new JCheckBox("Subtotales por Vendedor", true);
        chkDevAgrupar.setOpaque(false);
        chkDevAgrupar.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkDevAgrupar.setForeground(TEXT_PRIMARY);
        filterPanel.add(chkDevAgrupar);

        chkDevExcluirRefact = new JCheckBox("Excluir Refacturaciones (B/R)", true);
        chkDevExcluirRefact.setOpaque(false);
        chkDevExcluirRefact.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkDevExcluirRefact.setForeground(TEXT_PRIMARY);
        chkDevExcluirRefact.setToolTipText("Excluye devoluciones administrativas por refacturación (pedido hermano con letra B/R y factura nueva vigente).");
        filterPanel.add(chkDevExcluirRefact);

        lblDevSummary = new JLabel("⏳ Cargando devoluciones...");
        lblDevSummary.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblDevSummary.setForeground(GREEN_ACCENT);
        filterPanel.add(lblDevSummary, "right");

        panel.add(filterPanel, "growx");

        String[] cols = {
                "Vendedor", "Número", "Emisión", "Cód. Cliente", "Cliente",
                "N° Control", "Venc.", "N° Factura", "Fecha Factura", "Unidades",
                "Neto (" + (isBs ? "Bs" : "$") + ")"
        };

        modelDevoluciones = new DefaultTableModel(new Object[0][11], cols) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
            @Override
            public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 9, 10 -> Double.class;
                    default -> String.class;
                };
            }
        };

        tblDevoluciones = createStyledTable(modelDevoluciones);
        int[] widths = {175, 92, 82, 85, 235, 88, 82, 98, 86, 72, 115};
        for (int c = 0; c < widths.length && c < tblDevoluciones.getColumnCount(); c++) {
            tblDevoluciones.getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        }

        // Renderer personalizado que resalta filas de encabezado y subtotal por vendedor
        DefaultTableCellRenderer devCellRenderer = new DefaultTableCellRenderer() {
            private final Color BG_GROUP = new Color(30, 58, 95);
            private final Color BG_SUBTOTAL = new Color(20, 48, 56);
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus,
                                                           int row, int column) {
                int modelRow = table.convertRowIndexToModel(row);
                boolean isHeaderRow = devHeaderRowIndices.contains(modelRow);
                boolean isSubRow = devSubtotalRowIndices.contains(modelRow);

                Object displayVal = value;
                if (value instanceof Number num) {
                    if (isHeaderRow) {
                        displayVal = "";
                    } else if (column == 9) {
                        displayVal = NF_INT.format(num.doubleValue());
                    } else {
                        displayVal = NF.format(num.doubleValue());
                    }
                }

                Component c = super.getTableCellRendererComponent(table, displayVal, isSelected, hasFocus, row, column);
                if (column == 9 || column == 10) {
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else if (column == 1 || column == 2 || column == 3 || column == 5 || column == 6 || column == 7 || column == 8) {
                    setHorizontalAlignment(SwingConstants.CENTER);
                } else {
                    setHorizontalAlignment(SwingConstants.LEFT);
                }

                if (isHeaderRow) {
                    setFont(table.getFont().deriveFont(Font.BOLD));
                    if (!isSelected) {
                        c.setBackground(BG_GROUP);
                        c.setForeground(new Color(147, 197, 253));
                    }
                } else if (isSubRow) {
                    setFont(table.getFont().deriveFont(Font.BOLD));
                    if (!isSelected) {
                        c.setBackground(BG_SUBTOTAL);
                        c.setForeground(GREEN_ACCENT);
                    }
                } else {
                    setFont(table.getFont().deriveFont(Font.PLAIN));
                    if (!isSelected) {
                        c.setBackground(row % 2 == 0 ? TABLE_BG : TABLE_ALT);
                        c.setForeground(TEXT_PRIMARY);
                    }
                }
                return c;
            }
        };

        for (int c = 0; c < tblDevoluciones.getColumnCount(); c++) {
            tblDevoluciones.getColumnModel().getColumn(c).setCellRenderer(devCellRenderer);
        }

        cmbDevVendedor.addActionListener(e -> aplicarFiltroDevoluciones());
        chkDevAgrupar.addActionListener(e -> aplicarFiltroDevoluciones());
        chkDevExcluirRefact.addActionListener(e -> aplicarFiltroDevoluciones());
        txtDevBuscar.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroDevoluciones(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroDevoluciones(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroDevoluciones(); }
        });

        panel.add(wrapTableInScroll(tblDevoluciones), "grow");
        return panel;
    }

    private void cargarDevolucionesAsync() {
        devolucionesCargando = true;
        new SwingWorker<Object[], Void>() {
            @Override
            protected Object[] doInBackground() throws Exception {
                DevolucionDAO dao = new DevolucionDAO();
                List<DevolucionVendedorRow> devs = dao.fetchDevolucionesPorVendedor(fechaDesde, fechaHasta);
                List<ProductoDevueltoRow> prods = dao.fetchProductosDevueltos(fechaDesde, fechaHasta);
                return new Object[]{devs, prods};
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void done() {
                devolucionesCargando = false;
                try {
                    Object[] res = get();
                    allDevoluciones.clear();
                    allDevoluciones.addAll((List<DevolucionVendedorRow>) res[0]);
                    poblarComboVendedoresDevoluciones();
                    aplicarFiltroDevoluciones();

                    allProductosDevueltos.clear();
                    allProductosDevueltos.addAll((List<ProductoDevueltoRow>) res[1]);
                    poblarCombosProductosDevueltos();
                    aplicarFiltroProductosDevueltos();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    if (lblDevSummary != null) {
                        lblDevSummary.setText("Error cargando devoluciones: " + cause.getMessage());
                    }
                    if (lblProdDevSummary != null) {
                        lblProdDevSummary.setText("Error cargando productos devueltos: " + cause.getMessage());
                    }
                    ex.printStackTrace();
                }
            }
        }.execute();
    }

    private void poblarComboVendedoresDevoluciones() {
        if (cmbDevVendedor == null) return;
        Map<String, String> vens = new TreeMap<>();
        for (DevolucionVendedorRow r : allDevoluciones) {
            String key = r.getCoVen().isEmpty() ? "S/V" : r.getCoVen();
            vens.putIfAbsent(key, r.getVenDes().isEmpty() ? key : r.getVenDes());
        }
        cmbDevVendedor.removeAllItems();
        cmbDevVendedor.addItem("— Todos los Vendedores (" + vens.size() + ") —");
        for (Map.Entry<String, String> e : vens.entrySet()) {
            cmbDevVendedor.addItem("[" + e.getKey() + "] " + e.getValue());
        }
    }

    private void aplicarFiltroDevoluciones() {
        if (modelDevoluciones == null || devolucionesCargando) return;

        String selVen = cmbDevVendedor != null ? (String) cmbDevVendedor.getSelectedItem() : null;
        String targetCoVen = null;
        if (selVen != null && selVen.startsWith("[")) {
            int idx = selVen.indexOf(']');
            if (idx > 1) targetCoVen = selVen.substring(1, idx).trim();
        }
        String query = txtDevBuscar != null ? txtDevBuscar.getText().trim().toLowerCase() : "";
        boolean agrupar = chkDevAgrupar != null && chkDevAgrupar.isSelected();
        boolean excluirRefact = chkDevExcluirRefact == null || chkDevExcluirRefact.isSelected();

        currentDevolucionesRows.clear();
        double totalUds = 0;
        double totalNeto = 0;
        int refactExcluidas = 0;

        for (DevolucionVendedorRow r : allDevoluciones) {
            if (excluirRefact && r.isRefacturacion()) {
                refactExcluidas++;
                continue;
            }
            if (targetCoVen != null && !r.getCoVen().equalsIgnoreCase(targetCoVen)) {
                continue;
            }
            if (!query.isEmpty()) {
                String hay = (r.getVendedorDisplay() + " " + r.getNumero() + " " + r.getCoCli() + " "
                        + r.getCliDes() + " " + r.getNumControl() + " " + r.getDocumentoOrigenDisplay() + " "
                        + r.getFechaEmision() + " " + r.getFechaFactura()).toLowerCase();
                if (!hay.contains(query)) continue;
            }
            currentDevolucionesRows.add(r);
            totalUds += r.getUnidades();
            totalNeto += r.getMontoNeto(isBs);
        }

        // Si está agrupado con subtotales, desactivar sorter para mantener el orden de bloques
        tblDevoluciones.setAutoCreateRowSorter(!agrupar);
        if (agrupar) {
            tblDevoluciones.setRowSorter(null);
        }

        devHeaderRowIndices.clear();
        devSubtotalRowIndices.clear();
        modelDevoluciones.setRowCount(0);

        if (agrupar) {
            Map<String, List<DevolucionVendedorRow>> porVen = new LinkedHashMap<>();
            for (DevolucionVendedorRow r : currentDevolucionesRows) {
                porVen.computeIfAbsent(r.getVendedorDisplay(), k -> new ArrayList<>()).add(r);
            }
            for (Map.Entry<String, List<DevolucionVendedorRow>> e : porVen.entrySet()) {
                devHeaderRowIndices.add(modelDevoluciones.getRowCount());
                modelDevoluciones.addRow(new Object[]{
                        "▸ " + e.getKey() + " (" + e.getValue().size() + ")",
                        "", "", "", "", "", "", "", "", null, null
                });
                double subUds = 0;
                double subNeto = 0;
                for (DevolucionVendedorRow r : e.getValue()) {
                    double val = r.getMontoNeto(isBs);
                    subUds += r.getUnidades();
                    subNeto += val;
                    modelDevoluciones.addRow(new Object[]{
                            r.getVendedorDisplay(),
                            r.getNumero(),
                            r.getFechaEmision(),
                            r.getCoCli(),
                            r.getCliDes(),
                            r.getNumControl(),
                            r.getFechaVencimiento(),
                            r.getDocumentoOrigenDisplay(),
                            r.getFechaFactura(),
                            r.getUnidades(),
                            val
                    });
                }
                devSubtotalRowIndices.add(modelDevoluciones.getRowCount());
                modelDevoluciones.addRow(new Object[]{
                        "", "", "", "", "Total del Vendedor: " + e.getKey(),
                        "", "", "", "", subUds, subNeto
                });
            }
        } else {
            for (DevolucionVendedorRow r : currentDevolucionesRows) {
                modelDevoluciones.addRow(new Object[]{
                        r.getVendedorDisplay(),
                        r.getNumero(),
                        r.getFechaEmision(),
                        r.getCoCli(),
                        r.getCliDes(),
                        r.getNumControl(),
                        r.getFechaVencimiento(),
                        r.getDocumentoOrigenDisplay(),
                        r.getFechaFactura(),
                        r.getUnidades(),
                        r.getMontoNeto(isBs)
                });
            }
        }

        String prefix = isBs ? "Bs " : "$ ";
        if (lblDevSummary != null) {
            String refTxt = refactExcluidas > 0 ? "  |  " + refactExcluidas + " refact. (B/R) excluidas" : "";
            lblDevSummary.setText(String.format("Docs: %s  |  Unidades: %s  |  Neto: %s%s%s",
                    NF_INT.format(currentDevolucionesRows.size()),
                    NF_INT.format(totalUds), prefix, NF.format(totalNeto), refTxt));
        }
        if (mainTabs != null && mainTabs.getSelectedIndex() == 3) {
            updateFooterForTab(3);
        }
    }

    // ── Tab: Productos Devueltos ──

    private JPanel buildProductosDevueltosTab() {
        JPanel panel = new JPanel(new MigLayout("insets 8, fill, wrap", "[grow]", "[]8[grow]"));
        panel.setBackground(BG_PANEL);

        JPanel filterPanel = new JPanel(new MigLayout("insets 5 8 5 8, fillx",
                "[]4[150!]6[]4[150!]6[145!]6[]6[]6[grow, right]", "[]"));
        filterPanel.setBackground(BG_SECTION);
        filterPanel.setBorder(BorderFactory.createLineBorder(BORDER, 1));

        JLabel lblVen = new JLabel("👤 Vendedor:");
        lblVen.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        lblVen.setForeground(TEXT_PRIMARY);
        filterPanel.add(lblVen);

        cmbProdDevVendedor = new JComboBox<>();
        cmbProdDevVendedor.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbProdDevVendedor.addItem("— Todos —");
        filterPanel.add(cmbProdDevVendedor, "w 150!");

        JLabel lblProv = new JLabel("🏢 Proveedor:");
        lblProv.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        lblProv.setForeground(TEXT_PRIMARY);
        filterPanel.add(lblProv);

        cmbProdDevProveedor = new JComboBox<>();
        cmbProdDevProveedor.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbProdDevProveedor.addItem("— Todos —");
        filterPanel.add(cmbProdDevProveedor, "w 150!");

        txtProdDevBuscar = new JTextField();
        txtProdDevBuscar.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtProdDevBuscar.putClientProperty("JTextField.placeholderText", "Artículo, cliente, factura...");
        filterPanel.add(txtProdDevBuscar, "w 145!");

        chkProdDevAgrupar = new JCheckBox("Agrupar Producto", false);
        chkProdDevAgrupar.setOpaque(false);
        chkProdDevAgrupar.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkProdDevAgrupar.setForeground(TEXT_PRIMARY);
        filterPanel.add(chkProdDevAgrupar);

        chkProdDevExcluirRefact = new JCheckBox("Excluir Refact. (B/R)", true);
        chkProdDevExcluirRefact.setOpaque(false);
        chkProdDevExcluirRefact.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkProdDevExcluirRefact.setForeground(TEXT_PRIMARY);
        chkProdDevExcluirRefact.setToolTipText("Excluye productos de devoluciones administrativas por refacturación (pedido hermano B/R).");
        filterPanel.add(chkProdDevExcluirRefact);

        lblProdDevSummary = new JLabel("⏳ Cargando productos devueltos...");
        lblProdDevSummary.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblProdDevSummary.setForeground(GREEN_ACCENT);
        filterPanel.add(lblProdDevSummary, "right");

        panel.add(filterPanel, "growx");

        tblProductosDevueltos = createStyledTable(new DefaultTableModel());
        cmbProdDevVendedor.addActionListener(e -> aplicarFiltroProductosDevueltos());
        cmbProdDevProveedor.addActionListener(e -> aplicarFiltroProductosDevueltos());
        chkProdDevAgrupar.addActionListener(e -> aplicarFiltroProductosDevueltos());
        chkProdDevExcluirRefact.addActionListener(e -> aplicarFiltroProductosDevueltos());
        txtProdDevBuscar.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroProductosDevueltos(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroProductosDevueltos(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { aplicarFiltroProductosDevueltos(); }
        });

        panel.add(wrapTableInScroll(tblProductosDevueltos), "grow");
        return panel;
    }

    private void poblarCombosProductosDevueltos() {
        if (cmbProdDevVendedor != null) {
            Map<String, String> vens = new TreeMap<>();
            for (ProductoDevueltoRow r : allProductosDevueltos) {
                String k = r.getCoVen().isEmpty() ? "S/V" : r.getCoVen();
                vens.putIfAbsent(k, r.getVenDes().isEmpty() ? k : r.getVenDes());
            }
            cmbProdDevVendedor.removeAllItems();
            cmbProdDevVendedor.addItem("— Todos (" + vens.size() + ") —");
            for (var e : vens.entrySet()) {
                cmbProdDevVendedor.addItem("[" + e.getKey() + "] " + e.getValue());
            }
        }
        if (cmbProdDevProveedor != null) {
            Map<String, String> provs = new TreeMap<>();
            for (ProductoDevueltoRow r : allProductosDevueltos) {
                if (!r.getCoProv().isEmpty() || !r.getProveedor().isEmpty()) {
                    String k = r.getCoProv().isEmpty() ? r.getProveedor() : r.getCoProv();
                    provs.putIfAbsent(k, r.getProveedor().isEmpty() ? k : r.getProveedor());
                }
            }
            cmbProdDevProveedor.removeAllItems();
            cmbProdDevProveedor.addItem("— Todos (" + provs.size() + ") —");
            for (var e : provs.entrySet()) {
                cmbProdDevProveedor.addItem("[" + e.getKey() + "] " + e.getValue());
            }
        }
    }

    private void aplicarFiltroProductosDevueltos() {
        if (tblProductosDevueltos == null || devolucionesCargando) return;

        String selVen = cmbProdDevVendedor != null ? (String) cmbProdDevVendedor.getSelectedItem() : null;
        String targetVen = null;
        if (selVen != null && selVen.startsWith("[")) {
            int idx = selVen.indexOf(']');
            if (idx > 1) targetVen = selVen.substring(1, idx).trim();
        }
        String selProv = cmbProdDevProveedor != null ? (String) cmbProdDevProveedor.getSelectedItem() : null;
        String targetProv = null;
        if (selProv != null && selProv.startsWith("[")) {
            int idx = selProv.indexOf(']');
            if (idx > 1) targetProv = selProv.substring(1, idx).trim();
        }
        String query = txtProdDevBuscar != null ? txtProdDevBuscar.getText().trim().toLowerCase() : "";
        boolean agrupar = chkProdDevAgrupar != null && chkProdDevAgrupar.isSelected();
        boolean excluirRefact = chkProdDevExcluirRefact == null || chkProdDevExcluirRefact.isSelected();

        currentProductosDevueltosRows.clear();
        double sumUds = 0;
        double sumNeto = 0;

        for (ProductoDevueltoRow r : allProductosDevueltos) {
            if (excluirRefact && r.isRefacturacion()) continue;
            if (targetVen != null && !r.getCoVen().equalsIgnoreCase(targetVen)) continue;
            if (targetProv != null && !r.getCoProv().equalsIgnoreCase(targetProv) && !r.getProveedor().equalsIgnoreCase(targetProv)) continue;
            if (!query.isEmpty()) {
                String hay = (r.getCoArt() + " " + r.getArtDes() + " " + r.getProveedor() + " " + r.getLinea() + " "
                        + r.getNumDevolucion() + " " + r.getDocumentoOrigenDisplay() + " " + r.getCoCli() + " "
                        + r.getCliDes() + " " + r.getVendedorDisplay() + " " + r.getFechaDevolucion() + " "
                        + r.getFechaFactura()).toLowerCase();
                if (!hay.contains(query)) continue;
            }
            currentProductosDevueltosRows.add(r);
            sumUds += r.getCantidad();
            sumNeto += r.getTotalConIva(isBs);
        }

        String mon = isBs ? "Bs" : "$";
        DefaultTableModel newModel;
        int[] widths;

        if (agrupar) {
            Map<String, double[]> sums = new LinkedHashMap<>();
            Map<String, String[]> meta = new LinkedHashMap<>();
            Map<String, Set<String>> docs = new LinkedHashMap<>();
            for (ProductoDevueltoRow r : currentProductosDevueltosRows) {
                String k = r.getCoArt().isEmpty() ? r.getArtDes() : r.getCoArt();
                meta.putIfAbsent(k, new String[]{r.getCoArt(), r.getArtDes(), r.getProveedor(), r.getLinea()});
                docs.computeIfAbsent(k, x -> new HashSet<>()).add(r.getNumDevolucion());
                double[] a = sums.computeIfAbsent(k, x -> new double[2]);
                a[0] += r.getCantidad();
                a[1] += r.getTotalConIva(isBs);
            }
            List<Map.Entry<String, double[]>> sorted = new ArrayList<>(sums.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue()[0], a.getValue()[0]));
            currentProdDevAgrupadosCount = sorted.size();

            String[] cols = {"Cód. Art.", "Descripción Producto", "Proveedor", "Línea",
                    "Cant. Devol.", "Unidades Devueltas", "Total (" + mon + ")"};
            Object[][] data = new Object[sorted.size()][7];
            for (int i = 0; i < sorted.size(); i++) {
                String k = sorted.get(i).getKey();
                String[] m = meta.get(k);
                double[] a = sorted.get(i).getValue();
                data[i][0] = m[0];
                data[i][1] = m[1];
                data[i][2] = m[2];
                data[i][3] = m[3];
                data[i][4] = docs.get(k).size();
                data[i][5] = a[0];
                data[i][6] = a[1];
            }
            newModel = new DefaultTableModel(data, cols) {
                @Override public boolean isCellEditable(int row, int col) { return false; }
                @Override public Class<?> getColumnClass(int col) {
                    return switch (col) {
                        case 4 -> Integer.class;
                        case 5, 6 -> Double.class;
                        default -> String.class;
                    };
                }
            };
            widths = new int[]{90, 290, 210, 160, 95, 130, 125};
        } else {
            currentProdDevAgrupadosCount = currentProductosDevueltosRows.size();
            String[] cols = {
                    "Vendedor", "N° Devol.", "Emisión", "Cliente",
                    "N° Factura", "Fec. Fact.", "Cód. Art.", "Descripción Producto",
                    "Proveedor", "Línea", "Alm.", "Cantidad",
                    "Precio (" + mon + ")", "Desc.%", "Neto s/IVA (" + mon + ")", "Total (" + mon + ")"
            };
            Object[][] data = new Object[currentProductosDevueltosRows.size()][16];
            for (int i = 0; i < currentProductosDevueltosRows.size(); i++) {
                ProductoDevueltoRow r = currentProductosDevueltosRows.get(i);
                data[i][0] = r.getVendedorDisplay();
                data[i][1] = r.getNumDevolucion();
                data[i][2] = r.getFechaDevolucion();
                data[i][3] = r.getCliDes();
                data[i][4] = r.getDocumentoOrigenDisplay();
                data[i][5] = r.getFechaFactura();
                data[i][6] = r.getCoArt();
                data[i][7] = r.getArtDes();
                data[i][8] = r.getProveedor();
                data[i][9] = r.getLinea();
                data[i][10] = r.getAlmacen();
                data[i][11] = r.getCantidad();
                data[i][12] = r.getPrecio(isBs);
                data[i][13] = r.getPorcDesc();
                data[i][14] = r.getRengNeto(isBs);
                data[i][15] = r.getTotalConIva(isBs);
            }
            newModel = new DefaultTableModel(data, cols) {
                @Override public boolean isCellEditable(int row, int col) { return false; }
                @Override public Class<?> getColumnClass(int col) {
                    return switch (col) {
                        case 11, 12, 14, 15 -> Double.class;
                        default -> String.class;
                    };
                }
            };
            widths = new int[]{165, 88, 78, 210, 92, 78, 72, 235, 175, 130, 48, 68, 92, 75, 105, 105};
        }

        tblProductosDevueltos.setModel(newModel);
        tblProductosDevueltos.setRowSorter(new TableRowSorter<>(newModel));
        aplicarRenderersProductosDevueltos(tblProductosDevueltos, agrupar);
        for (int c = 0; c < widths.length && c < tblProductosDevueltos.getColumnCount(); c++) {
            tblProductosDevueltos.getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        }

        String prefix = isBs ? "Bs " : "$ ";
        if (lblProdDevSummary != null) {
            String lblCount = agrupar
                    ? "Artículos: " + NF_INT.format(currentProdDevAgrupadosCount)
                    : "Renglones: " + NF_INT.format(currentProductosDevueltosRows.size());
            lblProdDevSummary.setText(String.format("%s  |  Unidades: %s  |  Total: %s%s",
                    lblCount, NF_INT.format(sumUds), prefix, NF.format(sumNeto)));
        }
        if (mainTabs != null && mainTabs.getSelectedIndex() == 4) {
            updateFooterForTab(4);
        }
    }

    private void aplicarRenderersProductosDevueltos(JTable t, boolean agrupado) {
        DefaultTableCellRenderer cellRend = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus,
                                                           int row, int column) {
                Object disp = value;
                boolean isIntCol = agrupado ? (column == 4 || column == 5) : (column == 11);
                boolean isDecCol = agrupado ? (column == 6) : (column == 12 || column == 14 || column == 15);
                boolean isCenter = agrupado
                        ? (column == 0)
                        : (column == 1 || column == 2 || column == 4 || column == 5 || column == 6 || column == 10 || column == 13);

                if (value instanceof Number num) {
                    disp = isIntCol ? NF_INT.format(num.doubleValue()) : NF.format(num.doubleValue());
                }
                Component c = super.getTableCellRendererComponent(table, disp, isSelected, hasFocus, row, column);
                setHorizontalAlignment((isIntCol || isDecCol) ? SwingConstants.RIGHT : (isCenter ? SwingConstants.CENTER : SwingConstants.LEFT));
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? TABLE_BG : TABLE_ALT);
                    c.setForeground(TEXT_PRIMARY);
                }
                return c;
            }
        };
        for (int c = 0; c < t.getColumnCount(); c++) {
            t.getColumnModel().getColumn(c).setCellRenderer(cellRend);
        }
    }

    // ── Tab: Placeholder ──

    private JPanel buildPlaceholderTab(String name) {
        JPanel panel = new JPanel(new MigLayout("fill, center", "[center]", "[center]"));
        panel.setBackground(BG_PANEL);

        JLabel lbl = new JLabel("<html><center>"
                + "<span style='font-size:28px'>📋</span><br><br>"
                + "<span style='color:#F8FAFC; font-size:13px'>" + name + "</span><br>"
                + "<span style='color:#94A3B8; font-size:10px'>(Próxima Implementación)</span>"
                + "</center></html>");
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lbl.setForeground(TEXT_SECONDARY);
        lbl.setHorizontalAlignment(SwingConstants.CENTER);
        panel.add(lbl, "center");

        return panel;
    }

    // ═══════════════════════════════════════════════════════════════
    //  SIDEBAR (right panel)
    // ═══════════════════════════════════════════════════════════════

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new MigLayout(
                "insets 8, fill, wrap, gapy 4",
                "[grow]",
                "[]8[grow]"
        ));
        sidebar.setBackground(new Color(20, 24, 32));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER));

        // ── Botón Imprimir ──
        JButton btnPrint = createSidebarButton("🖨️", "Imprimir");
        btnPrint.addActionListener(e -> imprimirPestanaActual());
        sidebar.add(btnPrint, "growx");

        // ── Resumen por grupo ──
        JPanel resumenPanel = new JPanel(new MigLayout("insets 4, wrap, gap 0 2", "[grow]", ""));
        resumenPanel.setOpaque(false);

        // Agrupar por línea y obtener monto por grupo
        Map<String, Double> grupoMontos = new LinkedHashMap<>();
        for (MatrizVentasRow row : rawRows) {
            String grupo = row.getLinea() != null ? row.getLinea().trim() : "Sin Grupo";
            if (grupo.isEmpty()) grupo = "Sin Grupo";
            double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
            double val = row.getRenglonDg() / divFactor;
            grupoMontos.merge(grupo, val, Double::sum);
        }

        // Ordenar por monto descendente
        List<Map.Entry<String, Double>> sorted = new ArrayList<>(grupoMontos.entrySet());
        sorted.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        // Mostrar valores (limitados al espacio disponible)
        JScrollPane resumenScroll = new JScrollPane(resumenPanel);
        resumenScroll.setBorder(BorderFactory.createEmptyBorder());
        resumenScroll.setOpaque(false);
        resumenScroll.getViewport().setOpaque(false);
        resumenScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        resumenScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);

        for (Map.Entry<String, Double> entry : sorted) {
            JLabel lblVal = new JLabel(NF.format(entry.getValue()));
            lblVal.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            lblVal.setForeground(TEXT_PRIMARY);
            lblVal.setHorizontalAlignment(SwingConstants.RIGHT);
            lblVal.setToolTipText(entry.getKey() + ": " + (isBs ? "Bs " : "$ ") + NF.format(entry.getValue()));
            resumenPanel.add(lblVal, "growx, h 18!");
        }

        sidebar.add(resumenScroll, "grow");

        return sidebar;
    }

    private JButton createSidebarButton(String icon, String text) {
        JButton btn = new JButton() {
            private Color currentBg = BG_SECTION;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) {
                        currentBg = ACCENT;
                        repaint();
                    }
                    @Override public void mouseExited(MouseEvent e) {
                        currentBg = BG_SECTION;
                        repaint();
                    }
                });
            }
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(currentBg);
                g2.fill(new RoundRectangle2D.Float(2, 2, getWidth() - 4, getHeight() - 4, 8, 8));

                // Icon
                g2.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 22));
                FontMetrics fmIcon = g2.getFontMetrics();
                int iconX = (getWidth() - fmIcon.stringWidth(icon)) / 2;
                g2.setColor(Color.WHITE);
                g2.drawString(icon, iconX, 30);

                // Text
                g2.setFont(new Font("Segoe UI", Font.BOLD, 10));
                FontMetrics fmText = g2.getFontMetrics();
                int textX = (getWidth() - fmText.stringWidth(text)) / 2;
                g2.drawString(text, textX, 48);

                g2.dispose();
            }
        };
        btn.setPreferredSize(new Dimension(120, 56));
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    // ═══════════════════════════════════════════════════════════════
    //  FOOTER
    // ═══════════════════════════════════════════════════════════════

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new MigLayout(
                "insets 8 20 8 20, fillx",
                "[]24[]push[]16[]",
                "[]"
        ));
        footer.setBackground(new Color(20, 24, 32));
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER));

        // Conteo de registros
        lblRegistros = new JLabel(NF_INT.format(rawRows.size()) + " Registros");
        lblRegistros.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblRegistros.setForeground(TEXT_PRIMARY);
        lblRegistros.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(GREEN_ACCENT, 1, true),
                BorderFactory.createEmptyBorder(4, 12, 4, 12)
        ));
        footer.add(lblRegistros);

        // Botón Exportar Excel
        JButton btnExport = new JButton() {
            private Color currentBg = BTN_GREEN_BG;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) {
                        currentBg = BTN_GREEN_BG.brighter();
                        repaint();
                    }
                    @Override public void mouseExited(MouseEvent e) {
                        currentBg = BTN_GREEN_BG;
                        repaint();
                    }
                });
            }
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(currentBg);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
                FontMetrics fm = g2.getFontMetrics();
                String txt = "📥 Exportar Excel";
                int x = (getWidth() - fm.stringWidth(txt)) / 2;
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                g2.drawString(txt, x, y);
                g2.dispose();
            }
        };
        btnExport.setPreferredSize(new Dimension(160, 32));
        btnExport.setContentAreaFilled(false);
        btnExport.setBorderPainted(false);
        btnExport.setFocusPainted(false);
        btnExport.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnExport.addActionListener(e -> exportarExcel());
        btnExportRef = btnExport; // Guardar referencia para feedback durante export async
        footer.add(btnExport);

        // Total Monto
        double totalMonto = 0;
        double totalCosto = 0;
        for (MatrizVentasRow row : rawRows) {
            double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
            totalMonto += row.getRenglonDg() / divFactor;
            totalCosto += (row.getCostoVenta() * row.getCantidad()) / divFactor;
        }

        String prefix = isBs ? "Bs " : "$ ";
        lblTotalMonto = new JLabel("Total Monto: " + prefix + NF.format(totalMonto));
        lblTotalMonto.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblTotalMonto.setForeground(TEXT_PRIMARY);
        footer.add(lblTotalMonto);

        lblTotalCosto = new JLabel("Total Costo: " + prefix + NF.format(totalCosto));
        lblTotalCosto.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblTotalCosto.setForeground(TEXT_SECONDARY);
        footer.add(lblTotalCosto);

        return footer;
    }

    // ═══════════════════════════════════════════════════════════════
    //  EXPORT
    // ═══════════════════════════════════════════════════════════════

    private JButton btnExportRef; // Referencia para habilitar/deshabilitar durante export

    private void imprimirPestanaActual() {
        int tabIdx = mainTabs != null ? mainTabs.getSelectedIndex() : -1;
        if (tabIdx == 3) {
            if (currentDevolucionesRows.isEmpty()) {
                Toast.show("No hay devoluciones para imprimir en esta selección", Toast.Type.WARNING);
                return;
            }
            String selVen = cmbDevVendedor != null ? (String) cmbDevVendedor.getSelectedItem() : "";
            String filtro = (selVen != null && selVen.startsWith("[")) ? "Vendedor: " + selVen : "";
            new DevolucionVendedorPrintRenderer(
                    new ArrayList<>(currentDevolucionesRows), fechaDesde, fechaHasta, isBs, filtro
            ).mostrarVistaPreviaEImprimir(this);
        } else if (tabIdx == 4) {
            if (currentProductosDevueltosRows.isEmpty()) {
                Toast.show("No hay productos devueltos para imprimir en esta selección", Toast.Type.WARNING);
                return;
            }
            boolean agrupado = chkProdDevAgrupar != null && chkProdDevAgrupar.isSelected();
            StringBuilder filtro = new StringBuilder();
            String selVen = cmbProdDevVendedor != null ? (String) cmbProdDevVendedor.getSelectedItem() : "";
            if (selVen != null && selVen.startsWith("[")) filtro.append("Vendedor: ").append(selVen);
            String selProv = cmbProdDevProveedor != null ? (String) cmbProdDevProveedor.getSelectedItem() : "";
            if (selProv != null && selProv.startsWith("[")) {
                if (filtro.length() > 0) filtro.append(" | ");
                filtro.append("Prov: ").append(selProv);
            }
            new ProductoDevueltoPrintRenderer(
                    new ArrayList<>(currentProductosDevueltosRows), fechaDesde, fechaHasta, isBs, agrupado, filtro.toString()
            ).mostrarVistaPreviaEImprimir(this);
        } else {
            Toast.show("Impresión disponible en las pestañas Devoluciones y Productos Devueltos", Toast.Type.INFO);
        }
    }

    private void exportarExcel() {
        // Deshabilitar botón para evitar clics dobles
        if (btnExportRef != null) {
            btnExportRef.setEnabled(false);
            btnExportRef.setText("⏳ Exportando...");
        }

        // Capturar datos para el hilo de fondo
        final int tabIdx = mainTabs != null ? mainTabs.getSelectedIndex() : 1;
        final boolean exportUnidades = (tabIdx == 2);
        final boolean exportDevoluciones = (tabIdx == 3);
        final boolean exportProductosDevueltos = (tabIdx == 4);
        final List<MatrizVentasRow> rowsToExport = exportUnidades
                ? new ArrayList<>(currentUnidadesValoresRows)
                : rawRows;
        final List<DevolucionVendedorRow> devToExport = exportDevoluciones
                ? new ArrayList<>(currentDevolucionesRows)
                : Collections.emptyList();
        final List<ProductoDevueltoRow> prodDevToExport = exportProductosDevueltos
                ? new ArrayList<>(currentProductosDevueltosRows)
                : Collections.emptyList();
        final boolean exportIsBs = this.isBs;

        if ((exportDevoluciones && devToExport.isEmpty()) || (exportProductosDevueltos && prodDevToExport.isEmpty())) {
            if (btnExportRef != null) {
                btnExportRef.setEnabled(true);
                btnExportRef.setText("✅ Exportar Excel");
            }
            Toast.show("No hay registros para exportar en esta selección", Toast.Type.WARNING);
            return;
        }

        new SwingWorker<File, Void>() {
            @Override
            protected File doInBackground() throws Exception {
                if (exportDevoluciones) {
                    return new DevolucionVendedorExporter().exportar(devToExport, fechaDesde, fechaHasta, exportIsBs);
                }
                if (exportProductosDevueltos) {
                    return new DevolucionVendedorExporter().exportarProductosDevueltos(prodDevToExport, fechaDesde, fechaHasta, exportIsBs);
                }
                ExcelExporter exporter = new ExcelExporter();
                if (exportUnidades) {
                    return exporter.exportUnidadesValores(rowsToExport, exportIsBs);
                } else {
                    return exporter.exportMatrizVentas(rowsToExport, exportIsBs);
                }
            }

            @Override
            protected void done() {
                try {
                    File file = get();
                    Toast.show("Exportado: " + file.getName(), Toast.Type.SUCCESS);
                    if ((exportDevoluciones || exportProductosDevueltos) && Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(file);
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    Toast.show("Error al exportar: " + cause.getMessage(), Toast.Type.ERROR);
                    cause.printStackTrace();
                } finally {
                    if (btnExportRef != null) {
                        btnExportRef.setEnabled(true);
                        btnExportRef.setText("✅ Exportar Excel");
                    }
                }
            }
        }.execute();
    }

    // ═══════════════════════════════════════════════════════════════
    //  HELPERS
    // ═══════════════════════════════════════════════════════════════

    private void updateFooterForTab(int tabIndex) {
        String prefix = isBs ? "Bs " : "$ ";
        if (tabIndex == 0) {
            // Facturas tab — conteo de facturas únicas
            Set<String> facturas = new HashSet<>();
            double totalMonto = 0;
            double totalCosto = 0;
            for (MatrizVentasRow row : rawRows) {
                double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
                if (row.getNumero() != null) facturas.add(row.getNumero().trim());
                totalMonto += row.getRenglonDg() / divFactor;
                totalCosto += (row.getCostoVenta() * row.getCantidad()) / divFactor;
            }
            lblRegistros.setText(NF_INT.format(facturas.size()) + " Registros");
            lblTotalMonto.setText("Total Monto: " + prefix + NF.format(totalMonto));
            lblTotalCosto.setText("Total Costo: " + prefix + NF.format(totalCosto));
        } else if (tabIndex == 1) {
            // Productos Facturados
            double totalMonto = 0;
            double totalCosto = 0;
            for (MatrizVentasRow row : rawRows) {
                double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
                totalMonto += row.getRenglonDg() / divFactor;
                totalCosto += (row.getCostoVenta() * row.getCantidad()) / divFactor;
            }
            lblRegistros.setText(NF_INT.format(rawRows.size()) + " Registros");
            lblTotalMonto.setText("Total Monto: " + prefix + NF.format(totalMonto));
            lblTotalCosto.setText("Total Costo: " + prefix + NF.format(totalCosto));
        } else if (tabIndex == 2) {
            // Unidades/Valores tab
            double totalMonto = 0;
            double totalCosto = 0;
            for (MatrizVentasRow row : currentUnidadesValoresRows) {
                double divFactor = isBs ? 1.0 : (row.getTasa() > 0 ? row.getTasa() : 1.0);
                totalMonto += row.getRenglonDg() / divFactor;
                totalCosto += (row.getCostoVenta() * row.getCantidad()) / divFactor;
            }
            lblRegistros.setText(NF_INT.format(currentUnidadesValoresRows.size()) + " Registros");
            lblTotalMonto.setText("Total Monto: " + prefix + NF.format(totalMonto));
            lblTotalCosto.setText("Total Costo: " + prefix + NF.format(totalCosto));
        } else if (tabIndex == 3) {
            // Devoluciones por Vendedor tab
            double totalNeto = 0;
            double totalUds = 0;
            for (DevolucionVendedorRow r : currentDevolucionesRows) {
                totalNeto += r.getMontoNeto(isBs);
                totalUds += r.getUnidades();
            }
            lblRegistros.setText(NF_INT.format(currentDevolucionesRows.size()) + " Devoluciones");
            lblTotalMonto.setText("Total Neto: " + prefix + NF.format(totalNeto));
            lblTotalCosto.setText("Total Unidades: " + NF_INT.format(totalUds));
        } else if (tabIndex == 4) {
            // Productos Devueltos tab
            double totalNeto = 0;
            double totalUds = 0;
            for (ProductoDevueltoRow r : currentProductosDevueltosRows) {
                totalNeto += r.getTotalConIva(isBs);
                totalUds += r.getCantidad();
            }
            boolean agrupado = chkProdDevAgrupar != null && chkProdDevAgrupar.isSelected();
            lblRegistros.setText(agrupado
                    ? NF_INT.format(currentProdDevAgrupadosCount) + " Artículos"
                    : NF_INT.format(currentProductosDevueltosRows.size()) + " Renglones");
            lblTotalMonto.setText("Total Neto: " + prefix + NF.format(totalNeto));
            lblTotalCosto.setText("Total Unidades: " + NF_INT.format(totalUds));
        } else {
            lblRegistros.setText("0 Registros");
            lblTotalMonto.setText("Total Monto: " + prefix + "0,00");
            lblTotalCosto.setText("Total Costo: " + prefix + "0,00");
        }
    }

    /**
     * Crea una JTable estilizada para el tema oscuro del diálogo.
     */
    private JTable createStyledTable(TableModel model) {
        JTable t = new JTable(model);
        t.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        t.setRowHeight(28);
        t.setGridColor(BORDER);
        t.setBackground(TABLE_BG);
        t.setForeground(TEXT_PRIMARY);
        t.setSelectionBackground(ACCENT.darker());
        t.setSelectionForeground(Color.WHITE);
        t.setShowHorizontalLines(true);
        t.setShowVerticalLines(true);
        t.setIntercellSpacing(new Dimension(1, 1));
        t.setFillsViewportHeight(true);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        t.setAutoCreateRowSorter(true);

        // Header
        JTableHeader header = t.getTableHeader();
        header.setBackground(TABLE_HEADER);
        header.setForeground(TEXT_PRIMARY);
        header.setFont(new Font("Segoe UI", Font.BOLD, 11));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, ACCENT));
        header.setReorderingAllowed(false);

        // Renderer numérico alineado a la derecha
        DefaultTableCellRenderer numRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus,
                                                           int row, int column) {
                if (value instanceof Number) {
                    value = NF.format(((Number) value).doubleValue());
                }
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.RIGHT);
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? TABLE_BG : TABLE_ALT);
                    c.setForeground(TEXT_PRIMARY);
                }
                return c;
            }
        };

        // Renderer texto
        DefaultTableCellRenderer textRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus,
                                                           int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? TABLE_BG : TABLE_ALT);
                    c.setForeground(TEXT_PRIMARY);
                }
                return c;
            }
        };

        // Aplicar renderers a todas las columnas
        for (int col = 0; col < t.getColumnCount(); col++) {
            Class<?> cls = t.getColumnClass(col);
            if (cls == Double.class || cls == Integer.class) {
                t.getColumnModel().getColumn(col).setCellRenderer(numRenderer);
            } else {
                t.getColumnModel().getColumn(col).setCellRenderer(textRenderer);
            }
        }

        return t;
    }

    private JScrollPane wrapTableInScroll(JTable table) {
        JScrollPane sp = new JScrollPane(table,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        sp.getViewport().setBackground(TABLE_BG);
        return sp;
    }
}
