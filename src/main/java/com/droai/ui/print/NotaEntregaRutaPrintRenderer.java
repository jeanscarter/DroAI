package com.droai.ui.print;

import com.droai.model.ClienteNotasResumenRow;
import com.droai.model.NotaEntregaRutaRow;

import javax.swing.*;
import java.awt.*;
import java.awt.print.*;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Renderizador de impresión multipágina para el reporte "Notas de Entrega por Cliente (por Ruta)".
 * Replica la claridad del reporte de Profit Plus agrupado por cliente, permitiendo combinar
 * múltiples zonas no contiguas (Plaza, Mara + Moján, Costa Oriental, Falcón, etc.).
 */
public class NotaEntregaRutaPrintRenderer implements Printable {

    private static final SimpleDateFormat SDF_FECHA = new SimpleDateFormat("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DTF_NOW = DateTimeFormatter.ofPattern("dd/MM/yyyy hh:mm a");

    private static final DecimalFormat DF_MONEY;
    private static final DecimalFormat DF_INT;

    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.of("es", "VE"));
        sym.setDecimalSeparator(',');
        sym.setGroupingSeparator('.');
        DF_MONEY = new DecimalFormat("#,##0.00", sym);
        DF_INT = new DecimalFormat("#,##0", sym);
    }

    private enum LineType {
        CLIENT_HEADER,
        NOTE_ROW,
        CLIENT_SUBTOTAL,
        GRAND_TOTAL
    }

    private record PrintLine(LineType type, ClienteNotasResumenRow cliente, NotaEntregaRutaRow nota) {}

    private final List<ClienteNotasResumenRow> clientes;
    private final String rutaDescripcion;
    private final LocalDate desde;
    private final LocalDate hasta;
    private final String statusTexto;
    private final boolean isBs;
    private final String fechaImpresion;
    private final List<PrintLine> lines;

    private final int totalNotas;
    private final int totalNotasFi;
    private final double totalUnidades;
    private final double totalMonto;

    // Layout constants (Carta Portrait ~ 612 x 792 pt)
    private static final int MARGIN_X = 28;
    private static final int MARGIN_TOP = 28;
    private static final int MARGIN_BOTTOM = 30;
    private static final int HEADER_HEIGHT = 76;
    private static final int TABLE_COL_HEADER_HEIGHT = 18;

    private int cachedLinesPerPage = -1;
    private List<List<PrintLine>> pages;

    public NotaEntregaRutaPrintRenderer(List<ClienteNotasResumenRow> clientes,
                                        String rutaDescripcion,
                                        LocalDate desde,
                                        LocalDate hasta,
                                        String statusTexto,
                                        boolean isBs) {
        this.clientes = clientes != null ? clientes : List.of();
        this.rutaDescripcion = (rutaDescripcion != null && !rutaDescripcion.isBlank()) ? rutaDescripcion : "Todas las Zonas";
        this.desde = desde;
        this.hasta = hasta;
        this.statusTexto = statusTexto != null ? statusTexto : "Pendientes";
        this.isBs = isBs;
        this.fechaImpresion = LocalDateTime.now().format(DTF_NOW);

        this.lines = new ArrayList<>();
        int sumN = 0;
        int sumFi = 0;
        double sumU = 0;
        double sumM = 0;

        for (ClienteNotasResumenRow c : this.clientes) {
            lines.add(new PrintLine(LineType.CLIENT_HEADER, c, null));
            for (NotaEntregaRutaRow n : c.getNotas()) {
                lines.add(new PrintLine(LineType.NOTE_ROW, c, n));
                sumN++;
                if (n.isFactorIndexado()) sumFi++;
                sumU += n.getTotalUnidades();
                sumM += n.getMontoPorMoneda(isBs);
            }
            if (c.getCantNotas() > 1) {
                lines.add(new PrintLine(LineType.CLIENT_SUBTOTAL, c, null));
            }
        }
        lines.add(new PrintLine(LineType.GRAND_TOTAL, null, null));

        this.totalNotas = sumN;
        this.totalNotasFi = sumFi;
        this.totalUnidades = sumU;
        this.totalMonto = sumM;
    }

    private int lineHeight(LineType t) {
        return switch (t) {
            case CLIENT_HEADER -> 17;
            case NOTE_ROW -> 14;
            case CLIENT_SUBTOTAL -> 16;
            case GRAND_TOTAL -> 26;
        };
    }

    private void paginateIfNeeded(int bodyHeight) {
        if (pages != null && cachedLinesPerPage == bodyHeight) return;
        cachedLinesPerPage = bodyHeight;
        pages = new ArrayList<>();

        List<PrintLine> current = new ArrayList<>();
        int used = 0;

        for (int i = 0; i < lines.size(); i++) {
            PrintLine pl = lines.get(i);
            int h = lineHeight(pl.type());

            // Evitar dejar encabezado de cliente huérfano al final de una página
            int lookaheadH = h;
            if (pl.type() == LineType.CLIENT_HEADER && i + 1 < lines.size()) {
                lookaheadH += lineHeight(lines.get(i + 1).type());
            }

            if (used + lookaheadH > bodyHeight && !current.isEmpty()) {
                pages.add(current);
                current = new ArrayList<>();
                used = 0;
            }
            current.add(pl);
            used += h;
        }
        if (!current.isEmpty()) {
            pages.add(current);
        }
        if (pages.isEmpty()) {
            pages.add(List.of());
        }
    }

    public int getTotalPages(PageFormat pf) {
        int bodyHeight = (int) pf.getImageableHeight() - HEADER_HEIGHT - TABLE_COL_HEADER_HEIGHT - 22;
        paginateIfNeeded(Math.max(100, bodyHeight));
        return pages.size();
    }

    @Override
    public int print(Graphics graphics, PageFormat pageFormat, int pageIndex) throws PrinterException {
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        double ix = pageFormat.getImageableX();
        double iy = pageFormat.getImageableY();
        int width = (int) pageFormat.getImageableWidth();
        int height = (int) pageFormat.getImageableHeight();

        int bodyHeight = Math.max(100, height - HEADER_HEIGHT - TABLE_COL_HEADER_HEIGHT - 22);
        paginateIfNeeded(bodyHeight);

        if (pageIndex < 0 || pageIndex >= pages.size()) {
            g2.dispose();
            return NO_SUCH_PAGE;
        }

        g2.translate(ix, iy);
        int y = 0;

        // ── Encabezado de página ──
        g2.setColor(new Color(0, 51, 102));
        g2.setFont(new Font("SansSerif", Font.BOLD, 12));
        g2.drawString("DROGUERIA ACTIVA, C.A.", 0, y + 12);

        g2.setColor(Color.DARK_GRAY);
        g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
        String pagStr = "Página " + (pageIndex + 1) + " de " + pages.size();
        int pagW = g2.getFontMetrics().stringWidth(pagStr);
        g2.drawString(pagStr, width - pagW, y + 11);

        g2.setColor(Color.BLACK);
        g2.setFont(new Font("SansSerif", Font.BOLD, 10));
        g2.drawString("NOTAS DE ENTREGA POR CLIENTE — REPORTE POR RUTA / ZONAS", 0, y + 26);

        g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
        g2.setColor(new Color(60, 60, 60));
        String periodo = (desde != null ? desde.format(DTF_DATE) : "") + " al "
                + (hasta != null ? hasta.format(DTF_DATE) : "");
        String moneda = isBs ? "Bs" : "USD ($)";
        g2.drawString("Periodo: " + periodo + "   |   Estatus: " + statusTexto
                + "   |   Moneda: " + moneda + "   |   Impreso: " + fechaImpresion, 0, y + 40);

        String rutaClip = truncate(g2, "Ruta / Zonas: " + rutaDescripcion, width);
        g2.setFont(new Font("SansSerif", Font.BOLD, 8));
        g2.setColor(new Color(0, 120, 110));
        g2.drawString(rutaClip, 0, y + 53);

        g2.setColor(new Color(0, 168, 157));
        g2.fillRect(0, y + 60, width, 2);

        y = HEADER_HEIGHT - 10;

        // ── Encabezado de columnas de notas ──
        int cNota = 6;
        int cFi = 64;
        int cPed = 92;
        int cFecha = 140;
        int cVen = 212;
        int cCond = 312;
        int cReng = width - 148;
        int cUnid = width - 104;
        int cMonto = width - 4;

        g2.setColor(new Color(235, 242, 246));
        g2.fillRect(0, y, width, TABLE_COL_HEADER_HEIGHT);
        g2.setColor(new Color(30, 41, 59));
        g2.setFont(new Font("SansSerif", Font.BOLD, 8));
        int ty = y + 12;
        g2.drawString("N° Nota", cNota, ty);
        g2.drawString("FI", cFi, ty);
        g2.drawString("Pedido", cPed, ty);
        g2.drawString("Fecha Emisión", cFecha, ty);
        g2.drawString("Vendedor", cVen, ty);
        g2.drawString("Condición", cCond, ty);
        drawRight(g2, "Reng.", cReng, ty);
        drawRight(g2, "Unid.", cUnid, ty);
        drawRight(g2, "Monto (" + (isBs ? "Bs" : "$") + ")", cMonto, ty);

        g2.setColor(new Color(148, 163, 184));
        g2.drawLine(0, y + TABLE_COL_HEADER_HEIGHT, width, y + TABLE_COL_HEADER_HEIGHT);
        y += TABLE_COL_HEADER_HEIGHT + 4;

        // ── Filas de la página ──
        List<PrintLine> pageLines = pages.get(pageIndex);
        for (PrintLine pl : pageLines) {
            int lh = lineHeight(pl.type());
            switch (pl.type()) {
                case CLIENT_HEADER -> {
                    ClienteNotasResumenRow c = pl.cliente();
                    g2.setColor(new Color(241, 245, 249));
                    g2.fillRect(0, y, width, lh - 1);
                    g2.setColor(new Color(15, 23, 42));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    String left = "[" + c.getCoCli() + "] " + c.getCliDes()
                            + (c.getRif().isEmpty() ? "" : " (" + c.getRif() + ")");
                    String right = "Zona: " + c.getZonDes() + "  |  Notas: " + c.getCantNotas()
                            + (c.getCantNotasFi() > 0 ? " (*FI*: " + c.getCantNotasFi() + ")" : "");
                    int rightW = g2.getFontMetrics().stringWidth(right) + 12;
                    g2.drawString(truncate(g2, left, Math.max(120, width - rightW)), 4, y + 12);
                    g2.setColor(new Color(0, 102, 102));
                    drawRight(g2, right, width - 4, y + 12);
                }
                case NOTE_ROW -> {
                    NotaEntregaRutaRow n = pl.nota();
                    g2.setColor(Color.BLACK);
                    g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
                    int ny = y + 10;
                    g2.drawString(n.getDocNum(), cNota, ny);
                    if (n.isFactorIndexado()) {
                        g2.setColor(new Color(180, 83, 9));
                        g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                        g2.drawString("*FI*", cFi, ny);
                        g2.setColor(Color.BLACK);
                        g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
                    }
                    g2.drawString(truncate(g2, n.getPedidoWeb(), 44), cPed, ny);
                    String fec = n.getFecEmis() != null ? SDF_FECHA.format(n.getFecEmis()) : "";
                    g2.drawString(fec, cFecha, ny);
                    String ven = n.getVenDes().isEmpty() ? n.getCoVen() : n.getVenDes();
                    g2.drawString(truncate(g2, ven, 96), cVen, ny);
                    g2.drawString(truncate(g2, n.getCondDes(), Math.max(40, cReng - cCond - 24)), cCond, ny);
                    drawRight(g2, DF_INT.format(n.getCantRenglones()), cReng, ny);
                    drawRight(g2, DF_INT.format(n.getTotalUnidades()), cUnid, ny);
                    drawRight(g2, DF_MONEY.format(n.getMontoPorMoneda(isBs)), cMonto, ny);
                }
                case CLIENT_SUBTOTAL -> {
                    ClienteNotasResumenRow c = pl.cliente();
                    g2.setColor(new Color(203, 213, 225));
                    g2.drawLine(cCond, y + 1, width, y + 1);
                    g2.setColor(new Color(30, 41, 59));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    int sy = y + 12;
                    g2.drawString("Subtotal cliente (" + c.getCantNotas() + " notas):", cCond - 40, sy);
                    drawRight(g2, DF_INT.format(c.getCantRenglones()), cReng, sy);
                    drawRight(g2, DF_INT.format(c.getTotalUnidades()), cUnid, sy);
                    drawRight(g2, DF_MONEY.format(c.getMontoPorMoneda(isBs)), cMonto, sy);
                }
                case GRAND_TOTAL -> {
                    y += 4;
                    g2.setColor(new Color(0, 51, 102));
                    g2.fillRect(0, y, width, 20);
                    g2.setColor(Color.WHITE);
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    int gy = y + 13;
                    g2.drawString("TOTAL GENERAL:  " + clientes.size() + " Clientes   |   "
                            + totalNotas + " Notas (" + totalNotasFi + " *FI* / "
                            + (totalNotas - totalNotasFi) + " Norm.)", 6, gy);
                    drawRight(g2, DF_INT.format(totalUnidades) + " unds", cUnid, gy);
                    String prefix = isBs ? "Bs " : "$ ";
                    drawRight(g2, prefix + DF_MONEY.format(totalMonto), cMonto, gy);
                }
            }
            y += lh;
        }

        // Pie de página
        g2.setColor(new Color(148, 163, 184));
        g2.drawLine(0, height - 14, width, height - 14);
        g2.setFont(new Font("SansSerif", Font.ITALIC, 7));
        g2.setColor(Color.GRAY);
        g2.drawString("DroAI — Reporte de Notas de Entrega por Cliente / Rutas", 0, height - 4);

        g2.dispose();
        return PAGE_EXISTS;
    }

    private void drawRight(Graphics2D g2, String text, int rightX, int y) {
        if (text == null) return;
        int w = g2.getFontMetrics().stringWidth(text);
        g2.drawString(text, rightX - w, y);
    }

    private String truncate(Graphics2D g2, String text, int maxWidth) {
        if (text == null) return "";
        FontMetrics fm = g2.getFontMetrics();
        if (fm.stringWidth(text) <= maxWidth) return text;
        String ell = "...";
        int ellW = fm.stringWidth(ell);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            if (fm.stringWidth(sb.toString() + text.charAt(i)) + ellW > maxWidth) break;
            sb.append(text.charAt(i));
        }
        return sb + ell;
    }

    /**
     * Crea un PageFormat Carta Vertical estándar con márgenes limpios.
     */
    public static PageFormat createLetterPortraitFormat(PrinterJob job) {
        PageFormat pf = job.defaultPage();
        Paper paper = new Paper();
        paper.setSize(612, 792); // Carta 8.5 x 11 pulgadas
        paper.setImageableArea(MARGIN_X, MARGIN_TOP, 612 - (MARGIN_X * 2), 792 - MARGIN_TOP - MARGIN_BOTTOM);
        pf.setPaper(paper);
        pf.setOrientation(PageFormat.PORTRAIT);
        return pf;
    }

    /**
     * Abre un diálogo interactivo de Vista Previa con navegación por páginas e impresión directa.
     */
    public void mostrarVistaPreviaEImprimir(Component parent) {
        PrinterJob job = PrinterJob.getPrinterJob();
        PageFormat pf = createLetterPortraitFormat(job);
        int totalPages = getTotalPages(pf);

        Window owner = parent != null ? SwingUtilities.getWindowAncestor(parent) : null;
        JDialog dlg = new JDialog(owner, "Vista Previa — Notas de Entrega por Cliente (" + totalPages + " pág.)", Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(820, 760);
        dlg.setLocationRelativeTo(parent);
        dlg.setLayout(new BorderLayout());

        final int[] currentPage = {0};

        JPanel canvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                double scale = 1.15;
                int pw = (int) (pf.getWidth() * scale);
                int ph = (int) (pf.getHeight() * scale);
                int ox = Math.max(16, (getWidth() - pw) / 2);
                int oy = 16;

                // Sombra de hoja
                g2.setColor(new Color(0, 0, 0, 50));
                g2.fillRect(ox + 4, oy + 4, pw, ph);
                g2.setColor(Color.WHITE);
                g2.fillRect(ox, oy, pw, ph);
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawRect(ox, oy, pw, ph);

                g2.translate(ox, oy);
                g2.scale(scale, scale);
                try {
                    NotaEntregaRutaPrintRenderer.this.print(g2, pf, currentPage[0]);
                } catch (PrinterException ignored) {}
                g2.dispose();
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension((int) (pf.getWidth() * 1.15) + 40, (int) (pf.getHeight() * 1.15) + 40);
            }
        };
        canvas.setBackground(new Color(51, 65, 85));

        JLabel lblPag = new JLabel("Página 1 de " + totalPages);
        lblPag.setFont(new Font("Segoe UI", Font.BOLD, 12));

        JButton btnPrev = new JButton("◀ Anterior");
        JButton btnNext = new JButton("Siguiente ▶");
        JButton btnPrint = new JButton("🖨️ Imprimir ahora");
        btnPrint.setFont(new Font("Segoe UI Emoji", Font.BOLD, 12));
        btnPrint.setBackground(new Color(0, 168, 157));
        btnPrint.setForeground(Color.WHITE);
        btnPrint.setFocusPainted(false);

        JButton btnClose = new JButton("Cerrar");

        Runnable updateButtons = () -> {
            btnPrev.setEnabled(currentPage[0] > 0);
            btnNext.setEnabled(currentPage[0] < totalPages - 1);
            lblPag.setText("Página " + (currentPage[0] + 1) + " de " + totalPages);
            canvas.repaint();
        };

        btnPrev.addActionListener(e -> {
            if (currentPage[0] > 0) {
                currentPage[0]--;
                updateButtons.run();
            }
        });
        btnNext.addActionListener(e -> {
            if (currentPage[0] < totalPages - 1) {
                currentPage[0]++;
                updateButtons.run();
            }
        });
        btnPrint.addActionListener(e -> {
            PrinterJob pj = PrinterJob.getPrinterJob();
            pj.setJobName("NotasEntregaRuta - DroAI");
            pj.setPrintable(NotaEntregaRutaPrintRenderer.this, createLetterPortraitFormat(pj));
            if (pj.printDialog()) {
                try {
                    pj.print();
                    dlg.dispose();
                } catch (PrinterException ex) {
                    JOptionPane.showMessageDialog(dlg, "Error al imprimir: " + ex.getMessage(),
                            "Error de Impresión", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        btnClose.addActionListener(e -> dlg.dispose());

        updateButtons.run();

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 8));
        toolbar.add(btnPrev);
        toolbar.add(lblPag);
        toolbar.add(btnNext);
        toolbar.add(Box.createHorizontalStrut(24));
        toolbar.add(btnPrint);
        toolbar.add(btnClose);

        dlg.add(toolbar, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(canvas);
        sp.getVerticalScrollBar().setUnitIncrement(20);
        dlg.add(sp, BorderLayout.CENTER);
        dlg.setVisible(true);
    }
}
