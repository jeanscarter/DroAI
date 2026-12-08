package com.droai.ui;

import com.droai.model.SesionUsuario;
import com.droai.service.AutoUpdateService;
import com.droai.ui.components.RoundedPanel;
import com.droai.ui.components.Toast;
import com.droai.ui.dialog.ComisionesPasswordDialog;
import com.droai.ui.dialog.TesoreriaPasswordDialog;
import com.droai.ui.util.IconHelper;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Dashboard Administrativo Principal — punto de entrada tras la autenticación.
 *
 * <p>
 * Presenta tarjetas de navegación hacia los módulos del sistema:
 * <ul>
 * <li>Gestión de Precios y Descuentos ({@link MainFrame})</li>
 * <li>Monitor Situacional / Reportes de Ventas
 * ({@link MonitorSituacionalFrame})</li>
 * <li>Auditoría y Usuarios (placeholder para módulos futuros)</li>
 * </ul>
 *
 * <p>
 * Colores gestionados dinámicamente por {@link ThemeManager} para soportar
 * tema claro/oscuro.
 */
public class AdminDashboardFrame extends JFrame {

    private final ThemeManager tm = ThemeManager.get();

    // ── Listener para repintar al cambiar tema ──
    private final Runnable themeListener;
    private JLabel lblBadgeSiad;
    private JLabel lblBadgeMonitorSiad;

    public AdminDashboardFrame() {
        setTitle("DroAI — Menú Principal Administrativo");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1240, 780);
        setMinimumSize(new Dimension(980, 640));
        setExtendedState(JFrame.MAXIMIZED_BOTH);
        setLocationRelativeTo(null);

        IconHelper.applyAppIcon(this);

        Toast.setParentFrame(this);

        buildUI();
        verificarAlertasSiad();

