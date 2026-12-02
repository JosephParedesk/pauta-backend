package co.pauta.consultas.application;

import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import co.pauta.consultas.domain.Fusion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** Búsqueda híbrida: por significado (vectores) y por palabras, fusionadas con RRF. Sin embeddings, solo palabras. */
public class Buscador {

    private static final Logger log = LoggerFactory.getLogger(Buscador.class);
    static final int CANDIDATOS = 20;
    static final int K = 60;
    static final int LIMITE = 6;

    private final Fragmentos fragmentos;
    private final Embeddings embeddings;

    public Buscador(Fragmentos fragmentos, Embeddings embeddings) {
        this.fragmentos = fragmentos;
        this.embeddings = embeddings;
    }

    public List<Fragmento> buscar(String pregunta, Coleccion c) {
        float[] v = null;
        if (embeddings.disponible()) {
            try {
                v = embeddings.pregunta(pregunta);
            } catch (RuntimeException e) {
                // Solo el mensaje de EmbeddingsVoyage: no lleva la llave ni el cuerpo.
                log.warn("Voyage falló, busco solo por palabras: {}", e.getMessage());
            }
        }
        List<String> porSignificado = v == null ? List.of() : fragmentos.porSignificado(v, c, CANDIDATOS);
        List<String> porPalabras = fragmentos.porPalabras(pregunta, c, CANDIDATOS);
        return fragmentos.cargar(Fusion.rrf(List.of(porSignificado, porPalabras), K, LIMITE));
    }

    /** Los fragmentos en el orden de {@code ids}; omite los que ya no existen. */
    public List<Fragmento> cargar(List<String> ids) {
        return fragmentos.cargar(ids);
    }
}
