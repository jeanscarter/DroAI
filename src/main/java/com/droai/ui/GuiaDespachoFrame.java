package com.droai.ui;

import com.droai.dao.GuiaDespachoDAO;
import com.droai.dao.NotaEntregaRutaDAO;
import com.droai.export.GuiaDespachoExporter;
import com.droai.model.ClienteNotasResumenRow.RutaPredefinida;
import com.droai.model.ClienteNotasResumenRow.ZonaItem;
import com.droai.model.FlotaDespachoStore;
import com.droai.model.FlotaDespachoStore.Chofer;
import com.droai.model.FlotaDespachoStore.FlotaData;
import com.droai.model.FlotaDespachoStore.Vehiculo;
import com.droai.model.GuiaDespachoFacturaRow;
import com.droai.model.SesionUsuario;
import com.droai.ui.components.Toast;
import com.droai.ui.print.GuiaDespachoPrintRenderer;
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
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * Módulo de Guía de Despacho de DroAI.
 *
 * <p>Permite al departamento de Despacho:</p>
 * <ul>
 *   <li>Consultar todas las facturas emitidas (saFacturaVenta) en un día o rango de 2, 3 o más días.</li>
 *   <li>Combinar libremente múltiples zonas no contiguas o usar Rutas Rápidas editables.</li>
 *   <li>Administrar su propia flota de Choferes (Nombre + Cédula) y Camionetas (Descripción + Placa)
 *       sin intervención de Sistemas, guardado en archivo compartido.</li>
 *   <li>Marcar o desmarcar individualmente facturas antes de generar la Guía.</li>
 *   <li>Imprimir / Vista Previa con el formato oficial y exportar a Excel (.xlsx) editable con fórmulas.</li>
 * </ul>
 */
public class GuiaDespachoFrame extends JFrame {