        // Registrar listener de tema
        themeListener = this::rebuildUI;
        tm.addThemeChangeListener(themeListener);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                tm.removeThemeChangeListener(themeListener);
            }
        });
    }

    private void rebuildUI() {
        buildUI();
        revalidate();
        repaint();
    }

    private void buildUI() {
        // ── Root panel con gradiente ──
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(tm.background());
                g2.fillRect(0, 0, getWidth(), getHeight());
                // Gradiente superior sutil
                g2.setPaint(new GradientPaint(0, 0, tm.gradientTop(),
                        0, 220, tm.gradientBottom()));
                g2.fillRect(0, 0, getWidth(), 220);
                g2.dispose();
            }
        };
        root.setOpaque(false);

        // ═══════════════════════════════════════════════════════════
        // HEADER
        // ═══════════════════════════════════════════════════════════
        JPanel header = new JPanel(new MigLayout(
                "insets 20 32 12 32, fillx", "[grow]push[]", "[]4[]"));
        header.setOpaque(false);

        // Logo + Título
        JPanel titleGroup = new JPanel(new MigLayout("insets 0, gap 12", "[][]", "[]"));
        titleGroup.setOpaque(false);

        JLabel lblLogo = new JLabel();
        ImageIcon icon = IconHelper.getAppImageIcon(44, 44);
        if (icon != null) {
            lblLogo.setIcon(icon);
        } else {
            lblLogo.setText("🧪");
            lblLogo.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 32));
        }
        titleGroup.add(lblLogo);

        JPanel titleTexts = new JPanel(new MigLayout("insets 0, wrap, gap 0", "[]", "[]2[]"));
        titleTexts.setOpaque(false);
        JLabel lblTitle = new JLabel("Menú Principal Administrativo");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 22));
        lblTitle.setForeground(tm.textPrimary());
        titleTexts.add(lblTitle);

        JLabel lblSubtitle = new JLabel("DroAI — Sistema de Gestión Integral");
        lblSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSubtitle.setForeground(tm.textSecondary());
        titleTexts.add(lblSubtitle);

        titleGroup.add(titleTexts);
        header.add(titleGroup);

        // Info de sesión + Botón de tema
        JPanel rightPanel = new JPanel(new MigLayout("insets 0, wrap, gap 0, alignx right", "[right]", "[]8[]"));
        rightPanel.setOpaque(false);

        // Botones de acción en encabezado
        JPanel topActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        topActions.setOpaque(false);

        JButton btnUpdate = new JButton("🔄 Actualizaciones");
        btnUpdate.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 11));
        btnUpdate.setFocusPainted(false);
        btnUpdate.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnUpdate.setBackground(tm.cardBg());
        btnUpdate.setForeground(tm.textPrimary());
        btnUpdate.setToolTipText("Comprobar si hay una versión más reciente en el servidor");
        btnUpdate.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(tm.border(), 1),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)));
        btnUpdate.addActionListener(e -> AutoUpdateService.checkAndUpdate(true));
        topActions.add(btnUpdate);

        // Botón de cambio de tema
        JButton btnTema = new JButton(tm.isDark() ? "☀ Claro" : "🌙 Oscuro");
        btnTema.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        btnTema.setFocusPainted(false);
        btnTema.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnTema.setBackground(tm.cardBg());
        btnTema.setForeground(tm.textPrimary());
        btnTema.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(tm.border(), 1),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)));
        btnTema.addActionListener(e -> tm.toggleTheme());
        topActions.add(btnTema);

        rightPanel.add(topActions);

        JPanel sessionInfo = new JPanel(new MigLayout("insets 0, wrap, gap 0, alignx right", "[right]", "[]2[]2[]"));
        sessionInfo.setOpaque(false);
        if (SesionUsuario.isAutenticado()) {
            SesionUsuario s = SesionUsuario.current();
            JLabel lblUser = new JLabel("👤 " + s.getNombreUsuario() + " (" + s.getCoUsuario() + ")");
            lblUser.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
            lblUser.setForeground(tm.textPrimary());
            sessionInfo.add(lblUser);

            JLabel lblNivel = new JLabel(s.getNivelDescripcion());
            lblNivel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            lblNivel.setForeground(tm.greenAccent());
            sessionInfo.add(lblNivel);

            JLabel lblMaquina = new JLabel("🖥 " + s.getMaquina());
            lblMaquina.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 10));
            lblMaquina.setForeground(tm.textSecondary());
            sessionInfo.add(lblMaquina);
        }
        rightPanel.add(sessionInfo);

        header.add(rightPanel);

        root.add(header, BorderLayout.NORTH);

        // ═══════════════════════════════════════════════════════════
        // CONTENT — Cards Grid
        // ═══════════════════════════════════════════════════════════
        JPanel content = new JPanel(new MigLayout(
                "insets 12 28 12 28, gap 16, center, wrap 3, fill",
                "[grow, fill, sg col][grow, fill, sg col][grow, fill, sg col]",
                "[grow, fill, sg row][grow, fill, sg row][grow, fill, sg row]"));
        content.setOpaque(false);

        // ── Tarjeta 1: Gestión de Precios ──
        content.add(createModuleCard(
                "📊",
                "Gestión de Precios y Descuentos",
                "Listado de precios, Descuentos por Volumen (DV),\nDescuento por Producto (DP/DA), Importación masiva.",
                tm.accent(),
                this::abrirGestionPrecios), "grow");

        // ── Tarjeta 2: Gestión Comercial ──
        content.add(createModuleCard(
                "💼",
                "Gestión Comercial",
                "Análisis de ventas por valores y unidades,\nfiltros por Mes, Vendedor, Zona, Proveedor y Cliente.",
                tm.tealAccent(),
                this::abrirGestionComercial), "grow");

        // ── Tarjeta 3: Monitor Situacional ──
        content.add(createModuleCard(
                "📈",
                "Monitor Situacional",
                "Reportes de ventas, indicadores KPI,\nagrupaciones por alícuota y exportación.",
                tm.greenAccent(),
                this::abrirMonitorSituacional), "grow");

        // ── Tarjeta 4: Ajustes de Inventario ──
        content.add(createModuleCard(
                "📦",
                "Ajustes de Inventario",
                "Ajustes de Entrada y Salida, stock total por almacén,\ndesglose por lote y fecha de vencimiento.",
                tm.tealAccent(),
                this::abrirAjustesInventario), "grow");

        // ── Tarjeta 5: Cálculo de Comisiones ──
        content.add(createModuleCard(
                "💰",
                "Cálculo de Comisiones",
                "Relación quincenal por vendedor, reglas por días calle,\nbase sin IVA y exportación oficial Excel.",
                tm.purpleAccent(),
                this::abrirCalculoComisiones), "grow");

        // ── Tarjeta 6: Cuentas por Cobrar (CxC) ──
        content.add(createModuleCard(
                "📋",
                "Cuentas por Cobrar (CxC)",
                "Estado de cuentas y antigüedad de saldos,\nreporte multimoneda USD, analistas y exportación.",
                tm.orangeAccent(),
                this::abrirCuentasPorCobrar), "grow");

        // ── Tarjeta 7: Notas de Crédito / Doc. Venta ──
        content.add(createModuleCard(
                "📄",
                "Notas de Crédito (Doc. Venta)",
                "Documentos de venta, consulta y anulación,\nconversión multimoneda e impresión fiscal.",
                tm.accent(),
                this::abrirNotasCredito), "grow");

        // ── Tarjeta 8: Tesorería y Control de Pagos ──
        content.add(createModuleCard(
                "🏦",
                "Tesorería y Pagos",
                "Control de arqueo diario, clasificación OP/MB,\nconciliación bancaria y validación Profit.",
                tm.greenAccent(),
                this::abrirTesoreriaPagos), "grow");

        // ── Tarjeta 9: Auditoría y Control de Lotes (Exclusivo DV y JG) ──
        content.add(createModuleCard(
                "🔍",
                "Auditoría y Control de Lotes",
                "Discrepancias Almacén vs. Lotes, historial Kardex,\nedición de vencimientos y nivelación en 1-Clic.",
                tm.purpleAccent(),
                this::abrirAuditoriaLotes), "grow");

        // ── Tarjeta 10: Auditoría Pedidos Web vs. Facturación SIAD ──
        lblBadgeSiad = new JLabel(" ");
        lblBadgeSiad.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblBadgeSiad.setForeground(new Color(239, 68, 68));
        lblBadgeSiad.setVisible(false);

        content.add(createModuleCard(
                "📑",
                "Auditoría Pedidos vs. Facturación",
                "Control de pedidos web enviados al SIAD,\nauditoría de renglones facturados, faltantes y notas 'B'.",
                tm.accent(),
                this::abrirAuditoriaPedidosFacturacion,
                lblBadgeSiad), "grow");

        // ── Tarjeta 11: Valuación de Inventario y Kárdex (Exclusivo NB, JR, ND, JG, CN) ──
        content.add(createModuleCard(
                "🏷️",
                "Valuación de Inventario y Kárdex",
                "Existencia al corte, capas FIFO de compra,\ncosto promedio en Bs/USD, consignación y Kárdex.",
                tm.greenAccent(),
                this::abrirValuacionInventario), "grow");

        // ── Tarjeta 12: Monitor y Recuperación de Pedidos SIAD ──
        lblBadgeMonitorSiad = new JLabel(" ");
        lblBadgeMonitorSiad.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblBadgeMonitorSiad.setForeground(new Color(239, 68, 68));
        lblBadgeMonitorSiad.setVisible(false);

        content.add(createModuleCard(
                "⚡",
                "Monitor de Pedidos Web SIAD",
                "Rastreo instantáneo de pedidos web, bandeja en vivo\nde rebotados, reasignación FEFO y reenvío a SIAD.",
                new Color(234, 88, 12),
                this::abrirMonitorPedidosSiad,
                lblBadgeMonitorSiad), "grow");

        // ── Tarjeta 13: Notas de Entrega por Rutas y Zonas ──
        content.add(createModuleCard(
                "🗺️",
                "Notas de Entrega por Rutas",
                "Reporte de notas de entrega por cliente agrupadas\npor rutas combinadas (Plaza, Costa Oriental, Mara/Moján, Falcón).",
                tm.tealAccent(),
                this::abrirNotasEntregaPorRutas), "grow");

        // ── Tarjeta 14: Guía de Despacho ──
        content.add(createModuleCard(
                "🚚",
                "Guía de Despacho",
                "Guía de despacho por rutas multi-zona y rango de fechas,\nflota editable (choferes/placas), impresión y Excel editable.",
                tm.orangeAccent(),
                this::abrirGuiaDespacho), "grow");

        JScrollPane scrollPane = new JScrollPane(content);
        scrollPane.setBorder(null);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        root.add(scrollPane, BorderLayout.CENTER);

        // ═══════════════════════════════════════════════════════════
        // FOOTER
        // ═══════════════════════════════════════════════════════════
        JPanel footer = new JPanel(new MigLayout("insets 12 32 12 32, fillx", "[]push[]", "[]"));
        footer.setOpaque(false);

        JLabel lblVersion = new JLabel("DroAI v1.0 — Sistema Administrativo");
        lblVersion.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        lblVersion.setForeground(tm.textSecondary());
        footer.add(lblVersion);

        if (SesionUsuario.isAutenticado()) {
            JLabel lblFooterMachine = new JLabel("Estación: " + SesionUsuario.current().getMaquina());
            lblFooterMachine.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            lblFooterMachine.setForeground(tm.textSecondary());
            footer.add(lblFooterMachine);
        }

        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
    }

    // ═══════════════════════════════════════════════════════════════
    // Creación de tarjetas de módulo
    // ═══════════════════════════════════════════════════════════════

    /**
     * Crea una tarjeta de módulo con icono, título, descripción y acción de clic.
     */
    private JPanel createModuleCard(String icon, String title, String description,
            Color accentColor, Runnable onClickAction) {
        return createModuleCard(icon, title, description, accentColor, onClickAction, null);
    }

    private JPanel createModuleCard(String icon, String title, String description,
            Color accentColor, Runnable onClickAction, JComponent badge) {
        RoundedPanel card = new RoundedPanel(16, true);
        card.setBackground(tm.cardBg());
        card.setLayout(new MigLayout("insets 22 16 16 16, wrap, fillx", "[grow, center]", "[]6[]4[grow, center]push[]"));
        card.setCursor(onClickAction != null
                ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                : Cursor.getDefaultCursor());

        // Borde inferior de color acento
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 3, 0, accentColor),
                BorderFactory.createEmptyBorder(0, 0, 0, 0)));

        // Ícono grande con margen superior y padding interno para evitar recorte de glifos
        JLabel lblIcon = new JLabel(icon);
        lblIcon.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 36));
        lblIcon.setForeground(tm.textPrimary());
        lblIcon.setHorizontalAlignment(SwingConstants.CENTER);
        lblIcon.setBorder(BorderFactory.createEmptyBorder(6, 6, 2, 6));
        card.add(lblIcon, "center, gaptop 4, gapbottom 4");

        // Título
        JLabel lblTitle = new JLabel("<html><center>" + title + "</center></html>");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTitle.setForeground(tm.textPrimary());
        lblTitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(lblTitle, "center, gapbottom 2");

        // Descripción
        JLabel lblDesc = new JLabel("<html><center>" + description.replace("\n", "<br>") + "</center></html>");
        lblDesc.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblDesc.setForeground(tm.textSecondary());
        lblDesc.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(lblDesc, "center, grow");

        if (badge != null) {
            card.add(badge, "center, gaptop 4, gapbottom 2");
        }

        // Botón de acción
        if (onClickAction != null) {
            JButton btnAcceder = new JButton("Acceder →");
            btnAcceder.setFont(new Font("Segoe UI", Font.BOLD, 12));
            btnAcceder.setBackground(accentColor);
            btnAcceder.setForeground(tm.btnForegroundFor(accentColor));
            btnAcceder.setFocusPainted(false);
            btnAcceder.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btnAcceder.setBorder(BorderFactory.createEmptyBorder(8, 24, 8, 24));
            btnAcceder.addActionListener(e -> onClickAction.run());
            card.add(btnAcceder, "center");
        } else {
            JLabel lblProximamente = new JLabel("Próximamente");
            lblProximamente.setFont(new Font("Segoe UI", Font.ITALIC, 11));
            lblProximamente.setForeground(tm.textLabel());
            card.add(lblProximamente, "center, gaptop 6, gapbottom 6");
        }

        // Hover effect
        if (onClickAction != null) {
            card.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    card.setBackground(tm.cardHover());
                    card.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    card.setBackground(tm.cardBg());
                    card.repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    onClickAction.run();
                }
            });
        }

        return card;
    }

    // ═══════════════════════════════════════════════════════════════
    // Acciones de navegación
    // ═══════════════════════════════════════════════════════════════

    /**
     * Abre el módulo de Gestión de Precios y Descuentos (MainFrame existente).
     */
    private void abrirGestionPrecios() {
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el Monitor Situacional / Reportes de Ventas.
     */
    private void abrirMonitorSituacional() {
        SwingUtilities.invokeLater(() -> {
            MonitorSituacionalFrame frame = new MonitorSituacionalFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Cálculo de Comisiones con protección por clave.
     */
    private void abrirCalculoComisiones() {
        ComisionesPasswordDialog dialog = new ComisionesPasswordDialog(this);
        dialog.setVisible(true);
        if (dialog.isAutenticado()) {
            SwingUtilities.invokeLater(() -> {
                ComisionesFrame frame = new ComisionesFrame();
                frame.setVisible(true);
            });
        }
    }

    /**
     * Abre el módulo de Ajustes de Inventario (Entrada y Salida).
     */
    private void abrirAjustesInventario() {
        SwingUtilities.invokeLater(() -> {
            AjusteInventarioFrame frame = new AjusteInventarioFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Gestión Comercial.
     */
    private void abrirGestionComercial() {
        SwingUtilities.invokeLater(() -> {
            GestionComercialFrame frame = new GestionComercialFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Estado de Cuentas por Cobrar (CxC).
     */
    private void abrirCuentasPorCobrar() {
        SwingUtilities.invokeLater(() -> {
            CxCDocumentoFrame frame = new CxCDocumentoFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Usuarios autorizados para acceder a Notas de Crédito / Documentos de Venta.
     */
    private static final java.util.Set<String> USUARIOS_AUTORIZADOS_NCR = java.util.Set.of("JG", "CN", "OP", "JR", "ND", "FC");

    /**
     * Abre el módulo de Notas de Crédito / Documento de Venta con validación de usuario.
     */
    private void abrirNotasCredito() {
        if (!SesionUsuario.isAutenticado()) {
            Toast.show("Debes iniciar sesión para acceder a este módulo", Toast.Type.WARNING);
            return;
        }

        String coUsuario = SesionUsuario.current().getCoUsuario().trim().toUpperCase();
        if (!USUARIOS_AUTORIZADOS_NCR.contains(coUsuario)) {
            JOptionPane.showMessageDialog(this,
                    "<html><body style='width: 320px; font-family: sans-serif;'>"
                    + "<h3 style='color: #ef4444; margin-bottom: 8px;'>🔒 Acceso Restringido</h3>"
                    + "El usuario <b>" + coUsuario + "</b> no tiene autorización para acceder al módulo de Notas de Crédito.<br><br>"
                    + "<span style='color: #64748b;'>Usuarios autorizados:</span> <b>JG, CN, OP, JR, ND, FC</b>.</body></html>",
                    "Seguridad — Control de Acceso",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            DocumentoVentaFrame frame = new DocumentoVentaFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Usuarios autorizados exclusivamente para acceder a Tesorería y Control de Pagos.
     */
    private static final java.util.Set<String> USUARIOS_AUTORIZADOS_TESORERIA = java.util.Set.of("CN", "JG");

    /**
     * Abre el módulo de Tesorería y Control de Pagos con validación de usuario (CN y JG).
     */
    private void abrirTesoreriaPagos() {
        if (SesionUsuario.isAutenticado()) {
            String coUsuario = SesionUsuario.current().getCoUsuario().trim().toUpperCase();
            int nivel = SesionUsuario.current().getNivel();

            if (!USUARIOS_AUTORIZADOS_TESORERIA.contains(coUsuario) && nivel > 0) {
                TesoreriaPasswordDialog dialog = new TesoreriaPasswordDialog(this);
                dialog.setVisible(true);
                if (!dialog.isAutenticado()) {
                    return;
                }
            }
        }

        SwingUtilities.invokeLater(() -> {
            TesoreriaPagosFrame frame = new TesoreriaPagosFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Auditoría y Control de Lotes con validación estricta de usuario (DV y JG).
     */
    private void abrirAuditoriaLotes() {
        if (!AuditoriaLotesFrame.verificarAutorizacion(this)) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            AuditoriaLotesFrame frame = new AuditoriaLotesFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Auditoría de Pedidos Web vs. Facturación SIAD.
     */
    private void abrirAuditoriaPedidosFacturacion() {
        SwingUtilities.invokeLater(() -> {
            AuditoriaPedidosFacturacionFrame frame = new AuditoriaPedidosFacturacionFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Usuarios autorizados exclusivamente para acceder a Valuación de Inventario y Kárdex.
     * NB = Nicolás Brooks, JR = Jhonny Ríos, ND = Nelson Dática, JG = Jean Gutiérrez, CN = Carla Navarro.
     */
    private static final java.util.Set<String> USUARIOS_AUTORIZADOS_VALUACION = java.util.Set.of("NB", "JR", "ND", "JG", "CN");

    /**
     * Abre el módulo de Valuación de Inventario con validación de usuarios autorizados.
     */
    private void abrirValuacionInventario() {
        if (!SesionUsuario.isAutenticado()) {
            Toast.show("Debes iniciar sesión para acceder a este módulo", Toast.Type.WARNING);
            return;
        }

        String coUsuario = SesionUsuario.current().getCoUsuario().trim().toUpperCase();
        int nivel = SesionUsuario.current().getNivel();

        if (!USUARIOS_AUTORIZADOS_VALUACION.contains(coUsuario) && nivel > 0) {
            JOptionPane.showMessageDialog(this,
                    "<html><body style='width: 320px; font-family: sans-serif;'>"
                    + "<h3 style='color: #ef4444; margin-bottom: 8px;'>🔒 Acceso Restringido</h3>"
                    + "El usuario <b>" + coUsuario + "</b> no tiene autorización para acceder a la Valuación de Inventario.<br><br>"
                    + "<span style='color: #64748b;'>Usuarios autorizados:</span> <b>NB, JR, ND, JG, CN</b>.</body></html>",
                    "Seguridad — Control de Acceso",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            InventarioValoradoFrame frame = new InventarioValoradoFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo independiente de Monitor y Recuperación de Pedidos SIAD ("sesión aparte").
     */
    private void abrirMonitorPedidosSiad() {
        SwingUtilities.invokeLater(() -> {
            MonitorPedidosSiadFrame frame = new MonitorPedidosSiadFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Notas de Entrega por Cliente agrupadas por Rutas y Múltiples Zonas.
     */
    private void abrirNotasEntregaPorRutas() {
        SwingUtilities.invokeLater(() -> {
            NotaEntregaRutaFrame frame = new NotaEntregaRutaFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Abre el módulo de Guía de Despacho (facturas por rutas multi-zona, flota editable, impresión y Excel).
     */
    private void abrirGuiaDespacho() {
        SwingUtilities.invokeLater(() -> {
            GuiaDespachoFrame frame = new GuiaDespachoFrame();
            frame.setVisible(true);
        });
    }

    /**
     * Comprueba en segundo plano si existen pedidos rebotados en la carpeta de error de SIAD
     * y actualiza las tarjetas correspondientes en el menú principal.
     */
    private void verificarAlertasSiad() {
        SwingWorker<Integer, Void> worker = new SwingWorker<>() {
            @Override
            protected Integer doInBackground() {
                return com.droai.dao.SiadPedidosDAO.contarPedidosEnError();
            }

            @Override
            protected void done() {
                try {
                    int errCount = get();
                    if (errCount > 0) {
                        String txtAlerta = "🚨 " + errCount + " rebotado" + (errCount > 1 ? "s" : "") + " en SIAD";
                        if (lblBadgeSiad != null) {
                            lblBadgeSiad.setText(txtAlerta);
                            lblBadgeSiad.setVisible(true);
                        }
                        if (lblBadgeMonitorSiad != null) {
                            lblBadgeMonitorSiad.setText(txtAlerta);
                            lblBadgeMonitorSiad.setVisible(true);
                        }
                    } else {
                        if (lblBadgeSiad != null) lblBadgeSiad.setVisible(false);
                        if (lblBadgeMonitorSiad != null) lblBadgeMonitorSiad.setVisible(false);
                    }
                } catch (Exception ignored) {}
            }
        };
        worker.execute();
    }
}