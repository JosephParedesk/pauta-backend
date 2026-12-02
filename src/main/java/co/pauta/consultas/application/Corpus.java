package co.pauta.consultas.application;

import co.pauta.consultas.domain.Articulo;

import java.util.List;

/** Los documentos que Pauta consulta. La huella cambia si cambia cualquier documento: así se sabe cuándo reindexar. */
public interface Corpus {
    List<Articulo> leer();

    String huella();
}
