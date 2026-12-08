package com.droai.ui.print;

import com.droai.model.ProductoDevueltoRow;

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
 * Vista previa e impresión multipágina horizontal del reporte "Productos Devueltos".
 * Soporta impresión detallada por renglón o resumida por producto.
 */
public class ProductoDevueltoPrintRenderer implements Printable {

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

    private record PrintItem(String c1, String c2, String c3, String c4, String c5, String c6,
                             double cant, double neto, boolean isTotal) {}

    private final List<PrintItem> items = new ArrayList<>();
    private final LocalDate desde;
    private final LocalDate hasta;
    private final boolean isBs;
    private final boolean agrupado;
    private final String filtroTexto;

    public ProductoDevueltoPrintRenderer(List<ProductoDevueltoRow> rows,
                                         LocalDate desde, LocalDate hasta,
                                         boolean isBs, boolean agrupado, String filtroTexto) {
        this.desde = desde;
        this.hasta = hasta;
        this.isBs = isBs;
        this.agrupado = agrupado;
        this.filtroTexto = filtroTexto;
        construirItems(rows);
    }

    private void construirItems(List<ProductoDevueltoRow> rows) {
        double totCant = 0;
        double totNeto = 0;

        if (agrupado) {
            Map<String, double[]> sums = new LinkedHashMap<>();
            Map<String, String[]> meta = new LinkedHashMap<>();
            Map<String, Set<String>> docs = new LinkedHashMap<>();
            for (ProductoDevueltoRow r : rows) {
                String k = r.getCoArt().isEmpty() ? r.getArtDes() : r.getCoArt();
                meta.putIfAbsent(k, new String[]{r.getCoArt(), r.getArtDes(), r.getProveedor(), r.getLinea()});
                docs.computeIfAbsent(k, x -> new HashSet<>()).add(r.getNumDevolucion());
                double[] a = sums.computeIfAbsent(k, x -> new double[2]);
                a[0] += r.getCantidad();
                a[1] += r.getTotalConIva(isBs);
            }
            List<Map.Entry<String, double[]>> sorted = new ArrayList<>(sums.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue()[0], a.getValue()[0]));
            for (var e : sorted) {
                String[] m = meta.get(e.getKey());
                double[] a = e.getValue();
                totCant += a[0];
                totNeto += a[1];
                items.add(new PrintItem(m[0], m[1], m[2], m[3], docs.get(e.getKey()).size() + " dev.", "", a[0], a[1], false));
            }
            items.add(new PrintItem("", "TOTAL GENERAL (" + sorted.size() + " productos):", "", "", "", "", totCant, totNeto, true));
        } else {
            for (ProductoDevueltoRow r : rows) {
                double val = r.getTotalConIva(isBs);
                totCant += r.getCantidad();
                totNeto += val;
                items.add(new PrintItem(
                        r.getNumDevolucion(),
                        r.getFechaDevolucion(),
                        r.getCoArt() + " " + r.getArtDes(),
                        r.getCliDes(),
                        r.getDocumentoOrigenDisplay(),
                        r.getFechaFactura(),
                        r.getCantidad(),
                        val,
                        false
                ));
            }
            items.add(new PrintItem("", "", "TOTAL GENERAL (" + rows.size() + " renglones):", "", "", "", totCant, totNeto, true));
        }
    }

    public void mostrarVistaPreviaEImprimir(Component parent) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("DroAI — Productos Devueltos");

        PageFormat pf = job.defaultPage();
        pf.setOrientation(PageFormat.LANDSCAPE);
        Paper paper = pf.getPaper();
        paper.setImageableArea(24, 24, paper.getWidth() - 48, paper.getHeight() - 48);
        pf.setPaper(paper);

        final PageFormat finalPf = pf;
        int totalPages = Math.max(1, calcularTotalPaginas(finalPf));

        JDialog preview = new JDialog(SwingUtilities.getWindowAncestor(parent),
                "Vista Previa — Productos Devueltos", Dialog.ModalityType.APPLICATION_MODAL);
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
                    ProductoDevueltoPrintRenderer.this.print(g2, finalPf, currentPage[0]);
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
        double usableH = pf.getImageableHeight() - 78;
        return Math.max(10, (int) (usableH / 14.5));
    }

    private int calcularTotalPaginas(PageFormat pf) {
        return (int) Math.ceil((double) items.size() / getLinesPerPage(pf));
    }

    @Override
    public int print(Graphics graphics, PageFormat pf, int pageIndex) throws PrinterException {
        int lpp = getLinesPerPage(pf);
        int start = pageIndex * lpp;
        if (start >= items.size()) return NO_SUCH_PAGE;

        Graphics2D g2 = (Graphics2D) graphics;
        int x0 = (int) pf.getImageableX();
        int y0 = (int) pf.getImageableY();
        int w = (int) pf.getImageableWidth();
        int totalPages = calcularTotalPaginas(pf);

        g2.setColor(Color.BLACK);
        g2.setFont(new Font("SansSerif", Font.BOLD, 12));
        String title = agrupado
                ? "DROGUERÍA ACTIVA, C.A. — RESUMEN DE PRODUCTOS DEVUELTOS"
                : "DROGUERÍA ACTIVA, C.A. — DETALLE DE PRODUCTOS DEVUELTOS";
        g2.drawString(title, x0, y0 + 12);

        g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
        String rango = "Fecha: Desde " + (desde != null ? desde.format(DTF_DATE) : "—")
                + " Hasta " + (hasta != null ? hasta.format(DTF_DATE) : "—")
                + "   |   Moneda: " + (isBs ? "Bs" : "USD ($)")
                + (filtroTexto != null && !filtroTexto.isBlank() ? "   |   " + filtroTexto : "");
        g2.drawString(rango, x0, y0 + 25);
        String pgStr = "Pág. " + (pageIndex + 1) + " / " + totalPages;
        g2.drawString(pgStr, x0 + w - g2.getFontMetrics().stringWidth(pgStr), y0 + 12);

        int y = y0 + 36;
        g2.drawLine(x0, y, x0 + w, y);
        y += 12;

        g2.setFont(new Font("SansSerif", Font.BOLD, 8));
        int cCantR = x0 + 648;
        int cNetoR = x0 + w - 2;

        if (agrupado) {
            g2.drawString("Cód. Art.", x0, y);
            g2.drawString("Descripción Producto", x0 + 60, y);
            g2.drawString("Proveedor", x0 + 310, y);
            g2.drawString("Línea", x0 + 470, y);
            g2.drawString("Devoluc.", x0 + 570, y);
            drawRight(g2, "Unidades", cCantR, y);
            drawRight(g2, "Total (" + (isBs ? "Bs" : "$") + ")", cNetoR, y);
        } else {
            g2.drawString("N° Dev.", x0, y);
            g2.drawString("Emisión", x0 + 58, y);
            g2.drawString("Artículo", x0 + 110, y);
            g2.drawString("Cliente", x0 + 335, y);
            g2.drawString("N° Factura", x0 + 492, y);
            g2.drawString("Fec. Fact.", x0 + 556, y);
            drawRight(g2, "Cant.", cCantR, y);
            drawRight(g2, "Total (" + (isBs ? "Bs" : "$") + ")", cNetoR, y);
        }

        y += 4;
        g2.drawLine(x0, y, x0 + w, y);
        y += 12;

        int end = Math.min(items.size(), start + lpp);
        for (int i = start; i < end; i++) {
            PrintItem it = items.get(i);
            if (it.isTotal) {
                g2.setColor(Color.GRAY);
                g2.drawLine(x0, y - 9, x0 + w, y - 9);
                g2.setColor(new Color(15, 41, 66));
                g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                g2.drawString(agrupado ? it.c2 : it.c3, agrupado ? x0 + 60 : x0 + 110, y + 1);
                drawRight(g2, DF_INT.format(it.cant), cCantR, y + 1);
                drawRight(g2, (isBs ? "Bs " : "$ ") + DF_MONTO.format(it.neto), cNetoR, y + 1);
                g2.setColor(Color.BLACK);
            } else {
                g2.setFont(new Font("SansSerif", Font.PLAIN, 8).deriveFont(7.5f));
                if (agrupado) {
                    g2.drawString(trunc(it.c1, 10), x0, y);
                    g2.drawString(trunc(it.c2, 48), x0 + 60, y);
                    g2.drawString(trunc(it.c3, 30), x0 + 310, y);
                    g2.drawString(trunc(it.c4, 18), x0 + 470, y);
                    g2.drawString(it.c5, x0 + 570, y);
                } else {
                    g2.drawString(trunc(it.c1, 11), x0, y);
                    g2.drawString(it.c2, x0 + 58, y);
                    g2.drawString(trunc(it.c3, 44), x0 + 110, y);
                    g2.drawString(trunc(it.c4, 30), x0 + 335, y);
                    g2.drawString(trunc(it.c5, 13), x0 + 492, y);
                    g2.drawString(it.c6, x0 + 556, y);
                }
                drawRight(g2, DF_INT.format(it.cant), cCantR, y);
                drawRight(g2, DF_MONTO.format(it.neto), cNetoR, y);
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
