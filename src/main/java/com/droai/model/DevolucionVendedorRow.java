package com.droai.model;

/**
 * Representa una devolución de cliente agrupable por vendedor, equivalente al reporte
 * "Devoluciones de Clientes por Vendedor" de Profit Plus, enriquecido con
 * Número de Factura de origen, Fecha de Factura y Unidades devueltas.
 */
public class DevolucionVendedorRow {

    private String coVen;
    private String venDes;
    private String numero;           // N° Devolución (doc_num / fact_num)
    private String fechaEmision;     // dd/MM/yyyy
    private String fechaEmisionIso;  // yyyy-MM-dd (para ordenamiento)
    private String coCli;
    private String cliDes;
    private String numControl;
    private String fechaVencimiento; // dd/MM/yyyy
    private String tipoDocOrigen;    // FACT, NENT, F
    private String numFactura;       // N° Factura / N° Nota Entrega origen
    private String fechaFactura;     // dd/MM/yyyy
    private double unidades;
    private int renglones;
    private double tasa;
    private double montoBaseBs;      // total_bruto - desc_glob (sin IVA)
    private double montoIvaBs;       // monto_imp / iva
    private double montoNetoBs;      // total_neto (con IVA, coincide exacto con columna "Neto" en Profit)
    private boolean refacturacion;   // true si es devolución total por refacturación (pedido hermano B/R con factura nueva)
    private String pedidoReemplazo;  // ej. "115988B -> 0000051236"

    public String getCoVen() { return coVen != null ? coVen.trim() : ""; }
    public void setCoVen(String coVen) { this.coVen = coVen; }

    public String getVenDes() { return venDes != null ? venDes.trim() : ""; }
    public void setVenDes(String venDes) { this.venDes = venDes; }

    public String getVendedorDisplay() {
        String c = getCoVen();
        String d = getVenDes();
        if (c.isEmpty()) return d.isEmpty() ? "SIN VENDEDOR" : d;
        if (d.isEmpty() || d.equalsIgnoreCase(c)) return c;
        return c + " — " + d;
    }

    public String getNumero() { return numero != null ? numero.trim() : ""; }
    public void setNumero(String numero) { this.numero = numero; }

    public String getFechaEmision() { return fechaEmision != null ? fechaEmision.trim() : ""; }
    public void setFechaEmision(String fechaEmision) { this.fechaEmision = fechaEmision; }

    public String getFechaEmisionIso() { return fechaEmisionIso != null ? fechaEmisionIso.trim() : ""; }
    public void setFechaEmisionIso(String fechaEmisionIso) { this.fechaEmisionIso = fechaEmisionIso; }

    public String getCoCli() { return coCli != null ? coCli.trim() : ""; }
    public void setCoCli(String coCli) { this.coCli = coCli; }

    public String getCliDes() { return cliDes != null ? cliDes.trim() : ""; }
    public void setCliDes(String cliDes) { this.cliDes = cliDes; }

    public String getNumControl() { return numControl != null ? numControl.trim() : ""; }
    public void setNumControl(String numControl) { this.numControl = numControl; }

    public String getFechaVencimiento() { return fechaVencimiento != null ? fechaVencimiento.trim() : ""; }
    public void setFechaVencimiento(String fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public String getTipoDocOrigen() { return tipoDocOrigen != null ? tipoDocOrigen.trim() : ""; }
    public void setTipoDocOrigen(String tipoDocOrigen) { this.tipoDocOrigen = tipoDocOrigen; }

    public String getNumFactura() { return numFactura != null ? numFactura.trim() : ""; }
    public void setNumFactura(String numFactura) { this.numFactura = numFactura; }

    /**
     * Muestra el número de factura origen; si la devolución proviene de una Nota de Entrega (NENT),
     * lo distingue con el prefijo "NE ".
     */
    public String getDocumentoOrigenDisplay() {
        String num = getNumFactura();
        if (num.isEmpty()) return "";
        if ("NENT".equalsIgnoreCase(getTipoDocOrigen())) {
            return "NE " + num;
        }
        return num;
    }

    public String getFechaFactura() { return fechaFactura != null ? fechaFactura.trim() : ""; }
    public void setFechaFactura(String fechaFactura) { this.fechaFactura = fechaFactura; }

    public double getUnidades() { return unidades; }
    public void setUnidades(double unidades) { this.unidades = unidades; }

    public int getRenglones() { return renglones; }
    public void setRenglones(int renglones) { this.renglones = renglones; }

    public double getTasa() { return tasa; }
    public void setTasa(double tasa) { this.tasa = tasa; }

    public double getMontoBaseBs() { return montoBaseBs; }
    public void setMontoBaseBs(double montoBaseBs) { this.montoBaseBs = montoBaseBs; }

    public double getMontoIvaBs() { return montoIvaBs; }
    public void setMontoIvaBs(double montoIvaBs) { this.montoIvaBs = montoIvaBs; }

    public double getMontoNetoBs() { return montoNetoBs; }
    public void setMontoNetoBs(double montoNetoBs) { this.montoNetoBs = montoNetoBs; }

    public double getMontoNetoUsd() {
        double t = tasa > 0 ? tasa : 1.0;
        return montoNetoBs / t;
    }

    public double getMontoNeto(boolean isBs) {
        return isBs ? montoNetoBs : getMontoNetoUsd();
    }

    public boolean isRefacturacion() { return refacturacion; }
    public void setRefacturacion(boolean refacturacion) { this.refacturacion = refacturacion; }

    public String getPedidoReemplazo() { return pedidoReemplazo != null ? pedidoReemplazo : ""; }
    public void setPedidoReemplazo(String pedidoReemplazo) { this.pedidoReemplazo = pedidoReemplazo; }
}
