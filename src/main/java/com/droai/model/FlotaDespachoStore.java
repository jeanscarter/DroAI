package com.droai.model;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Almacén persistente y editable de la flota de despacho (Choferes y Camionetas/Placas).
 *
 * <p>Guarda prioritariamente en el recurso compartido de red
 * ({@code \\srvfs0101\Sistemas\dro-ai\config\despacho_flota.properties}) para que cualquier
 * alta, edición o baja realizada por el departamento de Despacho se refleje inmediatamente
 * en todos los equipos de DroAI sin depender de Sistemas. Si la ruta compartida no está
 * disponible, utiliza {@code %USERPROFILE%\.droai\despacho_flota.properties} como respaldo.</p>
 */
public final class FlotaDespachoStore {

    private static final Logger logger = LoggerFactory.getLogger(FlotaDespachoStore.class);

    public record Chofer(String id, String nombre, String cedula) {
        public String nombreLimpio() { return nombre != null ? nombre.trim() : ""; }
        public String cedulaLimpia() { return cedula != null ? cedula.trim() : ""; }

        @Override
        public String toString() {
            String n = nombreLimpio();
            String c = cedulaLimpia();
            if (c.isEmpty()) return n;
            return n + " (" + c + ")";
        }
    }

    public record Vehiculo(String id, String descripcion, String placa) {
        public String descripcionLimpia() { return descripcion != null ? descripcion.trim() : ""; }
        public String placaLimpia() { return placa != null ? placa.trim().toUpperCase() : ""; }

        @Override
        public String toString() {
            String d = descripcionLimpia();
            String p = placaLimpia();
            if (d.isEmpty()) return "PLACA " + p;
            if (p.isEmpty()) return d;
            return d + " — PLACA " + p;
        }
    }

    public record FlotaData(List<Chofer> choferes, List<Vehiculo> vehiculos) {}

    private static final Path SHARED_PATH = Path.of("\\\\srvfs0101\\Sistemas\\dro-ai\\config\\despacho_flota.properties");

    private FlotaDespachoStore() {}

    public static Path getSharedPath() {
        return SHARED_PATH;
    }

    public static Path getLocalFallbackPath() {
        return Path.of(System.getProperty("user.home"), ".droai", "despacho_flota.properties");
    }

    public static FlotaData getDefaults() {
        List<Chofer> choferes = new ArrayList<>();
        choferes.add(new Chofer("CH1", "NESTOR PERDOMO", "V-9.797.040"));

        List<Vehiculo> vehiculos = new ArrayList<>();
        vehiculos.add(new Vehiculo("VH1", "Camioneta 1", "A32AD7I"));

        return new FlotaData(choferes, vehiculos);
    }

    /**
     * Carga la flota desde la ruta compartida (si existe), o desde el respaldo local,
     * o los valores iniciales por defecto.
     */
    public static FlotaData cargar() {
        if (Files.exists(SHARED_PATH)) {
            FlotaData shared = cargarDesde(SHARED_PATH);
            if (!shared.choferes().isEmpty() || !shared.vehiculos().isEmpty()) {
                return shared;
            }
        }
        Path local = getLocalFallbackPath();
        if (Files.exists(local)) {
            FlotaData localData = cargarDesde(local);
            if (!localData.choferes().isEmpty() || !localData.vehiculos().isEmpty()) {
                return localData;
            }
        }
        return getDefaults();
    }

    public static FlotaData cargarDesde(Path path) {
        if (path == null || !Files.exists(path)) {
            return getDefaults();
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);

            List<Chofer> choferes = new ArrayList<>();
            int chCount = parseIntSafe(props.getProperty("chofer.count", "0"));
            for (int i = 0; i < chCount; i++) {
                String id = props.getProperty("chofer." + i + ".id", "CH_" + (i + 1)).trim();
                String nombre = props.getProperty("chofer." + i + ".nombre", "").trim();
                String cedula = props.getProperty("chofer." + i + ".cedula", "").trim();
                if (!nombre.isEmpty()) {
                    choferes.add(new Chofer(id, nombre, cedula));
                }
            }

            List<Vehiculo> vehiculos = new ArrayList<>();
            int vhCount = parseIntSafe(props.getProperty("vehiculo.count", "0"));
            for (int i = 0; i < vhCount; i++) {
                String id = props.getProperty("vehiculo." + i + ".id", "VH_" + (i + 1)).trim();
                String desc = props.getProperty("vehiculo." + i + ".descripcion", "").trim();
                String placa = props.getProperty("vehiculo." + i + ".placa", "").trim().toUpperCase();
                if (!placa.isEmpty() || !desc.isEmpty()) {
                    vehiculos.add(new Vehiculo(id, desc, placa));
                }
            }

            return new FlotaData(choferes, vehiculos);
        } catch (Exception e) {
            logger.warn("No se pudo leer flota de despacho desde {}: {}", path, e.getMessage());
            return getDefaults();
        }
    }

    /**
     * Guarda la flota en la ruta compartida (y copia de respaldo local).
     * Retorna la ruta principal donde se persistió exitosamente.
     */
    public static Path guardar(FlotaData data) throws IOException {
        IOException sharedErr = null;
        try {
            guardarEn(data, SHARED_PATH);
            // Espejo silencioso local por seguridad
            try {
                guardarEn(data, getLocalFallbackPath());
            } catch (IOException ignored) {}
            return SHARED_PATH;
        } catch (IOException ex) {
            sharedErr = ex;
            logger.warn("No se pudo escribir en ruta compartida {} ({}); guardando en respaldo local.",
                    SHARED_PATH, ex.getMessage());
        }
        Path local = getLocalFallbackPath();
        try {
            guardarEn(data, local);
            return local;
        } catch (IOException localErr) {
            if (sharedErr != null) {
                localErr.addSuppressed(sharedErr);
            }
            throw localErr;
        }
    }

    public static void guardarEn(FlotaData data, Path path) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Properties props = new Properties();
        List<Chofer> choferes = data != null && data.choferes() != null ? data.choferes() : List.of();
        List<Vehiculo> vehiculos = data != null && data.vehiculos() != null ? data.vehiculos() : List.of();

        props.setProperty("chofer.count", String.valueOf(choferes.size()));
        for (int i = 0; i < choferes.size(); i++) {
            Chofer c = choferes.get(i);
            props.setProperty("chofer." + i + ".id", c.id() != null && !c.id().isBlank() ? c.id().trim() : "CH_" + (i + 1));
            props.setProperty("chofer." + i + ".nombre", c.nombreLimpio());
            props.setProperty("chofer." + i + ".cedula", c.cedulaLimpia());
        }

        props.setProperty("vehiculo.count", String.valueOf(vehiculos.size()));
        for (int i = 0; i < vehiculos.size(); i++) {
            Vehiculo v = vehiculos.get(i);
            props.setProperty("vehiculo." + i + ".id", v.id() != null && !v.id().isBlank() ? v.id().trim() : "VH_" + (i + 1));
            props.setProperty("vehiculo." + i + ".descripcion", v.descripcionLimpia());
            props.setProperty("vehiculo." + i + ".placa", v.placaLimpia());
        }

        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            props.store(writer, "Flota de Despacho (Choferes y Camionetas/Placas) - DroAI");
        }
    }

    private static int parseIntSafe(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
