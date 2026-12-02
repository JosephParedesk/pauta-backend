package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;

import java.util.List;
import java.util.Optional;

/** Dónde viven los fragmentos indexados y la huella del corpus con que se indexaron. */
public interface Fragmentos {
    Optional<String> huella();

    /** Borra todo, inserta {@code fs} y guarda la huella, en una sola transacción. {@code vectores} es null si no hay embeddings. */
    void reemplazar(List<Fragmento> fs, List<float[]> vectores, String huella);

    /** Ids por distancia coseno ascendente; ignora los fragmentos sin vector. */
    List<String> porSignificado(float[] v, Coleccion c, int n);

    /** Ids por rango de texto completo en español (palabras combinadas con O). Vacía si no queda ninguna palabra útil. */
    List<String> porPalabras(String pregunta, Coleccion c, int n);

    /** Los fragmentos en el orden de {@code ids}. */
    List<Fragmento> cargar(List<String> ids);
}
