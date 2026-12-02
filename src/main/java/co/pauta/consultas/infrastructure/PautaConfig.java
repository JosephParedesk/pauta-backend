package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Buscador;
import co.pauta.consultas.application.CargaDelCorpus;
import co.pauta.consultas.application.Corpus;
import co.pauta.consultas.application.Embeddings;
import co.pauta.consultas.application.Fragmentos;
import co.pauta.consultas.application.Limites;
import co.pauta.consultas.application.Preguntar;
import co.pauta.consultas.application.RedaccionFallida;
import co.pauta.consultas.application.Redactor;
import co.pauta.consultas.application.Respuestas;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Fragmento;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.util.List;
import java.util.function.Consumer;

/** Arma la aplicación (que no conoce Spring) con sus adaptadores. */
@Configuration
public class PautaConfig {

    @Bean
    Fragmentos fragmentos(JdbcTemplate jdbc, PlatformTransactionManager tx) {
        return new JdbcFragmentos(jdbc, tx);
    }

    @Bean
    Respuestas respuestas(JdbcTemplate jdbc) {
        return new JdbcRespuestas(jdbc);
    }

    @Bean
    Buscador buscador(Fragmentos fragmentos, Embeddings embeddings) {
        return new Buscador(fragmentos, embeddings);
    }

    @Bean
    CargaDelCorpus cargaDelCorpus(Corpus corpus, Fragmentos fragmentos, Embeddings embeddings) {
        return new CargaDelCorpus(corpus, fragmentos, embeddings);
    }

    @Bean
    Redactor redactor(@Value("${pauta.modelo:${PAUTA_MODELO:claude-opus-5-5}}") String modelo,
                      @Value("${ANTHROPIC_API_KEY:}") String clave) {
        if (clave.isBlank()) {
            // Sin clave el servidor arranca igual y no llama a la red; las preguntas fallan con un mensaje claro.
            LoggerFactory.getLogger(PautaConfig.class).warn("ANTHROPIC_API_KEY no está definida: la redacción con IA no funcionará.");
            return new Redactor() {
                @Override
                public void redactar(String pregunta, List<Fragmento> fuentes, Consumer<Trozo> salida) {
                    throw new RedaccionFallida("El servidor no tiene configurada la IA todavía.", false);
                }

                @Override
                public boolean disponible() {
                    return false;
                }
            };
        }
        return new RedactorClaude(AnthropicOkHttpClient.builder().apiKey(clave).build(), modelo);
    }

    @Bean
    Limites limites(@Value("${pauta.por-visitante}") int porVisitante, @Value("${pauta.por-dia}") int porDia) {
        return new Limites(porVisitante, porDia, Clock.systemUTC());
    }

    @Bean
    Preguntar preguntar(Buscador buscador, Respuestas respuestas, Redactor redactor, Limites limites) {
        return new Preguntar(buscador, respuestas, redactor, limites);
    }

    @Bean
    ApplicationRunner cargarCorpusAlArrancar(CargaDelCorpus carga) {
        return args -> carga.cargar();
    }
}
