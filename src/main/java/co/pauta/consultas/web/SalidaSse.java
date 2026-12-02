package co.pauta.consultas.web;

import co.pauta.consultas.application.ClienteDesconectado;
import co.pauta.consultas.application.Salida;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.stream.IntStream;

/** La salida de una pregunta como eventos SSE. Si el visitante se fue, lanza {@link ClienteDesconectado}. */
record SalidaSse(SseEmitter emisor) implements Salida {

    /** {@code n} es la posición desde 0, la misma que usa {@code cita.fuente}. */
    record Fuente(int n, String id, Coleccion coleccion, String norma, String numero, String titulo, String nota,
                  String url, String texto, String articuloTexto) {
    }

    // Records y no Map.of: el orden de los campos del JSON queda fijo.
    record Aviso(String tipo, String mensaje) {
    }

    record Fallo(String mensaje, boolean reintentable) {
    }

    record Fin(boolean guardada, int restantes) {
    }

    @Override
    public void fuentes(List<Fragmento> fs) {
        enviar("fuentes", IntStream.range(0, fs.size()).mapToObj(i -> {
            Fragmento f = fs.get(i);
            var a = f.articulo();
            return new Fuente(i, f.id(), a.coleccion(), a.norma(), a.numero(), a.titulo(), a.nota(), a.url(),
                    f.texto(), a.texto());
        }).toList());
    }

    @Override
    public void trozo(Trozo t) {
        enviar(t instanceof Trozo.Cita ? "cita" : "texto", t);
    }

    @Override
    public void aviso(String tipo, String mensaje) {
        enviar("aviso", new Aviso(tipo, mensaje));
    }

    @Override
    public void error(String mensaje, boolean reintentable) {
        enviar("error", new Fallo(mensaje, reintentable));
    }

    @Override
    public void fin(boolean guardada, int restantes) {
        enviar("fin", new Fin(guardada, restantes));
    }

    private void enviar(String evento, Object datos) {
        try {
            emisor.send(SseEmitter.event().name(evento).data(datos, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            throw new ClienteDesconectado(e);
        }
    }
}
