package co.pauta.consultas;

import static org.assertj.core.api.Assertions.assertThat;

import co.pauta.consultas.domain.Fusion;
import java.util.List;
import org.junit.jupiter.api.Test;

class FusionTest {

    @Test
    void rrfPremiaLoQueApareceEnAmbas() {
        assertThat(Fusion.rrf(List.of(List.of("a", "b", "c"), List.of("c", "d")), 60, 3))
                .containsExactly("c", "a", "b");
    }

    @Test
    void rrfRespetaLimite() {
        assertThat(Fusion.rrf(List.of(List.of("a", "b", "c", "d")), 60, 2)).containsExactly("a", "b");
    }

    @Test
    void rrfConListaVacia() {
        assertThat(Fusion.rrf(List.of(List.of("a", "b"), List.of()), 60, 6)).containsExactly("a", "b");
    }
}
