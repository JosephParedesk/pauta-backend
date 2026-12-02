package co.pauta.consultas.application;

import java.util.List;

/** Convierte texto en vectores. Los pasajes y las preguntas se embeben distinto. */
public interface Embeddings {
    /** Falso si falta la llave del proveedor: el sistema arranca pero no puede buscar por significado. */
    boolean disponible();

    List<float[]> pasajes(List<String> textos);

    float[] pregunta(String texto);

    /** Nombre del modelo y dimensión, para saber con cuál se calculó cada vector guardado. */
    String modelo();
}