    private static final DecimalFormat DF_MONTO;
    private static final DecimalFormat DF_INT;
    private static final DateTimeFormatter DTF_FILE = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.of("es", "VE"));
        sym.setDecimalSeparator(',');
        sym.setGroupingSeparator('.');
        DF_MONTO = new DecimalFormat("#,##0.00", sym);
        DF_INT = new DecimalFormat("#,##0", sym);
    }

    private final ThemeManager tm = ThemeManager.get();
    private final GuiaDespachoDAO despachoDao = new GuiaDespachoDAO();
    private final NotaEntregaRutaDAO rutaDao = new NotaEntregaRutaDAO();

    // Controles fila 1 (Fechas, moneda y acciones)
    private DatePicker dateDesde;
    private DatePicker dateHasta;
    private JButton btnHoy;
    private JButton btn2Dias;
    private JButton btn3Dias;
    private JToggleButton btnUsd;
    private JToggleButton btnBs;
    private JButton btnConsultar;
    private JButton btnImprimir;
    private JButton btnExportar;

    // Controles fila 2 (Flota editable y título)
    private JComboBox<Chofer> cmbChofer;
    private JButton btnGestionChoferes;
    private JComboBox<Vehiculo> cmbVehiculo;
    private JButton btnGestionVehiculos;
    private JTextField txtTituloGuia;
    private JTextField txtBuscar;

    // Sidebar izquierdo: Rutas Rápidas + Zonas
    private JPanel rutasGridPanel;
    private final List<RutaPredefinida> rutasRapidas = new ArrayList<>();
    private String rutaActivaId = null;

    private JTextField txtBuscarZona;
    private JCheckBox chkSoloConFacturas;
    private JCheckBox chkExcluirEmpleados;
    private JPanel panelZonasCheckboxes;
    private JLabel lblZonasActivas;
    private final List<ZonaItem> catalogoZonas = new ArrayList<>();
    private final Map<String, JCheckBox> zonaCheckboxes = new LinkedHashMap<>();
    private final Set<String> zonasSeleccionadas = new LinkedHashSet<>();
    private boolean actualizandoCheckboxes = false;

    // KPIs y barra de selección
    private JLabel lblKpiClientes;
    private JLabel lblKpiFacturas;
    private JLabel lblKpiUnidades;
    private JLabel lblKpiNeto;
    private JLabel lblKpiSaldo;
    private JLabel lblPreviewConductor;
    private JComboBox<String> cmbFiltroFi;
    private JComboBox<String> cmbVendedor;

    // Tabla principal de facturas
    private DefaultTableModel modelFacturas;
    private JTable tblFacturas;
    private boolean actualizandoTabla = false;

    // Estado en memoria
    private boolean isBs = false; // Por defecto USD ($) como el reporte oficial
    private final List<Chofer> choferes = new ArrayList<>();
    private final List<Vehiculo> vehiculos = new ArrayList<>();
    private List<GuiaDespachoFacturaRow> facturasCargadas = new ArrayList<>();
    private List<GuiaDespachoFacturaRow> facturasFiltradas = new ArrayList<>();

    // Soporte dinámico de tema Claro / Oscuro
    private JButton btnTheme;
    private final List<JComponent> primaryLabels = new ArrayList<>();
    private final List<JComponent> secondaryLabels = new ArrayList<>();
    private final List<JScrollPane> themedScrollPanes = new ArrayList<>();
    private final Runnable themeListener;

    public GuiaDespachoFrame() {
        setTitle("DroAI — Guía de Despacho");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1460, 860);
        setMinimumSize(new Dimension(1180, 700));
        setExtendedState(JFrame.MAXIMIZED_BOTH);
        setLocationRelativeTo(null);

        IconHelper.applyAppIcon(this);
        Toast.setParentFrame(this);

        rutasRapidas.addAll(NotaEntregaRutaDAO.cargarRutasGuardadas());
        FlotaData flota = FlotaDespachoStore.cargar();
        choferes.addAll(flota.choferes());
        vehiculos.addAll(flota.vehiculos());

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

        // ── HEADER ──
        JPanel header = new JPanel(new MigLayout("insets 10 20 8 20, fillx", "[]push[]", "[]"));
        header.setOpaque(false);

        JPanel titleBox = new JPanel(new MigLayout("insets 0, wrap, gap 0", "[]", "[]2[]"));
        titleBox.setOpaque(false);

        JLabel lblTitle = new JLabel("🚚 Guía de Despacho — Facturación por Rutas y Flota");
        lblTitle.setFont(new Font("Segoe UI Emoji", Font.BOLD, 19));
        lblTitle.setForeground(tm.textPrimary());
        primaryLabels.add(lblTitle);
        titleBox.add(lblTitle);

        JLabel lblSub = new JLabel("Combina múltiples zonas, selecciona rango de fechas, asigna chofer/camioneta e imprime o exporta a Excel editable.");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblSub.setForeground(tm.textSecondary());
        secondaryLabels.add(lblSub);
        titleBox.add(lblSub);
        header.add(titleBox);

        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerActions.setOpaque(false);

        btnTheme = createSmallButton(tm.isDark() ? "☀ Claro" : "🌙 Oscuro");
        btnTheme.addActionListener(e -> tm.toggleTheme());
        headerActions.add(btnTheme);

        JButton btnVolver = createSmallButton("← Cerrar");
        btnVolver.addActionListener(e -> dispose());
        headerActions.add(btnVolver);
        header.add(headerActions);

        // ── BARRA SUPERIOR DE FILTROS Y FLOTA (2 filas limpias sin recorte) ──
        ThemedCardPanel filterCard = new ThemedCardPanel(12, null);
        filterCard.setLayout(new MigLayout("insets 10 14 10 14, fillx, wrap 1, gapy 8", "[grow, fill]", "[]"));

        // Fila 1: Fechas, accesos rápidos (Hoy / 2 Días / 3 Días), Moneda y Botones de Acción
        JPanel row1 = new JPanel(new MigLayout(
                "insets 0, fillx, gapx 6",
                "[]4[132!]6[]4[132!]6[]2[]2[]8[]2[]push[][][]",
                "[]"));
        row1.setOpaque(false);

        dateDesde = crearDatePicker(LocalDate.now());
        dateHasta = crearDatePicker(LocalDate.now());

        row1.add(createLabel("Desde:"));
        row1.add(dateDesde, "w 132!");
        row1.add(createLabel("Hasta:"));
        row1.add(dateHasta, "w 132!");

        btnHoy = createSmallButton("Hoy");
        btnHoy.setToolTipText("Facturas de hoy");
        btnHoy.addActionListener(e -> aplicarPresetFechas(0));
        row1.add(btnHoy);

        btn2Dias = createSmallButton("2 Días");
        btn2Dias.setToolTipText("Facturas de ayer y hoy");
        btn2Dias.addActionListener(e -> aplicarPresetFechas(1));
        row1.add(btn2Dias);

        btn3Dias = createSmallButton("3 Días");
        btn3Dias.setToolTipText("Facturas de los últimos 3 días");
        btn3Dias.addActionListener(e -> aplicarPresetFechas(2));
        row1.add(btn3Dias);

        ButtonGroup bgMoneda = new ButtonGroup();
        btnUsd = new JToggleButton("$ USD", true);
        btnBs = new JToggleButton("Bs", false);
        styleCurrencyToggle(btnUsd, true);
        styleCurrencyToggle(btnBs, false);
        bgMoneda.add(btnUsd);
        bgMoneda.add(btnBs);
        btnUsd.addActionListener(e -> cambiarMoneda(false));
        btnBs.addActionListener(e -> cambiarMoneda(true));
        row1.add(btnUsd);
        row1.add(btnBs);

        btnConsultar = createActionButton("🔍 Consultar", tm.accent());
        btnConsultar.addActionListener(e -> consultarFacturas());
        row1.add(btnConsultar);

        btnImprimir = createActionButton("🖨️ Imprimir Guía", tm.purpleAccent());
        btnImprimir.addActionListener(e -> imprimirGuia());
        row1.add(btnImprimir);

        btnExportar = createActionButton("📊 Excel Editable", tm.greenAccent());
        btnExportar.addActionListener(e -> exportarExcel());
        row1.add(btnExportar);

        filterCard.add(row1, "growx");

        // Fila 2: Conductor, Camioneta/Placa, Título de Guía y Búsqueda
        JPanel row2 = new JPanel(new MigLayout(
                "insets 0, fillx, gapx 6",
                "[]4[210:230:270]2[]10[]4[200:220:260]2[]10[]4[160:190:240]10[]4[grow, fill]",
                "[]"));
        row2.setOpaque(false);

        cmbChofer = new JComboBox<>();
        cmbChofer.setFont(new Font("Segoe UI", Font.BOLD, 11));
        cmbChofer.addActionListener(e -> actualizarBannerConductor());
        btnGestionChoferes = createSmallButton("⚙ Choferes");
        btnGestionChoferes.setToolTipText("Agregar, editar o eliminar choferes (Nombre y Cédula)");
        btnGestionChoferes.addActionListener(e -> abrirDialogoChoferes());

        cmbVehiculo = new JComboBox<>();
        cmbVehiculo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        cmbVehiculo.addActionListener(e -> actualizarBannerConductor());
        btnGestionVehiculos = createSmallButton("⚙ Camionetas");
        btnGestionVehiculos.setToolTipText("Agregar, editar o eliminar camionetas y placas");
        btnGestionVehiculos.addActionListener(e -> abrirDialogoVehiculos());

        txtTituloGuia = new JTextField("PLAZA");
        txtTituloGuia.setFont(new Font("Segoe UI", Font.BOLD, 12));
        txtTituloGuia.setToolTipText("Texto que aparecerá en el encabezado: GUIA DE DESPACHO DE <TÍTULO>");

        txtBuscar = new JTextField();
        txtBuscar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        txtBuscar.putClientProperty("JTextField.placeholderText", "Filtrar cliente, factura, control, pedido...");
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { aplicarFiltrosYRefrescar(); }
            public void removeUpdate(DocumentEvent e) { aplicarFiltrosYRefrescar(); }
            public void changedUpdate(DocumentEvent e) { aplicarFiltrosYRefrescar(); }
        });

        row2.add(createLabel("Conductor:"));
        row2.add(cmbChofer, "growx");
        row2.add(btnGestionChoferes);
        row2.add(createLabel("Camioneta:"));
        row2.add(cmbVehiculo, "growx");
        row2.add(btnGestionVehiculos);
        row2.add(createLabel("Título Guía:"));
        row2.add(txtTituloGuia, "growx");
        row2.add(createLabel("Buscar:"));
        row2.add(txtBuscar, "growx");

        filterCard.add(row2, "growx");

        JPanel topWrap = new JPanel(new BorderLayout(0, 4));
        topWrap.setOpaque(false);
        topWrap.add(header, BorderLayout.NORTH);
        JPanel filterPad = new JPanel(new BorderLayout());
        filterPad.setOpaque(false);
        filterPad.setBorder(new EmptyBorder(0, 18, 6, 18));
        filterPad.add(filterCard, BorderLayout.CENTER);
        topWrap.add(filterPad, BorderLayout.CENTER);
        root.add(topWrap, BorderLayout.NORTH);

        // ── CUERPO PRINCIPAL: SIDEBAR IZQUIERDO (RUTAS + ZONAS) + PANEL DERECHO (KPIs + TABLA) ──
        JPanel body = new JPanel(new BorderLayout(12, 0));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(2, 18, 14, 18));

        body.add(crearSidebarRutasYZonas(), BorderLayout.WEST);
        body.add(crearPanelPrincipalDerecho(), BorderLayout.CENTER);

        root.add(body, BorderLayout.CENTER);
        setContentPane(root);

        recargarCombosFlota(null, null);
    }

    private JComponent crearSidebarRutasYZonas() {
        ThemedCardPanel side = new ThemedCardPanel(12, null);
        side.setPreferredSize(new Dimension(280, 0));
        side.setLayout(new MigLayout("insets 10 10 10 10, fill, wrap 1, gapy 6", "[grow, fill]", "[][][][][grow, fill][]"));

        // Encabezado Rutas Rápidas
        JPanel hdrRutas = new JPanel(new MigLayout("insets 0, fillx", "[]push[]2[]", "[]"));
        hdrRutas.setOpaque(false);
        JLabel lblRutas = new JLabel("🗺️ Rutas Rápidas");
        lblRutas.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        lblRutas.setForeground(tm.textPrimary());
        primaryLabels.add(lblRutas);
        hdrRutas.add(lblRutas);

        JButton btnNuevaRuta = createTinyButton("+ Nueva");
        btnNuevaRuta.setToolTipText("Guardar la selección actual de zonas como una Ruta Rápida");
        btnNuevaRuta.addActionListener(e -> guardarRutaDesdeSeleccionActual());
        hdrRutas.add(btnNuevaRuta);

        JButton btnResetRutas = createTinyButton("↺");
        btnResetRutas.setToolTipText("Restaurar rutas predeterminadas");
        btnResetRutas.addActionListener(e -> restaurarRutasDefault());
        hdrRutas.add(btnResetRutas);
        side.add(hdrRutas, "growx");

        rutasGridPanel = new JPanel(new MigLayout("insets 0, fillx, wrap 2, gap 4", "[grow, fill][grow, fill]", "[]"));
        rutasGridPanel.setOpaque(false);
        reconstruirBotonesRutas();
        side.add(rutasGridPanel, "growx");

        // Separador Zonas
        JPanel hdrZonas = new JPanel(new MigLayout("insets 4 0 0 0, fillx", "[]push[]2[]", "[]"));
        hdrZonas.setOpaque(false);
        JLabel lblZonas = new JLabel("📍 Zonas (Multi-selección)");
        lblZonas.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        lblZonas.setForeground(tm.textPrimary());
        primaryLabels.add(lblZonas);
        hdrZonas.add(lblZonas);

        JButton btnTodasZ = createTinyButton("Todas");
        btnTodasZ.addActionListener(e -> seleccionarTodasZonas());
        hdrZonas.add(btnTodasZ);

        JButton btnLimpiarZ = createTinyButton("Limpiar");
        btnLimpiarZ.addActionListener(e -> limpiarZonas());
        hdrZonas.add(btnLimpiarZ);
        side.add(hdrZonas, "growx");

        // Buscador de zonas + toggles
        JPanel zonaControls = new JPanel(new MigLayout("insets 0, fillx, wrap 1, gapy 4", "[grow, fill]", "[]"));
        zonaControls.setOpaque(false);
        txtBuscarZona = new JTextField();
        txtBuscarZona.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtBuscarZona.putClientProperty("JTextField.placeholderText", "Buscar zona (ej: Mara, Norte, Plaza)...");
        txtBuscarZona.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
            public void removeUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
            public void changedUpdate(DocumentEvent e) { reconstruirCheckboxesZonas(); }
        });
        zonaControls.add(txtBuscarZona, "growx");

        JPanel chkRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chkRow.setOpaque(false);
        chkSoloConFacturas = new JCheckBox("Solo con facturas", true);
        chkSoloConFacturas.setOpaque(false);
        chkSoloConFacturas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        chkSoloConFacturas.addActionListener(e -> reconstruirCheckboxesZonas());
        chkRow.add(chkSoloConFacturas);

        chkExcluirEmpleados = new JCheckBox("Sin Empleados", true);
        chkExcluirEmpleados.setOpaque(false);
        chkExcluirEmpleados.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        chkExcluirEmpleados.addActionListener(e -> {
            reconstruirCheckboxesZonas();
            aplicarFiltrosYRefrescar();
        });
        chkRow.add(chkExcluirEmpleados);
        zonaControls.add(chkRow, "growx");
        side.add(zonaControls, "growx");

        // Lista scrolleable de checkboxes de zonas
        panelZonasCheckboxes = new JPanel(new MigLayout("insets 4, fillx, wrap 1, gapy 2", "[grow, fill]", "[]"));
        panelZonasCheckboxes.setBackground(tm.tableBg());
        JScrollPane spZonas = new JScrollPane(panelZonasCheckboxes);
        spZonas.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
        spZonas.getVerticalScrollBar().setUnitIncrement(16);
        themedScrollPanes.add(spZonas);
        side.add(spZonas, "grow");

        lblZonasActivas = new JLabel("Todas las zonas activas");
        lblZonasActivas.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblZonasActivas.setForeground(tm.textSecondary());
        secondaryLabels.add(lblZonasActivas);
        side.add(lblZonasActivas, "growx");

        return side;
    }

    private JComponent crearPanelPrincipalDerecho() {
        JPanel main = new JPanel(new BorderLayout(0, 10));
        main.setOpaque(false);

        // ── KPI STRIP ──
        JPanel kpiGrid = new JPanel(new GridLayout(1, 5, 10, 0));
        kpiGrid.setOpaque(false);

        lblKpiClientes = new JLabel("0");
        lblKpiFacturas = new JLabel("0 / 0");
        lblKpiUnidades = new JLabel("0");
        lblKpiNeto = new JLabel("$ 0,00");
        lblKpiSaldo = new JLabel("$ 0,00");

        kpiGrid.add(crearKpiCard("Clientes en Guía", lblKpiClientes, tm::accent));
        kpiGrid.add(crearKpiCard("Facturas Incluidas", lblKpiFacturas, tm::tealAccent));
        kpiGrid.add(crearKpiCard("Total Unidades", lblKpiUnidades, tm::purpleAccent));
        kpiGrid.add(crearKpiCard("Total Neto", lblKpiNeto, tm::greenAccent));
        kpiGrid.add(crearKpiCard("Total Saldo", lblKpiSaldo, tm::orangeAccent));

        main.add(kpiGrid, BorderLayout.NORTH);

        // ── TARJETA DE TABLA DE FACTURAS ──
        ThemedCardPanel tableCard = new ThemedCardPanel(12, null);
        tableCard.setLayout(new BorderLayout(0, 8));
        tableCard.setBorder(new EmptyBorder(10, 12, 10, 12));

        // Barra de selección y vista previa de conductor
        JPanel subBar = new JPanel(new MigLayout("insets 0, fillx, gapx 6", "[][][]10[]4[]10[]4[]push[]", "[]"));
        subBar.setOpaque(false);

        JButton btnMarcarTodas = createTinyButton("☑ Marcar Todas");
        btnMarcarTodas.addActionListener(e -> marcarTodasVisibles(true));
        subBar.add(btnMarcarTodas);

        JButton btnDesmarcarTodas = createTinyButton("☐ Desmarcar Todas");
        btnDesmarcarTodas.addActionListener(e -> marcarTodasVisibles(false));
        subBar.add(btnDesmarcarTodas);

        JButton btnSoloConSaldo = createTinyButton("💰 Solo con Saldo");
        btnSoloConSaldo.setToolTipText("Marca solo facturas con saldo pendiente (> 0)");
        btnSoloConSaldo.addActionListener(e -> marcarSoloConSaldo());
        subBar.add(btnSoloConSaldo);

        cmbFiltroFi = new JComboBox<>(new String[]{"Todas", "Solo *FI*", "Sin *FI*"});
        cmbFiltroFi.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbFiltroFi.addActionListener(e -> aplicarFiltrosYRefrescar());
        subBar.add(createLabel("Factor *FI*:"));
        subBar.add(cmbFiltroFi);

        cmbVendedor = new JComboBox<>(new String[]{"Todos"});
        cmbVendedor.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbVendedor.addActionListener(e -> aplicarFiltrosYRefrescar());
        subBar.add(createLabel("Vendedor:"));
        subBar.add(cmbVendedor);

        lblPreviewConductor = new JLabel("");
        lblPreviewConductor.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblPreviewConductor.setForeground(tm.accent());
        subBar.add(lblPreviewConductor);

        tableCard.add(subBar, BorderLayout.NORTH);

        // Modelo y tabla
        String[] cols = {
                "Incluir", "Cód. Cliente", "Cliente", "Zona", "Número",
                "Emisión", "Venc.", "Descripción", "Vend.", "N° Control",
                "Uds.", "Neto ($)", "Saldo ($)"
        };
        modelFacturas = new DefaultTableModel(cols, 0) {
            @Override
            public Class<?> getColumnClass(int col) {
                if (col == 0) return Boolean.class;
                if (col == 10 || col == 11 || col == 12) return Double.class;
                return String.class;
            }

            @Override
            public boolean isCellEditable(int row, int col) {
                return col == 0;
            }
        };

        modelFacturas.addTableModelListener(e -> {
            if (actualizandoTabla) return;
            if (e.getColumn() == 0 && e.getFirstRow() >= 0 && e.getFirstRow() < facturasFiltradas.size()) {
                Object val = modelFacturas.getValueAt(e.getFirstRow(), 0);
                boolean sel = Boolean.TRUE.equals(val);
                facturasFiltradas.get(e.getFirstRow()).setSeleccionada(sel);
                actualizarKpis();
                tblFacturas.repaint();
            }
        });

        tblFacturas = crearTablaFacturas(modelFacturas);
        JScrollPane spTable = new JScrollPane(tblFacturas);
        spTable.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
        themedScrollPanes.add(spTable);
        tableCard.add(spTable, BorderLayout.CENTER);

        main.add(tableCard, BorderLayout.CENTER);
        return main;
    }

    private JTable crearTablaFacturas(DefaultTableModel model) {
        JTable t = new JTable(model);
        t.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        t.setRowHeight(26);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        t.setAutoCreateRowSorter(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setShowHorizontalLines(true);
        t.setShowVerticalLines(true);
        t.setFillsViewportHeight(true);

        JTableHeader h = t.getTableHeader();
        h.setFont(new Font("Segoe UI", Font.BOLD, 11));
        h.setReorderingAllowed(false);

        int[] widths = {54, 92, 235, 115, 92, 82, 82, 290, 52, 90, 56, 98, 98};
        for (int i = 0; i < widths.length; i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        DefaultTableCellRenderer textRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                aplicarEstiloFila(c, table, isSelected, row, col);
                setHorizontalAlignment((col == 1 || col == 4 || col == 5 || col == 6 || col == 8 || col == 9)
                        ? SwingConstants.CENTER : SwingConstants.LEFT);
                return c;
            }
        };

        DefaultTableCellRenderer numRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int col) {
                if (value instanceof Number n) {
                    value = (col == 10) ? DF_INT.format(n.doubleValue()) : DF_MONTO.format(n.doubleValue());
                }
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                aplicarEstiloFila(c, table, isSelected, row, col);
                setHorizontalAlignment(SwingConstants.RIGHT);
                return c;
            }
        };

        t.setDefaultRenderer(Object.class, textRenderer);
        t.setDefaultRenderer(String.class, textRenderer);
        t.setDefaultRenderer(Double.class, numRenderer);

        // Doble clic en cualquier columna (excepto checkbox) alterna inclusión
        t.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int vr = t.rowAtPoint(e.getPoint());
                    int vc = t.columnAtPoint(e.getPoint());
                    if (vr >= 0 && vc > 0) {
                        int mr = t.convertRowIndexToModel(vr);
                        Boolean cur = (Boolean) modelFacturas.getValueAt(mr, 0);
                        modelFacturas.setValueAt(!Boolean.TRUE.equals(cur), mr, 0);
                    }
                }
            }
        });

        return t;
    }

    private void aplicarEstiloFila(Component c, JTable table, boolean isSelected, int viewRow, int viewCol) {
        int mr = table.convertRowIndexToModel(viewRow);
        boolean incluida = mr >= 0 && mr < facturasFiltradas.size() && facturasFiltradas.get(mr).isSeleccionada();
        if (isSelected) {
            c.setBackground(table.getSelectionBackground());
            c.setForeground(table.getSelectionForeground());
        } else {
            c.setBackground(viewRow % 2 == 0 ? tm.tableBg() : tm.tableAlt());
            c.setForeground(incluida ? tm.textPrimary() : tm.textSecondary());
        }
        if (mr >= 0 && mr < facturasFiltradas.size()) {
            GuiaDespachoFacturaRow r = facturasFiltradas.get(mr);
            if (!isSelected && incluida && viewCol == 12 && r.isPagada()) {
                c.setForeground(tm.greenAccent());
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  CARGA DE DATOS Y CONSULTA SQL
    // ═══════════════════════════════════════════════════════════════

    private void cargarCatalogoYConsultar() {
        btnConsultar.setEnabled(false);
        SwingWorker<List<ZonaItem>, Void> w = new SwingWorker<>() {
            @Override
            protected List<ZonaItem> doInBackground() throws Exception {
                return rutaDao.fetchZonas();
            }

            @Override
            protected void done() {
                try {
                    catalogoZonas.clear();
                    catalogoZonas.addAll(get());
                    // Seleccionar Plaza por defecto si existe en rutasRapidas
                    if (!rutasRapidas.isEmpty()) {
                        aplicarRutaRapida(rutasRapidas.get(0), false);
                    } else {
                        reconstruirCheckboxesZonas();
                    }
                } catch (Exception ex) {
                    Toast.show("Error cargando zonas: " + ex.getMessage(), Toast.Type.ERROR);
                } finally {
                    btnConsultar.setEnabled(true);
                    consultarFacturas();
                }
            }
        };
        w.execute();
    }

    private void aplicarPresetFechas(int diasAtras) {
        LocalDate hoy = LocalDate.now();
        dateDesde.setDate(hoy.minusDays(diasAtras));
        dateHasta.setDate(hoy);
        consultarFacturas();
    }

    private void consultarFacturas() {
        LocalDate desde = dateDesde.getDate();
        LocalDate hasta = dateHasta.getDate();
        if (desde == null || hasta == null) {
            Toast.show("Seleccione ambas fechas (Desde y Hasta).", Toast.Type.WARNING);
            return;
        }
        if (desde.isAfter(hasta)) {
            LocalDate tmp = desde;
            desde = hasta;
            hasta = tmp;
            dateDesde.setDate(desde);
            dateHasta.setDate(hasta);
        }

        final LocalDate fDesde = desde;
        final LocalDate fHasta = hasta;
        btnConsultar.setEnabled(false);
        btnConsultar.setText("⏳ Consultando...");

        SwingWorker<List<GuiaDespachoFacturaRow>, Void> w = new SwingWorker<>() {
            @Override
            protected List<GuiaDespachoFacturaRow> doInBackground() throws Exception {
                return despachoDao.fetchFacturasPorFecha(fDesde, fHasta);
            }

            @Override
            protected void done() {
                try {
                    facturasCargadas = get();
                    poblarComboVendedores();
                    reconstruirCheckboxesZonas();
                    aplicarFiltrosYRefrescar();
                    Toast.show("Facturas cargadas: " + facturasCargadas.size() + " documentos.", Toast.Type.SUCCESS);
                } catch (Exception ex) {
                    Toast.show("Error consultando facturas: " + ex.getMessage(), Toast.Type.ERROR);
                } finally {
                    btnConsultar.setEnabled(true);
                    btnConsultar.setText("🔍 Consultar");
                }
            }
        };
        w.execute();
    }

    private void poblarComboVendedores() {
        Object prev = cmbVendedor.getSelectedItem();
        Set<String> vens = new TreeSet<>();
        for (GuiaDespachoFacturaRow r : facturasCargadas) {
            if (!r.getCoVen().isEmpty()) {
                vens.add(r.getCoVen() + " - " + r.getVenDes());
            }
        }
        cmbVendedor.removeAllItems();
        cmbVendedor.addItem("Todos");
        for (String v : vens) cmbVendedor.addItem(v);
        if (prev != null) {
            cmbVendedor.setSelectedItem(prev);
        }
    }

    private void aplicarFiltrosYRefrescar() {
        String fiOpt = switch (cmbFiltroFi != null ? cmbFiltroFi.getSelectedIndex() : 0) {
            case 1 -> "SOLO_FI";
            case 2 -> "SIN_FI";
            default -> "TODAS";
        };
        String venOpt = cmbVendedor != null && cmbVendedor.getSelectedItem() != null
                ? cmbVendedor.getSelectedItem().toString() : "Todos";

        facturasFiltradas = GuiaDespachoDAO.filtrarFacturas(
                facturasCargadas,
                zonasSeleccionadas,
                chkExcluirEmpleados != null && chkExcluirEmpleados.isSelected(),
                fiOpt,
                venOpt,
                txtBuscar != null ? txtBuscar.getText() : ""
        );

        poblarTablaFacturas();
        actualizarKpis();
        actualizarLabelZonasActivas();
    }

    private void poblarTablaFacturas() {
        actualizandoTabla = true;
        try {
            modelFacturas.setRowCount(0);
            for (GuiaDespachoFacturaRow r : facturasFiltradas) {
                modelFacturas.addRow(new Object[]{
                        r.isSeleccionada(),
                        r.getCoCli(),
                        r.getCliDes(),
                        r.getZonDes(),
                        r.getDocNum(),
                        r.getFechaEmision(),
                        r.getFechaVencimiento(),
                        r.getDescrip(),
                        r.getCoVen(),
                        r.getNumControl(),
                        r.getUnidades(),
                        round2(r.getNeto(isBs)),
                        round2(r.getSaldo(isBs))
                });
            }
        } finally {
            actualizandoTabla = false;
        }
    }

    private void actualizarKpis() {
        Set<String> clientesInc = new HashSet<>();
        int inc = 0;
        double uds = 0, neto = 0, saldo = 0;
        for (GuiaDespachoFacturaRow r : facturasFiltradas) {
            if (!r.isSeleccionada()) continue;
            inc++;
            clientesInc.add(r.getCoCli());
            uds += r.getUnidades();
            neto += round2(r.getNeto(isBs));
            saldo += round2(r.getSaldo(isBs));
        }
        String sym = isBs ? "Bs " : "$ ";
        lblKpiClientes.setText(DF_INT.format(clientesInc.size()));
        lblKpiFacturas.setText(DF_INT.format(inc) + " / " + DF_INT.format(facturasFiltradas.size()));
        lblKpiUnidades.setText(DF_INT.format(uds));
        lblKpiNeto.setText(sym + DF_MONTO.format(neto));
        lblKpiSaldo.setText(sym + DF_MONTO.format(saldo));
    }

    private void cambiarMoneda(boolean bs) {
        this.isBs = bs;
        styleCurrencyToggle(btnUsd, !bs);
        styleCurrencyToggle(btnBs, bs);
        String sym = bs ? "Bs" : "$";
        tblFacturas.getColumnModel().getColumn(11).setHeaderValue("Neto (" + sym + ")");
        tblFacturas.getColumnModel().getColumn(12).setHeaderValue("Saldo (" + sym + ")");
        tblFacturas.getTableHeader().repaint();
        poblarTablaFacturas();
        actualizarKpis();
    }

    private void marcarTodasVisibles(boolean estado) {
        for (GuiaDespachoFacturaRow r : facturasFiltradas) {
            r.setSeleccionada(estado);
        }
        poblarTablaFacturas();
        actualizarKpis();
    }

    private void marcarSoloConSaldo() {
        for (GuiaDespachoFacturaRow r : facturasFiltradas) {
            r.setSeleccionada(!r.isPagada());
        }
        poblarTablaFacturas();
        actualizarKpis();
    }

    // ═══════════════════════════════════════════════════════════════
    //  RUTAS RÁPIDAS Y MULTI-ZONA
    // ═══════════════════════════════════════════════════════════════

    private void reconstruirBotonesRutas() {
        if (rutasGridPanel == null) return;
        rutasGridPanel.removeAll();

        for (RutaPredefinida ruta : rutasRapidas) {
            boolean activa = ruta.id().equals(rutaActivaId);
            JButton btn = new JButton(ruta.nombre());
            btn.setFont(new Font("Segoe UI Emoji", activa ? Font.BOLD : Font.PLAIN, 11));
            btn.setFocusPainted(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setToolTipText(ruta.descripcion() + " (Clic derecho para editar/eliminar)");
            if (activa) {
                btn.setBackground(tm.accent());
                btn.setForeground(tm.btnForegroundFor(tm.accent()));
            } else {
                btn.setBackground(tm.tableBg());
                btn.setForeground(tm.textPrimary());
            }
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(activa ? tm.accent() : tm.border(), 1),
                    BorderFactory.createEmptyBorder(5, 6, 5, 6)));
            btn.addActionListener(e -> aplicarRutaRapida(ruta, true));

            // Menú contextual para editar / eliminar ruta
            JPopupMenu menu = new JPopupMenu();
            JMenuItem miEdit = new JMenuItem("✎ Editar nombre o zonas de esta ruta");
            miEdit.addActionListener(e -> editarRutaRapida(ruta));
            JMenuItem miDel = new JMenuItem("✕ Eliminar esta ruta");
            miDel.addActionListener(e -> eliminarRutaRapida(ruta));
            menu.add(miEdit);
            menu.add(miDel);
            btn.setComponentPopupMenu(menu);

            rutasGridPanel.add(btn, "growx");
        }

        rutasGridPanel.revalidate();
        rutasGridPanel.repaint();
    }

    private void aplicarRutaRapida(RutaPredefinida ruta, boolean refrescar) {
        rutaActivaId = ruta.id();
        zonasSeleccionadas.clear();
        zonasSeleccionadas.addAll(ruta.codigosZona());

        String limpio = limpiarEmoji(ruta.nombre()).toUpperCase();
        if (txtTituloGuia != null) {
            txtTituloGuia.setText(limpio);
        }

        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        if (refrescar) {
            aplicarFiltrosYRefrescar();
        }
    }

    private void reconstruirCheckboxesZonas() {
        if (panelZonasCheckboxes == null) return;
        actualizandoCheckboxes = true;
        try {
            panelZonasCheckboxes.removeAll();
            zonaCheckboxes.clear();

            // Conteo de facturas por zona en la consulta actual
            Map<String, Integer> conteo = new HashMap<>();
            boolean exclEmp = chkExcluirEmpleados != null && chkExcluirEmpleados.isSelected();
            for (GuiaDespachoFacturaRow r : facturasCargadas) {
                if (exclEmp && r.isEmpleado()) continue;
                conteo.merge(r.getCoZon(), 1, Integer::sum);
            }

            String q = txtBuscarZona != null ? txtBuscarZona.getText().trim().toLowerCase() : "";
            boolean soloCon = chkSoloConFacturas != null && chkSoloConFacturas.isSelected();

            for (ZonaItem z : catalogoZonas) {
                int cnt = conteo.getOrDefault(z.coZon(), 0);
                boolean checked = zonasSeleccionadas.contains(z.coZon());
                if (soloCon && cnt == 0 && !checked) continue;
                if (!q.isEmpty() && !(z.coZon() + " " + z.zonDes()).toLowerCase().contains(q)) continue;

                String label = z.zonDes() + (cnt > 0 ? " (" + cnt + ")" : "");
                JCheckBox cb = new JCheckBox(label, checked);
                cb.setOpaque(false);
                cb.setFont(new Font("Segoe UI", cnt > 0 ? Font.BOLD : Font.PLAIN, 11));
                cb.setForeground(cnt > 0 ? tm.textPrimary() : tm.textSecondary());
                cb.setToolTipText("Código zona: " + z.coZon());
                cb.addActionListener(e -> {
                    if (actualizandoCheckboxes) return;
                    if (cb.isSelected()) {
                        zonasSeleccionadas.add(z.coZon());
                    } else {
                        zonasSeleccionadas.remove(z.coZon());
                    }
                    rutaActivaId = null;
                    reconstruirBotonesRutas();
                    sugerirTituloDesdeZonas();
                    aplicarFiltrosYRefrescar();
                });
                zonaCheckboxes.put(z.coZon(), cb);
                panelZonasCheckboxes.add(cb, "growx");
            }

            panelZonasCheckboxes.revalidate();
            panelZonasCheckboxes.repaint();
        } finally {
            actualizandoCheckboxes = false;
        }
    }

    private void sugerirTituloDesdeZonas() {
        if (txtTituloGuia == null) return;
        if (zonasSeleccionadas.isEmpty()) {
            txtTituloGuia.setText("TODAS LAS ZONAS");
            return;
        }
        List<String> nombres = new ArrayList<>();
        for (ZonaItem z : catalogoZonas) {
            if (zonasSeleccionadas.contains(z.coZon())) {
                nombres.add(z.zonDes().trim());
            }
        }
        if (nombres.size() <= 3) {
            txtTituloGuia.setText(String.join(" + ", nombres).toUpperCase());
        } else {
            txtTituloGuia.setText(nombres.get(0).toUpperCase() + " + " + (nombres.size() - 1) + " ZONAS");
        }
    }

    private void seleccionarTodasZonas() {
        rutaActivaId = null;
        zonasSeleccionadas.clear();
        txtTituloGuia.setText("TODAS LAS ZONAS");
        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        aplicarFiltrosYRefrescar();
    }

    private void limpiarZonas() {
        rutaActivaId = null;
        zonasSeleccionadas.clear();
        txtTituloGuia.setText("TODAS LAS ZONAS");
        reconstruirBotonesRutas();
        reconstruirCheckboxesZonas();
        aplicarFiltrosYRefrescar();
    }

    private void actualizarLabelZonasActivas() {
        if (zonasSeleccionadas.isEmpty()) {
            lblZonasActivas.setText("Filtro de zonas: Todas las zonas");
        } else {
            lblZonasActivas.setText("Zonas seleccionadas: " + zonasSeleccionadas.size());
        }
    }

    private void guardarRutaDesdeSeleccionActual() {
        if (zonasSeleccionadas.isEmpty()) {
            Toast.show("Marca al menos una zona para crear una Ruta Rápida.", Toast.Type.WARNING);
            return;
        }
        String nombre = JOptionPane.showInputDialog(this,
                "Nombre para la nueva Ruta Rápida (" + zonasSeleccionadas.size() + " zonas marcadas):",
                "Nueva Ruta Rápida", JOptionPane.PLAIN_MESSAGE);
        if (nombre == null || nombre.isBlank()) return;

        RutaPredefinida nueva = new RutaPredefinida(
                "CUSTOM_" + System.currentTimeMillis(),
                "🚚 " + nombre.trim(),
                nombre.trim(),
                new LinkedHashSet<>(zonasSeleccionadas)
        );
        rutasRapidas.add(nueva);
        try {
            NotaEntregaRutaDAO.guardarRutas(rutasRapidas);
            rutaActivaId = nueva.id();
            txtTituloGuia.setText(nombre.trim().toUpperCase());
            reconstruirBotonesRutas();
            Toast.show("Ruta guardada correctamente.", Toast.Type.SUCCESS);
        } catch (Exception ex) {
            Toast.show("Error guardando ruta: " + ex.getMessage(), Toast.Type.ERROR);
        }
    }

    private void editarRutaRapida(RutaPredefinida ruta) {
        String nuevoNombre = (String) JOptionPane.showInputDialog(this,
                "Nuevo nombre (se guardarán las " + zonasSeleccionadas.size()
                        + " zonas actualmente marcadas si hay zonas marcadas):",
                "Editar Ruta Rápida", JOptionPane.PLAIN_MESSAGE, null, null, ruta.nombre());
        if (nuevoNombre == null || nuevoNombre.isBlank()) return;

        Set<String> nuevasZonas = zonasSeleccionadas.isEmpty()
                ? new LinkedHashSet<>(ruta.codigosZona())
                : new LinkedHashSet<>(zonasSeleccionadas);

        int idx = rutasRapidas.indexOf(ruta);
        if (idx >= 0) {
            RutaPredefinida updated = new RutaPredefinida(ruta.id(), nuevoNombre.trim(), nuevoNombre.trim(), nuevasZonas);
            rutasRapidas.set(idx, updated);
            try {
                NotaEntregaRutaDAO.guardarRutas(rutasRapidas);
                reconstruirBotonesRutas();
                Toast.show("Ruta actualizada.", Toast.Type.SUCCESS);
            } catch (Exception ex) {
                Toast.show("Error actualizando ruta: " + ex.getMessage(), Toast.Type.ERROR);
            }
        }
    }

    private void eliminarRutaRapida(RutaPredefinida ruta) {
        int res = JOptionPane.showConfirmDialog(this,
                "¿Eliminar la Ruta Rápida \"" + ruta.nombre() + "\"?",
                "Confirmar", JOptionPane.YES_NO_OPTION);
        if (res != JOptionPane.YES_OPTION) return;
        rutasRapidas.remove(ruta);
        if (ruta.id().equals(rutaActivaId)) rutaActivaId = null;
        try {
            NotaEntregaRutaDAO.guardarRutas(rutasRapidas);
            reconstruirBotonesRutas();
            Toast.show("Ruta eliminada.", Toast.Type.INFO);
        } catch (Exception ex) {
            Toast.show("Error eliminando ruta: " + ex.getMessage(), Toast.Type.ERROR);
        }
    }

    private void restaurarRutasDefault() {
        int res = JOptionPane.showConfirmDialog(this,
                "¿Restaurar las Rutas Rápidas predeterminadas?",
                "Restaurar Rutas", JOptionPane.YES_NO_OPTION);
        if (res != JOptionPane.YES_OPTION) return;
        try {
            rutasRapidas.clear();
            rutasRapidas.addAll(NotaEntregaRutaDAO.restaurarRutasPorDefecto());
            reconstruirBotonesRutas();
            Toast.show("Rutas restauradas.", Toast.Type.SUCCESS);
        } catch (Exception ex) {
            Toast.show("Error restaurando rutas: " + ex.getMessage(), Toast.Type.ERROR);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  GESTIÓN AUTOGESTIONABLE DE FLOTA (CHOFERES Y CAMIONETAS)
    // ═══════════════════════════════════════════════════════════════

    private void recargarCombosFlota(String selectedChoferId, String selectedVehiculoId) {
        cmbChofer.removeAllItems();
        Chofer chToSelect = null;
        for (Chofer c : choferes) {
            cmbChofer.addItem(c);
            if (selectedChoferId != null && selectedChoferId.equals(c.id())) {
                chToSelect = c;
            }
        }
        if (chToSelect != null) {
            cmbChofer.setSelectedItem(chToSelect);
        } else if (cmbChofer.getItemCount() > 0) {
            cmbChofer.setSelectedIndex(0);
        }

        cmbVehiculo.removeAllItems();
        Vehiculo vhToSelect = null;
        for (Vehiculo v : vehiculos) {
            cmbVehiculo.addItem(v);
            if (selectedVehiculoId != null && selectedVehiculoId.equals(v.id())) {
                vhToSelect = v;
            }
        }
        if (vhToSelect != null) {
            cmbVehiculo.setSelectedItem(vhToSelect);
        } else if (cmbVehiculo.getItemCount() > 0) {
            cmbVehiculo.setSelectedIndex(0);
        }

        actualizarBannerConductor();
    }

    private void actualizarBannerConductor() {
        if (lblPreviewConductor == null) return;
        Chofer ch = (Chofer) cmbChofer.getSelectedItem();
        Vehiculo vh = (Vehiculo) cmbVehiculo.getSelectedItem();
        String line = GuiaDespachoExporter.construirLineaConductor(
                ch != null ? ch.nombreLimpio() : "",
                ch != null ? ch.cedulaLimpia() : "",
                vh != null ? vh.descripcionLimpia() : "",
                vh != null ? vh.placaLimpia() : ""
        );
        lblPreviewConductor.setText(line);
    }

    private void persistirFlota() {
        try {
            Path saved = FlotaDespachoStore.guardar(new FlotaData(new ArrayList<>(choferes), new ArrayList<>(vehiculos)));
            Toast.show("Flota guardada en " + saved.getFileName(), Toast.Type.SUCCESS);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "No se pudo guardar el catálogo de flota:\n" + ex.getMessage(),
                    "Error al guardar flota", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void abrirDialogoChoferes() {
        JDialog dlg = new JDialog(this, "⚙ Administrar Choferes — Guía de Despacho", Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(620, 440);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout(10, 10));

        DefaultTableModel m = new DefaultTableModel(new String[]{"Nombre Completo", "Cédula"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Chofer c : choferes) {
            m.addRow(new Object[]{c.nombreLimpio(), c.cedulaLimpia()});
        }

        JTable tbl = new JTable(m);
        tbl.setRowHeight(24);
        tbl.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        JTextField txtNombre = new JTextField();
        JTextField txtCedula = new JTextField();
        txtNombre.putClientProperty("JTextField.placeholderText", "Ej: NESTOR PERDOMO");
        txtCedula.putClientProperty("JTextField.placeholderText", "Ej: V-9.797.040");

        tbl.getSelectionModel().addListSelectionListener(ev -> {
            int r = tbl.getSelectedRow();
            if (r >= 0 && r < choferes.size()) {
                txtNombre.setText(choferes.get(r).nombreLimpio());
                txtCedula.setText(choferes.get(r).cedulaLimpia());
            }
        });

        JPanel form = new JPanel(new MigLayout("insets 10, fillx", "[][grow, fill]10[][140!]", "[]8[]"));
        form.add(new JLabel("Nombre:"));
        form.add(txtNombre, "growx");
        form.add(new JLabel("Cédula:"));
        form.add(txtCedula, "growx, wrap");

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton btnAdd = new JButton("➕ Agregar Nuevo");
        JButton btnUpd = new JButton("💾 Actualizar Seleccionado");
        JButton btnDel = new JButton("🗑 Eliminar");
        JButton btnClose = new JButton("Cerrar");

        btnAdd.addActionListener(e -> {
            String nom = txtNombre.getText().trim().toUpperCase();
            String ced = txtCedula.getText().trim().toUpperCase();
            if (nom.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "Ingrese el nombre del chofer.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Chofer nuevo = new Chofer("CH_" + System.currentTimeMillis(), nom, ced);
            choferes.add(nuevo);
            m.addRow(new Object[]{nuevo.nombreLimpio(), nuevo.cedulaLimpia()});
            txtNombre.setText("");
            txtCedula.setText("");
            persistirFlota();
            recargarCombosFlota(nuevo.id(), getSelectedVehiculoId());
        });

        btnUpd.addActionListener(e -> {
            int r = tbl.getSelectedRow();
            if (r < 0 || r >= choferes.size()) {
                JOptionPane.showMessageDialog(dlg, "Seleccione un chofer de la tabla para actualizar.", "Aviso", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            String nom = txtNombre.getText().trim().toUpperCase();
            String ced = txtCedula.getText().trim().toUpperCase();
            if (nom.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "El nombre no puede quedar vacío.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Chofer cur = choferes.get(r);
            Chofer upd = new Chofer(cur.id(), nom, ced);
            choferes.set(r, upd);
            m.setValueAt(upd.nombreLimpio(), r, 0);
            m.setValueAt(upd.cedulaLimpia(), r, 1);
            persistirFlota();
            recargarCombosFlota(upd.id(), getSelectedVehiculoId());
        });

        btnDel.addActionListener(e -> {
            int r = tbl.getSelectedRow();
            if (r < 0 || r >= choferes.size()) return;
            Chofer cur = choferes.get(r);
            int ok = JOptionPane.showConfirmDialog(dlg, "¿Eliminar al chofer \"" + cur.nombreLimpio() + "\"?",
                    "Confirmar eliminación", JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) return;
            choferes.remove(r);
            m.removeRow(r);
            txtNombre.setText("");
            txtCedula.setText("");
            persistirFlota();
            recargarCombosFlota(null, getSelectedVehiculoId());
        });

        btnClose.addActionListener(e -> dlg.dispose());

        btns.add(btnAdd);
        btns.add(btnUpd);
        btns.add(btnDel);
        btns.add(btnClose);
        form.add(btns, "span 4, growx");

        JLabel lblHint = new JLabel("  Agrega choferes fijos o suplentes (vacaciones/reemplazos). Los cambios se guardan para todos los equipos.");
        lblHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblHint.setBorder(new EmptyBorder(8, 8, 0, 8));

        dlg.add(lblHint, BorderLayout.NORTH);
        dlg.add(new JScrollPane(tbl), BorderLayout.CENTER);
        dlg.add(form, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }

    private void abrirDialogoVehiculos() {
        JDialog dlg = new JDialog(this, "⚙ Administrar Camionetas / Placas — Guía de Despacho", Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(620, 440);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout(10, 10));

        DefaultTableModel m = new DefaultTableModel(new String[]{"Descripción / Camioneta", "Placa"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Vehiculo v : vehiculos) {
            m.addRow(new Object[]{v.descripcionLimpia(), v.placaLimpia()});
        }

        JTable tbl = new JTable(m);
        tbl.setRowHeight(24);
        tbl.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        JTextField txtDesc = new JTextField();
        JTextField txtPlaca = new JTextField();
        txtDesc.putClientProperty("JTextField.placeholderText", "Ej: Camioneta 1 / NPR Blanca");
        txtPlaca.putClientProperty("JTextField.placeholderText", "Ej: A32AD7I");

        tbl.getSelectionModel().addListSelectionListener(ev -> {
            int r = tbl.getSelectedRow();
            if (r >= 0 && r < vehiculos.size()) {
                txtDesc.setText(vehiculos.get(r).descripcionLimpia());
                txtPlaca.setText(vehiculos.get(r).placaLimpia());
            }
        });

        JPanel form = new JPanel(new MigLayout("insets 10, fillx", "[][grow, fill]10[][130!]", "[]8[]"));
        form.add(new JLabel("Descripción:"));
        form.add(txtDesc, "growx");
        form.add(new JLabel("Placa:"));
        form.add(txtPlaca, "growx, wrap");

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton btnAdd = new JButton("➕ Agregar Nueva");
        JButton btnUpd = new JButton("💾 Actualizar Seleccionada");
        JButton btnDel = new JButton("🗑 Eliminar");
        JButton btnClose = new JButton("Cerrar");

        btnAdd.addActionListener(e -> {
            String desc = txtDesc.getText().trim();
            String placa = txtPlaca.getText().trim().toUpperCase();
            if (placa.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "Ingrese la placa del vehículo.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Vehiculo nuevo = new Vehiculo("VH_" + System.currentTimeMillis(), desc, placa);
            vehiculos.add(nuevo);
            m.addRow(new Object[]{nuevo.descripcionLimpia(), nuevo.placaLimpia()});
            txtDesc.setText("");
            txtPlaca.setText("");
            persistirFlota();
            recargarCombosFlota(getSelectedChoferId(), nuevo.id());
        });

        btnUpd.addActionListener(e -> {
            int r = tbl.getSelectedRow();
            if (r < 0 || r >= vehiculos.size()) {
                JOptionPane.showMessageDialog(dlg, "Seleccione una camioneta de la tabla para actualizar.", "Aviso", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            String desc = txtDesc.getText().trim();
            String placa = txtPlaca.getText().trim().toUpperCase();
            if (placa.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "La placa no puede quedar vacía.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Vehiculo cur = vehiculos.get(r);
            Vehiculo upd = new Vehiculo(cur.id(), desc, placa);
            vehiculos.set(r, upd);
            m.setValueAt(upd.descripcionLimpia(), r, 0);
            m.setValueAt(upd.placaLimpia(), r, 1);
            persistirFlota();
            recargarCombosFlota(getSelectedChoferId(), upd.id());
        });

        btnDel.addActionListener(e -> {
            int r = tbl.getSelectedRow();
            if (r < 0 || r >= vehiculos.size()) return;
            Vehiculo cur = vehiculos.get(r);
            int ok = JOptionPane.showConfirmDialog(dlg, "¿Eliminar el vehículo \"" + cur + "\"?",
                    "Confirmar eliminación", JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) return;
            vehiculos.remove(r);
            m.removeRow(r);
            txtDesc.setText("");
            txtPlaca.setText("");
            persistirFlota();
            recargarCombosFlota(getSelectedChoferId(), null);
        });

        btnClose.addActionListener(e -> dlg.dispose());

        btns.add(btnAdd);
        btns.add(btnUpd);
        btns.add(btnDel);
        btns.add(btnClose);
        form.add(btns, "span 4, growx");

        JLabel lblHint = new JLabel("  Registra tus camionetas y placas (agrega nuevas o elimina las que salgan de servicio). Compartido en red.");
        lblHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblHint.setBorder(new EmptyBorder(8, 8, 0, 8));

        dlg.add(lblHint, BorderLayout.NORTH);
        dlg.add(new JScrollPane(tbl), BorderLayout.CENTER);
        dlg.add(form, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }

    private String getSelectedChoferId() {
        Chofer c = (Chofer) cmbChofer.getSelectedItem();
        return c != null ? c.id() : null;
    }

    private String getSelectedVehiculoId() {
        Vehiculo v = (Vehiculo) cmbVehiculo.getSelectedItem();
        return v != null ? v.id() : null;
    }

    // ═══════════════════════════════════════════════════════════════
    //  IMPRESIÓN Y EXPORTACIÓN EXCEL EDITABLE
    // ═══════════════════════════════════════════════════════════════

    private List<GuiaDespachoFacturaRow> getFacturasIncluidas() {
        List<GuiaDespachoFacturaRow> list = new ArrayList<>();
        for (GuiaDespachoFacturaRow r : facturasFiltradas) {
            if (r.isSeleccionada()) list.add(r);
        }
        return list;
    }

    private String getUsuarioActualNombre() {
        if (SesionUsuario.isAutenticado() && SesionUsuario.current() != null) {
            return SesionUsuario.current().getNombreUsuario();
        }
        return System.getProperty("user.name", "DroAI");
    }

    private void imprimirGuia() {
        List<GuiaDespachoFacturaRow> incluidas = getFacturasIncluidas();
        if (incluidas.isEmpty()) {
            Toast.show("No hay facturas marcadas para incluir en la Guía de Despacho.", Toast.Type.WARNING);
            return;
        }
        Chofer ch = (Chofer) cmbChofer.getSelectedItem();
        Vehiculo vh = (Vehiculo) cmbVehiculo.getSelectedItem();

        GuiaDespachoPrintRenderer renderer = new GuiaDespachoPrintRenderer(
                incluidas,
                txtTituloGuia.getText(),
                dateDesde.getDate(),
                dateHasta.getDate(),
                ch != null ? ch.nombreLimpio() : "",
                ch != null ? ch.cedulaLimpia() : "",
                vh != null ? vh.descripcionLimpia() : "",
                vh != null ? vh.placaLimpia() : "",
                isBs,
                getUsuarioActualNombre()
        );
        renderer.mostrarVistaPreviaEImprimir(this);
    }

    private void exportarExcel() {
        List<GuiaDespachoFacturaRow> incluidas = getFacturasIncluidas();
        if (incluidas.isEmpty()) {
            Toast.show("No hay facturas marcadas para exportar.", Toast.Type.WARNING);
            return;
        }

        String rutaSlug = txtTituloGuia.getText().trim()
                .replaceAll("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]+", "_")
                .replaceAll("^_+|_+$", "");
        if (rutaSlug.isEmpty()) rutaSlug = "Despacho";

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Guardar Guía de Despacho (Excel Editable)");
        fc.setSelectedFile(new File("GuiaDespacho_" + rutaSlug + "_" + LocalDateTime.now().format(DTF_FILE) + ".xlsx"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".xlsx")) {
            file = new File(file.getAbsolutePath() + ".xlsx");
        }

        Chofer ch = (Chofer) cmbChofer.getSelectedItem();
        Vehiculo vh = (Vehiculo) cmbVehiculo.getSelectedItem();
        final File targetFile = file;

        btnExportar.setEnabled(false);
        SwingWorker<Void, Void> w = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                GuiaDespachoExporter.exportar(
                        targetFile,
                        incluidas,
                        txtTituloGuia.getText(),
                        dateDesde.getDate(),
                        dateHasta.getDate(),
                        ch != null ? ch.nombreLimpio() : "",
                        ch != null ? ch.cedulaLimpia() : "",
                        vh != null ? vh.descripcionLimpia() : "",
                        vh != null ? vh.placaLimpia() : "",
                        isBs,
                        getUsuarioActualNombre()
                );
                return null;
            }

            @Override
            protected void done() {
                btnExportar.setEnabled(true);
                try {
                    get();
                    Toast.show("Excel editable generado: " + targetFile.getName(), Toast.Type.SUCCESS);
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(targetFile);
                    }
                } catch (Exception ex) {
                    Toast.show("Error al exportar Excel: " + ex.getMessage(), Toast.Type.ERROR);
                }
            }
        };
        w.execute();
    }

    // ═══════════════════════════════════════════════════════════════
    //  TEMA CLARO / OSCURO DINÁMICO
    // ═══════════════════════════════════════════════════════════════

    private void aplicarTema() {
        if (btnTheme != null) {
            btnTheme.setText(tm.isDark() ? "☀ Claro" : "🌙 Oscuro");
        }
        for (JComponent c : primaryLabels) c.setForeground(tm.textPrimary());
        for (JComponent c : secondaryLabels) c.setForeground(tm.textSecondary());

        aplicarTemaDatePicker(dateDesde);
        aplicarTemaDatePicker(dateHasta);

        aplicarTemaCampo(txtTituloGuia);
        aplicarTemaCampo(txtBuscar);
        aplicarTemaCampo(txtBuscarZona);

        aplicarTemaCombo(cmbChofer);
        aplicarTemaCombo(cmbVehiculo);
        aplicarTemaCombo(cmbFiltroFi);
        aplicarTemaCombo(cmbVendedor);

        if (chkSoloConFacturas != null) chkSoloConFacturas.setForeground(tm.textPrimary());
        if (chkExcluirEmpleados != null) chkExcluirEmpleados.setForeground(tm.textPrimary());
        if (lblPreviewConductor != null) lblPreviewConductor.setForeground(tm.accent());

        styleCurrencyToggle(btnUsd, !isBs);
        styleCurrencyToggle(btnBs, isBs);
        aplicarColorBotonAccion(btnConsultar, tm.accent());
        aplicarColorBotonAccion(btnImprimir, tm.purpleAccent());
        aplicarColorBotonAccion(btnExportar, tm.greenAccent());

        if (panelZonasCheckboxes != null) {
            panelZonasCheckboxes.setBackground(tm.tableBg());
        }
        for (JScrollPane sp : themedScrollPanes) {
            sp.setBorder(BorderFactory.createLineBorder(tm.border(), 1));
            sp.getViewport().setBackground(tm.tableBg());
        }

        aplicarTemaTabla(tblFacturas);
        reconstruirBotonesRutas();
        if (!catalogoZonas.isEmpty()) {
            reconstruirCheckboxesZonas();
        }
        revalidate();
        repaint();
    }

    private void aplicarTemaCampo(JTextField f) {
        if (f == null) return;
        f.setBackground(tm.bgField());
        f.setForeground(tm.textPrimary());
        f.setCaretColor(tm.caret());
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(tm.border(), 1),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
    }

    private void aplicarTemaCombo(JComboBox<?> c) {
        if (c == null) return;
        c.setBackground(tm.bgField());
        c.setForeground(tm.textPrimary());
    }

    private void aplicarColorBotonAccion(JButton b, Color bg) {
        if (b == null) return;
        b.setBackground(bg);
        b.setForeground(tm.btnForegroundFor(bg));
    }

    private void styleCurrencyToggle(JToggleButton b, boolean active) {
        if (b == null) return;
        b.setFont(new Font("Segoe UI", Font.BOLD, 11));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (active) {
            b.setBackground(tm.accent());
            b.setForeground(tm.btnForegroundFor(tm.accent()));
        } else {
            b.setBackground(tm.cardBg());
            b.setForeground(tm.textSecondary());
        }
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(active ? tm.accent() : tm.border(), 1),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));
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

    private DatePicker crearDatePicker(LocalDate initial) {
        DatePickerSettings s = new DatePickerSettings(Locale.of("es", "VE"));
        s.setFormatForDatesCommonEra("dd/MM/yyyy");
        s.setAllowEmptyDates(false);
        DatePicker dp = new DatePicker(s);
        dp.setDate(initial);
        return dp;
    }

    private JPanel crearKpiCard(String title, JLabel valLabel, Supplier<Color> accent) {
        ThemedCardPanel card = new ThemedCardPanel(10, accent);
        card.setLayout(new MigLayout("insets 8 14 8 12, wrap 1, gapy 2", "[grow, fill]", "[]"));
        JLabel t = new JLabel(title);
        t.setFont(new Font("Segoe UI", Font.BOLD, 11));
        t.setForeground(tm.textSecondary());
        secondaryLabels.add(t);
        card.add(t);

        valLabel.setFont(new Font("Segoe UI", Font.BOLD, 18));
        valLabel.setForeground(tm.textPrimary());
        primaryLabels.add(valLabel);
        card.add(valLabel);
        return card;
    }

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
        b.setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
        return b;
    }

    private JButton createSmallButton(String text) {
        JButton b = new JButton(text) {
            @Override
            public Color getBackground() { return tm.cardBg(); }
            @Override
            public Color getForeground() { return tm.textPrimary(); }
        };
        b.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(tm.border(), 1),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        return b;
    }

    private JButton createTinyButton(String text) {
        JButton b = new JButton(text) {
            @Override
            public Color getBackground() { return tm.tableBg(); }
            @Override
            public Color getForeground() { return tm.textPrimary(); }
        };
        b.setFont(new Font("Segoe UI Emoji", Font.BOLD, 10));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(tm.border(), 1),
                BorderFactory.createEmptyBorder(3, 7, 3, 7)));
        return b;
    }

    private static String limpiarEmoji(String s) {
        if (s == null) return "";
        return s.replaceAll("^[\\p{So}\\p{Cs}\\p{Cn}\\s\\uFE0F]+", "").trim();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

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
}
