package com.droai.ui.print;

import com.droai.model.DevolucionVendedorRow;

import javax.swing.*;
import java.awt.*;
import java.awt.print.*;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Vista previa e impresión multipágina del reporte "Devoluciones de Clientes por Vendedor",
 * siguiendo el formato de referencia de Profit Plus + columnas de N° Factura, Fecha Factura y Unidades.
 */
public class DevolucionVendedorPrintRenderer implements Printable {

    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DecimalFormat DF_MONTO;
    private static final DecimalFormat DF_INT;

    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.of("es", "VE"));
        sym.setDecimalSeparator(',');
        sym.setGroupingSeparator('.');
        DF_MONTO = new DecimalFormat("#,##0.00", sym);
        DF_INT = new DecimalFormat("#,##0", sym);
    }

    private enum LineType { VENDOR_HEADER, ITEM, VENDOR_SUBTOTAL, GRAND_TOTAL }

    private record PrintLine(LineType type, String label, DevolucionVendedorRow row, double uds, double neto, int count) {}

    private final List<PrintLine> lines = new ArrayList<>();
    private final LocalDate desde;
    private final LocalDate hasta;
    private final boolean isBs;
    private final String filtroTexto;

    public DevolucionVendedorPrintRenderer(List<DevolucionVendedorRow> rows,
                                           LocalDate desde, LocalDate hasta,
                                           boolean isBs, String filtroTexto) {
        this.desde = desde;
        this.hasta = hasta;
        this.isBs = isBs;
        this.filtroTexto = filtroTexto;
        construirLineas(rows);
    }

    private void construirLineas(List<DevolucionVendedorRow> rows) {
        Map<String, List<DevolucionVendedorRow>> porVen = new LinkedHashMap<>();
        for (DevolucionVendedorRow r : rows) {
            porVen.computeIfAbsent(r.getVendedorDisplay(), k -> new ArrayList<>()).add(r);
        }

        double grandUds = 0;
        double grandNeto = 0;
        int grandDocs = 0;

        for (Map.Entry<String, List<DevolucionVendedorRow>> e : porVen.entrySet()) {
            lines.add(new PrintLine(LineType.VENDOR_HEADER, e.getKey(), null, 0, 0, e.getValue().size()));
            double venUds = 0;
            double venNeto = 0;
            for (DevolucionVendedorRow r : e.getValue()) {
                double val = r.getMontoNeto(isBs);
                venUds += r.getUnidades();
                venNeto += val;
                lines.add(new PrintLine(LineType.ITEM, "", r, r.getUnidades(), val, 1));
            }
            lines.add(new PrintLine(LineType.VENDOR_SUBTOTAL, "Total del Vendedor:", null, venUds, venNeto, e.getValue().size()));
            grandUds += venUds;
            grandNeto += venNeto;
            grandDocs += e.getValue().size();
        }
        lines.add(new PrintLine(LineType.GRAND_TOTAL, "TOTAL GENERAL (" + grandDocs + " devoluciones):", null, grandUds, grandNeto, grandDocs));
    }

    public void mostrarVistaPreviaEImprimir(Component parent) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("DroAI — Devoluciones por Vendedor");

        PageFormat pf = job.defaultPage();
        pf.setOrientation(PageFormat.LANDSCAPE);
        Paper paper = pf.getPaper();
        paper.setImageableArea(24, 24, paper.getWidth() - 48, paper.getHeight() - 48);
        pf.setPaper(paper);

        final PageFormat finalPf = pf;
        int totalPages = Math.max(1, calcularTotalPaginas(finalPf));

        JDialog preview = new JDialog(SwingUtilities.getWindowAncestor(parent),
                "Vista Previa — Devoluciones de Clientes por Vendedor", Dialog.ModalityType.APPLICATION_MODAL);
        preview.setSize(1080, 720);
        preview.setLocationRelativeTo(parent);
        preview.setLayout(new BorderLayout());

        final int[] currentPage = {0};
        JLabel lblPage = new JLabel("Página 1 de " + totalPages);
        lblPage.setFont(new Font("Segoe UI", Font.BOLD, 12));

        JPanel canvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                int pw = (int) finalPf.getWidth();
                int ph = (int) finalPf.getHeight();
                int ox = Math.max(12, (getWidth() - pw) / 2);
                int oy = 12;
                g2.fillRect(ox, oy, pw, ph);
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawRect(ox, oy, pw, ph);
                g2.translate(ox, oy);
                try {
                    DevolucionVendedorPrintRenderer.this.print(g2, finalPf, currentPage[0]);
                } catch (PrinterException ignored) {}
                g2.dispose();
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension((int) finalPf.getWidth() + 24, (int) finalPf.getHeight() + 24);
            }
        };
        canvas.setBackground(new Color(70, 75, 85));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 8));
        JButton btnPrev = new JButton("◀ Anterior");
        JButton btnNext = new JButton("Siguiente ▶");
        JButton btnPrint = new JButton("🖨️ Imprimir");
        JButton btnClose = new JButton("Cerrar");

        btnPrev.addActionListener(e -> {
            if (currentPage[0] > 0) {
                currentPage[0]--;
                lblPage.setText("Página " + (currentPage[0] + 1) + " de " + totalPages);
                canvas.repaint();
            }
        });
        btnNext.addActionListener(e -> {
            if (currentPage[0] < totalPages - 1) {
                currentPage[0]++;
                lblPage.setText("Página " + (currentPage[0] + 1) + " de " + totalPages);
                canvas.repaint();
            }
        });
        btnPrint.addActionListener(e -> {
            job.setPrintable(this, finalPf);
            if (job.printDialog()) {
                try {
                    job.print();
                    preview.dispose();
                } catch (PrinterException ex) {
                    JOptionPane.showMessageDialog(preview, "Error al imprimir: " + ex.getMessage(),
                            "Error de Impresión", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        btnClose.addActionListener(e -> preview.dispose());

        topBar.add(btnPrev);
        topBar.add(lblPage);
        topBar.add(btnNext);
        topBar.add(Box.createHorizontalStrut(24));
        topBar.add(btnPrint);
        topBar.add(btnClose);

        preview.add(topBar, BorderLayout.NORTH);
        preview.add(new JScrollPane(canvas), BorderLayout.CENTER);
        preview.setVisible(true);
    }

    private int getLinesPerPage(PageFormat pf) {
        double usableH = pf.getImageableHeight() - 78; // encabezado + pie
        return Math.max(10, (int) (usableH / 14.5));
    }

    private int calcularTotalPaginas(PageFormat pf) {
        int lpp = getLinesPerPage(pf);
        return (int) Math.ceil((double) lines.size() / lpp);
    }

    @Override
    public int print(Graphics graphics, PageFormat pf, int pageIndex) throws PrinterException {
        int lpp = getLinesPerPage(pf);
        int start = pageIndex * lpp;
        if (start >= lines.size()) return NO_SUCH_PAGE;

        Graphics2D g2 = (Graphics2D) graphics;
        int x0 = (int) pf.getImageableX();
        int y0 = (int) pf.getImageableY();
        int w = (int) pf.getImageableWidth();
        int totalPages = calcularTotalPaginas(pf);

        // Encabezado
        g2.setColor(Color.BLACK);
        g2.setFont(new Font("SansSerif", Font.BOLD, 12));
        g2.drawString("DROGUERÍA ACTIVA, C.A. — DEVOLUCIONES DE CLIENTES POR VENDEDOR", x0, y0 + 12);

        g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
        String rango = "Fecha: Desde " + (desde != null ? desde.format(DTF_DATE) : "—")
                + " Hasta " + (hasta != null ? hasta.format(DTF_DATE) : "—")
                + "   |   Moneda: " + (isBs ? "Bs" : "USD ($)")
                + (filtroTexto != null && !filtroTexto.isBlank() ? "   |   " + filtroTexto : "");
        g2.drawString(rango, x0, y0 + 25);
        String pgStr = "Pág. " + (pageIndex + 1) + " / " + totalPages;
        g2.drawString(pgStr, x0 + w - g2.getFontMetrics().stringWidth(pgStr), y0 + 12);

        // Línea superior + encabezados de columna
        int y = y0 + 36;
        g2.drawLine(x0, y, x0 + w, y);
        y += 12;

        // Posiciones proporcionales (Landscape ~744pt útil)
        int cNum = x0;
        int cEmis = x0 + 62;
        int cCodCli = x0 + 114;
        int cCli = x0 + 174;
        int cCtrl = x0 + 392;
        int cVenc = x0 + 452;
        int cFact = x0 + 506;
        int cFecF = x0 + 572;
        int cUdsR = x0 + 654; // right aligned
        int cNetoR = x0 + w - 2; // right aligned

        g2.setFont(new Font("SansSerif", Font.BOLD, 8));
        g2.drawString("Número", cNum, y);
        g2.drawString("Emisión", cEmis, y);
        g2.drawString("Cód. Cli.", cCodCli, y);
        g2.drawString("Cliente", cCli, y);
        g2.drawString("N° Control", cCtrl, y);
        g2.drawString("Venc.", cVenc, y);
        g2.drawString("N° Factura", cFact, y);
        g2.drawString("Fec. Fact.", cFecF, y);
        drawRight(g2, "Unidades", cUdsR, y);
        drawRight(g2, "Neto (" + (isBs ? "Bs" : "$") + ")", cNetoR, y);

        y += 4;
        g2.drawLine(x0, y, x0 + w, y);
        y += 12;

        int end = Math.min(lines.size(), start + lpp);
        for (int i = start; i < end; i++) {
            PrintLine ln = lines.get(i);
            switch (ln.type) {
                case VENDOR_HEADER -> {
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    g2.setColor(new Color(15, 41, 66));
                    g2.drawString(ln.label, x0, y);
                    g2.setColor(Color.BLACK);
                }
                case ITEM -> {
                    DevolucionVendedorRow r = ln.row;
                    g2.setFont(new Font("SansSerif", Font.PLAIN, 8).deriveFont(7.5f));
                    g2.drawString(trunc(r.getNumero(), 12), cNum + 4, y);
                    g2.drawString(r.getFechaEmision(), cEmis, y);
                    g2.drawString(trunc(r.getCoCli(), 11), cCodCli, y);
                    g2.drawString(trunc(r.getCliDes(), 44), cCli, y);
                    g2.drawString(trunc(r.getNumControl(), 11), cCtrl, y);
                    g2.drawString(r.getFechaVencimiento(), cVenc, y);
                    g2.drawString(trunc(r.getDocumentoOrigenDisplay(), 13), cFact, y);
                    g2.drawString(r.getFechaFactura(), cFecF, y);
                    drawRight(g2, DF_INT.format(r.getUnidades()), cUdsR, y);
                    drawRight(g2, DF_MONTO.format(ln.neto), cNetoR, y);
                }
                case VENDOR_SUBTOTAL -> {
                    g2.setColor(Color.GRAY);
                    g2.drawLine(cCtrl, y - 9, x0 + w, y - 9);
                    g2.setColor(Color.BLACK);
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    drawRight(g2, ln.label, cFecF + 40, y);
                    drawRight(g2, DF_INT.format(ln.uds), cUdsR, y);
                    drawRight(g2, DF_MONTO.format(ln.neto), cNetoR, y);
                    g2.drawLine(x0, y + 3, x0 + w, y + 3);
                }
                case GRAND_TOTAL -> {
                    g2.setColor(new Color(15, 41, 66));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 9));
                    drawRight(g2, ln.label, cFecF + 40, y + 2);
                    drawRight(g2, DF_INT.format(ln.uds), cUdsR, y + 2);
                    drawRight(g2, (isBs ? "Bs " : "$ ") + DF_MONTO.format(ln.neto), cNetoR, y + 2);
                }
            }
            y += 14;
        }
        return PAGE_EXISTS;
    }

    private static void drawRight(Graphics2D g2, String txt, int rightX, int y) {
        int tw = g2.getFontMetrics().stringWidth(txt);
        g2.drawString(txt, rightX - tw, y);
    }

    private static String trunc(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
