package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.RedaccionFallida;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.SseException;
import com.anthropic.models.messages.CitationsSearchResultLocation;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageDeltaUsage;
import com.anthropic.models.messages.RawContentBlockDelta;
import com.anthropic.models.messages.RawContentBlockDeltaEvent;
import com.anthropic.models.messages.RawMessageDeltaEvent;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.SearchResultBlockParam;
import com.anthropic.models.messages.StopReason;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sin red ni llave: se revisan los parámetros armados y se alimentan eventos construidos con el SDK. */
class RedactorClaudeTest {

    static final Articulo LEY = new Articulo("cst-186", Coleccion.NORMAS, "Código Sustantivo del Trabajo", "186",
            "Duración", null, "Quince días hábiles de vacaciones.", "https://ejemplo.gov.co/cst#186", true);
    static final Articulo REGLAMENTO = new Articulo("trigal-12", Coleccion.REGLAMENTO, "Reglamento interno", "12",
            "Vacaciones", null, "Veinte días hábiles.", null, false);

    final RedactorClaude redactor = new RedactorClaude(null, "claude-opus-5-5");

    @Test
    void armaUnBloquePorFuenteConCitas() {
        List<Fragmento> fuentes = IntStream.range(0, 6)
                .mapToObj(i -> new Fragmento("x#" + i, i % 2 == 0 ? LEY : REGLAMENTO, i, "texto " + i)).toList();

        MessageCreateParams params = redactor.parametros("¿Cuántos días de vacaciones?", fuentes);

        assertThat(params.system().orElseThrow().asString()).isEqualTo(RedactorClaude.INSTRUCCIONES);
        assertThat(params.model().asString()).isEqualTo("claude-opus-5-5");
        assertThat(params.thinking()).isEmpty();
        List<ContentBlockParam> bloques = params.messages().get(0).content().asContentBlockParams();
        assertThat(bloques).hasSize(7);
        for (int i = 0; i < 6; i++) {
            SearchResultBlockParam r = bloques.get(i).asSearchResult();
            assertThat(r.citations().orElseThrow().enabled()).contains(true);
            assertThat(r.content()).singleElement().extracting(t -> t.text()).isEqualTo("texto " + i);
        }
        SearchResultBlockParam ley = bloques.get(0).asSearchResult();
        assertThat(ley.source()).isEqualTo("https://ejemplo.gov.co/cst#186");
        assertThat(ley.title()).isEqualTo("Código Sustantivo del Trabajo, art. 186");
        assertThat(bloques.get(1).asSearchResult().source()).isEqualTo("reglamento:trigal-12");
        assertThat(bloques.get(6).asText().text()).isEqualTo("¿Cuántos días de vacaciones?");
    }

    @Test
    void convierteDeltaDeCitaEnTrozo() {
        List<Trozo> trozos = new ArrayList<>();
        RedactorClaude.convertir(List.of(
                delta(RawContentBlockDelta.ofText("Son ")),
                delta(RawContentBlockDelta.ofCitations(CitationsSearchResultLocation.builder()
                        .citedText("quince días hábiles").searchResultIndex(2).source("s").title("t")
                        .startBlockIndex(0).endBlockIndex(0).build())),
                fin(StopReason.END_TURN)), trozos::add);

        assertThat(trozos).containsExactly(new Trozo.Texto("Son "), new Trozo.Cita(2, "quince días hábiles"));
    }

    @Test
    void refusalEsError() {
        assertThatThrownBy(() -> RedactorClaude.convertir(List.of(fin(StopReason.REFUSAL)), t -> { }))
                .isInstanceOfSatisfying(RedaccionFallida.class, e -> {
                    assertThat(e.getMessage()).isEqualTo("La IA no quiso responder esta pregunta.");
                    assertThat(e.reintentable()).isFalse();
                });
    }

