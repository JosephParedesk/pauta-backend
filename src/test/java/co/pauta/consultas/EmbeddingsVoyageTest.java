package co.pauta.consultas;

import co.pauta.consultas.infrastructure.EmbeddingsVoyage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Todo contra un servidor local: sin red y sin esperas reales. */
class EmbeddingsVoyageTest {

    static final String LLAVE = "llave-secreta-123";
    final ObjectMapper json = new ObjectMapper();
    final List<JsonNode> cuerpos = new CopyOnWriteArrayList<>();
    final List<String> autorizaciones = new CopyOnWriteArrayList<>();
    final List<Long> esperas = new ArrayList<>();
    final AtomicInteger fallos429 = new AtomicInteger();
    volatile int estadoError = 0;
    volatile boolean respuestaCorta = false;
    volatile boolean datosVacios = false;
    volatile String retryAfter = null;
    HttpServer servidor;
    EmbeddingsVoyage voyage;

    @BeforeEach
    void arrancar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", ex -> {
            JsonNode cuerpo = json.readTree(ex.getRequestBody());
            cuerpos.add(cuerpo);
            autorizaciones.add(ex.getRequestHeaders().getFirst("Authorization"));
            if (fallos429.getAndDecrement() > 0) {
                if (retryAfter != null) {
                    ex.getResponseHeaders().add("Retry-After", retryAfter);
                }
                ex.sendResponseHeaders(429, -1);
                ex.close();
                return;
            }
            if (estadoError != 0) {
                byte[] b = "error".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(estadoError, b.length);
                ex.getResponseBody().write(b);
                ex.close();
                return;
            }
            // Responde en orden inverso para comprobar que se ordena por "index"; el vector es el número del texto.
            List<String> filas = new ArrayList<>();
            JsonNode entrada = cuerpo.get("input");
            for (int i = entrada.size() - (respuestaCorta ? 2 : 1); i >= 0 && !datosVacios; i--) {
                String t = entrada.get(i).asText();
                String numero = t.matches("t\\d+") ? t.substring(1) : "0";
                filas.add("{\"index\":" + i + ",\"embedding\":[" + numero + ",0".repeat(1023) + "]}");
            }
            byte[] b = ("{\"data\":[" + String.join(",", filas) + "]}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        servidor.start();
        voyage = nuevo(LLAVE);
    }

    EmbeddingsVoyage nuevo(String llave) {
        return new EmbeddingsVoyage(llave, "voyage-4-lite", "http://127.0.0.1:" + servidor.getAddress().getPort(),
                esperas::add);
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    @Test
    void envia_tipo_dimension_modelo_y_llave() {
        voyage.pregunta("hola");
        voyage.pasajes(List.of("t1"));

        JsonNode consulta = cuerpos.get(0);
        assertEquals("query", consulta.get("input_type").asText());
        assertEquals(1024, consulta.get("output_dimension").asInt());
        assertEquals("voyage-4-lite", consulta.get("model").asText());
        assertEquals("document", cuerpos.get(1).get("input_type").asText());
        assertEquals("Bearer " + LLAVE, autorizaciones.get(0));
        assertEquals("voyage-4-lite:1024", voyage.modelo());
    }

    @Test
    void parte_2500_textos_en_3_peticiones_y_conserva_el_orden() {
        List<String> textos = IntStream.range(0, 2500).mapToObj(i -> "t" + i).toList();

        List<float[]> vectores = voyage.pasajes(textos);

        assertEquals(3, cuerpos.size());
        assertEquals(2500, vectores.size());
        for (int i = 0; i < 2500; i++) {
            assertEquals(i, vectores.get(i)[0], "posición " + i);
        }
    }

    @Test
    void parte_por_el_presupuesto_de_32000_caracteres() {
        String texto = "t".repeat(10_000);

        voyage.pasajes(List.of(texto, texto, texto, texto));

        // 3 textos suman 30.000; el cuarto pasaría de 32.000.
        assertEquals(2, cuerpos.size());
        assertEquals(3, cuerpos.get(0).get("input").size());
        assertEquals(1, cuerpos.get(1).get("input").size());
    }

    @Test
    void reintenta_tras_un_429_y_sigue() {
        fallos429.set(2);

        float[] v = voyage.pregunta("t7");

        assertEquals(7, v[0]);
        assertEquals(3, cuerpos.size());
        assertEquals(List.of(20_000L, 20_000L), esperas);
    }

    @Test
    void se_rinde_tras_5_intentos() {
        fallos429.set(100);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> voyage.pregunta("hola"));

        assertTrue(e.getMessage().contains("429"));
        assertEquals(5, cuerpos.size());
        assertEquals(4, esperas.size());
    }

    @Test
    void respeta_el_retry_after() {
        fallos429.set(1);
        retryAfter = "3";

        voyage.pregunta("hola");

        assertEquals(List.of(3000L), esperas);
    }

    @Test
    void una_respuesta_corta_falla_en_vez_de_desalinear() {
        respuestaCorta = true;

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> voyage.pasajes(List.of("t1", "t2", "t3")));

        assertTrue(e.getMessage().contains("formato inesperado"));
    }

    @Test
    void una_respuesta_vacia_a_la_pregunta_falla_con_mensaje_claro() {
        datosVacios = true;

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> voyage.pregunta("hola"));

        assertTrue(e.getMessage().contains("formato inesperado"));
    }

    @Test
    void el_mensaje_de_un_500_no_trae_la_llave() {
        estadoError = 500;

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> voyage.pregunta("hola"));

        assertTrue(e.getMessage().contains("500"));
        assertFalse(e.getMessage().contains(LLAVE));
    }

    @Test
    void sin_llave_no_esta_disponible() {
        assertFalse(nuevo("").disponible());
        assertFalse(nuevo("  ").disponible());
        assertTrue(voyage.disponible());
    }
}
