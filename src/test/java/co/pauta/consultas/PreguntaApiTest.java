package co.pauta.consultas;

import co.pauta.consultas.application.Buscador;
import co.pauta.consultas.application.ClienteDesconectado;
import co.pauta.consultas.application.Fragmentos;
import co.pauta.consultas.application.Limites;
import co.pauta.consultas.application.Preguntar;
import co.pauta.consultas.application.RedaccionFallida;
import co.pauta.consultas.application.Redactor;
import co.pauta.consultas.application.Respuestas;
import co.pauta.consultas.application.Respuestas.Respuesta;
import co.pauta.consultas.application.Salida;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import co.pauta.consultas.web.PreguntaController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La API de preguntas con la base, Voyage y Claude reemplazados por dobles en memoria. */
@WebMvcTest(PreguntaController.class)
@Import(PreguntaApiTest.Dobles.class)
class PreguntaApiTest {

    static final AtomicInteger IPS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired RespuestasEnMemoria respuestas;
    @Autowired RedactorDePrueba redactor;
    @Autowired Limites limites;
    @Autowired Preguntar preguntar;
    @Autowired FragmentosDePrueba fragmentos;

    String ip;

    @BeforeEach
    void limpiar() {
        respuestas.guardadas.clear();
        respuestas.vecesGuardar = 0;
        respuestas.fallarGuardar = false;
        fragmentos.orden = List.of("trigal-12#0", "cst-186#0");
        fragmentos.borrados = List.of();
        redactor.disponible = true;
        redactor.llamadas = 0;
        redactor.fallar = false;
        ip = "10.0.0." + IPS.incrementAndGet();
    }

    @Test
    void flujoCompletoEmiteFuentesTextoCitaFin() throws Exception {
        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("fuentes", "texto", "cita", "fin");
        assertThat(cuerpo).contains("\"id\":\"trigal-12#0\"", "\"n\":0", "\"articuloTexto\":\"Texto completo de trigal-12\"",
                "{\"texto\":\"Son quince días \"}", "{\"fuente\":0,\"citado\":\"quince días hábiles\"}",
                "{\"guardada\":false,\"restantes\":9}");
    }

    @Test
    void cacheNoGastaCupo() throws Exception {
        preguntar("¿Cuántos días de vacaciones me dan?");
        String segunda = preguntar("cuantos dias de vacaciones me dan");

        assertThat(redactor.llamadas).isEqualTo(1);
        assertThat(eventos(segunda)).containsExactly("fuentes", "texto", "cita", "fin");
        assertThat(segunda).contains("{\"guardada\":true,\"restantes\":9}");
        mvc.perform(get("/api/preguntas/cupo").header("X-Forwarded-For", ip + ", 172.16.0.1"))
                .andExpect(jsonPath("$.restantes").value(9));
    }

    @Test
    void sinIaMuestraFuentesYAviso() throws Exception {
        redactor.disponible = false;

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("fuentes", "aviso", "fin");
        assertThat(cuerpo).contains("\"tipo\":\"sin-ia\"", "La respuesta redactada se activa cuando la IA esté configurada.");
        assertThat(redactor.llamadas).isZero();
    }

    @Test
    void limiteMuestraFuentesYAviso() throws Exception {
        for (int i = 0; i < 10; i++) {
            limites.reservar(ip);
        }

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("fuentes", "aviso", "fin");
        assertThat(cuerpo).contains("\"tipo\":\"limite\"", "{\"guardada\":false,\"restantes\":0}");
        assertThat(redactor.llamadas).isZero();
    }

    @Test
    void falloDevuelveCupo() throws Exception {
        redactor.fallar = true;

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("fuentes", "texto", "error");
        assertThat(cuerpo).contains("{\"mensaje\":\"Claude está saturado.\",\"reintentable\":true}");
        assertThat(limites.restantes(ip)).isEqualTo(10);
        assertThat(respuestas.vecesGuardar).isZero();
    }

