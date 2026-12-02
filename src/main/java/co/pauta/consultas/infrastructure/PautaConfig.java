package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Buscador;
import co.pauta.consultas.application.CargaDelCorpus;
import co.pauta.consultas.application.Corpus;
import co.pauta.consultas.application.Embeddings;
import co.pauta.consultas.application.Fragmentos;
import co.pauta.consultas.application.Respuestas;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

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
    ApplicationRunner cargarCorpusAlArrancar(CargaDelCorpus carga) {
        return args -> carga.cargar();
    }
}
