package com.droai.model;

/**
 * Representa una factura de venta (saFacturaVenta) candidata a incluirse
 * en una Guía de Despacho por Ruta / Zonas múltiples.
 */
public class GuiaDespachoFacturaRow {

    private String docNum;
    private String fechaEmision;      // dd/MM/yyyy
    private String fechaEmisionIso;   // yyyy-MM-dd
    private String fechaVencimiento;  // dd/MM/yyyy
    private String coCli;
    private String cliDes;
    private String rif;
    private String coZon;
    private String zonDes;
    private String coSeg;
    private String coVen;
    private String venDes;
    private String numControl;
    private String descrip;
    private double tasa;
    private double totalNetoBs;
    private double saldoBs;
    private double unidades;
    private boolean seleccionada = true;

    public String getDocNum() { return docNum != null ? docNum : ""; }
    public void setDocNum(String docNum) { this.docNum = docNum; }

    public String getFechaEmision() { return fechaEmision != null ? fechaEmision : ""; }
    public void setFechaEmision(String fechaEmision) { this.fechaEmision = fechaEmision; }

    public String getFechaEmisionIso() { return fechaEmisionIso != null ? fechaEmisionIso : ""; }
    public void setFechaEmisionIso(String fechaEmisionIso) { this.fechaEmisionIso = fechaEmisionIso; }

    public String getFechaVencimiento() { return fechaVencimiento != null ? fechaVencimiento : ""; }
    public void setFechaVencimiento(String fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public String getCoCli() { return coCli != null ? coCli : ""; }
    public void setCoCli(String coCli) { this.coCli = coCli; }

    public String getCliDes() { return cliDes != null ? cliDes : ""; }
    public void setCliDes(String cliDes) { this.cliDes = cliDes; }

    public String getRif() { return rif != null ? rif : ""; }
    public void setRif(String rif) { this.rif = rif; }

    public String getCoZon() { return coZon != null ? coZon : ""; }
    public void setCoZon(String coZon) { this.coZon = coZon; }

    public String getZonDes() { return zonDes != null ? zonDes : "SIN ZONA"; }
    public void setZonDes(String zonDes) { this.zonDes = zonDes; }

    public String getCoSeg() { return coSeg != null ? coSeg : ""; }
    public void setCoSeg(String coSeg) { this.coSeg = coSeg; }

    public String getCoVen() { return coVen != null ? coVen : ""; }
    public void setCoVen(String coVen) { this.coVen = coVen; }

    public String getVenDes() { return venDes != null ? venDes : ""; }
    public void setVenDes(String venDes) { this.venDes = venDes; }

    public String getNumControl() { return numControl != null ? numControl : ""; }
    public void setNumControl(String numControl) { this.numControl = numControl; }

    public String getDescrip() { return descrip != null ? descrip : ""; }
    public void setDescrip(String descrip) { this.descrip = descrip; }

    public double getTasa() { return tasa; }
    public void setTasa(double tasa) { this.tasa = tasa; }

    public double getTotalNetoBs() { return totalNetoBs; }
    public void setTotalNetoBs(double totalNetoBs) { this.totalNetoBs = totalNetoBs; }

    public double getSaldoBs() { return saldoBs; }
    public void setSaldoBs(double saldoBs) { this.saldoBs = saldoBs; }

    public double getUnidades() { return unidades; }
    public void setUnidades(double unidades) { this.unidades = unidades; }

    public boolean isSeleccionada() { return seleccionada; }
    public void setSeleccionada(boolean seleccionada) { this.seleccionada = seleccionada; }

    /**
     * Retorna el monto neto en la moneda solicitada (Bs o USD).
     */
    public double getNeto(boolean isBs) {
        if (isBs) return totalNetoBs;
        return tasa > 0.0001 ? totalNetoBs / tasa : totalNetoBs;
    }

    /**
     * Retorna el saldo pendiente en la moneda solicitada (Bs o USD).
     */
    public double getSaldo(boolean isBs) {
        if (isBs) return saldoBs;
        return tasa > 0.0001 ? saldoBs / tasa : saldoBs;
    }

    public boolean isFactorIndexado() {
        return descrip != null && descrip.toUpperCase().contains("*FI*");
    }

    public boolean isEmpleado() {
        return "EM".equalsIgnoreCase(getCoSeg().trim()) || "EM".equalsIgnoreCase(getCoVen().trim());
    }

    public boolean isPagada() {
        return Math.abs(saldoBs) < 0.01;
    }
}
