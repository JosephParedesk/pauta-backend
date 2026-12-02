package co.pauta.consultas.application;

import co.pauta.consultas.domain.Fragmentador;
import co.pauta.consultas.domain.Fragmento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Indexa el corpus al arrancar si cambió. La huella incluye el modelo de embeddings (o «sin-embeddings»):
 * cambiar de modelo, o poner la llave de Voyage después, vuelve a indexar.
 */
public class CargaDelCorpus {

    private static final Logger log = LoggerFactory.getLogger(CargaDelCorpus.class);

    private final Corpus corpus;
    private final Fragmentos fragmentos;
    private final Embeddings embeddings;

    public CargaDelCorpus(Corpus corpus, Fragmentos fragmentos, Embeddings embeddings) {
        this.corpus = corpus;
        this.fragmentos = fragmentos;
        this.embeddings = embeddings;
    }

    public void cargar() {
        String huella = corpus.huella() + ":" + (embeddings.disponible() ? embeddings.modelo() : "sin-embeddings");
        if (fragmentos.huella().filter(huella::equals).isPresent()) {
            log.info("Corpus sin cambios ({})", huella);
            return;
        }
        long inicio = System.nanoTime();
        List<Fragmento> fs = corpus.leer().stream().flatMap(a -> Fragmentador.partir(a).stream()).toList();
        List<float[]> vectores = embeddings.disponible()
                ? embeddings.pasajes(fs.stream().map(Fragmento::texto).toList())
                : null;
        fragmentos.reemplazar(fs, vectores, huella);
        log.info("Corpus cargado: {} fragmentos en {} ms ({})", fs.size(), (System.nanoTime() - inicio) / 1_000_000, huella);
    }
}
