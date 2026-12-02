package co.pauta.consultas.application;

import co.pauta.consultas.domain.Fragmento;

import java.util.List;
import java.util.function.Consumer;

/** Escribe la respuesta a una pregunta usando solo las fuentes dadas, y la entrega por trozos a medida que sale. */
public interface Redactor {
    /**
     * Las citas ({@link Trozo.Cita#fuente()}) son índices, desde 0, en {@code fuentes}. Si {@code salida} lanza una
     * excepción, se deja de redactar y la excepción sale sin cambios.
     *
     * @throws RedaccionFallida si la IA rechazó la pregunta, cortó la respuesta o no respondió. Puede llegar después
     *                          de que ya se entregaron algunos trozos a {@code salida} (por ejemplo, un error a mitad
     *                          del stream, o un rechazo o un corte que solo se conocen al final).
     */
    void redactar(String pregunta, List<Fragmento> fuentes, Consumer<Trozo> salida);

    /** Falso si falta la llave de la IA: el sistema arranca pero no puede redactar. */
    boolean disponible();
}
