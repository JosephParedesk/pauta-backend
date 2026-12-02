package co.pauta.consultas.web;

import co.pauta.consultas.application.ClienteDesconectado;
import co.pauta.consultas.application.Preguntar;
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

import java.util.List;
import java.util.Map;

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
}
