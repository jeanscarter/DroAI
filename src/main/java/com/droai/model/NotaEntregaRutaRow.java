package com.droai.model;

import java.sql.Timestamp;

/**
 * Representa una Nota de Entrega de Venta (saNotaEntregaVenta) con información
 * de cliente, zona, vendedor, condición de pago y totales para agrupación por rutas.
 */
public class NotaEntregaRutaRow {

    private String docNum;
    private String descrip;
    private boolean factorIndexado;
    private String pedidoWeb;
    private String origen;
    private String usuarioWeb;
    private Timestamp fecEmis;
    private Timestamp fecVenc;
    private String coCli;
    private String cliDes;
    private String rif;
    private String coZon;
    private String zonDes;
    private String ciudad;
    private String coSeg;
    private String segDes;
    private String rutaCampo5;
    private String comentario;
    private boolean empleado;
    private boolean contado;
    private boolean retiroDrogueria;
    private String coVen;
    private String venDes;
    private String coCond;
    private String condDes;
    private String status;
    private boolean anulado;
    private double tasa;
    private double totalBruto;
    private double montoImp;
    private double totalNeto;
    private double saldo;
    private int cantRenglones;
    private double totalUnidades;

    public NotaEntregaRutaRow() {
    }

    public String getDocNum() {
        return docNum != null ? docNum.trim() : "";
    }

    public void setDocNum(String docNum) {
        this.docNum = docNum;
    }

    public String getDescrip() {
        return descrip != null ? descrip.trim() : "";
    }

    public void setDescrip(String descrip) {
        this.descrip = descrip;
        this.factorIndexado = descrip != null && descrip.toUpperCase(java.util.Locale.ROOT).contains("*FI*");
    }

    public boolean isFactorIndexado() {
        return factorIndexado;
    }

    public void setFactorIndexado(boolean factorIndexado) {
        this.factorIndexado = factorIndexado;
    }

    public String getFactorIndexadoLabel() {
        return factorIndexado ? "*FI*" : "";
    }

    public String getDocNumConFi() {
        return factorIndexado ? getDocNumCorto() + " (*FI*)" : getDocNumCorto();
    }

    public String getPedidoWeb() {
        return pedidoWeb != null ? pedidoWeb.trim() : "";
    }

    public void setPedidoWeb(String pedidoWeb) {
        this.pedidoWeb = pedidoWeb;
    }

    public String getOrigen() {
        return origen != null ? origen.trim() : "";
    }

    public void setOrigen(String origen) {
        this.origen = origen;
    }

    public String getUsuarioWeb() {
        return usuarioWeb != null ? usuarioWeb.trim() : "";
    }

    public void setUsuarioWeb(String usuarioWeb) {
        this.usuarioWeb = usuarioWeb;
    }

    public Timestamp getFecEmis() {
        return fecEmis;
    }

    public void setFecEmis(Timestamp fecEmis) {
        this.fecEmis = fecEmis;
    }

    public Timestamp getFecVenc() {
        return fecVenc;
    }

    public void setFecVenc(Timestamp fecVenc) {
        this.fecVenc = fecVenc;
    }

    public String getCoCli() {
        return coCli != null ? coCli.trim() : "";
    }

    public void setCoCli(String coCli) {
        this.coCli = coCli;
    }

    public String getCliDes() {
        return cliDes != null ? cliDes.trim() : "";
    }

    public void setCliDes(String cliDes) {
        this.cliDes = cliDes;
    }

    public String getRif() {
        return rif != null ? rif.trim() : "";
    }

    public void setRif(String rif) {
        this.rif = rif;
    }

    public String getCoZon() {
        return coZon != null ? coZon.trim() : "";
    }

    public void setCoZon(String coZon) {
        this.coZon = coZon;
    }

    public String getZonDes() {
        return zonDes != null ? zonDes.trim() : "";
    }

    public void setZonDes(String zonDes) {
        this.zonDes = zonDes;
    }

    public String getCiudad() {
        return ciudad != null ? ciudad.trim() : "";
    }

    public void setCiudad(String ciudad) {
        this.ciudad = ciudad;
    }

    public String getCoSeg() {
        return coSeg != null ? coSeg.trim() : "";
    }

    public void setCoSeg(String coSeg) {
        this.coSeg = coSeg;
        recalcularClasificacionEspecial();
    }

    public String getSegDes() {
        return segDes != null ? segDes.trim() : "";
    }

    public void setSegDes(String segDes) {
        this.segDes = segDes;
        recalcularClasificacionEspecial();
    }

    public String getRutaCampo5() {
        return rutaCampo5 != null ? rutaCampo5.trim() : "";
    }

    public void setRutaCampo5(String rutaCampo5) {
        this.rutaCampo5 = rutaCampo5;
        recalcularClasificacionEspecial();
    }

    public String getComentario() {
        return comentario != null ? comentario.trim() : "";
    }

