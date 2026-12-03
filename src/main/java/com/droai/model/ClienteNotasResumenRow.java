package com.droai.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resumen agrupado por Cliente de las Notas de Entrega dentro de una ruta o selección de zonas.
 */
public class ClienteNotasResumenRow {

    private String coCli;
    private String cliDes;
    private String rif;
    private String coZon;
    private String zonDes;
    private int cantNotas;
    private int cantNotasFi;
    private int cantRenglones;
    private double totalUnidades;
    private double totalNetoBs;
    private double totalNetoUsd;
    private final Set<String> vendedoresSet = new LinkedHashSet<>();
    private final List<NotaEntregaRutaRow> notas = new ArrayList<>();

    public ClienteNotasResumenRow(String coCli, String cliDes, String rif, String coZon, String zonDes) {
        this.coCli = coCli != null ? coCli.trim() : "";
        this.cliDes = cliDes != null ? cliDes.trim() : "";
        this.rif = rif != null ? rif.trim() : "";
        this.coZon = coZon != null ? coZon.trim() : "";
        this.zonDes = zonDes != null ? zonDes.trim() : "";
    }

    public void addNota(NotaEntregaRutaRow nota) {
        if (nota == null) return;
        notas.add(nota);
        cantNotas++;
        if (nota.isFactorIndexado()) {
            cantNotasFi++;
        }
        cantRenglones += nota.getCantRenglones();
        totalUnidades += nota.getTotalUnidades();
        totalNetoBs += nota.getTotalNeto();
        totalNetoUsd += nota.getTotalNetoUsd();
        String ven = nota.getVenDes();
        if (!ven.isEmpty()) {
            vendedoresSet.add(ven);
        } else if (!nota.getCoVen().isEmpty()) {
            vendedoresSet.add(nota.getCoVen());
        }
    }

    public String getCoCli() {
        return coCli;
    }

    public String getCliDes() {
        return cliDes;
    }

    public String getRif() {
        return rif;
    }

    public String getCoZon() {
        return coZon;
    }

    public String getZonDes() {
        return zonDes;
    }

    public int getCantNotas() {
        return cantNotas;
    }

    public int getCantNotasFi() {
        return cantNotasFi;
    }

    public int getCantNotasNoFi() {
        return cantNotas - cantNotasFi;
    }

    public String getResumenFiLabel() {
        if (cantNotasFi == 0) return "";
        if (cantNotasFi == cantNotas) return "*FI* (" + cantNotasFi + ")";
        return cantNotasFi + " *FI* / " + (cantNotas - cantNotasFi) + " Norm.";
    }

    public int getCantRenglones() {
        return cantRenglones;
    }

    public double getTotalUnidades() {
        return totalUnidades;
    }

    public double getTotalNetoBs() {
        return totalNetoBs;
    }

    public double getTotalNetoUsd() {
        return totalNetoUsd;
    }

    public double getMontoPorMoneda(boolean isBs) {
        return isBs ? totalNetoBs : totalNetoUsd;
    }

    public String getVendedoresResumen() {
        return String.join(", ", vendedoresSet);
    }

    public String getNumerosNotasResumen() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < notas.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(notas.get(i).getDocNumConFi());
        }
        return sb.toString();
    }

    public List<NotaEntregaRutaRow> getNotas() {
        return notas;
    }

    /**
     * Representa una zona geográfica de saZona.
     */
    public record ZonaItem(String coZon, String zonDes) {
        public String label() {
            return coZon + " - " + zonDes;
        }
    }

    /**
     * Atajo predefinido de ruta que combina múltiples códigos de zona no contiguos.
     */
    public record RutaPredefinida(String id, String nombre, String descripcion, Set<String> codigosZona) {
    }
}
