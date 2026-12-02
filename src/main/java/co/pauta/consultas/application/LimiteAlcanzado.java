package co.pauta.consultas.application;

public class LimiteAlcanzado extends RuntimeException {
    public LimiteAlcanzado(String mensaje) {
        super(mensaje);
    }
}
