package co.pauta.consultas.application;

/** El visitante cerró la conexión: ya no hay a quién entregarle la respuesta. */
public class ClienteDesconectado extends RuntimeException {
    public ClienteDesconectado(Throwable causa) {
        super(causa);
    }
}
