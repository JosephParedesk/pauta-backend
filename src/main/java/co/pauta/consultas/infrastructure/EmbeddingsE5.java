package co.pauta.consultas.infrastructure;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import co.pauta.consultas.application.Embeddings;
import dev.langchain4j.model.embedding.onnx.AbstractInProcessEmbeddingModel;
import dev.langchain4j.model.embedding.onnx.OnnxBertBiEncoder;
import dev.langchain4j.model.embedding.onnx.PoolingMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** multilingual-e5-small cuantizado, corriendo local. e5 pide los prefijos «passage: » y «query: ». */
@Component
public class EmbeddingsE5 implements Embeddings {

    private final AbstractInProcessEmbeddingModel modelo;

    public EmbeddingsE5(@Value("${pauta.modelo-dir:modelo}") String directorio) throws OrtException, IOException {
        Path dir = Path.of(directorio);
        OrtEnvironment entorno = OrtEnvironment.getEnvironment();
        // Opciones para gastar poca memoria en el plan gratis de Render: un hilo y sin arenas ni patrones de memoria.
        var opciones = new OrtSession.SessionOptions();
        opciones.setIntraOpNumThreads(1);
        opciones.setInterOpNumThreads(1);
        opciones.setCPUArenaAllocator(false);
        opciones.setMemoryPatternOptimization(false);
        opciones.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT);
        OrtSession sesion = entorno.createSession(dir.resolve("model_quantized.onnx").toString(), opciones);
        OnnxBertBiEncoder codificador;
        try (InputStream tokenizador = Files.newInputStream(dir.resolve("tokenizer.json"))) {
            codificador = new OnnxBertBiEncoder(entorno, sesion, tokenizador, PoolingMode.MEAN);
        }
        this.modelo = new AbstractInProcessEmbeddingModel(Runnable::run) {
            @Override
            protected OnnxBertBiEncoder model() {
                return codificador;
            }
        };
    }

    @Override
    public float[] pasaje(String texto) {
        return vector("passage: " + texto);
    }

    @Override
    public float[] pregunta(String texto) {
        return vector("query: " + texto);
    }

    @Override
    public String modelo() {
        return "multilingual-e5-small-q";
    }

    private float[] vector(String texto) {
        return modelo.embed(texto).content().vector();
    }
}
