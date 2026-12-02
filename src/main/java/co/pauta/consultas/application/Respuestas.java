package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;

import java.util.List;
import java.util.Optional;

/** Respuestas ya generadas, por colección y clave de la pregunta. */
public interface Respuestas {
    Optional<List<Trozo>> buscar(Coleccion c, String clave);

    /** Si ya hay una respuesta con esa clave, la conserva. */
    void guardar(Coleccion c, String clave, List<Trozo> trozos);
}
