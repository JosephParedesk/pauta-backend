package co.pauta.consultas;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Qué tan bien encuentra la búsqueda los artículos correctos, contra el servicio desplegado (solo él tiene la llave de
 * Voyage). Una pregunta acierta si cada artículo esperado tiene algún fragmento entre los 6 que devuelve. Las preguntas
 * sin respuesta en el corpus solo se imprimen. Correr con {@code PAUTA_API_URL=https://... mvn test -Dtest=EvaluacionBusquedaTest}.
 */
@EnabledIfEnvironmentVariable(named = "PAUTA_API_URL", matches = ".+")
class EvaluacionBusquedaTest {

    @Test
    void aciertaAlMenosEl90PorCiento() throws Exception {
        ObjectMapper json = new ObjectMapper();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(60)).build();
        String base = System.getenv("PAUTA_API_URL").replaceAll("/+$", "");
        JsonNode preguntas;
        try (InputStream in = getClass().getResourceAsStream("/evaluacion.json")) {
            preguntas = json.readTree(in);
        }

        int contadas = 0;
        int aciertos = 0;
        for (JsonNode q : preguntas) {
            String pregunta = q.get("pregunta").asText();
            HttpRequest pedido = HttpRequest.newBuilder(URI.create(base + "/api/busqueda"))
                    .timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                            Map.of("pregunta", pregunta, "coleccion", q.get("coleccion").asText()))))
                    .build();
            HttpResponse<String> respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofString());
            assertThat(respuesta.statusCode()).as(pregunta).isEqualTo(200);
            List<String> ids = new ArrayList<>();
            json.readTree(respuesta.body()).get("fragmentos").forEach(id -> ids.add(id.asText()));

            List<String> esperados = new ArrayList<>();
            q.get("esperados").forEach(e -> esperados.add(e.asText()));
            if (esperados.isEmpty()) {
                System.out.printf("SIN RESPUESTA  %s%n               %s%n", pregunta, ids);
                continue;
            }
            contadas++;
            boolean acierta = esperados.stream().allMatch(e -> ids.stream().anyMatch(id -> id.startsWith(e + "#")));
            if (acierta) {
                aciertos++;
            }
            System.out.printf("%s  %s%n               esperados %s, encontrados %s%n", acierta ? "ACIERTA" : "FALLA  ",
                    pregunta, esperados, ids);
        }

        double porcentaje = 100.0 * aciertos / contadas;
        System.out.printf("Búsqueda: %d de %d (%.1f %%)%n", aciertos, contadas, porcentaje);
        assertThat(porcentaje).isGreaterThanOrEqualTo(90.0);
    }
}
