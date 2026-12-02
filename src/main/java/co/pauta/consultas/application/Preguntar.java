package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.application.Respuestas.Respuesta;
import co.pauta.consultas.domain.Fragmento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Responde una pregunta: si está en el caché la reproduce con sus fuentes; si no, busca y, si queda cupo, la IA redacta citándolas. */
public class Preguntar {

    static final int MAX_CARACTERES = 500;
    static final String SIN_IA = "La respuesta redactada se activa cuando la IA esté configurada. Mientras tanto, estos son los artículos relevantes.";
    static final String SIN_FUENTES = "No encontré artículos relacionados con la pregunta en los documentos cargados.";
    private static final Logger log = LoggerFactory.getLogger(Preguntar.class);

    private final Buscador buscador;
    private final Respuestas respuestas;
    private final Redactor redactor;
    private final Limites limites;

    public Preguntar(Buscador buscador, Respuestas respuestas, Redactor redactor, Limites limites) {
        this.buscador = buscador;
        this.respuestas = respuestas;
        this.redactor = redactor;
        this.limites = limites;
    }

    /** Clave del caché: sin mayúsculas, tildes, signos ni espacios de más. */
    public static String normalizar(String pregunta) {
        String sinTildes = Normalizer.normalize(pregunta.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.replaceAll("[¿?¡!.,]", "").replaceAll("\\s+", " ").strip();
    }

    /** Lanza {@link PreguntaNoValida} antes de gastar nada. */
    public void validar(String pregunta, Coleccion c) {
        if (pregunta == null || pregunta.isBlank()) {
            throw new PreguntaNoValida("Escribe una pregunta.");
        }
        if (pregunta.length() > MAX_CARACTERES) {
            throw new PreguntaNoValida("La pregunta no puede pasar de " + MAX_CARACTERES + " caracteres.");
        }
        if (c == null) {
            throw new PreguntaNoValida("Elige dónde buscar: normas o reglamento.");
        }
    }

    /** Solo la búsqueda: sin IA ni cupo. */
    public List<Fragmento> buscar(String pregunta, Coleccion c) {
        validar(pregunta, c);
        return buscador.buscar(pregunta, c);
    }

    public int restantes(String visitante) {
        return limites.restantes(visitante);
    }

    public void responder(String pregunta, Coleccion c, String visitante, Salida s) {
        validar(pregunta, c);
        try {
            String clave = normalizar(pregunta);
            Optional<Respuesta> guardada = respuestas.buscar(c, clave);
            if (guardada.isPresent()) {
                // Las citas apuntan a posiciones en las fuentes con que se redactó: se reproducen esas, no una búsqueda nueva.
                List<String> ids = guardada.get().fuentes();
                List<Fragmento> originales = buscador.cargar(ids);
                if (!ids.isEmpty() && originales.size() == ids.size()) {
                    s.fuentes(originales);
                    guardada.get().trozos().forEach(s::trozo);
                    s.fin(true, limites.restantes(visitante));
                    return;
                }
                // Alguna fuente ya no existe (el corpus cambió): se redacta de nuevo.
            }

            List<Fragmento> fuentes = buscador.buscar(pregunta, c);
            if (fuentes.isEmpty()) {
                s.aviso("sin-fuentes", SIN_FUENTES);
                s.fin(false, limites.restantes(visitante));
                return;
            }
            s.fuentes(fuentes);
            if (!redactor.disponible()) {
                s.aviso("sin-ia", SIN_IA);
                s.fin(false, limites.restantes(visitante));
                return;
            }
            try {
                limites.reservar(visitante);
            } catch (LimiteAlcanzado e) {
                s.aviso("limite", e.getMessage());
                s.fin(false, limites.restantes(visitante));
                return;
            }

            List<Trozo> trozos = new ArrayList<>();
            try {
                redactor.redactar(pregunta, fuentes, t -> {
                    s.trozo(t);
                    trozos.add(t);
                });
            } catch (RedaccionFallida e) {
                limites.devolver(visitante);
                s.error(e.getMessage(), e.reintentable());
                return;
            }
            try {
                respuestas.guardar(c, clave, new Respuesta(fuentes.stream().map(Fragmento::id).toList(), trozos));
            } catch (RuntimeException e) {
                // El visitante ya tiene su respuesta completa; solo se pierde el caché.
                log.warn("No se pudo guardar la respuesta en el caché: {}", e.getMessage());
            }
            s.fin(false, limites.restantes(visitante));
        } catch (ClienteDesconectado e) {
            // Nadie recibe el resto: no se guarda una respuesta a medias. El cupo no se devuelve: la IA ya cobró.
        }
    }
}