    @Test
    void clienteSeVaNoGuardaNada() {
        List<String> vistos = new ArrayList<>();
        Salida seFue = new Salida() {
            int trozos;

            public void fuentes(List<Fragmento> fs) { vistos.add("fuentes"); }

            public void trozo(Trozo t) {
                if (++trozos == 2) {
                    throw new ClienteDesconectado(new IOException("Broken pipe"));
                }
                vistos.add("trozo");
            }

            public void aviso(String tipo, String mensaje) { vistos.add("aviso"); }

            public void error(String mensaje, boolean reintentable) { vistos.add("error"); }

            public void fin(boolean guardada, int restantes) { vistos.add("fin"); }
        };

        preguntar.responder("¿Cuántos días de vacaciones me dan?", Coleccion.REGLAMENTO, ip, seFue);

        assertThat(vistos).containsExactly("fuentes", "trozo");
        assertThat(respuestas.vecesGuardar).isZero();
        assertThat(limites.restantes(ip)).isEqualTo(9);
    }

    @Test
    void cacheReproduceLasFuentesConQueSeRedacto() throws Exception {
        preguntar("¿Cuántos días de vacaciones me dan?");
        fragmentos.orden = List.of("cst-186#0", "trigal-12#0", "cst-187#0");

        String segunda = preguntar("cuantos dias de vacaciones me dan");

        assertThat(redactor.llamadas).isEqualTo(1);
        assertThat(ids(segunda)).containsExactly("trigal-12#0", "cst-186#0");
        assertThat(segunda).contains("{\"guardada\":true,\"restantes\":9}");
    }

    @Test
    void cacheConFuentesQueYaNoExistenVuelveARedactar() throws Exception {
        respuestas.guardar(Coleccion.REGLAMENTO, Preguntar.normalizar("¿Cuántos días de vacaciones me dan?"),
                new Respuesta(List.of("borrado-1#0", "trigal-12#0"), List.of(new Trozo.Cita(0, "viejo"))));
        fragmentos.borrados = List.of("borrado-1#0");

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(redactor.llamadas).isEqualTo(1);
        assertThat(ids(cuerpo)).containsExactly("trigal-12#0", "cst-186#0");
        assertThat(cuerpo).doesNotContain("viejo");

        String otraVez = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(redactor.llamadas).isEqualTo(1);
        assertThat(otraVez).contains("\"guardada\":true");
    }

    @Test
    void sinFuentesNoLlamaALaIA() throws Exception {
        fragmentos.orden = List.of();

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("aviso", "fin");
        assertThat(cuerpo).contains("{\"tipo\":\"sin-fuentes\",\"mensaje\":\"No encontré artículos relacionados con la pregunta en los documentos cargados.\"}",
                "{\"guardada\":false,\"restantes\":10}");
        assertThat(redactor.llamadas).isZero();
    }

    @Test
    void siFallaGuardarIgualTermina() throws Exception {
        respuestas.fallarGuardar = true;

        String cuerpo = preguntar("¿Cuántos días de vacaciones me dan?");

        assertThat(eventos(cuerpo)).containsExactly("fuentes", "texto", "cita", "fin");
        assertThat(cuerpo).contains("{\"guardada\":false,\"restantes\":9}");
    }

