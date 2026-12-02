package co.pauta.consultas.application;

import co.pauta.consultas.domain.Fragmento;

import java.util.List;

/** A dónde va la respuesta mientras se arma. Si el visitante se fue, cualquier método lanza {@link ClienteDesconectado}. */
public interface Salida {
    void fuentes(List<Fragmento> fs);

    void trozo(Trozo t);

    /** {@code tipo} es {@code "sin-ia"} o {@code "limite"}. */
    void aviso(String tipo, String mensaje);

    void error(String mensaje, boolean reintentable);

    void fin(boolean guardada, int restantes);
}
