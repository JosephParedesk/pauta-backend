package co.pauta.consultas;

import co.pauta.consultas.application.Respuestas.Respuesta;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmentador;
import co.pauta.consultas.domain.Fragmento;
import co.pauta.consultas.infrastructure.JdbcFragmentos;
import co.pauta.consultas.infrastructure.JdbcRespuestas;
import co.pauta.consultas.infrastructure.LectorDeCorpus;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Contra un Postgres real con pgvector (la rama «pruebas» de Neon). Carga el corpus real con embeddings de prueba. */
@EnabledIfEnvironmentVariable(named = "PAUTA_TEST_DB_URL", matches = ".+")
class JdbcIntegracionTest {

    static JdbcTemplate jdbc;
    static JdbcFragmentos fragmentos;
    static List<Fragmento> fs;
    static List<float[]> vectores;

    @BeforeAll
    static void cargarCorpus() {
        DriverManagerDataSource ds = new DriverManagerDataSource(System.getenv("PAUTA_TEST_DB_URL"));
        Flyway.configure().dataSource(ds).load().migrate();
        jdbc = new JdbcTemplate(ds);
        fragmentos = new JdbcFragmentos(jdbc, new DataSourceTransactionManager(ds));
        fs = new LectorDeCorpus().leer().stream().flatMap(a -> Fragmentador.partir(a).stream()).toList();
        vectores = new EmbeddingsDePrueba().pasajes(fs.stream().map(Fragmento::texto).toList());
        fragmentos.reemplazar(fs, vectores, "h1");
    }

    @Test
    void reemplazoAtomico() {
        List<float[]> malos = new ArrayList<>(vectores);
        malos.set(malos.size() / 2, new float[383]);

        assertThatThrownBy(() -> fragmentos.reemplazar(fs, malos, "h2")).isInstanceOf(RuntimeException.class);

        assertThat(fragmentos.huella()).contains("h1");
        assertThat(jdbc.queryForObject("select count(*) from fragmentos", Integer.class)).isEqualTo(fs.size());
    }

    @Test
    void porPalabrasEncuentraNumeroDeArticulo() {
        assertThat(fragmentos.porPalabras("qué dice el art. 186", Coleccion.NORMAS, 20)).first().isEqualTo("cst-186#0");
    }

    @Test
    void porPalabrasSinPalabrasUtiles() {
        assertThat(fragmentos.porPalabras("¿y eso qué?", Coleccion.NORMAS, 20)).isEmpty();
    }

    @Test
    void reglamentoIncluyeLeyLaboralPeroNoTributaria() {
        List<String> ids = fragmentos.porPalabras("vacaciones artículo 186 retención en la fuente", Coleccion.REGLAMENTO, 50);

        assertThat(ids).contains("cst-186#0").noneMatch(id -> id.startsWith("et-"));
    }

    @Test
    void porSignificadoOrdenaPorCercania() {
        Fragmento f = fs.stream().filter(x -> x.id().equals("cst-186#0")).findFirst().orElseThrow();

        assertThat(fragmentos.porSignificado(EmbeddingsDePrueba.vector(f.texto()), Coleccion.NORMAS, 5))
                .hasSize(5).first().isEqualTo("cst-186#0");
    }

    @Test
    void cargarConservaElOrdenYElArticulo() {
        Fragmento esperado = fs.stream().filter(x -> x.id().equals("cst-186#0")).findFirst().orElseThrow();
        List<String> ids = List.of(fs.get(5).id(), "cst-186#0", fs.get(0).id());

        List<Fragmento> cargados = fragmentos.cargar(ids);

        assertThat(cargados).extracting(Fragmento::id).containsExactlyElementsOf(ids);
        assertThat(cargados.get(1)).isEqualTo(esperado);
    }

    @Test
    void guardarDosVecesReemplaza() {
        JdbcRespuestas respuestas = new JdbcRespuestas(jdbc);
        String clave = UUID.randomUUID().toString();
        List<Trozo> trozos = List.of(new Trozo.Texto("Son quince días "), new Trozo.Cita(2, "quince (15) días hábiles"));

        Respuesta r = new Respuesta(List.of("cst-186#0", "trigal-12#0", "cst-187#0"), trozos);

        respuestas.guardar(Coleccion.NORMAS, clave, r);
        assertThat(respuestas.buscar(Coleccion.NORMAS, clave)).contains(r);

        Respuesta nueva = new Respuesta(List.of("x#0"), List.of(new Trozo.Texto("otra")));
        respuestas.guardar(Coleccion.NORMAS, clave, nueva);

        assertThat(respuestas.buscar(Coleccion.NORMAS, clave)).contains(nueva);
        assertThat(respuestas.buscar(Coleccion.REGLAMENTO, clave)).isEmpty();
    }
}