    @Test
    void error400EsJsonAunquePidanEventStream() throws Exception {
        mvc.perform(post("/api/preguntas").accept(MediaType.TEXT_EVENT_STREAM).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"   \",\"coleccion\":\"NORMAS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Escribe una pregunta."));
    }

    @Test
    void preguntaVaciaOLarga400() throws Exception {
        mvc.perform(post("/api/preguntas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"   \",\"coleccion\":\"NORMAS\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/preguntas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"" + "a".repeat(501) + "\",\"coleccion\":\"NORMAS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").exists());
        mvc.perform(post("/api/busqueda").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"" + "a".repeat(501) + "\",\"coleccion\":\"NORMAS\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/preguntas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"hola\",\"coleccion\":\"OTRA\"}"))
                .andExpect(status().isBadRequest());
        assertThat(redactor.llamadas).isZero();
    }

    @Test
    void busquedaDevuelveLosIdsSinGastarCupo() throws Exception {
        mvc.perform(post("/api/busqueda").header("X-Forwarded-For", ip).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"vacaciones\",\"coleccion\":\"REGLAMENTO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fragmentos[0]").value("trigal-12#0"))
                .andExpect(jsonPath("$.fragmentos[1]").value("cst-186#0"));
        assertThat(limites.restantes(ip)).isEqualTo(10);
        assertThat(redactor.llamadas).isZero();
    }

    private String preguntar(String pregunta) throws Exception {
        MvcResult abierto = mvc.perform(post("/api/preguntas").header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"" + pregunta + "\",\"coleccion\":\"REGLAMENTO\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mvc.perform(asyncDispatch(abierto)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> ids(String cuerpo) {
        List<String> ids = new ArrayList<>();
        Matcher m = Pattern.compile("\"n\":\\d+,\"id\":\"([^\"]+)\"").matcher(cuerpo);
        while (m.find()) {
            ids.add(m.group(1));
        }
        return ids;
    }

    private static List<String> eventos(String cuerpo) {
        List<String> nombres = new ArrayList<>();
        Matcher m = Pattern.compile("^event:(.+)$", Pattern.MULTILINE).matcher(cuerpo);
        while (m.find()) {
            nombres.add(m.group(1).trim());
        }
        return nombres;
    }

    @TestConfiguration
    static class Dobles {
        @Bean
        RespuestasEnMemoria respuestas() {
            return new RespuestasEnMemoria();
        }

        @Bean
        RedactorDePrueba redactor() {
            return new RedactorDePrueba();
        }

        @Bean
        Limites limites() {
            return new Limites(10, 100, Clock.systemUTC());
        }

        @Bean
        FragmentosDePrueba fragmentos() {
            return new FragmentosDePrueba();
        }

        @Bean
        Preguntar preguntar(RespuestasEnMemoria respuestas, RedactorDePrueba redactor, Limites limites,
                            FragmentosDePrueba fragmentos) {
            EmbeddingsDePrueba embeddings = new EmbeddingsDePrueba();
            embeddings.disponible = false;
            return new Preguntar(new Buscador(fragmentos, embeddings), respuestas, redactor, limites);
        }
    }

    static class RespuestasEnMemoria implements Respuestas {
        final Map<String, Respuesta> guardadas = new HashMap<>();
        int vecesGuardar;
        boolean fallarGuardar;

        public Optional<Respuesta> buscar(Coleccion c, String clave) {
            return Optional.ofNullable(guardadas.get(c + "|" + clave));
        }

        public void guardar(Coleccion c, String clave, Respuesta r) {
            vecesGuardar++;
            if (fallarGuardar) {
                throw new IllegalStateException("la base no responde");
            }
            guardadas.put(c + "|" + clave, r);
        }
    }

    static class RedactorDePrueba implements Redactor {
        boolean disponible = true;
        boolean fallar;
        int llamadas;

        public void redactar(String pregunta, List<Fragmento> fuentes, Consumer<Trozo> salida) {
            llamadas++;
            salida.accept(new Trozo.Texto("Son quince días "));
            if (fallar) {
                throw new RedaccionFallida("Claude está saturado.", true);
            }
            salida.accept(new Trozo.Cita(0, "quince días hábiles"));
        }

        public boolean disponible() {
            return disponible;
        }
    }

    static class FragmentosDePrueba implements Fragmentos {
        List<String> orden = List.of();
        List<String> borrados = List.of();

        public Optional<String> huella() { return Optional.empty(); }

        public void reemplazar(List<Fragmento> fs, List<float[]> vectores, String huella) { }

        public List<String> porSignificado(float[] v, Coleccion c, int n) { return List.of(); }

        public List<String> porPalabras(String pregunta, Coleccion c, int n) {
            return orden;
        }

        public List<Fragmento> cargar(List<String> ids) {
            return ids.stream().filter(id -> !borrados.contains(id)).map(id -> {
                String art = id.substring(0, id.indexOf('#'));
                Articulo a = new Articulo(art, Coleccion.REGLAMENTO, "Norma", "12", "Vacaciones", null,
                        "Texto completo de " + art, null, true);
                return new Fragmento(id, a, 0, "Fragmento de " + art);
            }).toList();
        }
    }
}
