package com.droai.ui;

import com.droai.dao.NotaEntregaRutaDAO;
import com.droai.export.NotaEntregaRutaExporter;
import com.droai.model.ClienteNotasResumenRow;
import com.droai.model.ClienteNotasResumenRow.RutaPredefinida;
import com.droai.model.ClienteNotasResumenRow.ZonaItem;
import com.droai.model.NotaEntregaRutaRow;
import com.droai.ui.components.Toast;
import com.droai.ui.print.NotaEntregaRutaPrintRenderer;
import com.droai.ui.util.IconHelper;
import com.github.lgooddatepicker.components.DatePicker;
import com.github.lgooddatepicker.components.DatePickerSettings;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * Módulo de Notas de Entrega por Cliente agrupadas por Rutas y Múltiples Zonas.
 * - Rutas Rápidas editables (crear, modificar nombre/zonas, eliminar, reordenar y restaurar).
 * - Identificación visual y filtro de Factor Indexado (*FI*).
 * - Vista previa de impresión multipágina y exportación Excel de 2 hojas.
 */
public class NotaEntregaRutaFrame extends JFrame {

    private static final DecimalFormat DF_MONTO;
    private static final DecimalFormat DF_INT;
    private static final SimpleDateFormat SDF_FECHA = new SimpleDateFormat("dd/MM/yyyy HH:mm");

    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.of("es", "VE"));
        sym.setDecimalSeparator(',');
        sym.setGroupingSeparator('.');
        DF_MONTO = new DecimalFormat("#,##0.00", sym);
        DF_INT = new DecimalFormat("#,##0", sym);
    }

    private final ThemeManager tm = ThemeManager.get();
    private final NotaEntregaRutaDAO dao = new NotaEntregaRutaDAO();

    // Filtros superiores
    private DatePicker dateDesde;
    private DatePicker dateHasta;
    private JComboBox<String> cmbStatus;
    private JComboBox<String> cmbFiltroFi;
    private JComboBox<String> cmbFiltroEmpleados;
    private JComboBox<String> cmbVendedor;
    private JToggleButton btnUsd;
    private JToggleButton btnBs;
    private JTextField txtBuscar;
    private JButton btnConsultar;
    private JButton btnImprimir;
    private JButton btnExportar;

    // Panel izquierdo: Rutas Rápidas (editables), Pedidos Especiales y Zonas
    private JPanel rutasGridPanel;
    private JButton btnSoloContado;
    private JButton btnSoloDrogueria;
    private JButton btnContadoYDrogueria;
    private JButton btnSoloEmpleados;
    private String filtroEspecialActivo = "NINGUNO"; // NINGUNO | SOLO_CONTADO | SOLO_DROGUERIA | CONTADO_O_DROGUERIA
    private final List<RutaPredefinida> rutasRapidas = new ArrayList<>();
    private String rutaActivaId = null;

    private JTextField txtBuscarZona;
    private JCheckBox chkSoloConNotas;
    private JPanel panelZonasCheckboxes;
    private JLabel lblZonasActivas;
    private final List<ZonaItem> catalogoZonas = new ArrayList<>();
    private final Map<String, JCheckBox> zonaCheckboxes = new LinkedHashMap<>();
    private final Set<String> zonasSeleccionadas = new LinkedHashSet<>();
    private String nombreRutaActiva = "Todas las Zonas";
    private boolean actualizandoCheckboxes = false;

    // KPIs
    private JLabel lblKpiClientes;
    private JLabel lblKpiNotas;
    private JLabel lblKpiUnidades;
    private JLabel lblKpiMonto;
    private JLabel lblKpiRuta;

    // Tablas Master-Detail
    private DefaultTableModel modelClientes;
    private JTable tblClientes;
    private DefaultTableModel modelNotas;
    private JTable tblNotas;
    private JLabel lblDetalleHeader;
    private JButton btnVerTodasNotas;

    // Estado en memoria
    private boolean isBs = false; // Por defecto USD ($)
    private List<NotaEntregaRutaRow> notasCargadas = new ArrayList<>();
    private List<NotaEntregaRutaRow> notasFiltradas = new ArrayList<>();
    private List<ClienteNotasResumenRow> clientesAgrupados = new ArrayList<>();

    // Soporte dinámico de tema Claro / Oscuro
    private JButton btnTheme;
    private final List<JComponent> primaryLabels = new ArrayList<>();
    private final List<JComponent> secondaryLabels = new ArrayList<>();
    private final List<JScrollPane> themedScrollPanes = new ArrayList<>();
    private final Runnable themeListener;

    public NotaEntregaRutaFrame() {
        setTitle("DroAI — Notas de Entrega por Cliente / Rutas");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1440, 860);
        setMinimumSize(new Dimension(1140, 700));
        setExtendedState(JFrame.MAXIMIZED_BOTH);
        setLocationRelativeTo(null);

        IconHelper.applyAppIcon(this);
        Toast.setParentFrame(this);

        rutasRapidas.addAll(NotaEntregaRutaDAO.cargarRutasGuardadas());

        themeListener = this::aplicarTema;
        tm.addThemeChangeListener(themeListener);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                tm.removeThemeChangeListener(themeListener);
            }
        });

        initUI();
        aplicarTema();
        cargarCatalogoYConsultar();
    }

    private void initUI() {
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(tm.background());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setPaint(new GradientPaint(0, 0, tm.gradientTop(), 0, 180, tm.gradientBottom()));
                g2.fillRect(0, 0, getWidth(), 180);
                g2.dispose();
            }
        };
        root.setOpaque(false);

        JPanel top = new JPanel(new MigLayout("insets 14 20 8 20, fillx, wrap", "[grow]", "[]8[]10[]"));
        top.setOpaque(false);
        top.add(buildHeader(), "growx");
        top.add(buildFiltrosBar(), "growx");
        top.add(buildKpiBar(), "growx");
        root.add(top, BorderLayout.NORTH);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildZonasSidebar(), buildTablasPanel());
        mainSplit.setOpaque(false);
        mainSplit.setBorder(new EmptyBorder(0, 20, 14, 20));
        mainSplit.setDividerLocation(320);
        mainSplit.setDividerSize(8);
        root.add(mainSplit, BorderLayout.CENTER);

        setContentPane(root);
    }

    private JPanel buildHeader() {
        JPanel p = new JPanel(new MigLayout("insets 0, fillx", "[]12[]push[]", "[]"));
        p.setOpaque(false);

        JLabel lblIcon = new JLabel("🗺️");
        lblIcon.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 30));
        p.add(lblIcon);

        JPanel texts = new JPanel(new MigLayout("insets 0, wrap, gap 0", "[]", "[]2[]"));
        texts.setOpaque(false);
        JLabel lblTitle = new JLabel("Notas de Entrega por Cliente — Rutas Personalizables y Factor Indexado (*FI*)");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 19));
        lblTitle.setForeground(tm.textPrimary());
        primaryLabels.add(lblTitle);
        texts.add(lblTitle);

        JLabel lblSub = new JLabel("Combina zonas libremente, guarda/edita tus propias rutas rápidas y distingue notas *FI* de notas normales");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(tm.textSecondary());
        secondaryLabels.add(lblSub);
        texts.add(lblSub);
        p.add(texts);

        btnTheme = new JButton(tm.isDark() ? "☀️ Modo Claro" : "🌙 Modo Oscuro");
        btnTheme.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnTheme.setFocusPainted(false);
        btnTheme.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnTheme.addActionListener(e -> tm.toggleTheme());
        p.add(btnTheme);

        return p;
    }

    private JPanel buildFiltrosBar() {
        ThemedCardPanel bar = new ThemedCardPanel(12, null);
        bar.setLayout(new MigLayout("insets 8 12 8 12, fillx, wrap", "[grow]", "[]6[]"));

        // Fila 1: Fechas, Estatus, Indexación (*FI*), Empleados, Vendedor, Moneda
        JPanel row1 = new JPanel(new MigLayout("insets 0, fillx, gapx 5",
                "[]3[112:118:130]6[]3[112:118:130]6[]3[145:165:190]6[]3[130:145:165]6[]3[115:130:150]6[]3[120:160:,grow]6[]", "[]"));
        row1.setOpaque(false);

        DatePickerSettings s1 = new DatePickerSettings(Locale.of("es", "VE"));
        s1.setFormatForDatesCommonEra("dd/MM/yyyy");
        dateDesde = new DatePicker(s1);
        dateDesde.getComponentDateTextField().setColumns(8);
        dateDesde.setDate(LocalDate.now().minusDays(30));

        DatePickerSettings s2 = new DatePickerSettings(Locale.of("es", "VE"));
        s2.setFormatForDatesCommonEra("dd/MM/yyyy");
        dateHasta = new DatePicker(s2);
        dateHasta.getComponentDateTextField().setColumns(8);
        dateHasta.setDate(LocalDate.now());

        cmbStatus = new JComboBox<>(new String[]{
                "Pendientes (Por Facturar)",
                "Pendientes + Parciales",
                "Procesadas (Facturadas)",
                "Todas (Sin Anuladas)",
                "Todas (Incl. Anuladas)"
        });
        cmbStatus.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        cmbFiltroFi = new JComboBox<>(new String[]{
                "Todas (*FI* y Normal)",
                "Solo *FI* (Indexadas)",
                "Solo No Indexadas"
        });
        cmbFiltroFi.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cmbFiltroFi.addActionListener(e -> aplicarFiltrosEnMemoria());

        cmbFiltroEmpleados = new JComboBox<>(new String[]{
                "Sin Empleados",
                "Solo Empleados",
                "Todos (Incl. Empleados)"
        });
        cmbFiltroEmpleados.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cmbFiltroEmpleados.setToolTipText("Por defecto los empleados (EM) se excluyen de Maracaibo y demás zonas");
        cmbFiltroEmpleados.addActionListener(e -> {
            if (actualizandoCheckboxes) return;
            if (cmbFiltroEmpleados.getSelectedIndex() == 1) {
                filtroEspecialActivo = "NINGUNO";
                rutaActivaId = "SOLO_EMPLEADOS";
                nombreRutaActiva = "Solo Empleados";
            } else if ("SOLO_EMPLEADOS".equals(rutaActivaId)) {
                rutaActivaId = null;
                actualizarNombreRutaPersonalizada();
            }
            reconstruirBotonesRutas();
            reconstruirCheckboxesZonas();
            aplicarFiltrosEnMemoria();
        });

        cmbVendedor = new JComboBox<>();
        cmbVendedor.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cmbVendedor.addItem("— Todos los Vendedores —");
        cmbVendedor.addActionListener(e -> aplicarFiltrosEnMemoria());

        JPanel monedaPanel = new JPanel(new MigLayout("insets 0, gap 0", "[]0[]", "[]"));
        monedaPanel.setOpaque(false);
        btnUsd = new JToggleButton("$ USD", true);
        btnBs = new JToggleButton("Bs", false);
        btnUsd.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnBs.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnUsd.setFocusPainted(false);
        btnBs.setFocusPainted(false);
        ButtonGroup bg = new ButtonGroup();
        bg.add(btnUsd);
        bg.add(btnBs);
        btnUsd.addActionListener(e -> { isBs = false; refrescarTablasYKpis(); });
        btnBs.addActionListener(e -> { isBs = true; refrescarTablasYKpis(); });
        monedaPanel.add(btnUsd);
        monedaPanel.add(btnBs);

        row1.add(createLabel("Desde:"), "shrink 0");
        row1.add(dateDesde, "growx");
        row1.add(createLabel("Hasta:"), "shrink 0");
        row1.add(dateHasta, "growx");
        row1.add(createLabel("Estatus:"), "shrink 0");
        row1.add(cmbStatus, "growx");
        row1.add(createLabel("Indexación:"), "shrink 0");
        row1.add(cmbFiltroFi, "growx");
        row1.add(createLabel("Clientes:"), "shrink 0");
        row1.add(cmbFiltroEmpleados, "growx");
        row1.add(createLabel("Vendedor:"), "shrink 0");
        row1.add(cmbVendedor, "growx");
        row1.add(monedaPanel, "shrink 0");

        // Fila 2: Buscador rápido + botones de acción
        JPanel row2 = new JPanel(new MigLayout("insets 0, fillx", "[]6[grow]12[]8[]8[]", "[]"));
        row2.setOpaque(false);

        txtBuscar = new JTextField();
        txtBuscar.putClientProperty("JTextField.placeholderText", "Buscar cliente, RIF, N° nota, pedido web, vendedor o *FI*...");
        txtBuscar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { aplicarFiltrosEnMemoria(); }
            @Override public void removeUpdate(DocumentEvent e) { aplicarFiltrosEnMemoria(); }
            @Override public void changedUpdate(DocumentEvent e) { aplicarFiltrosEnMemoria(); }
        });

        btnConsultar = createActionButton("🔍 Consultar BD", tm.accent());
        btnConsultar.addActionListener(e -> consultarNotasAsync());

        btnImprimir = createActionButton("🖨️ Imprimir / Vista Previa", tm.tealAccent());
        btnImprimir.addActionListener(e -> imprimirReporte());

        btnExportar = createActionButton("📊 Exportar Excel", tm.greenAccent());
        btnExportar.addActionListener(e -> exportarExcel());

        row2.add(createLabel("Buscar:"), "shrink 0");
        row2.add(txtBuscar, "growx");
        row2.add(btnConsultar);
        row2.add(btnImprimir);
        row2.add(btnExportar);

        bar.add(row1, "growx");
        bar.add(row2, "growx");
        return bar;
    }

    private JPanel buildKpiBar() {
        JPanel row = new JPanel(new MigLayout("insets 0, fillx, gap 10",
                "[grow, fill][grow, fill][grow, fill][grow, fill][grow 2, fill]", "[]"));
        row.setOpaque(false);

        lblKpiClientes = new JLabel("0");
        lblKpiNotas = new JLabel("0");
        lblKpiUnidades = new JLabel("0");
        lblKpiMonto = new JLabel("$ 0,00");
        lblKpiRuta = new JLabel("Todas las Zonas");

        row.add(createKpiCard("👥 Clientes", lblKpiClientes, tm::accent));
        row.add(createKpiCard("📄 Notas (FI / Norm.)", lblKpiNotas, tm::orangeAccent));
        row.add(createKpiCard("📦 Unidades", lblKpiUnidades, tm::purpleAccent));
        row.add(createKpiCard("💵 Monto Neto", lblKpiMonto, tm::greenAccent));
        row.add(createKpiCard("🗺️ Ruta / Zonas Activas", lblKpiRuta, tm::tealAccent));

        return row;
    }

    private JPanel createKpiCard(String title, JLabel valLabel, Supplier<Color> accentSupplier) {
        ThemedCardPanel card = new ThemedCardPanel(10, accentSupplier);
        card.setLayout(new MigLayout("insets 8 14 8 12, wrap, fillx", "[grow]", "[]2[]"));

        JLabel t = new JLabel(title);
        t.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 11));
        t.setForeground(tm.textSecondary());
        secondaryLabels.add(t);
        card.add(t);

        valLabel.setFont(new Font("Segoe UI", Font.BOLD, 15));
        valLabel.setForeground(tm.textPrimary());
        primaryLabels.add(valLabel);
        card.add(valLabel, "growx");
        return card;
    }

    private JPanel buildZonasSidebar() {
        ThemedCardPanel side = new ThemedCardPanel(12, null);
        side.setLayout(new MigLayout("insets 12, fill, wrap", "[grow]", "[]4[]4[]6[]4[]8[]6[]6[]6[grow]"));

        // Encabezado de Rutas Rápidas + botones Guardar / Gestionar
        JPanel rHead = new JPanel(new MigLayout("insets 0, fillx", "[grow]4[]4[]", "[]"));
        rHead.setOpaque(false);
        JLabel lblTitRutas = new JLabel("⚡ Rutas Rápidas");
        lblTitRutas.setFont(new Font("Segoe UI Emoji", Font.BOLD, 13));
        lblTitRutas.setForeground(tm.textPrimary());
        primaryLabels.add(lblTitRutas);
        rHead.add(lblTitRutas, "growx");

        JButton btnGuardarRuta = new JButton("➕ Guardar");
        btnGuardarRuta.setFont(new Font("Segoe UI Emoji", Font.BOLD, 10));
        btnGuardarRuta.setToolTipText("Guardar las zonas marcadas abajo como una nueva Ruta Rápida");
        btnGuardarRuta.setMargin(new Insets(2, 6, 2, 6));
        btnGuardarRuta.setFocusPainted(false);
        btnGuardarRuta.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnGuardarRuta.addActionListener(e -> guardarSeleccionComoNuevaRuta());
        rHead.add(btnGuardarRuta);

        JButton btnGestionarRutas = new JButton("⚙️ Editar");
        btnGestionarRutas.setFont(new Font("Segoe UI Emoji", Font.BOLD, 10));
        btnGestionarRutas.setToolTipText("Crear, editar nombre/zonas, eliminar o restaurar rutas rápidas");
        btnGestionarRutas.setMargin(new Insets(2, 6, 2, 6));
        btnGestionarRutas.setFocusPainted(false);
        btnGestionarRutas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnGestionarRutas.addActionListener(e -> abrirDialogoGestionRutas());
        rHead.add(btnGestionarRutas);
        side.add(rHead, "growx");

        JLabel lblTip = new JLabel("Clic izq: filtrar  |  Clic der: editar / actualizar / borrar");
        lblTip.setFont(new Font("Segoe UI", Font.ITALIC, 10));
        lblTip.setForeground(tm.textSecondary());
        secondaryLabels.add(lblTip);
        side.add(lblTip, "growx");

        // Contenedor dinámico de botones de Rutas Rápidas
        rutasGridPanel = new JPanel(new MigLayout("insets 0, fillx, wrap 2, gap 5", "[grow, fill][grow, fill]", ""));
        rutasGridPanel.setOpaque(false);
        reconstruirBotonesRutas();
        side.add(rutasGridPanel, "growx");

        // Sección de Pedidos Especiales (de TODAS las zonas y TODOS los vendedores)
        JLabel lblEsp = new JLabel("⭐ Pedidos Especiales (Todas las Zonas)");
        lblEsp.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        lblEsp.setForeground(tm.textPrimary());
        primaryLabels.add(lblEsp);
        side.add(lblEsp, "growx");

        JPanel espGrid = new JPanel(new MigLayout("insets 0, fillx, wrap 2, gap 5", "[grow, fill][grow, fill]", ""));
        espGrid.setOpaque(false);

        btnSoloContado = new JButton("💵 Contado (0)");
        btnSoloContado.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnSoloContado.setToolTipText("Todos los pedidos de Contado (requieren pago antes de facturar) de todos los vendedores y zonas");
        btnSoloContado.setFocusPainted(false);
        btnSoloContado.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnSoloContado.setMargin(new Insets(5, 6, 5, 6));
        btnSoloContado.addActionListener(e -> seleccionarFiltroEspecial("SOLO_CONTADO", "Pedidos de Contado (Todas las Zonas)"));

        btnSoloDrogueria = new JButton("🏢 Droguería (0)");
        btnSoloDrogueria.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnSoloDrogueria.setToolTipText("Todos los pedidos para retirar en Droguería de todos los vendedores y zonas (ej. El Placer)");
        btnSoloDrogueria.setFocusPainted(false);
        btnSoloDrogueria.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnSoloDrogueria.setMargin(new Insets(5, 6, 5, 6));
        btnSoloDrogueria.addActionListener(e -> seleccionarFiltroEspecial("SOLO_DROGUERIA", "Pedidos de Droguería / Retiro (Todas las Zonas)"));

        btnContadoYDrogueria = new JButton("⭐ Contado + Drog. (0)");
        btnContadoYDrogueria.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnContadoYDrogueria.setToolTipText("Ver juntos todos los pedidos de Contado y de Retiro en Droguería");
        btnContadoYDrogueria.setFocusPainted(false);
        btnContadoYDrogueria.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnContadoYDrogueria.setMargin(new Insets(5, 6, 5, 6));
        btnContadoYDrogueria.addActionListener(e -> seleccionarFiltroEspecial("CONTADO_O_DROGUERIA", "Contado + Droguería (Todas las Zonas)"));

        btnSoloEmpleados = new JButton("👔 Empleados (0)");
        btnSoloEmpleados.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnSoloEmpleados.setToolTipText("Mostrar únicamente las notas de entrega de Empleados (segmento EM)");
        btnSoloEmpleados.setFocusPainted(false);
        btnSoloEmpleados.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnSoloEmpleados.setMargin(new Insets(5, 6, 5, 6));
        btnSoloEmpleados.addActionListener(e -> seleccionarSoloEmpleados());

        espGrid.add(btnSoloContado, "growx");
        espGrid.add(btnSoloDrogueria, "growx");
        espGrid.add(btnContadoYDrogueria, "growx");
        espGrid.add(btnSoloEmpleados, "growx");
        side.add(espGrid, "growx");

        // Encabezado de Zonas
        JPanel zHeader = new JPanel(new MigLayout("insets 4 0 0 0, fillx", "[grow]4[]4[]", "[]"));
        zHeader.setOpaque(false);
        JLabel lblZ = new JLabel("📍 Zonas (Selección Múltiple)");
        lblZ.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        lblZ.setForeground(tm.textPrimary());
        primaryLabels.add(lblZ);
        zHeader.add(lblZ, "growx");

        JButton btnTodas = new JButton("Todas");
        btnTodas.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        btnTodas.setMargin(new Insets(2, 6, 2, 6));
        btnTodas.setFocusPainted(false);
        btnTodas.addActionListener(e -> seleccionarTodasLasZonas());
        zHeader.add(btnTodas);

        JButton btnLimpiar = new JButton("Limpiar");
        btnLimpiar.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        btnLimpiar.setMargin(new Insets(2, 6, 2, 6));
        btnLimpiar.setFocusPainted(false);
        btnLimpiar.addActionListener(e -> limpiarZonas());
        zHeader.add(btnLimpiar);
        side.add(zHeader, "growx");

        txtBuscarZona = new JTextField();
        txtBuscarZona.putClientProperty("JTextField.placeholderText", "Filtrar zona...");
        txtBuscarZona.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtBuscarZona.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
            @Override public void removeUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
            @Override public void changedUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
        });
        side.add(txtBuscarZona, "growx");

        JPanel subOpts = new JPanel(new MigLayout("insets 0, fillx", "[]push[]", "[]"));
        subOpts.setOpaque(false);
        chkSoloConNotas = new JCheckBox("Solo con notas", false);
        chkSoloConNotas.setOpaque(false);
        chkSoloConNotas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        chkSoloConNotas.setForeground(tm.textSecondary());
        secondaryLabels.add(chkSoloConNotas);
        chkSoloConNotas.addActionListener(e -> reconstruirCheckboxesZonas());
        subOpts.add(chkSoloConNotas);

        lblZonasActivas = new JLabel("Todas");
        lblZonasActivas.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblZonasActivas.setForeground(tm.tealAccent());
        subOpts.add(lblZonasActivas);
        side.add(subOpts, "growx");

        panelZonasCheckboxes = new JPanel(new MigLayout("insets 4, fillx, wrap 1, gapy 2", "[grow]", ""));
        panelZonasCheckboxes.setBackground(tm.tableBg());
        JScrollPane spZonas = new JScrollPane(panelZonasCheckboxes);
        spZonas.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
        spZonas.getViewport().setBackground(tm.tableBg());
        spZonas.getVerticalScrollBar().setUnitIncrement(16);
        themedScrollPanes.add(spZonas);
        side.add(spZonas, "grow");

        return side;
    }

    private void reconstruirBotonesRutas() {
        if (rutasGridPanel == null) return;
        rutasGridPanel.removeAll();

        for (int i = 0; i < rutasRapidas.size(); i++) {
            final int index = i;
            final RutaPredefinida ruta = rutasRapidas.get(i);
            JButton btn = new JButton(ruta.nombre());
            btn.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
            btn.setToolTipText(ruta.descripcion() + "  (Clic derecho para editar o eliminar)");
            btn.setFocusPainted(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setMargin(new Insets(5, 6, 5, 6));

            if (ruta.id().equals(rutaActivaId)) {
                btn.setBackground(tm.tealAccent());
                btn.setForeground(tm.btnForegroundFor(tm.tealAccent()));
            }

            btn.addActionListener(e -> seleccionarRutaPredefinida(ruta));

            // Menú contextual en clic derecho
            JPopupMenu popup = new JPopupMenu();
            JMenuItem miEdit = new JMenuItem("✏️ Editar nombre y zonas...");
            miEdit.addActionListener(e -> editarRutaIndividual(index));
            JMenuItem miSaveCur = new JMenuItem("💾 Guardar zonas marcadas actualmente en esta ruta");
            miSaveCur.addActionListener(e -> actualizarRutaConZonasMarcadas(index));
            JMenuItem miDel = new JMenuItem("🗑️ Eliminar esta ruta");
            miDel.addActionListener(e -> eliminarRuta(index));
            popup.add(miEdit);
            popup.add(miSaveCur);
            popup.addSeparator();
            popup.add(miDel);

            btn.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { if (e.isPopupTrigger()) popup.show(btn, e.getX(), e.getY()); }
                @Override public void mouseReleased(MouseEvent e) { if (e.isPopupTrigger()) popup.show(btn, e.getX(), e.getY()); }
            });

            rutasGridPanel.add(btn, "growx");
        }

        rutasGridPanel.revalidate();
        rutasGridPanel.repaint();
        actualizarEstiloBotonEmpleados();
    }

    private void actualizarEstiloBotonEmpleados() {
        boolean excluirEmp = cmbFiltroEmpleados == null || cmbFiltroEmpleados.getSelectedIndex() == 0;
        int cantEmp = 0;
        int cantContado = 0;
        int cantDrog = 0;
        int cantAmbos = 0;
        for (NotaEntregaRutaRow n : notasCargadas) {
            if (n.isEmpleado()) {
                cantEmp++;
                if (excluirEmp) continue;
            }
            if (n.isContado()) cantContado++;
            if (n.isRetiroDrogueria()) cantDrog++;
            if (n.isContado() || n.isRetiroDrogueria()) cantAmbos++;
        }

        if (btnSoloContado != null) {
            btnSoloContado.setText("💵 Contado (" + cantContado + ")");
            boolean act = "SOLO_CONTADO".equals(filtroEspecialActivo);
            btnSoloContado.setBackground(act ? tm.orangeAccent() : null);
            btnSoloContado.setForeground(act ? tm.btnForegroundFor(tm.orangeAccent()) : null);
        }
        if (btnSoloDrogueria != null) {
            btnSoloDrogueria.setText("🏢 Droguería (" + cantDrog + ")");
            boolean act = "SOLO_DROGUERIA".equals(filtroEspecialActivo);
            btnSoloDrogueria.setBackground(act ? tm.accent() : null);
            btnSoloDrogueria.setForeground(act ? tm.btnForegroundFor(tm.accent()) : null);
        }
        if (btnContadoYDrogueria != null) {
            btnContadoYDrogueria.setText("⭐ Cont+Drog (" + cantAmbos + ")");
            boolean act = "CONTADO_O_DROGUERIA".equals(filtroEspecialActivo);
            btnContadoYDrogueria.setBackground(act ? tm.greenAccent() : null);
            btnContadoYDrogueria.setForeground(act ? tm.btnForegroundFor(tm.greenAccent()) : null);
        }
        if (btnSoloEmpleados != null) {
            btnSoloEmpleados.setText("👔 Empleados (" + cantEmp + ")");
            boolean act = "SOLO_EMPLEADOS".equals(rutaActivaId)
                    || (cmbFiltroEmpleados != null && cmbFiltroEmpleados.getSelectedIndex() == 1);
            btnSoloEmpleados.setBackground(act ? tm.purpleAccent() : null);
            btnSoloEmpleados.setForeground(act ? tm.btnForegroundFor(tm.purpleAccent()) : null);
        }
    }

    private void seleccionarFiltroEspecial(String modo, String titulo) {
        asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados();
        zonasSeleccionadas.clear();
        filtroEspecialActivo = modo;
        rutaActivaId = modo;
        nombreRutaActiva = titulo;
        reconstruirBotonesRutas();
        sincronizarCheckboxesDesdeSeleccion();
        aplicarFiltrosEnMemoria();
    }

    private void seleccionarSoloEmpleados() {
        zonasSeleccionadas.clear();
        filtroEspecialActivo = "NINGUNO";
        rutaActivaId = "SOLO_EMPLEADOS";
        nombreRutaActiva = "Solo Empleados";
        actualizandoCheckboxes = true;
        try {
            if (cmbFiltroEmpleados != null) {
                cmbFiltroEmpleados.setSelectedIndex(1); // Solo Empleados
            }
        } finally {
            actualizandoCheckboxes = false;
        }
        reconstruirBotonesRutas();
        sincronizarCheckboxesDesdeSeleccion();
        reconstruirCheckboxesZonas();
        aplicarFiltrosEnMemoria();
    }

    private void asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados() {
        if (cmbFiltroEmpleados != null && cmbFiltroEmpleados.getSelectedIndex() == 1) {
            actualizandoCheckboxes = true;
            try {
                cmbFiltroEmpleados.setSelectedIndex(0); // Volver a Sin Empleados
            } finally {
                actualizandoCheckboxes = false;
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  GESTIÓN DE RUTAS RÁPIDAS PERSONALIZADAS
    // ═══════════════════════════════════════════════════════════════

    private void guardarSeleccionComoNuevaRuta() {
        if (zonasSeleccionadas.isEmpty()) {
            // Si no hay zonas marcadas, abrir editor completo para elegirlas allí
            RutaPredefinida nueva = mostrarEditorRutaDialog(null, null);
            if (nueva != null) {
                rutasRapidas.add(nueva);
                persistirRutasYRefrescar("Ruta creada: " + nueva.nombre());
                seleccionarRutaPredefinida(nueva);
            }
            return;
        }

        RutaPredefinida borrador = new RutaPredefinida(
                "CUSTOM_" + System.currentTimeMillis(),
                "",
                "",
                new LinkedHashSet<>(zonasSeleccionadas)
        );
        RutaPredefinida nueva = mostrarEditorRutaDialog(borrador, "Nueva Ruta Rápida");
        if (nueva != null) {
            rutasRapidas.add(nueva);
            persistirRutasYRefrescar("Ruta guardada: " + nueva.nombre());
            seleccionarRutaPredefinida(nueva);
        }
    }

    private void editarRutaIndividual(int index) {
        if (index < 0 || index >= rutasRapidas.size()) return;
        RutaPredefinida actual = rutasRapidas.get(index);
        RutaPredefinida editada = mostrarEditorRutaDialog(actual, "Editar Ruta Rápida");
        if (editada != null) {
            rutasRapidas.set(index, editada);
            persistirRutasYRefrescar("Ruta actualizada: " + editada.nombre());
            if (editada.id().equals(rutaActivaId)) {
                seleccionarRutaPredefinida(editada);
            }
        }
    }

    private void actualizarRutaConZonasMarcadas(int index) {
        if (index < 0 || index >= rutasRapidas.size()) return;
        if (zonasSeleccionadas.isEmpty()) {
            Toast.show("Marca primero al menos una zona abajo para actualizar la ruta", Toast.Type.WARNING);
            return;
        }
        RutaPredefinida actual = rutasRapidas.get(index);
        String desc = construirDescripcionZonas(zonasSeleccionadas);
        RutaPredefinida actualizada = new RutaPredefinida(
                actual.id(), actual.nombre(), desc, new LinkedHashSet<>(zonasSeleccionadas)
        );
        rutasRapidas.set(index, actualizada);
        persistirRutasYRefrescar("Zonas actualizadas en " + actual.nombre());
        seleccionarRutaPredefinida(actualizada);
    }

    private void eliminarRuta(int index) {
        if (index < 0 || index >= rutasRapidas.size()) return;
        RutaPredefinida r = rutasRapidas.get(index);
        int opt = JOptionPane.showConfirmDialog(this,
                "¿Eliminar la ruta rápida \"" + r.nombre() + "\"?",
                "Confirmar eliminación", JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION) {
            rutasRapidas.remove(index);
            if (r.id().equals(rutaActivaId)) {
                rutaActivaId = null;
            }
            persistirRutasYRefrescar("Ruta eliminada: " + r.nombre());
        }
    }

    private void abrirDialogoGestionRutas() {
        JDialog dlg = new JDialog(this, "⚙️ Gestionar Rutas Rápidas", Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(560, 440);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout(10, 10));

        DefaultListModel<String> listModel = new DefaultListModel<>();
        Runnable refreshList = () -> {
            listModel.clear();
            for (RutaPredefinida r : rutasRapidas) {
                listModel.addElement(r.nombre() + "   (" + r.codigosZona().size() + " zonas: " + r.descripcion() + ")");
            }
        };
        refreshList.run();

        JList<String> list = new JList<>(listModel);
        list.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 12));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(28);

        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.setBorder(new EmptyBorder(12, 14, 6, 14));
        center.add(new JLabel("Seleccione una ruta para editar, reordenar o eliminar:"), BorderLayout.NORTH);
        center.add(new JScrollPane(list), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        btns.setBorder(new EmptyBorder(0, 10, 10, 10));

        JButton bNew = new JButton("➕ Nueva");
        bNew.addActionListener(e -> {
            RutaPredefinida nueva = mostrarEditorRutaDialog(null, "Nueva Ruta Rápida");
            if (nueva != null) {
                rutasRapidas.add(nueva);
                persistirRutasYRefrescar("Ruta agregada");
                refreshList.run();
            }
        });

        JButton bEdit = new JButton("✏️ Editar");
        bEdit.addActionListener(e -> {
            int idx = list.getSelectedIndex();
            if (idx >= 0) {
                editarRutaIndividual(idx);
                refreshList.run();
                list.setSelectedIndex(Math.min(idx, rutasRapidas.size() - 1));
            }
        });

        JButton bDel = new JButton("🗑️ Eliminar");
        bDel.addActionListener(e -> {
            int idx = list.getSelectedIndex();
            if (idx >= 0) {
                eliminarRuta(idx);
                refreshList.run();
            }
        });

        JButton bUp = new JButton("▲");
        bUp.setToolTipText("Subir orden");
        bUp.addActionListener(e -> {
            int idx = list.getSelectedIndex();
            if (idx > 0) {
                Collections.swap(rutasRapidas, idx, idx - 1);
                persistirRutasYRefrescar(null);
                refreshList.run();
                list.setSelectedIndex(idx - 1);
            }
        });

        JButton bDown = new JButton("▼");
        bDown.setToolTipText("Bajar orden");
        bDown.addActionListener(e -> {
            int idx = list.getSelectedIndex();
            if (idx >= 0 && idx < rutasRapidas.size() - 1) {
                Collections.swap(rutasRapidas, idx, idx + 1);
                persistirRutasYRefrescar(null);
                refreshList.run();
                list.setSelectedIndex(idx + 1);
            }
        });

        JButton bReset = new JButton("↺ Restaurar");
        bReset.setToolTipText("Restaurar las rutas predeterminadas de fábrica");
        bReset.addActionListener(e -> {
            int opt = JOptionPane.showConfirmDialog(dlg,
                    "¿Restaurar las rutas rápidas predeterminadas? Se reemplazarán las personalizadas.",
                    "Restaurar Rutas", JOptionPane.YES_NO_OPTION);
            if (opt == JOptionPane.YES_OPTION) {
                try {
                    rutasRapidas.clear();
                    rutasRapidas.addAll(NotaEntregaRutaDAO.restaurarRutasPorDefecto());
                    rutaActivaId = null;
                    reconstruirBotonesRutas();
                    refreshList.run();
                    Toast.show("Rutas predeterminadas restauradas", Toast.Type.SUCCESS);
                } catch (Exception ex) {
                    Toast.show("Error restaurando rutas: " + ex.getMessage(), Toast.Type.ERROR);
                }
            }
        });

        JButton bClose = new JButton("Cerrar");
        bClose.addActionListener(e -> dlg.dispose());

        btns.add(bNew);
        btns.add(bEdit);
        btns.add(bDel);
        btns.add(bUp);
        btns.add(bDown);
        btns.add(bReset);
        btns.add(bClose);

        dlg.add(center, BorderLayout.CENTER);
        dlg.add(btns, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }

    /**
     * Diálogo para crear o editar una Ruta Rápida (nombre + checkboxes de zonas con filtro).
     */
    private RutaPredefinida mostrarEditorRutaDialog(RutaPredefinida base, String titulo) {
        JDialog dlg = new JDialog(this, titulo != null ? titulo : "Ruta Rápida", Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(460, 520);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout(8, 8));

        JPanel form = new JPanel(new MigLayout("insets 14, fill, wrap", "[grow]", "[]4[]10[]4[]6[grow]"));
        JTextField txtNombre = new JTextField(base != null ? base.nombre() : "");
        txtNombre.putClientProperty("JTextField.placeholderText", "Ej: COL, Cabimas + Ojeda + Bachaquero, Trujillo...");
        txtNombre.setFont(new Font("Segoe UI", Font.BOLD, 12));

        JTextField txtFiltroZ = new JTextField();
        txtFiltroZ.putClientProperty("JTextField.placeholderText", "Buscar zona por nombre o código...");
        txtFiltroZ.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        Set<String> sel = new LinkedHashSet<>();
        if (base != null && base.codigosZona() != null) {
            sel.addAll(base.codigosZona());
        }

        JLabel lblCount = new JLabel(sel.size() + " zona(s) seleccionada(s)");
        lblCount.setFont(new Font("Segoe UI", Font.BOLD, 11));

        JPanel zPanel = new JPanel(new MigLayout("insets 4, fillx, wrap 1, gapy 2", "[grow]", ""));
        zPanel.setBackground(tm.tableBg());
        Runnable fillZones = () -> {
            String q = txtFiltroZ.getText().trim().toLowerCase(Locale.ROOT);
            zPanel.removeAll();
            List<ZonaItem> sorted = new ArrayList<>(catalogoZonas);
            sorted.sort((a, b) -> {
                boolean sa = sel.contains(a.coZon());
                boolean sb = sel.contains(b.coZon());
                if (sa != sb) return Boolean.compare(sb, sa);
                return a.zonDes().compareToIgnoreCase(b.zonDes());
            });
            for (ZonaItem z : sorted) {
                if (!q.isEmpty() && !z.zonDes().toLowerCase(Locale.ROOT).contains(q)
                        && !z.coZon().toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
                JCheckBox cb = new JCheckBox(z.zonDes() + "  [" + z.coZon() + "]", sel.contains(z.coZon()));
                cb.setOpaque(false);
                cb.setFont(new Font("Segoe UI", sel.contains(z.coZon()) ? Font.BOLD : Font.PLAIN, 11));
                cb.setForeground(tm.textPrimary());
                cb.addActionListener(e -> {
                    if (cb.isSelected()) sel.add(z.coZon());
                    else sel.remove(z.coZon());
                    lblCount.setText(sel.size() + " zona(s) seleccionada(s)");
                });
                zPanel.add(cb, "growx");
            }
            zPanel.revalidate();
            zPanel.repaint();
        };
        fillZones.run();

        txtFiltroZ.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fillZones.run(); }
            @Override public void removeUpdate(DocumentEvent e) { fillZones.run(); }
            @Override public void changedUpdate(DocumentEvent e) { fillZones.run(); }
        });

        form.add(new JLabel("Nombre de la Ruta Rápida:"));
        form.add(txtNombre, "growx");
        JPanel zHdr = new JPanel(new MigLayout("insets 0, fillx", "[]push[]", "[]"));
        zHdr.setOpaque(false);
        zHdr.add(new JLabel("Seleccione las zonas de esta ruta:"));
        zHdr.add(lblCount);
        form.add(zHdr, "growx");
        form.add(txtFiltroZ, "growx");
        JScrollPane sp = new JScrollPane(zPanel);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        form.add(sp, "grow");

        final RutaPredefinida[] result = {null};
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 8));
        JButton btnCancel = new JButton("Cancelar");
        btnCancel.addActionListener(e -> dlg.dispose());
        JButton btnOk = new JButton("💾 Guardar Ruta");
        btnOk.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        btnOk.setBackground(tm.tealAccent());
        btnOk.setForeground(tm.btnForegroundFor(tm.tealAccent()));
        btnOk.addActionListener(e -> {
            String nombre = txtNombre.getText().trim();
            if (nombre.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "Ingrese un nombre para la ruta.", "Dato requerido", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (sel.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "Seleccione al menos una zona.", "Dato requerido", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String id = (base != null && base.id() != null && !base.id().isBlank())
                    ? base.id() : "CUSTOM_" + System.currentTimeMillis();
            result[0] = new RutaPredefinida(id, nombre, construirDescripcionZonas(sel), new LinkedHashSet<>(sel));
            dlg.dispose();
        });
        footer.add(btnCancel);
        footer.add(btnOk);

        dlg.add(form, BorderLayout.CENTER);
        dlg.add(footer, BorderLayout.SOUTH);
        dlg.setVisible(true);
        return result[0];
    }

    private String construirDescripcionZonas(Set<String> cods) {
        List<String> nombres = new ArrayList<>();
        for (ZonaItem z : catalogoZonas) {
            if (cods.contains(z.coZon())) {
                nombres.add(z.zonDes());
            }
        }
        return nombres.isEmpty() ? String.join(", ", cods) : String.join(", ", nombres);
    }

    private void persistirRutasYRefrescar(String toastMsg) {
        try {
            NotaEntregaRutaDAO.guardarRutas(rutasRapidas);
            reconstruirBotonesRutas();
            if (toastMsg != null && !toastMsg.isBlank()) {
                Toast.show(toastMsg, Toast.Type.SUCCESS);
            }
        } catch (Exception ex) {
            Toast.show("Error guardando rutas: " + ex.getMessage(), Toast.Type.ERROR);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  TABLAS MASTER-DETAIL
    // ═══════════════════════════════════════════════════════════════

    private JPanel buildTablasPanel() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);

        // ── Tabla Superior: Resumen por Cliente ──
        ThemedCardPanel topCard = new ThemedCardPanel(12, null);
        topCard.setLayout(new MigLayout("insets 10, fill, wrap", "[grow]", "[]6[grow]"));

        JLabel lblMaster = new JLabel("👥 Resumen por Cliente (clic en un cliente para ver sus notas abajo)");
        lblMaster.setFont(new Font("Segoe UI Emoji", Font.BOLD, 13));
        lblMaster.setForeground(tm.textPrimary());
        primaryLabels.add(lblMaster);
        topCard.add(lblMaster, "growx");

        String[] colsCli = {
                "Cod. Cliente", "Cliente", "RIF", "Zona", "Cant. Notas", "*FI*",
                "Renglones", "Unidades", "Monto Neto", "Vendedor(es)", "N° Notas"
        };
        modelClientes = new DefaultTableModel(colsCli, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 4, 6 -> Integer.class;
                    case 7, 8 -> Double.class;
                    default -> String.class;
                };
            }
        };
        tblClientes = createStyledTable(modelClientes);
        int[] wCli = {90, 240, 95, 130, 80, 105, 70, 75, 105, 160, 260};
        for (int i = 0; i < wCli.length; i++) {
            tblClientes.getColumnModel().getColumn(i).setPreferredWidth(wCli[i]);
        }
        tblClientes.getColumnModel().getColumn(4).setCellRenderer(new HighlightIntRenderer());
        tblClientes.getColumnModel().getColumn(5).setCellRenderer(new FiBadgeRenderer());

        tblClientes.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int viewRow = tblClientes.getSelectedRow();
                if (viewRow >= 0) {
                    int modelRow = tblClientes.convertRowIndexToModel(viewRow);
                    if (modelRow >= 0 && modelRow < clientesAgrupados.size()) {
                        mostrarNotasDeCliente(clientesAgrupados.get(modelRow));
                    }
                }
            }
        });

        JScrollPane spCli = new JScrollPane(tblClientes);
        spCli.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
        spCli.getViewport().setBackground(tm.tableBg());
        themedScrollPanes.add(spCli);
        topCard.add(spCli, "grow");

        // ── Tabla Inferior: Detalle de Notas de Entrega ──
        ThemedCardPanel botCard = new ThemedCardPanel(12, null);
        botCard.setLayout(new MigLayout("insets 10, fill, wrap", "[grow]", "[]6[grow]"));

        JPanel detHead = new JPanel(new MigLayout("insets 0, fillx", "[grow]push[]", "[]"));
        detHead.setOpaque(false);
        lblDetalleHeader = new JLabel("📄 Detalle de Notas de Entrega (Todas las notas de la ruta)");
        lblDetalleHeader.setFont(new Font("Segoe UI Emoji", Font.BOLD, 13));
        lblDetalleHeader.setForeground(tm.textPrimary());
        primaryLabels.add(lblDetalleHeader);
        detHead.add(lblDetalleHeader);

        btnVerTodasNotas = new JButton("Ver todas las notas de la ruta");
        btnVerTodasNotas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnVerTodasNotas.setFocusPainted(false);
        btnVerTodasNotas.addActionListener(e -> {
            tblClientes.clearSelection();
            llenarTablaNotas(notasFiltradas, "Todas las notas de la ruta (" + notasFiltradas.size() + ")");
        });
        detHead.add(btnVerTodasNotas);
        botCard.add(detHead, "growx");

        String[] colsNotas = {
                "N° Nota", "*FI*", "Pedido Web", "Fecha Emisión", "Cliente", "Zona", "Ruta SIDES",
                "Vendedor", "Cond. Pago", "Estatus", "Reng.", "Unid.", "Tasa", "Monto Neto", "Origen"
        };
        modelNotas = new DefaultTableModel(colsNotas, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 10 -> Integer.class;
                    case 11, 12, 13 -> Double.class;
                    default -> String.class;
                };
            }
        };
        tblNotas = createStyledTable(modelNotas);
        int[] wNotas = {95, 58, 80, 120, 220, 120, 145, 140, 105, 85, 55, 65, 75, 105, 115};
        for (int i = 0; i < wNotas.length; i++) {
            tblNotas.getColumnModel().getColumn(i).setPreferredWidth(wNotas[i]);
        }
        tblNotas.getColumnModel().getColumn(1).setCellRenderer(new FiBadgeRenderer());

        JScrollPane spNotas = new JScrollPane(tblNotas);
        spNotas.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
        spNotas.getViewport().setBackground(tm.tableBg());
        themedScrollPanes.add(spNotas);
        botCard.add(spNotas, "grow");

        JSplitPane vertSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topCard, botCard);
        vertSplit.setOpaque(false);
        vertSplit.setBorder(null);
        vertSplit.setResizeWeight(0.55);
        vertSplit.setDividerSize(8);

        wrapper.add(vertSplit, BorderLayout.CENTER);
        return wrapper;
    }

    // ═══════════════════════════════════════════════════════════════
    //  CARGA DE DATOS Y FILTRADO
    // ═══════════════════════════════════════════════════════════════

    private void cargarCatalogoYConsultar() {
        btnConsultar.setEnabled(false);
        new SwingWorker<List<ZonaItem>, Void>() {
            @Override
            protected List<ZonaItem> doInBackground() throws Exception {
                return dao.fetchZonas();
            }

            @Override
            protected void done() {
                try {
                    catalogoZonas.clear();
                    catalogoZonas.addAll(get());
                    reconstruirCheckboxesZonas();
                } catch (Exception ex) {
                    Toast.show("Error cargando zonas: " + ex.getMessage(), Toast.Type.ERROR);
                } finally {
                    btnConsultar.setEnabled(true);
                    consultarNotasAsync();
                }
            }
        }.execute();
    }

    private void consultarNotasAsync() {
        LocalDate desde = dateDesde.getDate();
        LocalDate hasta = dateHasta.getDate();
        if (desde == null || hasta == null) {
            Toast.show("Seleccione rango de fechas válido", Toast.Type.WARNING);
            return;
        }
        if (desde.isAfter(hasta)) {
            Toast.show("La fecha 'Desde' no puede ser mayor que 'Hasta'", Toast.Type.WARNING);
            return;
        }

        String statusOpt = switch (cmbStatus.getSelectedIndex()) {
            case 0 -> "PENDIENTES";
            case 1 -> "PENDIENTES_PARCIALES";
            case 2 -> "PROCESADAS";
            default -> "TODAS";
        };
        boolean incluirAnuladas = cmbStatus.getSelectedIndex() == 4;

        btnConsultar.setEnabled(false);
        btnConsultar.setText("⏳ Cargando...");

        new SwingWorker<List<NotaEntregaRutaRow>, Void>() {
            @Override
            protected List<NotaEntregaRutaRow> doInBackground() throws Exception {
                return dao.fetchNotasEntrega(desde, hasta, statusOpt, incluirAnuladas);
            }

            @Override
            protected void done() {
                try {
                    notasCargadas = get();
                    poblarComboVendedores();
                    reconstruirCheckboxesZonas();
                    aplicarFiltrosEnMemoria();
                    Toast.show("Consultadas " + notasCargadas.size() + " notas de entrega", Toast.Type.SUCCESS);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    Toast.show("Error consultando notas: " + cause.getMessage(), Toast.Type.ERROR);
                } finally {
                    btnConsultar.setEnabled(true);
                    btnConsultar.setText("🔍 Consultar BD");
                }
            }
        }.execute();
    }

    private void poblarComboVendedores() {
        String prev = (String) cmbVendedor.getSelectedItem();
        Map<String, String> vens = new TreeMap<>();
        for (NotaEntregaRutaRow r : notasCargadas) {
            if (!r.getCoVen().isEmpty()) {
                vens.putIfAbsent(r.getCoVen(), r.getVenDes().isEmpty() ? r.getCoVen() : r.getVenDes());
            }
        }
        cmbVendedor.removeAllItems();
        cmbVendedor.addItem("— Todos los Vendedores —");
        for (Map.Entry<String, String> e : vens.entrySet()) {
            cmbVendedor.addItem("[" + e.getKey() + "] " + e.getValue());
        }
        if (prev != null) {
            for (int i = 0; i < cmbVendedor.getItemCount(); i++) {
                if (prev.equals(cmbVendedor.getItemAt(i))) {
                    cmbVendedor.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void seleccionarRutaPredefinida(RutaPredefinida ruta) {
        asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados();
        filtroEspecialActivo = "NINGUNO";
        zonasSeleccionadas.clear();
        zonasSeleccionadas.addAll(ruta.codigosZona());
        rutaActivaId = ruta.id();
        nombreRutaActiva = ruta.nombre().replaceAll("^[^A-Za-z0-9ÁÉÍÓÚÑáéíóúñ]+", "").trim();
        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        sincronizarCheckboxesDesdeSeleccion();
        aplicarFiltrosEnMemoria();
    }

    private void seleccionarTodasLasZonas() {
        asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados();
        filtroEspecialActivo = "NINGUNO";
        zonasSeleccionadas.clear();
        rutaActivaId = null;
        nombreRutaActiva = "Todas las Zonas";
        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        sincronizarCheckboxesDesdeSeleccion();
        aplicarFiltrosEnMemoria();
    }

    private void limpiarZonas() {
        asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados();
        filtroEspecialActivo = "NINGUNO";
        zonasSeleccionadas.clear();
        rutaActivaId = null;
        nombreRutaActiva = "Todas las Zonas";
        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        sincronizarCheckboxesDesdeSeleccion();
        aplicarFiltrosEnMemoria();
    }

    private void sincronizarCheckboxesDesdeSeleccion() {
        actualizandoCheckboxes = true;
        try {
            for (Map.Entry<String, JCheckBox> e : zonaCheckboxes.entrySet()) {
                e.getValue().setSelected(zonasSeleccionadas.contains(e.getKey()));
            }
        } finally {
            actualizandoCheckboxes = false;
        }
        actualizarEtiquetaZonas();
    }

    private void reconstruirCheckboxesZonas() {
        boolean excluirEmp = cmbFiltroEmpleados == null || cmbFiltroEmpleados.getSelectedIndex() == 0;
        Map<String, Integer> conteoPorZona = new HashMap<>();
        for (NotaEntregaRutaRow n : notasCargadas) {
            if (excluirEmp && n.isEmpleado()) continue;
            conteoPorZona.merge(n.getCoZon(), 1, Integer::sum);
        }
        actualizarEstiloBotonEmpleados();

        String q = txtBuscarZona != null ? txtBuscarZona.getText().trim().toLowerCase(Locale.ROOT) : "";
        boolean soloConNotas = chkSoloConNotas != null && chkSoloConNotas.isSelected();

        List<ZonaItem> ordenadas = new ArrayList<>(catalogoZonas);
        ordenadas.sort((a, b) -> {
            int ca = conteoPorZona.getOrDefault(a.coZon(), 0);
            int cb = conteoPorZona.getOrDefault(b.coZon(), 0);
            if (ca != cb) return Integer.compare(cb, ca);
            return a.zonDes().compareToIgnoreCase(b.zonDes());
        });

        actualizandoCheckboxes = true;
        try {
            panelZonasCheckboxes.removeAll();
            zonaCheckboxes.clear();

            for (ZonaItem z : ordenadas) {
                int count = conteoPorZona.getOrDefault(z.coZon(), 0);
                boolean selected = zonasSeleccionadas.contains(z.coZon());
                if (soloConNotas && count == 0 && !selected) continue;
                if (!q.isEmpty() && !z.zonDes().toLowerCase(Locale.ROOT).contains(q)
                        && !z.coZon().toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }

                String text = z.zonDes() + " (" + count + ")  [" + z.coZon() + "]";
                JCheckBox cb = new JCheckBox(text, selected);
                cb.setOpaque(false);
                cb.setFont(new Font("Segoe UI", count > 0 ? Font.BOLD : Font.PLAIN, 11));
                cb.setForeground(count > 0 ? tm.textPrimary() : tm.textSecondary());
                cb.addActionListener(e -> {
                    if (actualizandoCheckboxes) return;
                    asegurarModoSinEmpleadosSiEstabaEnSoloEmpleados();
                    filtroEspecialActivo = "NINGUNO";
                    if (cb.isSelected()) {
                        zonasSeleccionadas.add(z.coZon());
                    } else {
                        zonasSeleccionadas.remove(z.coZon());
                    }
                    rutaActivaId = null;
                    reconstruirBotonesRutas();
                    actualizarNombreRutaPersonalizada();
                    aplicarFiltrosEnMemoria();
                });
                zonaCheckboxes.put(z.coZon(), cb);
                panelZonasCheckboxes.add(cb, "growx");
            }
        } finally {
            actualizandoCheckboxes = false;
        }

        actualizarEtiquetaZonas();
        panelZonasCheckboxes.revalidate();
        panelZonasCheckboxes.repaint();
    }

    private void actualizarNombreRutaPersonalizada() {
        if (zonasSeleccionadas.isEmpty()) {
            nombreRutaActiva = "Todas las Zonas";
            return;
        }
        List<String> nombres = new ArrayList<>();
        for (ZonaItem z : catalogoZonas) {
            if (zonasSeleccionadas.contains(z.coZon())) {
                nombres.add(z.zonDes());
            }
        }
        nombreRutaActiva = nombres.isEmpty() ? "Personalizada" : String.join(" + ", nombres);
    }

    private void actualizarEtiquetaZonas() {
        if (lblZonasActivas == null) return;
        if (zonasSeleccionadas.isEmpty()) {
            lblZonasActivas.setText("Todas las zonas");
        } else {
            lblZonasActivas.setText(zonasSeleccionadas.size() + " zona(s) marcada(s)");
        }
    }

    private void aplicarFiltrosEnMemoria() {
        String coVen = null;
        String selVen = (String) cmbVendedor.getSelectedItem();
        if (selVen != null && selVen.startsWith("[")) {
            int idx = selVen.indexOf(']');
            if (idx > 1) coVen = selVen.substring(1, idx).trim();
        }

        String filtroFi = switch (cmbFiltroFi != null ? cmbFiltroFi.getSelectedIndex() : 0) {
            case 1 -> "SOLO_FI";
            case 2 -> "SIN_FI";
            default -> "TODOS";
        };

        String filtroEmpleados = switch (cmbFiltroEmpleados != null ? cmbFiltroEmpleados.getSelectedIndex() : 0) {
            case 1 -> "SOLO_EMPLEADOS";
            case 2 -> "INCLUIR";
            default -> "EXCLUIR";
        };

        String query = txtBuscar != null ? txtBuscar.getText() : "";
        notasFiltradas = NotaEntregaRutaDAO.filtrarNotas(
                notasCargadas, zonasSeleccionadas, coVen, filtroFi, filtroEmpleados, filtroEspecialActivo, query);
        clientesAgrupados = NotaEntregaRutaDAO.agruparPorCliente(notasFiltradas);
        refrescarTablasYKpis();
    }

    private void refrescarTablasYKpis() {
        modelClientes.setRowCount(0);
        double totalUnid = 0;
        double totalMonto = 0;
        int totalFi = 0;
        for (ClienteNotasResumenRow c : clientesAgrupados) {
            double monto = c.getMontoPorMoneda(isBs);
            totalUnid += c.getTotalUnidades();
            totalMonto += monto;
            totalFi += c.getCantNotasFi();
            modelClientes.addRow(new Object[]{
                    c.getCoCli(),
                    c.getCliDes(),
                    c.getRif(),
                    c.getZonDes(),
                    c.getCantNotas(),
                    c.getResumenFiLabel(),
                    c.getCantRenglones(),
                    c.getTotalUnidades(),
                    monto,
                    c.getVendedoresResumen(),
                    c.getNumerosNotasResumen()
            });
        }

        llenarTablaNotas(notasFiltradas, "Todas las notas de la ruta (" + notasFiltradas.size() + ")");

        String pref = isBs ? "Bs " : "$ ";
        int totalNoFi = notasFiltradas.size() - totalFi;
        lblKpiClientes.setText(DF_INT.format(clientesAgrupados.size()));
        lblKpiNotas.setText(DF_INT.format(notasFiltradas.size()) + "  (" + totalFi + " *FI* / " + totalNoFi + ")");
        lblKpiUnidades.setText(DF_INT.format(totalUnid));
        lblKpiMonto.setText(pref + DF_MONTO.format(totalMonto));
        lblKpiRuta.setText(nombreRutaActiva);
        lblKpiRuta.setToolTipText(nombreRutaActiva);
        actualizarEtiquetaZonas();
    }

    private void mostrarNotasDeCliente(ClienteNotasResumenRow c) {
        llenarTablaNotas(c.getNotas(), "Notas de " + c.getCliDes() + " (" + c.getCantNotas()
                + " nota" + (c.getCantNotas() == 1 ? "" : "s")
                + (c.getCantNotasFi() > 0 ? ", " + c.getCantNotasFi() + " *FI*" : "") + ")");
    }

    private void llenarTablaNotas(List<NotaEntregaRutaRow> notas, String titulo) {
        lblDetalleHeader.setText("📄 Detalle de Notas de Entrega — " + titulo);
        modelNotas.setRowCount(0);
        for (NotaEntregaRutaRow n : notas) {
            modelNotas.addRow(new Object[]{
                    n.getDocNum(),
                    n.getFactorIndexadoLabel(),
                    n.getPedidoWeb(),
                    n.getFecEmis() != null ? SDF_FECHA.format(n.getFecEmis()) : "",
                    n.getCliDes(),
                    n.getZonDes(),
                    n.getRutaCampo5(),
                    n.getVenDes().isEmpty() ? n.getCoVen() : n.getVenDes(),
                    n.getCondDes(),
                    n.getStatusLabel(),
                    n.getCantRenglones(),
                    n.getTotalUnidades(),
                    n.getTasa(),
                    n.getMontoPorMoneda(isBs),
                    n.getOrigen()
            });
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  IMPRESIÓN Y EXPORTACIÓN EXCEL
    // ═══════════════════════════════════════════════════════════════

    private String getStatusConFi() {
        String st = String.valueOf(cmbStatus.getSelectedItem());
        if (cmbFiltroFi != null && cmbFiltroFi.getSelectedIndex() > 0) {
            st += " [" + cmbFiltroFi.getSelectedItem() + "]";
        }
        if (cmbFiltroEmpleados != null && cmbFiltroEmpleados.getSelectedIndex() == 1) {
            st += " [Solo Empleados]";
        } else if (cmbFiltroEmpleados != null && cmbFiltroEmpleados.getSelectedIndex() == 0) {
            st += " [Sin Empleados]";
        }
        return st;
    }

    private void imprimirReporte() {
        if (clientesAgrupados.isEmpty()) {
            Toast.show("No hay notas de entrega para imprimir en esta selección", Toast.Type.WARNING);
            return;
        }
        NotaEntregaRutaPrintRenderer renderer = new NotaEntregaRutaPrintRenderer(
                clientesAgrupados,
                nombreRutaActiva,
                dateDesde.getDate(),
                dateHasta.getDate(),
                getStatusConFi(),
                isBs
        );
        renderer.mostrarVistaPreviaEImprimir(this);
    }

    private void exportarExcel() {
        if (notasFiltradas.isEmpty()) {
            Toast.show("No hay notas de entrega para exportar en esta selección", Toast.Type.WARNING);
            return;
        }

        btnExportar.setEnabled(false);
        btnExportar.setText("⏳ Exportando...");

        List<ClienteNotasResumenRow> snapClientes = new ArrayList<>(clientesAgrupados);
        List<NotaEntregaRutaRow> snapNotas = new ArrayList<>(notasFiltradas);
        String rutaSnap = nombreRutaActiva;
        LocalDate d1 = dateDesde.getDate();
        LocalDate d2 = dateHasta.getDate();
        String st = getStatusConFi();
        boolean bsSnap = isBs;

        new SwingWorker<File, Void>() {
            @Override
            protected File doInBackground() throws Exception {
                return new NotaEntregaRutaExporter().exportar(snapClientes, snapNotas, rutaSnap, d1, d2, st, bsSnap);
            }

            @Override
            protected void done() {
                try {
                    File file = get();
                    Toast.show("Excel exportado: " + file.getName(), Toast.Type.SUCCESS);
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(file);
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    Toast.show("Error exportando Excel: " + cause.getMessage(), Toast.Type.ERROR);
                } finally {
                    btnExportar.setEnabled(true);
                    btnExportar.setText("📊 Exportar Excel");
                }
            }
        }.execute();
    }

    // ═══════════════════════════════════════════════════════════════
    //  TEMA DINÁMICO (MODO CLARO / MODO OSCURO)
    // ═══════════════════════════════════════════════════════════════

    private void aplicarTema() {
        for (JComponent c : primaryLabels) {
            c.setForeground(tm.textPrimary());
        }
        for (JComponent c : secondaryLabels) {
            c.setForeground(tm.textSecondary());
        }
        if (lblZonasActivas != null) {
            lblZonasActivas.setForeground(tm.tealAccent());
        }
        if (btnTheme != null) {
            btnTheme.setText(tm.isDark() ? "☀️ Modo Claro" : "🌙 Modo Oscuro");
            btnTheme.setBackground(tm.cardBg());
            btnTheme.setForeground(tm.textPrimary());
            btnTheme.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(tm.border(), 1),
                    BorderFactory.createEmptyBorder(6, 12, 6, 12)));
        }

        aplicarColorBotonAccion(btnConsultar, tm.accent());
        aplicarColorBotonAccion(btnImprimir, tm.tealAccent());
        aplicarColorBotonAccion(btnExportar, tm.greenAccent());

        aplicarTemaDatePicker(dateDesde);
        aplicarTemaDatePicker(dateHasta);

        if (panelZonasCheckboxes != null) {
            panelZonasCheckboxes.setBackground(tm.tableBg());
        }
        for (JScrollPane sp : themedScrollPanes) {
            sp.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
            sp.getViewport().setBackground(tm.tableBg());
        }

        aplicarTemaTabla(tblClientes);
        aplicarTemaTabla(tblNotas);

        reconstruirBotonesRutas();
        if (!catalogoZonas.isEmpty()) {
            reconstruirCheckboxesZonas();
        }

        revalidate();
        repaint();
    }

    private void aplicarColorBotonAccion(JButton b, Color bg) {
        if (b == null) return;
        b.setBackground(bg);
        b.setForeground(tm.btnForegroundFor(bg));
    }

    private void aplicarTemaDatePicker(DatePicker dp) {
        if (dp == null) return;
        DatePickerSettings s = dp.getSettings();
        s.setColor(DatePickerSettings.DateArea.TextFieldBackgroundValidDate, tm.bgField());
        s.setColor(DatePickerSettings.DateArea.TextFieldBackgroundInvalidDate, tm.bgField());
        s.setColor(DatePickerSettings.DateArea.DatePickerTextValidDate, tm.textPrimary());
        s.setColor(DatePickerSettings.DateArea.DatePickerTextInvalidDate, tm.errorRed());
        s.setColor(DatePickerSettings.DateArea.BackgroundOverallCalendarPanel, tm.cardBg());
        s.setColor(DatePickerSettings.DateArea.BackgroundMonthAndYearNavigationButtons, tm.tableHeader());
        s.setColor(DatePickerSettings.DateArea.CalendarBackgroundNormalDates, tm.tableBg());
        s.setColor(DatePickerSettings.DateArea.CalendarTextNormalDates, tm.textPrimary());
        s.setColor(DatePickerSettings.DateArea.CalendarBackgroundSelectedDate, tm.accent());
        s.setColor(DatePickerSettings.DateArea.CalendarBorderSelectedDate, tm.accent());
        dp.getComponentDateTextField().setBackground(tm.bgField());
        dp.getComponentDateTextField().setForeground(tm.textPrimary());
        dp.getComponentDateTextField().setCaretColor(tm.caret());
        dp.getComponentToggleCalendarButton().setBackground(tm.cardBg());
        dp.getComponentToggleCalendarButton().setForeground(tm.textPrimary());
    }

    private void aplicarTemaTabla(JTable t) {
        if (t == null) return;
        t.setBackground(tm.tableBg());
        t.setForeground(tm.textPrimary());
        t.setGridColor(tm.border());
        t.setSelectionBackground(tm.accent());
        t.setSelectionForeground(Color.WHITE);
        JTableHeader header = t.getTableHeader();
        if (header != null) {
            header.setBackground(tm.tableHeader());
            header.setForeground(tm.textPrimary());
            header.repaint();
        }
        t.repaint();
    }

    // ═══════════════════════════════════════════════════════════════
    //  HELPERS UI
    // ═══════════════════════════════════════════════════════════════

    private JLabel createLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setForeground(tm.textSecondary());
        secondaryLabels.add(l);
        return l;
    }

    private JButton createActionButton(String text, Color bg) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        b.setBackground(bg);
        b.setForeground(tm.btnForegroundFor(bg));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
        return b;
    }

    private JTable createStyledTable(DefaultTableModel model) {
        JTable t = new JTable(model);
        t.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        t.setRowHeight(26);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        t.setAutoCreateRowSorter(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setShowHorizontalLines(true);
        t.setShowVerticalLines(true);
        t.setGridColor(tm.border());
        t.setBackground(tm.tableBg());
        t.setForeground(tm.textPrimary());
        t.setSelectionBackground(tm.accent());
        t.setSelectionForeground(Color.WHITE);
        t.setFillsViewportHeight(true);

        JTableHeader header = t.getTableHeader();
        header.setFont(new Font("Segoe UI", Font.BOLD, 11));
        header.setBackground(tm.tableHeader());
        header.setForeground(tm.textPrimary());
        header.setReorderingAllowed(false);

        DefaultTableCellRenderer textRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                aplicarColoresCelda(c, table, isSelected, row);
                setHorizontalAlignment(SwingConstants.LEFT);
                return c;
            }
        };

        DefaultTableCellRenderer doubleRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int col) {
                if (value instanceof Number n) {
                    String colName = table.getColumnName(col);
                    value = (colName.contains("Unid")) ? DF_INT.format(n.doubleValue()) : DF_MONTO.format(n.doubleValue());
                }
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                aplicarColoresCelda(c, table, isSelected, row);
                setHorizontalAlignment(SwingConstants.RIGHT);
                return c;
            }
        };

        DefaultTableCellRenderer intRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int col) {
                if (value instanceof Number n) {
                    value = DF_INT.format(n.intValue());
                }
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                aplicarColoresCelda(c, table, isSelected, row);
                setHorizontalAlignment(SwingConstants.CENTER);
                return c;
            }
        };

        t.setDefaultRenderer(Object.class, textRenderer);
        t.setDefaultRenderer(String.class, textRenderer);
        t.setDefaultRenderer(Double.class, doubleRenderer);
        t.setDefaultRenderer(Integer.class, intRenderer);
        return t;
    }

    private void aplicarColoresCelda(Component c, JTable table, boolean isSelected, int row) {
        if (isSelected) {
            c.setBackground(table.getSelectionBackground());
            c.setForeground(table.getSelectionForeground());
        } else {
            c.setBackground(row % 2 == 0 ? tm.tableBg() : tm.tableAlt());
            c.setForeground(tm.textPrimary());
        }
    }

    /**
     * Tarjeta con fondo, borde y barra lateral de acento leídos dinámicamente de ThemeManager,
     * garantizando repintado limpio al alternar Modo Claro / Modo Oscuro.
     */
    private class ThemedCardPanel extends JPanel {
        private final int arc;
        private final Supplier<Color> leftAccent;

        ThemedCardPanel(int arc, Supplier<Color> leftAccent) {
            this.arc = arc;
            this.leftAccent = leftAccent;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            Shape shape = new RoundRectangle2D.Float(0, 0, w - 1, h - 1, arc, arc);
            g2.setColor(tm.cardBg());
            g2.fill(shape);
            if (leftAccent != null) {
                Shape oldClip = g2.getClip();
                g2.setClip(shape);
                g2.setColor(leftAccent.get());
                g2.fillRect(0, 0, 4, h);
                g2.setClip(oldClip);
            }
            g2.setColor(tm.cardBorder());
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private class HighlightIntRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean isSelected, boolean hasFocus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            aplicarColoresCelda(c, table, isSelected, row);
            setHorizontalAlignment(SwingConstants.CENTER);
            setFont(getFont().deriveFont(Font.BOLD));
            if (!isSelected) {
                int v = (value instanceof Number n) ? n.intValue() : 0;
                setForeground(v > 1 ? tm.orangeAccent() : tm.greenAccent());
            }
            return c;
        }
    }

    private class FiBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean isSelected, boolean hasFocus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            aplicarColoresCelda(c, table, isSelected, row);
            setHorizontalAlignment(SwingConstants.CENTER);
            String txt = value != null ? value.toString() : "";
            if (!txt.isEmpty()) {
                setFont(getFont().deriveFont(Font.BOLD));
                if (!isSelected) {
                    setForeground(tm.orangeAccent());
                }
            } else if (!isSelected) {
                setForeground(tm.textSecondary());
            }
            return c;
        }
    }
}