    public void setComentario(String comentario) {
        this.comentario = comentario;
        recalcularClasificacionEspecial();
    }

    public boolean isEmpleado() {
        return empleado;
    }

    public void setEmpleado(boolean empleado) {
        this.empleado = empleado;
    }

    public boolean isContado() {
        return contado;
    }

    public void setContado(boolean contado) {
        this.contado = contado;
    }

    public boolean isRetiroDrogueria() {
        return retiroDrogueria;
    }

    public void setRetiroDrogueria(boolean retiroDrogueria) {
        this.retiroDrogueria = retiroDrogueria;
    }

    public String getTipoEspecialLabel() {
        if (contado && retiroDrogueria) return "CONTADO / DROG.";
        if (contado) return "CONTADO";
        if (retiroDrogueria) return "DROGUERIA";
        return "";
    }

    private void recalcularClasificacionEspecial() {
        String seg = getCoSeg().toUpperCase(java.util.Locale.ROOT);
        String sDes = getSegDes().toUpperCase(java.util.Locale.ROOT);
        String c5 = getRutaCampo5().toUpperCase(java.util.Locale.ROOT);
        String cc = getCoCond().toUpperCase(java.util.Locale.ROOT);
        String cd = getCondDes().toUpperCase(java.util.Locale.ROOT);
        String com = getComentario().toUpperCase(java.util.Locale.ROOT);

        this.empleado = "EM".equals(seg) || sDes.contains("EMPLE") || c5.contains("EMPLE");
        this.contado = "C00".equals(cc) || "SCR".equals(cc)
                || cd.contains("CONTADO") || cd.contains("SIN CREDITO")
                || c5.contains("CONTADO");
        this.retiroDrogueria = c5.contains("DROGUERIA") || c5.contains("DROGUERÍA")
                || com.contains("RETIRADO POR EL CLIENTE") || com.contains("RETIRO EN DROGUERIA");
    }

    public String getCoVen() {
        return coVen != null ? coVen.trim() : "";
    }

    public void setCoVen(String coVen) {
        this.coVen = coVen;
    }

    public String getVenDes() {
        return venDes != null ? venDes.trim() : "";
    }

    public void setVenDes(String venDes) {
        this.venDes = venDes;
    }

    public String getCoCond() {
        return coCond != null ? coCond.trim() : "";
    }

    public void setCoCond(String coCond) {
        this.coCond = coCond;
        recalcularClasificacionEspecial();
    }

    public String getCondDes() {
        return condDes != null ? condDes.trim() : "";
    }

    public void setCondDes(String condDes) {
        this.condDes = condDes;
        recalcularClasificacionEspecial();
    }

    public String getStatus() {
        return status != null ? status.trim() : "";
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isAnulado() {
        return anulado;
    }

    public void setAnulado(boolean anulado) {
        this.anulado = anulado;
    }

    public double getTasa() {
        return tasa;
    }

    public void setTasa(double tasa) {
        this.tasa = tasa;
    }

    public double getTotalBruto() {
        return totalBruto;
    }

    public void setTotalBruto(double totalBruto) {
        this.totalBruto = totalBruto;
    }

    public double getMontoImp() {
        return montoImp;
    }

    public void setMontoImp(double montoImp) {
        this.montoImp = montoImp;
    }

    public double getTotalNeto() {
        return totalNeto;
    }

    public void setTotalNeto(double totalNeto) {
        this.totalNeto = totalNeto;
    }

    public double getSaldo() {
        return saldo;
    }

    public void setSaldo(double saldo) {
        this.saldo = saldo;
    }

    public int getCantRenglones() {
        return cantRenglones;
    }

    public void setCantRenglones(int cantRenglones) {
        this.cantRenglones = cantRenglones;
    }

    public double getTotalUnidades() {
        return totalUnidades;
    }

    public void setTotalUnidades(double totalUnidades) {
        this.totalUnidades = totalUnidades;
    }

    /**
     * Retorna el monto neto en USD dividiendo por la tasa del documento (si tasa > 0).
     */
    public double getTotalNetoUsd() {
        return tasa > 0 ? (totalNeto / tasa) : totalNeto;
    }

    public double getMontoPorMoneda(boolean isBs) {
        return isBs ? totalNeto : getTotalNetoUsd();
    }

    public String getStatusLabel() {
        if (anulado) return "ANULADA";
        return switch (getStatus()) {
            case "0" -> "PENDIENTE";
            case "1" -> "PARCIAL";
            case "2" -> "PROCESADA";
            default -> getStatus();
        };
    }

    /**
     * Retorna el número de nota limpio sin ceros a la izquierda para mostrar compacto en resúmenes.
     */
    public String getDocNumCorto() {
        String s = getDocNum().replaceFirst("^0+(?!$)", "");
        return s.isEmpty() ? getDocNum() : s;
    }
}