    @Test
    void maxTokensEsError() {
        assertThatThrownBy(() -> RedactorClaude.convertir(List.of(fin(StopReason.MAX_TOKENS)), t -> { }))
                .isInstanceOf(RedaccionFallida.class).hasMessage("La respuesta quedó incompleta.");
    }

    @Test
    void siLaSalidaFallaLaExcepcionPasaSinCambios() {
        IllegalStateException corte = new IllegalStateException("cliente se fue");
        List<RawMessageStreamEvent> eventos = List.of(delta(RawContentBlockDelta.ofText("a")),
                delta(RawContentBlockDelta.ofText("b")), fin(StopReason.END_TURN));
        List<Trozo> vistos = new ArrayList<>();

        assertThatThrownBy(() -> RedactorClaude.convertir(eventos, t -> {
            vistos.add(t);
            throw corte;
        })).isSameAs(corte);
        assertThat(vistos).hasSize(1);
    }

    @Test
    void errorAMitadDelStreamEsReintentable() {
        // Así llega un overloaded_error cuando el stream ya empezó: SseException con estado HTTP 200.
        SseException sse = SseException.builder().statusCode(200).headers(Headers.builder().build())
                .body(JsonValue.from(Map.of("type", "error",
                        "error", Map.of("type", "overloaded_error", "message", "Overloaded"))))
                .build();
        List<Trozo> vistos = new ArrayList<>();
        Iterable<RawMessageStreamEvent> eventos = () -> new Iterator<>() {
            boolean primero = true;

            @Override
            public boolean hasNext() {
                return true;
            }

            @Override
            public RawMessageStreamEvent next() {
                if (primero) {
                    primero = false;
                    return delta(RawContentBlockDelta.ofText("Hola"));
                }
                throw sse;
            }
        };

        assertThatThrownBy(() -> RedactorClaude.conErroresTraducidos(() -> RedactorClaude.convertir(eventos, vistos::add)))
                .isInstanceOfSatisfying(RedaccionFallida.class, e -> assertThat(e.reintentable()).isTrue());
        assertThat(vistos).containsExactly(new Trozo.Texto("Hola"));
    }

    @Test
    void otrosErroresDelSdkTambienSeTraducen() {
        assertThatThrownBy(() -> RedactorClaude.conErroresTraducidos(() -> {
            throw new AnthropicInvalidDataException("json raro", null);
        })).isInstanceOfSatisfying(RedaccionFallida.class, e -> assertThat(e.reintentable()).isFalse());
        assertThatThrownBy(() -> RedactorClaude.conErroresTraducidos(() -> {
            throw new AnthropicRetryableException("reintentos agotados", null);
        })).isInstanceOfSatisfying(RedaccionFallida.class, e -> assertThat(e.reintentable()).isTrue());
    }

    @Test
    void sinLlaveElRedactorNoEstaDisponible() {
        assertThat(new PautaConfig().redactor("claude-opus-5-5", "").disponible()).isFalse();
        assertThatThrownBy(() -> new PautaConfig().redactor("claude-opus-5-5", " ").redactar("p", List.of(), t -> { }))
                .isInstanceOf(RedaccionFallida.class);
    }

    static RawMessageStreamEvent delta(RawContentBlockDelta d) {
        return RawMessageStreamEvent.ofContentBlockDelta(RawContentBlockDeltaEvent.builder().index(0).delta(d).build());
    }

    static RawMessageStreamEvent fin(StopReason motivo) {
        return RawMessageStreamEvent.ofMessageDelta(RawMessageDeltaEvent.builder()
                .delta(RawMessageDeltaEvent.Delta.builder().stopReason(motivo).stopSequence(Optional.empty())
                        .container(Optional.empty()).stopDetails(Optional.empty()).build())
                .usage(MessageDeltaUsage.builder().inputTokens(1).outputTokens(1)
                        .cacheCreationInputTokens(0).cacheReadInputTokens(0).serverToolUse(Optional.empty())
                        .outputTokensDetails(Optional.empty()).build())
                .build());
    }
}
