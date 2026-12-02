package co.pauta.consultas.web;

import co.pauta.consultas.application.ClienteDesconectado;
import co.pauta.consultas.application.Trozo;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SalidaSseTest {

    @Test
    void fallaDeEnvioEsClienteDesconectado() {
        SalidaSse cortado = new SalidaSse(new SseEmitter() {
            @Override
            public void send(SseEventBuilder evento) throws IOException {
                throw new IOException("Broken pipe");
            }
        });
        SalidaSse completado = new SalidaSse(new SseEmitter() {
            @Override
            public void send(SseEventBuilder evento) {
                throw new IllegalStateException("ResponseBodyEmitter has already completed");
            }
        });

        assertThatThrownBy(() -> cortado.trozo(new Trozo.Texto("hola"))).isInstanceOf(ClienteDesconectado.class)
                .hasCauseInstanceOf(IOException.class);
        assertThatThrownBy(() -> completado.fin(false, 3)).isInstanceOf(ClienteDesconectado.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }
}
