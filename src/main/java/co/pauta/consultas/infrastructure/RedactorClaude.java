package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.RedaccionFallida;
import co.pauta.consultas.application.Redactor;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.CitationsConfigParam;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.SearchResultBlockParam;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Redacta con Claude en streaming. Cada fragmento va como resultado de búsqueda con citas habilitadas: la API
 * devuelve citas nativas cuyo {@code searchResultIndex} es la posición del fragmento en la lista enviada.
 */
public class RedactorClaude implements Redactor {

    private static final Logger log = LoggerFactory.getLogger(RedactorClaude.class);

    static final String INSTRUCCIONES = """
            Respondes preguntas sobre normas colombianas para pequeños negocios y sobre el reglamento interno de Distribuciones El Trigal S.A.S.
            Usa solo la información de los resultados de búsqueda adjuntos y cita cada afirmación.
            Si los resultados no responden la pregunta, dilo claramente ("No encuentro eso en los documentos cargados") y no completes con conocimiento propio.
            Cuando intervengan el reglamento y la ley, distingue qué dice cada uno; si el reglamento da más que la ley, dilo.
            Responde en español, en pocas frases y sin encabezados. No des asesoría legal personalizada.
            """;

    private final AnthropicClient cliente;
    private final String modelo;

    public RedactorClaude(AnthropicClient cliente, String modelo) {
        this.cliente = cliente;
        this.modelo = modelo;
    }

    @Override
    public boolean disponible() {
        return true;
    }

    @Override
    public void redactar(String pregunta, List<Fragmento> fuentes, Consumer<Trozo> salida) {
        try (StreamResponse<RawMessageStreamEvent> eventos = cliente.messages().createStreaming(parametros(pregunta, fuentes))) {
            convertir(eventos, salida);
        } catch (AnthropicServiceException e) {
            log.warn("La API de Claude respondió {}: {}", e.statusCode(), e.getMessage());
            boolean reintentable = e.statusCode() == 429 || e.statusCode() >= 500;
            throw new RedaccionFallida(reintentable
                    ? "El servicio de IA está ocupado. Intenta de nuevo en un momento."
                    : "La IA no pudo procesar esta pregunta.", reintentable);
        } catch (AnthropicIoException e) {
            log.warn("Sin conexión con la API de Claude: {}", e.getMessage());
            throw new RedaccionFallida("No hay conexión con el servicio de IA. Intenta de nuevo en un momento.", true);
        }
    }

    MessageCreateParams parametros(String pregunta, List<Fragmento> fuentes) {
        List<ContentBlockParam> bloques = new ArrayList<>();
        for (Fragmento f : fuentes) {
            Articulo a = f.articulo();
            bloques.add(ContentBlockParam.ofSearchResult(SearchResultBlockParam.builder()
                    .source(a.coleccion() == Coleccion.REGLAMENTO ? "reglamento:" + a.id() : Objects.requireNonNullElse(a.url(), a.id()))
                    .title(a.norma() + ", art. " + a.numero())
                    .addContent(TextBlockParam.of(f.texto()))
                    .citations(CitationsConfigParam.builder().enabled(true).build())
                    .build()));
        }
        bloques.add(ContentBlockParam.ofText(pregunta));
        return MessageCreateParams.builder()
                .model(modelo)
                .maxTokens(2000L)
                .system(INSTRUCCIONES)
                .addUserMessageOfContentBlockParams(bloques)
                .build();
    }

    /** Pasa los eventos a trozos y, al terminar, revisa por qué paró. Lo que lance {@code salida} sale sin cambios. */
    static void convertir(Iterable<RawMessageStreamEvent> eventos, Consumer<Trozo> salida) {
        StopReason motivo = null;
        for (RawMessageStreamEvent evento : eventos) {
            evento.contentBlockDelta().ifPresent(d -> {
                d.delta().text().ifPresent(t -> salida.accept(new Trozo.Texto(t.text())));
                d.delta().citations().flatMap(c -> c.citation().searchResultLocation())
                        .ifPresent(c -> salida.accept(new Trozo.Cita((int) c.searchResultIndex(), c.citedText())));
            });
            if (evento.messageDelta().isPresent()) {
                motivo = evento.messageDelta().get().delta().stopReason().orElse(motivo);
            }
        }
        if (StopReason.REFUSAL.equals(motivo)) {
            throw new RedaccionFallida("La IA no quiso responder esta pregunta.", false);
        }
        if (StopReason.MAX_TOKENS.equals(motivo)) {
            throw new RedaccionFallida("La respuesta quedó incompleta.", false);
        }
    }
}
