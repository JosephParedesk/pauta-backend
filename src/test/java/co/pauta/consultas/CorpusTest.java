package co.pauta.consultas;

import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.infrastructure.LectorDeCorpus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorpusTest {

    private static final String DOCUMENTO = """
            # Norma
            fuente: https://ejemplo.gov.co
            consultado: 2026-12-02
            coleccion: normas
            laboral: si
            sigla: x

            ## Artículo 1 | Uno
            Texto.
            """;

    private final LectorDeCorpus lector = new LectorDeCorpus();
    private final List<Articulo> articulos = lector.leer();

    @Test
    void lee_todo_el_corpus() {
        assertThat(articulos).hasSizeGreaterThanOrEqualTo(150);
        assertThat(ids()).contains("cst-186", "et-468-1");
    }

    @Test
    void toda_norma_enlaza_a_su_fuente_oficial() {
        assertThat(articulos).filteredOn(a -> a.coleccion() == Coleccion.NORMAS)
                .allSatisfy(a -> assertThat(a.url()).startsWith("https://"));
    }

    @Test
    void el_reglamento_usa_la_jornada_de_42_horas() {
        assertThat(articulos).filteredOn(a -> a.coleccion() == Coleccion.REGLAMENTO)
                .anySatisfy(a -> assertThat(a.texto()).contains("42 horas"));
    }

    @Test
    void la_evaluacion_solo_espera_articulos_que_existen() throws IOException {
        JsonNode preguntas = evaluacion();
        assertThat(preguntas).hasSize(25);
        Set<String> esperados = StreamSupport.stream(preguntas.spliterator(), false)
                .flatMap(p -> StreamSupport.stream(p.get("esperados").spliterator(), false))
                .map(JsonNode::asText).collect(Collectors.toSet());
        assertThat(ids()).containsAll(esperados);
        assertThat(preguntas).filteredOn(p -> p.get("esperados").isEmpty()).hasSize(3);
        assertThat(preguntas).allSatisfy(p -> assertThat(p.get("coleccion").asText()).isIn("NORMAS", "REGLAMENTO"));
    }

    @Test
    void la_huella_es_estable() {
        assertThat(lector.huella()).hasSize(64).isEqualTo(new LectorDeCorpus().huella());
    }

    @Test
    void la_huella_no_depende_del_fin_de_linea(@TempDir Path dir) throws IOException {
        LectorDeCorpus lf = lectorCon(dir.resolve("lf"), DOCUMENTO);
        LectorDeCorpus crlf = lectorCon(dir.resolve("crlf"), DOCUMENTO.replace("\n", "\r\n"));
        assertThat(crlf.huella()).isEqualTo(lf.huella());
        assertThat(crlf.leer()).isEqualTo(lf.leer());
    }

    @Test
    void laboral_solo_acepta_si_o_no(@TempDir Path dir) throws IOException {
        LectorDeCorpus lector = lectorCon(dir, DOCUMENTO.replace("laboral: si", "laboral: sí"));
        assertThatThrownBy(lector::leer).isInstanceOf(IllegalStateException.class).hasMessageContaining("laboral");
    }

    private static LectorDeCorpus lectorCon(Path raiz, String contenido) throws IOException {
        Path archivo = raiz.resolve("corpus/normas/x.md");
        Files.createDirectories(archivo.getParent());
        Files.writeString(archivo, contenido);
        return new LectorDeCorpus(raiz.toUri() + "corpus/**/*.md");
    }

    private Set<String> ids() {
        return articulos.stream().map(Articulo::id).collect(Collectors.toSet());
    }

    private JsonNode evaluacion() throws IOException {
        try (InputStream json = getClass().getResourceAsStream("/evaluacion.json")) {
            return new ObjectMapper().readTree(json);
        }
    }
}
