package co.pauta.consultas.application;

/** La pregunta está vacía, es demasiado larga o no dice en qué colección buscar. */
public class PreguntaNoValida extends RuntimeException {
    public PreguntaNoValida(String mensaje) {
        super(mensaje);
    }
}
