package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Embeddings;
import dev.langchain4j.model.embedding.onnx.OnnxEmbeddingModel;
import dev.langchain4j.model.embedding.onnx.PoolingMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/** multilingual-e5-small cuantizado, corriendo local. e5 pide los prefijos «passage: » y «query: ». */
@Component
public class EmbeddingsE5 implements Embeddings {

    private final OnnxEmbeddingModel modelo;

    public EmbeddingsE5(@Value("${pauta.modelo-dir:modelo}") String directorio) {
        Path dir = Path.of(directorio);
        this.modelo = new OnnxEmbeddingModel(dir.resolve("model_quantized.onnx").toString(),
                dir.resolve("tokenizer.json").toString(), PoolingMode.MEAN);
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
