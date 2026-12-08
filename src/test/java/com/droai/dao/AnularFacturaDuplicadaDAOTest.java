package com.droai.dao;

import com.droai.dao.AnularFacturaDuplicadaDAO.PrevalidacionAnulacion;
import com.droai.model.AuditoriaPedidoRow;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas unitarias y de prevalidación en vivo (solo lectura en DROA_A) para
 * {@link AnularFacturaDuplicadaDAO}. No modifica ningún registro en producción.
 */
class AnularFacturaDuplicadaDAOTest {

    @Test
    void testReglaUnaLetraDeDiferencia() {
        assertTrue(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176", "110176B"));
        assertTrue(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176B", "110176"));
        assertTrue(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("0000110176", "000110176B"));
        assertTrue(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176A", "110176B"));
        assertTrue(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176r", "110176"));

        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176", "110176"));
        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176", "110177"));
        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176", "110176BC"));
        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("110176", "1101761"));
        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia("", "110176B"));
        assertFalse(AnularFacturaDuplicadaDAO.sonPedidosConUnaLetraDiferencia(null, "110176B"));
    }

    @Test
    void testBuscarHermanosEnLista() {
        AuditoriaPedidoRow a = new AuditoriaPedidoRow();
        a.setPedidoWeb("110176");
        a.setNotaEntrega("0000110176");

        AuditoriaPedidoRow b = new AuditoriaPedidoRow();
        b.setPedidoWeb("110176B");
        b.setNotaEntrega("000110176B");

        AuditoriaPedidoRow otro = new AuditoriaPedidoRow();
        otro.setPedidoWeb("110999");
        otro.setNotaEntrega("0000110999");

        List<AuditoriaPedidoRow> todos = List.of(a, b, otro);
        assertEquals(1, AnularFacturaDuplicadaDAO.buscarHermanosEnLista(a, todos).size());
        assertEquals("110176B", AnularFacturaDuplicadaDAO.buscarHermanosEnLista(a, todos).get(0).getPedidoWeb());
        assertEquals(1, AnularFacturaDuplicadaDAO.buscarHermanosEnLista(b, todos).size());
        assertEquals("110176", AnularFacturaDuplicadaDAO.buscarHermanosEnLista(b, todos).get(0).getPedidoWeb());
        assertTrue(AnularFacturaDuplicadaDAO.buscarHermanosEnLista(otro, todos).isEmpty());
    }

    @Test
    void testPrevalidacionEnVivoCaso110176vs110176B() throws Exception {
        AnularFacturaDuplicadaDAO dao = new AnularFacturaDuplicadaDAO();

        // 1. Factura 0000048999 (110176): DEBE bloquearse porque tiene cobro y devolución activos
        PrevalidacionAnulacion pre48999 = dao.prevalidarAnulacion("0000048999", "110176", "0000110176");
        assertFalse(pre48999.puedeAnular(), "0000048999 tiene cobro y devolución activos y debe bloquearse");
        assertFalse(pre48999.pedidosHermanos().isEmpty(), "Debe detectar el pedido hermano 110176B");
        assertTrue(pre48999.bloqueos().stream().anyMatch(m -> m.toLowerCase().contains("cobro")),
                "Debe reportar bloqueo por cobro activo");
        assertTrue(pre48999.bloqueos().stream().anyMatch(m -> m.toLowerCase().contains("devoluci")),
                "Debe reportar bloqueo por devolución activa");

        // 2. Factura 0000049004 (110176B): cumple condición (hermano 110176), sin cobros ni devoluciones
        PrevalidacionAnulacion pre49004 = dao.prevalidarAnulacion("0000049004", "110176B", "000110176B");
        assertTrue(pre49004.puedeAnular(), "0000049004 debe poder anularse (bloqueos=" + pre49004.bloqueos() + ")");
        assertFalse(pre49004.pedidosHermanos().isEmpty(), "Debe detectar el pedido hermano 110176");
        assertTrue(pre49004.notasAsociadasFactura().size() >= 2, "Debe detectar que consolida múltiples notas");
        assertTrue(pre49004.puedeAnularNotaSeleccionada(), "La nota 000110176B debe poder anularse opcionalmente");

        // 3. Factura sin pedido hermano de 1 letra de diferencia: DEBE bloquearse por regla de negocio
        PrevalidacionAnulacion preSinHermano = dao.prevalidarAnulacion("0000051161", "115764", "0000115764");
        assertFalse(preSinHermano.puedeAnular(), "Factura sin pedido hermano de 1 letra debe bloquearse");
        assertTrue(preSinHermano.bloqueos().stream().anyMatch(m -> m.contains("1 letra de diferencia")),
                "Debe explicar que no existe pedido con 1 letra de diferencia");
    }
}
