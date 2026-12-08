package com.droai.model;

/**
 * Representa un renglón de producto devuelto por un cliente, incluyendo trazabilidad
 * completa: Vendedor, N° Devolución, Emisión, Cliente, N° Factura origen, Fecha de Factura,
 * Artículo, Proveedor, Línea, Almacén, Cantidad, Precio, Descuento y Totales (Bs / USD).
 */
public class ProductoDevueltoRow {

    private String coVen;
    private String venDes;
    private String numDevolucion;
    private String fechaDevolucion;     // dd/MM/yyyy
    private String fechaDevolucionIso;  // yyyy-MM-dd
    private String numControl;
    private String coCli;
    private String cliDes;
    private String tipoDocOrigen;       // FACT, NENT, F
    private String numFactura;
    private String fechaFactura;        // dd/MM/yyyy
    private int rengNum;
    private String coArt;
    private String artDes;
    private String coLin;
    private String linea;
    private String coProv;
    private String proveedor;
    private String almacen;
    private double cantidad;
    private double precioBs;
    private String porcDesc;
    private double rengNetoBs;          // reng_neto (sin IVA)
    private double montoIvaBs;          // monto_imp / iva calculado
    private double tasa;
    private String motivo;
    private boolean refacturacion;
    private String pedidoReemplazo;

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

    public String getNumDevolucion() { return numDevolucion != null ? numDevolucion.trim() : ""; }
    public void setNumDevolucion(String numDevolucion) { this.numDevolucion = numDevolucion; }

    public String getFechaDevolucion() { return fechaDevolucion != null ? fechaDevolucion.trim() : ""; }
    public void setFechaDevolucion(String fechaDevolucion) { this.fechaDevolucion = fechaDevolucion; }

    public String getFechaDevolucionIso() { return fechaDevolucionIso != null ? fechaDevolucionIso.trim() : ""; }
    public void setFechaDevolucionIso(String fechaDevolucionIso) { this.fechaDevolucionIso = fechaDevolucionIso; }

    public String getNumControl() { return numControl != null ? numControl.trim() : ""; }
    public void setNumControl(String numControl) { this.numControl = numControl; }

    public String getCoCli() { return coCli != null ? coCli.trim() : ""; }
    public void setCoCli(String coCli) { this.coCli = coCli; }

    public String getCliDes() { return cliDes != null ? cliDes.trim() : ""; }
    public void setCliDes(String cliDes) { this.cliDes = cliDes; }

    public String getTipoDocOrigen() { return tipoDocOrigen != null ? tipoDocOrigen.trim() : ""; }
    public void setTipoDocOrigen(String tipoDocOrigen) { this.tipoDocOrigen = tipoDocOrigen; }

    public String getNumFactura() { return numFactura != null ? numFactura.trim() : ""; }
    public void setNumFactura(String numFactura) { this.numFactura = numFactura; }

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

    public int getRengNum() { return rengNum; }
    public void setRengNum(int rengNum) { this.rengNum = rengNum; }

    public String getCoArt() { return coArt != null ? coArt.trim() : ""; }
    public void setCoArt(String coArt) { this.coArt = coArt; }

    public String getArtDes() { return artDes != null ? artDes.trim() : ""; }
    public void setArtDes(String artDes) { this.artDes = artDes; }

    public String getCoLin() { return coLin != null ? coLin.trim() : ""; }
    public void setCoLin(String coLin) { this.coLin = coLin; }

    public String getLinea() { return linea != null ? linea.trim() : ""; }
    public void setLinea(String linea) { this.linea = linea; }

    public String getCoProv() { return coProv != null ? coProv.trim() : ""; }
    public void setCoProv(String coProv) { this.coProv = coProv; }

    public String getProveedor() { return proveedor != null ? proveedor.trim() : ""; }
    public void setProveedor(String proveedor) { this.proveedor = proveedor; }

    public String getAlmacen() { return almacen != null ? almacen.trim() : ""; }
    public void setAlmacen(String almacen) { this.almacen = almacen; }

    public double getCantidad() { return cantidad; }
    public void setCantidad(double cantidad) { this.cantidad = cantidad; }

    public double getPrecioBs() { return precioBs; }
    public void setPrecioBs(double precioBs) { this.precioBs = precioBs; }

    public String getPorcDesc() { return porcDesc != null ? porcDesc.trim() : ""; }
    public void setPorcDesc(String porcDesc) { this.porcDesc = porcDesc; }

    public double getRengNetoBs() { return rengNetoBs; }
    public void setRengNetoBs(double rengNetoBs) { this.rengNetoBs = rengNetoBs; }

    public double getMontoIvaBs() { return montoIvaBs; }
    public void setMontoIvaBs(double montoIvaBs) { this.montoIvaBs = montoIvaBs; }

    public double getTotalConIvaBs() { return rengNetoBs + montoIvaBs; }

    public double getTasa() { return tasa; }
    public void setTasa(double tasa) { this.tasa = tasa; }

    public String getMotivo() { return motivo != null ? motivo.trim() : ""; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public boolean isRefacturacion() { return refacturacion; }
    public void setRefacturacion(boolean refacturacion) { this.refacturacion = refacturacion; }

    public String getPedidoReemplazo() { return pedidoReemplazo != null ? pedidoReemplazo : ""; }
    public void setPedidoReemplazo(String pedidoReemplazo) { this.pedidoReemplazo = pedidoReemplazo; }

    private double divFactor(boolean isBs) {
        return isBs ? 1.0 : (tasa > 0 ? tasa : 1.0);
    }

    public double getPrecio(boolean isBs) { return precioBs / divFactor(isBs); }
    public double getRengNeto(boolean isBs) { return rengNetoBs / divFactor(isBs); }
    public double getMontoIva(boolean isBs) { return montoIvaBs / divFactor(isBs); }
    public double getTotalConIva(boolean isBs) { return getTotalConIvaBs() / divFactor(isBs); }
    public double getTotalConIvaUsd() { return getTotalConIvaBs() / (tasa > 0 ? tasa : 1.0); }
}
