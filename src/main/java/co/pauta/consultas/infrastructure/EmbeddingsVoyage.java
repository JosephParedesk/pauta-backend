package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Embeddings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

/** Embeddings de Voyage AI por HTTP. Los lotes caben en el plan gratis (unos 8 mil tokens por petición). */
@Component
public class EmbeddingsVoyage implements Embeddings {

    static final int DIMENSION = 1024;
    static final int MAX_TEXTOS = 1000;
    static final int MAX_CARACTERES = 32_000;
    static final int MAX_INTENTOS = 5;
    static final long ESPERA_POR_DEFECTO_MS = 20_000;
    static final long MAX_ESPERA_MS = 120_000;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String urlBase;
    private final String llave;
    private final String modelo;
    private final LongConsumer dormir;

    @Autowired
    public EmbeddingsVoyage(@Value("${VOYAGE_API_KEY:}") String llave,
                            @Value("${pauta.embeddings-modelo:${PAUTA_EMBEDDINGS_MODELO:voyage-4-lite}}") String modelo) {
        this(llave, modelo, "https://api.voyageai.com", EmbeddingsVoyage::dormirDeVerdad);
    }

    /** Para las pruebas: servidor local y espera simulada. */
    public EmbeddingsVoyage(String llave, String modelo, String urlBase, LongConsumer dormir) {
        this.llave = llave == null ? "" : llave;
        this.modelo = modelo;
        this.urlBase = urlBase;
        this.dormir = dormir;
    }

    @Override
    public boolean disponible() {
        return !llave.isBlank();
    }

    @Override
    public List<float[]> pasajes(List<String> textos) {
        List<float[]> vectores = new ArrayList<>(textos.size());
        List<String> lote = new ArrayList<>();
        int caracteres = 0;
        for (String texto : textos) {
            if (!lote.isEmpty() && (lote.size() >= MAX_TEXTOS || caracteres + texto.length() > MAX_CARACTERES)) {
                vectores.addAll(pedir(lote, "document"));
                lote = new ArrayList<>();
                caracteres = 0;
            }
            lote.add(texto);
            caracteres += texto.length();
        }
        if (!lote.isEmpty()) {
            vectores.addAll(pedir(lote, "document"));
        }
        return vectores;
    }

    @Override
    public float[] pregunta(String texto) {
        return pedir(List.of(texto), "query").get(0);
    }

    @Override
    public String modelo() {
        return modelo + ":" + DIMENSION;
    }

    private List<float[]> pedir(List<String> textos, String tipo) {
        String cuerpo;
        try {
            cuerpo = json.writeValueAsString(Map.of("input", textos, "model", modelo,
                    "input_type", tipo, "output_dimension", DIMENSION));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo armar la petición a Voyage", e);
        }
        HttpRequest peticion = HttpRequest.newBuilder(URI.create(urlBase + "/v1/embeddings"))
                .header("Authorization", "Bearer " + llave)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(45))
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                .build();
        for (int intento = 1; ; intento++) {
            HttpResponse<String> respuesta = enviar(peticion);
            int estado = respuesta.statusCode();
            if (estado / 100 == 2) {
                return leer(respuesta.body(), textos.size());
            }
            if (estado == 429 && intento < MAX_INTENTOS) {
                dormir.accept(esperaMs(respuesta));
                continue;
            }
            // Ni la llave ni el cuerpo de la petición van en el mensaje.
            throw new IllegalStateException("Voyage respondió HTTP " + estado + " (intento " + intento + ")");
        }
    }

    private HttpResponse<String> enviar(HttpRequest peticion) {
        try {
            return http.send(peticion, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo llamar a Voyage: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Llamada a Voyage interrumpida", e);
        }
    }

    private static long esperaMs(HttpResponse<String> respuesta) {
        long ms = respuesta.headers().firstValue("Retry-After").map(v -> {
            try {
                return Long.parseLong(v.trim()) * 1000;
            } catch (NumberFormatException e) {
                return ESPERA_POR_DEFECTO_MS;
            }
        }).orElse(ESPERA_POR_DEFECTO_MS);
        return Math.max(0, Math.min(ms, MAX_ESPERA_MS));
    }

    private List<float[]> leer(String cuerpo, int esperados) {
        JsonNode datos;
        try {
            datos = json.readTree(cuerpo).get("data");
        } catch (IOException e) {
            throw formatoInesperado();
        }
        if (datos == null || !datos.isArray() || datos.size() != esperados) {
            throw formatoInesperado();
        }
        float[][] vectores = new float[esperados][];
        for (JsonNode dato : datos) {
            JsonNode indice = dato.get("index");
            JsonNode numeros = dato.get("embedding");
            if (indice == null || !indice.isInt() || indice.asInt() < 0 || indice.asInt() >= esperados
                    || vectores[indice.asInt()] != null
                    || numeros == null || !numeros.isArray() || numeros.size() != DIMENSION) {
                throw formatoInesperado();
            }
            float[] v = new float[DIMENSION];
            for (int i = 0; i < DIMENSION; i++) {
                if (!numeros.get(i).isNumber()) {
                    throw formatoInesperado();
                }
                v[i] = (float) numeros.get(i).asDouble();
            }
            vectores[indice.asInt()] = v;
        }
        return List.of(vectores);
    }

    private static IllegalStateException formatoInesperado() {
        return new IllegalStateException("Respuesta de Voyage con formato inesperado");
    }
    private static void dormirDeVerdad(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Espera interrumpida", e);
        }
    }
}
