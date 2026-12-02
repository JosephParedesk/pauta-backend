package co.pauta.consultas.web;

import co.pauta.consultas.application.ClienteDesconectado;
import co.pauta.consultas.application.Preguntar;
import co.pauta.consultas.application.Salida;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

@RestController
public class PreguntaController {

    private static final Logger log = LoggerFactory.getLogger(PreguntaController.class);
    static final long TIMEOUT_MS = 120_000;

    private final Preguntar preguntar;

    public PreguntaController(Preguntar preguntar) {
        this.preguntar = preguntar;
    }

    public record Pedido(String pregunta, Coleccion coleccion) {
    }

    /** Fuentes, respuesta y cierre como eventos SSE: fuentes, texto, cita, aviso, error, fin. */
    @PostMapping(value = "/api/preguntas", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter preguntar(@RequestBody Pedido p, HttpServletRequest peticion) {
        preguntar.validar(p.pregunta(), p.coleccion()); // antes de abrir el stream, para responder 400
        String visitante = visitante(peticion);
        SseEmitter emisor = new SseEmitter(TIMEOUT_MS);
        Thread.startVirtualThread(() -> {
            SalidaSse salida = new SalidaSse(emisor);
            try {
                preguntar.responder(p.pregunta(), p.coleccion(), visitante, salida);
            } catch (RuntimeException e) {
                log.error("No se pudo responder la pregunta", e);
                try {
                    salida.error("No se pudo responder la pregunta. Intenta de nuevo.", true);
                } catch (ClienteDesconectado ignorada) {
                    // ya se fue
                }
            } finally {
                emisor.complete();
            }
        });
        return emisor;
    }

    /** Solo la búsqueda (sin IA ni cupo), para evaluar la recuperación contra el servicio desplegado. */
    @PostMapping("/api/busqueda")
    public Map<String, List<String>> busqueda(@RequestBody Pedido p) {
        return Map.of("fragmentos", preguntar.buscar(p.pregunta(), p.coleccion()).stream().map(Fragmento::id).toList());
    }

    @GetMapping("/api/preguntas/cupo")
    public Map<String, Integer> cupo(HttpServletRequest peticion) {
        return Map.of("restantes", preguntar.restantes(visitante(peticion)));
    }

    /**
     * Quién pide, para el cupo diario. Render pone la IP real del visitante de primera en X-Forwarded-For; sin ese
     * proxy (en local) se usa la dirección de la conexión.
     */
    static String visitante(HttpServletRequest peticion) {
        String reenviada = peticion.getHeader("X-Forwarded-For");
        if (reenviada != null && !reenviada.isBlank()) {
            return reenviada.split(",")[0].trim();
        }
        return peticion.getRemoteAddr();
    }

    /** {@code n} es la posición desde 0, la misma que usa {@code cita.fuente}. */
    record Fuente(int n, String id, Coleccion coleccion, String norma, String numero, String titulo, String nota,
                  String url, String texto, String articuloTexto) {
    }

    // Records y no Map.of: el orden de los campos del JSON queda fijo.
    record Aviso(String tipo, String mensaje) {
    }

    record Fallo(String mensaje, boolean reintentable) {
    }

    record Fin(boolean guardada, int restantes) {
    }

    private record SalidaSse(SseEmitter emisor) implements Salida {

        @Override
        public void fuentes(List<Fragmento> fs) {
            enviar("fuentes", IntStream.range(0, fs.size()).mapToObj(i -> {
                Fragmento f = fs.get(i);
                var a = f.articulo();
                return new Fuente(i, f.id(), a.coleccion(), a.norma(), a.numero(), a.titulo(), a.nota(), a.url(),
                        f.texto(), a.texto());
            }).toList());
        }

        @Override
        public void trozo(Trozo t) {
            enviar(t instanceof Trozo.Cita ? "cita" : "texto", t);
        }

        @Override
        public void aviso(String tipo, String mensaje) {
            enviar("aviso", new Aviso(tipo, mensaje));
        }

        @Override
        public void error(String mensaje, boolean reintentable) {
            enviar("error", new Fallo(mensaje, reintentable));
        }

        @Override
        public void fin(boolean guardada, int restantes) {
            enviar("fin", new Fin(guardada, restantes));
        }

        private void enviar(String evento, Object datos) {
            try {
                emisor.send(SseEmitter.event().name(evento).data(datos, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                throw new ClienteDesconectado(e);
            }
        }
    }
}
