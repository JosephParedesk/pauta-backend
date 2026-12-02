package co.pauta.consultas.application;

/** El redactor no pudo terminar la respuesta (rechazo, respuesta cortada, servicio caído). */
public class RedaccionFallida extends RuntimeException {
    private final boolean reintentable;

    public RedaccionFallida(String mensaje, boolean reintentable) {
        super(mensaje);
        this.reintentable = reintentable;
    }

    /** true si el problema es del servicio (saturado, caído) y vale la pena volver a intentar. */
    public boolean reintentable() {
        return reintentable;
    }
}
