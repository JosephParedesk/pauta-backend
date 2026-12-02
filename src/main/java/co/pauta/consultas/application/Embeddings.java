package co.pauta.consultas.application;

/** Convierte texto en vectores. Los pasajes y las preguntas se embeben distinto (así lo pide e5). */
public interface Embeddings {
    float[] pasaje(String texto);

    float[] pregunta(String texto);

    String modelo();
}
