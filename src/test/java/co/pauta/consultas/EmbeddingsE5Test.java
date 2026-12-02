package co.pauta.consultas;

import co.pauta.consultas.infrastructure.EmbeddingsE5;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddingsE5Test {

    static EmbeddingsE5 embeddings;

    @BeforeAll
    static void cargar() throws Exception {
        Path dir = Path.of(System.getProperty("pauta.modelo-dir", "modelo"));
        if (!Files.exists(dir.resolve("model_quantized.onnx"))) {
            throw new IllegalStateException("Falta el modelo en " + dir.toAbsolutePath() + ": corre `bash bajar-modelo.sh`");
        }
        embeddings = new EmbeddingsE5(dir.toString());
    }

    @Test
    void dimension() {
        assertEquals(384, embeddings.pasaje("hola").length);
    }

    @Test
    void cercania() {
        float[] pregunta = embeddings.pregunta("¿cuántos días de vacaciones me dan?");
        float[] vacaciones = embeddings.pasaje("Artículo 186. Duración. Los trabajadores que hubieren prestado sus servicios durante un año tienen derecho a quince días hábiles consecutivos de vacaciones remuneradas.");
        float[] iva = embeddings.pasaje("Artículo 468. Tarifa general del impuesto sobre las ventas. La tarifa general del impuesto sobre las ventas es del diecinueve por ciento (19%).");
        assertTrue(coseno(pregunta, vacaciones) > coseno(pregunta, iva));
    }

    private static double coseno(float[] a, float[] b) {
        double punto = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            punto += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return punto / Math.sqrt(na * nb);
    }
}
