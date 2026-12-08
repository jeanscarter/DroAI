package com.droai.ui.print;

import com.droai.dao.GuiaDespachoDAO;
import com.droai.export.GuiaDespachoExporter;
import com.droai.model.GuiaDespachoFacturaRow;

import javax.swing.*;
import java.awt.*;
import java.awt.print.*;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Vista previa e impresión multipágina de la Guía de Despacho de Droguería Activa,
 * replicando el formato oficial de Profit Plus (agrupado por cliente, encabezado con
 * Conductor/Cédula/Placa, columnas Número, Emisión, Venc., Descripción, Vendedor,
 * N° Control, Neto y Saldo, subtotales "Total del Cliente:" y gran total con firmas).
 */
public class GuiaDespachoPrintRenderer implements Printable {

    private static final DateTimeFormatter DTF_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DTF_TIME = DateTimeFormatter.ofPattern("hh:mm:ss a");
    private static final DecimalFormat DF_MONTO;

    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.of("es", "VE"));
        sym.setDecimalSeparator(',');
        sym.setGroupingSeparator('.');
        DF_MONTO = new DecimalFormat("#,##0.00", sym);
    }

    private enum LineType { CLIENT_HEADER, ITEM, CLIENT_SUBTOTAL, GRAND_TOTAL, SIGNATURES }

    private record PrintLine(LineType type, String col1, String col2, GuiaDespachoFacturaRow row,
                             double neto, double saldo, int count) {}

    private final List<PrintLine> lines = new ArrayList<>();
    private final String tituloRuta;
    private final LocalDate desde;
    private final LocalDate hasta;
    private final String conductorLinea;
    private final String conductorNombre;
    private final String usuarioNombre;
    private final boolean isBs;
    private final LocalDateTime generadoEn = LocalDateTime.now();

    public GuiaDespachoPrintRenderer(List<GuiaDespachoFacturaRow> facturas,
                                     String tituloRuta,
                                     LocalDate desde,
                                     LocalDate hasta,
                                     String conductorNombre,
                                     String conductorCedula,
                                     String vehiculoDesc,
                                     String vehiculoPlaca,
                                     boolean isBs,
                                     String usuarioNombre) {
        this.tituloRuta = (tituloRuta != null && !tituloRuta.isBlank()) ? tituloRuta.trim().toUpperCase() : "DESPACHO";
        this.desde = desde;
        this.hasta = hasta;
        this.conductorNombre = conductorNombre != null ? conductorNombre.trim().toUpperCase() : "";
        this.conductorLinea = GuiaDespachoExporter.construirLineaConductor(
                conductorNombre, conductorCedula, vehiculoDesc, vehiculoPlaca);
        this.usuarioNombre = (usuarioNombre != null && !usuarioNombre.isBlank()) ? usuarioNombre.trim() : "DroAI";
        this.isBs = isBs;
        construirLineas(facturas);
    }

    private void construirLineas(List<GuiaDespachoFacturaRow> facturas) {
        Map<String, List<GuiaDespachoFacturaRow>> porCliente = GuiaDespachoDAO.agruparPorCliente(facturas);

        double grandNeto = 0;
        double grandSaldo = 0;
        int grandFacturas = 0;

        for (Map.Entry<String, List<GuiaDespachoFacturaRow>> entry : porCliente.entrySet()) {
            List<GuiaDespachoFacturaRow> cliRows = entry.getValue();
            if (cliRows.isEmpty()) continue;

            GuiaDespachoFacturaRow first = cliRows.get(0);
            lines.add(new PrintLine(LineType.CLIENT_HEADER, first.getCoCli(), first.getCliDes(), null, 0, 0, cliRows.size()));

            double cliNeto = 0;
            double cliSaldo = 0;
            for (GuiaDespachoFacturaRow f : cliRows) {
                double n = Math.round(f.getNeto(isBs) * 100.0) / 100.0;
                double s = Math.round(f.getSaldo(isBs) * 100.0) / 100.0;
                cliNeto += n;
                cliSaldo += s;
                lines.add(new PrintLine(LineType.ITEM, "", "", f, n, s, 1));
            }
            lines.add(new PrintLine(LineType.CLIENT_SUBTOTAL, "Total del Cliente:", "", null, cliNeto, cliSaldo, cliRows.size()));
            grandNeto += cliNeto;
            grandSaldo += cliSaldo;
            grandFacturas += cliRows.size();
        }

        lines.add(new PrintLine(LineType.GRAND_TOTAL,
                "TOTAL GENERAL (" + porCliente.size() + " clientes / " + grandFacturas + " facturas):",
                "", null, grandNeto, grandSaldo, grandFacturas));
        lines.add(new PrintLine(LineType.SIGNATURES, "", "", null, 0, 0, 0));
    }

    public void mostrarVistaPreviaEImprimir(Component parent) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("DroAI — Guía de Despacho " + tituloRuta);

        final PageFormat[] pfRef = { crearPageFormat(job, PageFormat.PORTRAIT) };
        final int[] currentPage = {0};
        final int[] totalPagesRef = { Math.max(1, calcularTotalPaginas(pfRef[0])) };
        final double[] zoomRef = { 1.45 };

        JDialog preview = new JDialog(SwingUtilities.getWindowAncestor(parent),
                "Vista Previa — GUIA DE DESPACHO DE " + tituloRuta, Dialog.ModalityType.APPLICATION_MODAL);
        Rectangle screenBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int dlgW = Math.max(1150, (int) (screenBounds.width * 0.92));
        int dlgH = Math.max(760, (int) (screenBounds.height * 0.92));
        preview.setSize(dlgW, dlgH);
        preview.setResizable(true);
        preview.setLocationRelativeTo(parent);
        preview.setLayout(new BorderLayout());

        JLabel lblPage = new JLabel("Página 1 de " + totalPagesRef[0]);
        lblPage.setFont(new Font("Segoe UI", Font.BOLD, 12));
        JLabel lblZoom = new JLabel("145%");
        lblZoom.setFont(new Font("Segoe UI", Font.BOLD, 12));

        JPanel canvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

                PageFormat pf = pfRef[0];
                double z = zoomRef[0];
                int pw = (int) Math.ceil(pf.getWidth() * z);
                int ph = (int) Math.ceil(pf.getHeight() * z);
                int ox = Math.max(20, (getWidth() - pw) / 2);
                int oy = 18;

                // Sombra sutil de hoja
                g2.setColor(new Color(30, 35, 45, 110));
                g2.fillRect(ox + 4, oy + 4, pw, ph);

                g2.setColor(Color.WHITE);
                g2.fillRect(ox, oy, pw, ph);
                g2.setColor(new Color(148, 163, 184));
                g2.drawRect(ox, oy, pw, ph);

                g2.translate(ox, oy);
                g2.scale(z, z);
                try {
                    GuiaDespachoPrintRenderer.this.print(g2, pf, currentPage[0]);
                } catch (PrinterException ignored) {}
                g2.dispose();
            }

            @Override
            public Dimension getPreferredSize() {
                double z = zoomRef[0];
                return new Dimension((int) Math.ceil(pfRef[0].getWidth() * z) + 40,
                        (int) Math.ceil(pfRef[0].getHeight() * z) + 40);
            }
        };
        canvas.setBackground(new Color(55, 60, 70));

        JScrollPane sp = new JScrollPane(canvas);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getHorizontalScrollBar().setUnitIncrement(24);

        Runnable applyZoomUi = () -> {
            lblZoom.setText((int) Math.round(zoomRef[0] * 100) + "%");
            canvas.revalidate();
            canvas.repaint();
        };

        // Ctrl + Rueda del ratón para hacer zoom rápido
        canvas.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                double step = e.getWheelRotation() < 0 ? 0.15 : -0.15;
                zoomRef[0] = Math.max(0.75, Math.min(2.50, zoomRef[0] + step));
                applyZoomUi.run();
                e.consume();
            }
        });

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        JButton btnPrev = new JButton("◀ Anterior");
        JButton btnNext = new JButton("Siguiente ▶");
        JButton btnZoomOut = new JButton("🔍 -");
        JButton btnZoomIn = new JButton("🔍 +");
        JButton btnFitWidth = new JButton("⬌ Ajustar Ancho");
        JComboBox<String> cmbOrientacion = new JComboBox<>(new String[]{"Vertical (Carta)", "Horizontal (Carta)"});
        JButton btnPrint = new JButton("🖨️ Imprimir");
        JButton btnClose = new JButton("Cerrar");

        btnPrev.addActionListener(e -> {
            if (currentPage[0] > 0) {
                currentPage[0]--;
                lblPage.setText("Página " + (currentPage[0] + 1) + " de " + totalPagesRef[0]);
                canvas.repaint();
            }
        });
        btnNext.addActionListener(e -> {
            if (currentPage[0] < totalPagesRef[0] - 1) {
                currentPage[0]++;
                lblPage.setText("Página " + (currentPage[0] + 1) + " de " + totalPagesRef[0]);
                canvas.repaint();
            }
        });
        btnZoomOut.addActionListener(e -> {
            zoomRef[0] = Math.max(0.75, zoomRef[0] - 0.15);
            applyZoomUi.run();
        });
        btnZoomIn.addActionListener(e -> {
            zoomRef[0] = Math.min(2.50, zoomRef[0] + 0.15);
            applyZoomUi.run();
        });
        btnFitWidth.addActionListener(e -> {
            int availW = Math.max(400, sp.getViewport().getWidth() - 56);
            zoomRef[0] = Math.max(0.75, Math.min(2.50, availW / pfRef[0].getWidth()));
            applyZoomUi.run();
        });
        cmbOrientacion.addActionListener(e -> {
            int orient = cmbOrientacion.getSelectedIndex() == 0 ? PageFormat.PORTRAIT : PageFormat.LANDSCAPE;
            pfRef[0] = crearPageFormat(job, orient);
            totalPagesRef[0] = Math.max(1, calcularTotalPaginas(pfRef[0]));
            currentPage[0] = Math.min(currentPage[0], totalPagesRef[0] - 1);
            lblPage.setText("Página " + (currentPage[0] + 1) + " de " + totalPagesRef[0]);
            canvas.revalidate();
            canvas.repaint();
        });
        btnPrint.addActionListener(e -> {
            job.setPrintable(this, pfRef[0]);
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
        topBar.add(Box.createHorizontalStrut(12));
        topBar.add(btnZoomOut);
        topBar.add(lblZoom);
        topBar.add(btnZoomIn);
        topBar.add(btnFitWidth);
        topBar.add(Box.createHorizontalStrut(12));
        topBar.add(new JLabel("Papel:"));
        topBar.add(cmbOrientacion);
        topBar.add(Box.createHorizontalStrut(16));
        topBar.add(btnPrint);
        topBar.add(btnClose);

        preview.add(topBar, BorderLayout.NORTH);
        preview.add(sp, BorderLayout.CENTER);
        preview.setVisible(true);
    }

    private PageFormat crearPageFormat(PrinterJob job, int orientation) {
        PageFormat pf = job.defaultPage();
        Paper paper = pf.getPaper();
        // US Letter 8.5 x 11 pulgadas = 612 x 792 pt
        paper.setSize(612, 792);
        paper.setImageableArea(24, 24, 612 - 48, 792 - 48);
        pf.setPaper(paper);
        pf.setOrientation(orientation);
        return pf;
    }

    private double getLineHeight(LineType t) {
        return switch (t) {
            case CLIENT_HEADER -> 15.0;
            case ITEM -> 12.5;
            case CLIENT_SUBTOTAL -> 15.5;
            case GRAND_TOTAL -> 18.0;
            case SIGNATURES -> 42.0;
        };
    }

    private List<int[]> paginar(PageFormat pf) {
        double usableH = pf.getImageableHeight() - 102.0; // encabezado + pie
        List<int[]> pages = new ArrayList<>();
        int start = 0;
        double acc = 0;
        for (int i = 0; i < lines.size(); i++) {
            double h = getLineHeight(lines.get(i).type());
            // Evitar dejar un CLIENT_HEADER huérfano al final de una página
            double extraLookahead = (lines.get(i).type() == LineType.CLIENT_HEADER && i + 1 < lines.size())
                    ? getLineHeight(lines.get(i + 1).type()) : 0;
            if (i > start && (acc + h + extraLookahead) > usableH) {
                pages.add(new int[]{start, i});
                start = i;
                acc = h;
            } else {
                acc += h;
            }
        }
        if (start < lines.size() || pages.isEmpty()) {
            pages.add(new int[]{start, lines.size()});
        }
        return pages;
    }

    public int calcularTotalPaginas(PageFormat pf) {
        return paginar(pf).size();
    }

    @Override
    public int print(Graphics graphics, PageFormat pf, int pageIndex) throws PrinterException {
        List<int[]> pages = paginar(pf);
        if (pageIndex < 0 || pageIndex >= pages.size()) {
            return NO_SUCH_PAGE;
        }

        Graphics2D g2 = (Graphics2D) graphics.create();
        try {
            double ix = pf.getImageableX();
            double iy = pf.getImageableY();
            double iw = pf.getImageableWidth();
            double ih = pf.getImageableHeight();
            g2.translate(ix, iy);

            Font fBase = new Font("SansSerif", Font.PLAIN, 7);
            Font fSmall = fBase.deriveFont(6.5f);
            Font fSmallBold = fBase.deriveFont(Font.BOLD, 7.0f);
            Font fRow = fBase.deriveFont(7.0f);
            Font fRowBold = fBase.deriveFont(Font.BOLD, 7.2f);
            Font fConductor = fBase.deriveFont(Font.BOLD, 8.8f);
            Font fTitle = fBase.deriveFont(Font.BOLD, 10.5f);
            Font fSub = fBase.deriveFont(Font.BOLD, 8.2f);

            int totalPages = pages.size();
            int y = 10;

            // ── ENCABEZADO SUPERIOR (3 columnas: Empresa | Título Guía | Metadatos) ──
            g2.setColor(Color.BLACK);
            g2.setFont(fSmall);
            g2.drawString("DroAI — Profit Plus Administrativo", 0, y);
            drawRight(g2, "Usuario:  " + usuarioNombre, iw, y);

            y += 10;
            g2.setFont(fSmallBold);
            g2.drawString("DROGUERIA ACTIVA, C.A.", 0, y);
            g2.setFont(fSmall);
            drawRight(g2, "Página:   " + (pageIndex + 1) + "   de   " + totalPages, iw, y);

            y += 10;
            g2.drawString("R.I.F.: J505094939", 0, y);
            drawRight(g2, "Fecha: " + generadoEn.format(DTF_DATE) + "  " + generadoEn.format(DTF_TIME), iw, y);

            // Centro: Título y Rango de Fecha
            g2.setFont(fTitle);
            drawCenter(g2, "GUIA DE DESPACHO DE " + tituloRuta, iw, 24);
            g2.setFont(fSub);
            String rango = "FECHA DESDE " + (desde != null ? desde.format(DTF_DATE) : "")
                    + " HASTA " + (hasta != null ? hasta.format(DTF_DATE) : "")
                    + (isBs ? "  (Bs)" : "  (USD)");
            drawCenter(g2, rango, iw, 36);

            // Línea destacada de Conductor y Placa
            y = 54;
            g2.setFont(fConductor);
            g2.drawString(conductorLinea, 0, y);

            // Cabecera de columnas (proporcionales a iw para Portrait o Landscape)
            y += 12;
            g2.setFont(fSmallBold);
            g2.drawString("Cliente", 0, y);

            y += 11;
            double colNum = 0;
            double colEmis = iw * 0.105;
            double colVenc = iw * 0.190;
            double colDesc = iw * 0.275;
            double colVen = iw * 0.650;
            double colCtrl = iw * 0.715;
            double colNetoR = iw * 0.895;
            double colSaldoR = iw;

            g2.drawString("Número", (float) colNum, y);
            g2.drawString("Emisión", (float) colEmis, y);
            g2.drawString("Venc.", (float) colVenc, y);
            g2.drawString("Descripción", (float) colDesc, y);
            g2.drawString("Vendedor", (float) colVen, y);
            g2.drawString("N° Control", (float) colCtrl, y);
            drawRight(g2, "Neto", colNetoR, y);
            drawRight(g2, "Saldo", colSaldoR, y);

            y += 3;
            g2.setStroke(new BasicStroke(0.75f));
            g2.drawLine(0, y, (int) iw, y);
            y += 4;

            // ── CUERPO DE LÍNEAS ──
            int[] range = pages.get(pageIndex);
            double descMaxW = (colVen - colDesc) - 6.0;

            for (int i = range[0]; i < range[1]; i++) {
                PrintLine pl = lines.get(i);
                switch (pl.type()) {
                    case CLIENT_HEADER -> {
                        y += 11;
                        g2.setColor(Color.BLACK);
                        g2.setFont(fRowBold);
                        g2.drawString(pl.col1(), (float) colNum, y);
                        g2.drawString(fitText(g2, pl.col2(), iw - colEmis), (float) colEmis, y);
                        y += 4;
                    }
                    case ITEM -> {
                        GuiaDespachoFacturaRow r = pl.row();
                        y += 10;
                        g2.setColor(Color.BLACK);
                        g2.setFont(fRow);
                        g2.drawString(r.getDocNum(), (float) (colNum + 8), y);
                        g2.drawString(r.getFechaEmision(), (float) colEmis, y);
                        g2.drawString(r.getFechaVencimiento(), (float) colVenc, y);
                        g2.drawString(fitText(g2, r.getDescrip(), descMaxW), (float) colDesc, y);
                        g2.drawString(r.getCoVen(), (float) (colVen + 6), y);
                        g2.drawString(r.getNumControl(), (float) colCtrl, y);
                        drawRight(g2, DF_MONTO.format(pl.neto()), colNetoR, y);
                        drawRight(g2, DF_MONTO.format(pl.saldo()), colSaldoR, y);
                        y += 2.5;
                    }
                    case CLIENT_SUBTOTAL -> {
                        y += 2;
                        g2.setColor(new Color(100, 116, 139));
                        g2.setStroke(new BasicStroke(0.5f));
                        g2.drawLine((int) colCtrl, y, (int) iw, y);
                        y += 10;
                        g2.setColor(Color.BLACK);
                        g2.setFont(fRowBold);
                        drawRight(g2, pl.col1(), colNetoR - 58, y);
                        drawRight(g2, DF_MONTO.format(pl.neto()), colNetoR, y);
                        drawRight(g2, DF_MONTO.format(pl.saldo()), colSaldoR, y);
                        y += 3.5;
                    }
                    case GRAND_TOTAL -> {
                        y += 4;
                        g2.setColor(Color.BLACK);
                        g2.setStroke(new BasicStroke(1.0f));
                        g2.drawLine(0, y, (int) iw, y);
                        y += 12;
                        g2.setFont(fSub);
                        g2.drawString(pl.col1(), 0, y);
                        drawRight(g2, DF_MONTO.format(pl.neto()), colNetoR, y);
                        drawRight(g2, DF_MONTO.format(pl.saldo()), colSaldoR, y);
                        y += 2;
                    }
                    case SIGNATURES -> {
                        y += 28;
                        g2.setColor(Color.BLACK);
                        g2.setStroke(new BasicStroke(0.6f));
                        int wLine = (int) (iw * 0.34);
                        int xLeft = (int) (iw * 0.06);
                        int xRight = (int) (iw * 0.58);
                        g2.drawLine(xLeft, y, xLeft + wLine, y);
                        g2.drawLine(xRight, y, xRight + wLine, y);
                        y += 10;
                        g2.setFont(fSmall);
                        String lblCond = conductorNombre.isEmpty() ? "Firma Conductor" : "Conductor: " + conductorNombre;
                        g2.drawString(fitText(g2, lblCond, wLine), xLeft, y);
                        g2.drawString("Firma Despacho / Revisado Por", xRight, y);
                    }
                }
            }

            // Pie de página
            g2.setColor(new Color(100, 116, 139));
            g2.setFont(fSmall);
            g2.drawString("DroAI — Guía de Despacho (" + (isBs ? "Bolívares Bs" : "Dólares USD $") + ")", 0, (float) (ih - 4));
            drawRight(g2, "Página " + (pageIndex + 1) + " de " + totalPages, iw, (float) (ih - 4));

            return PAGE_EXISTS;
        } finally {
            g2.dispose();
        }
    }

    private static void drawRight(Graphics2D g2, String text, double rightX, double y) {
        if (text == null) return;
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, (float) (rightX - fm.stringWidth(text)), (float) y);
    }

    private static void drawCenter(Graphics2D g2, String text, double width, double y) {
        if (text == null) return;
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, (float) ((width - fm.stringWidth(text)) / 2.0), (float) y);
    }

    private static String fitText(Graphics2D g2, String text, double maxW) {
        if (text == null) return "";
        FontMetrics fm = g2.getFontMetrics();
        if (fm.stringWidth(text) <= maxW) return text;
        String ell = "...";
        int ellW = fm.stringWidth(ell);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            if (fm.stringWidth(sb.toString() + text.charAt(i)) + ellW > maxW) break;
            sb.append(text.charAt(i));
        }
        return sb + ell;
    }
}
