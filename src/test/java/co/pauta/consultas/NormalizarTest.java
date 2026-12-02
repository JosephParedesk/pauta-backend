package co.pauta.consultas;

import co.pauta.consultas.application.Preguntar;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NormalizarTest {

    @Test
    void mismaClaveSinTildesNiSignosNiMayusculas() {
        assertThat(Preguntar.normalizar("¿Cuántos  días de VACACIONES?"))
                .isEqualTo(Preguntar.normalizar("cuantos dias de vacaciones"))
                .isEqualTo("cuantos dias de vacaciones");
    }
}
