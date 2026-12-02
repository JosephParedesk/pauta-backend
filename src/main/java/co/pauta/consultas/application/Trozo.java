package co.pauta.consultas.application;

/** Un pedazo de respuesta: texto libre o una cita textual de la fuente número {@code fuente}. */
public sealed interface Trozo permits Trozo.Texto, Trozo.Cita {
    record Texto(String texto) implements Trozo {
    }

    record Cita(int fuente, String citado) implements Trozo {
    }
}
