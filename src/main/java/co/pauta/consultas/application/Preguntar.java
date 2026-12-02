package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Responde una pregunta: busca las fuentes, y si no está en el caché y queda cupo, la IA redacta citándolas. */
public class Preguntar {

    static final int MAX_CARACTERES = 500;
    static final String SIN_IA = "La respuesta redactada se activa cuando la IA esté configurada. Mientras tanto, estos son los artículos relevantes.";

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
            List<Fragmento> fuentes = buscador.buscar(pregunta, c);
            s.fuentes(fuentes);

            String clave = normalizar(pregunta);
            Optional<List<Trozo>> guardada = respuestas.buscar(c, clave);
            if (guardada.isPresent()) {
                guardada.get().forEach(s::trozo);
                s.fin(true, limites.restantes(visitante));
                return;
            }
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
            respuestas.guardar(c, clave, trozos);
            s.fin(false, limites.restantes(visitante));
        } catch (ClienteDesconectado e) {
            // Nadie recibe el resto: no se guarda una respuesta a medias. El cupo no se devuelve: la IA ya cobró.
        }
    }
}
