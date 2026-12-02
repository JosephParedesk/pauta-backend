package co.pauta.consultas;

import co.pauta.consultas.application.Buscador;
import co.pauta.consultas.application.CargaDelCorpus;
import co.pauta.consultas.application.Corpus;
import co.pauta.consultas.application.Fragmentos;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class CargaDelCorpusTest {

    static final Articulo CORTO = new Articulo("cst-186", Coleccion.NORMAS, "Código Sustantivo del Trabajo", "186",
            "Duración", null, "Los trabajadores tienen derecho a quince días hábiles de vacaciones.", null, true);
    static final Articulo LARGO = new Articulo("trigal-1", Coleccion.REGLAMENTO, "Reglamento", "1", "Largo", null,
            ("Párrafo con bastante texto. ".repeat(30) + "\n\n").repeat(3), null, false);

    static class CorpusFijo implements Corpus {
        @Override
        public List<Articulo> leer() {
            return List.of(CORTO, LARGO);
        }

        @Override
        public String huella() {
            return "h1";
        }
    }

    static class FragmentosEnMemoria implements Fragmentos {
        String huella;
        List<Fragmento> fs = List.of();
        List<float[]> vectores;
        int reemplazos;
        List<String> porSignificado = List.of();
        List<String> porPalabras = List.of();
        boolean pidieronPorSignificado;

        @Override
        public Optional<String> huella() {
            return Optional.ofNullable(huella);
        }

        @Override
        public void reemplazar(List<Fragmento> fs, List<float[]> vectores, String huella) {
            this.fs = fs;
            this.vectores = vectores;
            this.huella = huella;
            reemplazos++;
        }

        @Override
        public List<String> porSignificado(float[] v, Coleccion c, int n) {
            pidieronPorSignificado = true;
            return porSignificado;
        }

        @Override
        public List<String> porPalabras(String pregunta, Coleccion c, int n) {
            return porPalabras;
        }

        @Override
        public List<Fragmento> cargar(List<String> ids) {
            List<Fragmento> r = new ArrayList<>();
            for (String id : ids) {
                r.add(new Fragmento(id, CORTO, 0, id));
            }
            return r;
        }
    }

    final EmbeddingsDePrueba embeddings = new EmbeddingsDePrueba();
    final FragmentosEnMemoria fragmentos = new FragmentosEnMemoria();
    final CargaDelCorpus carga = new CargaDelCorpus(new CorpusFijo(), fragmentos, embeddings);

    @Test
    void noReembebeSiLaHuellaNoCambio() {
        fragmentos.huella = "h1:prueba:1024";

        carga.cargar();

        assertThat(embeddings.pasajesEmbebidos).isZero();
        assertThat(fragmentos.reemplazos).isZero();
    }

    @Test
    void reemplazaTodoSiCambio() {
        fragmentos.huella = "viejo:prueba:1024";

        carga.cargar();

        assertThat(fragmentos.reemplazos).isEqualTo(1);
        assertThat(fragmentos.huella).isEqualTo("h1:prueba:1024");
        assertThat(fragmentos.fs).hasSizeGreaterThan(2).extracting(Fragmento::id).contains("cst-186#0", "trigal-1#1");
        assertThat(fragmentos.vectores).hasSameSizeAs(fragmentos.fs);
        assertThat(embeddings.llamadasAPasajes).isEqualTo(1);
        assertThat(embeddings.pasajesEmbebidos).isEqualTo(fragmentos.fs.size());
    }

    @Test
    void sinLlaveGuardaSinVectoresYReembebeCuandoLlegue() {
        embeddings.disponible = false;

        carga.cargar();

        assertThat(fragmentos.huella).isEqualTo("h1:sin-embeddings");
        assertThat(fragmentos.vectores).isNull();
        assertThat(embeddings.pasajesEmbebidos).isZero();

        embeddings.disponible = true;
        carga.cargar();

        assertThat(fragmentos.reemplazos).isEqualTo(2);
        assertThat(fragmentos.vectores).hasSameSizeAs(fragmentos.fs);
    }

    @Test
    void siVoyageFallaAlCargarGuardaSinVectoresYReintentaEnElProximoArranque() {
        embeddings.fallarPasajes = true;

        carga.cargar();

        assertThat(fragmentos.reemplazos).isEqualTo(1);
        assertThat(fragmentos.vectores).isNull();
        assertThat(fragmentos.huella).isEqualTo("h1:sin-embeddings");
        assertThat(fragmentos.fs).isNotEmpty();
    }

    @Test
    void buscadorFusionaAmbasListas() {
        fragmentos.porSignificado = List.of("a", "b", "c");
        fragmentos.porPalabras = List.of("c", "d");

        assertThat(new Buscador(fragmentos, embeddings).buscar("vacaciones", Coleccion.NORMAS))
                .extracting(Fragmento::id).containsExactly("c", "a", "b", "d");
    }

    @Test
    void buscadorSinLlaveUsaSoloPalabras() {
        embeddings.disponible = false;
        fragmentos.porPalabras = List.of("d");

        assertThat(new Buscador(fragmentos, embeddings).buscar("vacaciones", Coleccion.NORMAS))
                .extracting(Fragmento::id).containsExactly("d");
        assertThat(fragmentos.pidieronPorSignificado).isFalse();
    }

    @Test
    void buscadorSiVoyageFallaUsaSoloPalabras() {
        embeddings.fallarPregunta = true;
        fragmentos.porPalabras = List.of("d");

        assertThat(new Buscador(fragmentos, embeddings).buscar("vacaciones", Coleccion.NORMAS))
                .extracting(Fragmento::id).containsExactly("d");
    }
}
