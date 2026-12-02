package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;

import java.util.List;
import java.util.Optional;

/** Respuestas ya generadas, por colección y clave de la pregunta. */
public interface Respuestas {

    /**
     * {@code fuentes}: ids de los fragmentos enviados a la IA, en orden; las citas ({@link Trozo.Cita#fuente()}) son
     * posiciones en esta lista, así que se reproducen con estas fuentes y no con una búsqueda nueva.
     */
    record Respuesta(List<String> fuentes, List<Trozo> trozos) {
    }

    Optional<Respuesta> buscar(Coleccion c, String clave);

    /** Si ya hay una respuesta con esa clave, la reemplaza (la vieja pudo quedar con fuentes que ya no existen). */
    void guardar(Coleccion c, String clave, Respuesta r);
}
