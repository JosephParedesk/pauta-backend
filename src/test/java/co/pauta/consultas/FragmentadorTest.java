package co.pauta.consultas;

import static org.assertj.core.api.Assertions.assertThat;

import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmentador;
import co.pauta.consultas.domain.Fragmento;
import java.util.List;
import org.junit.jupiter.api.Test;

class FragmentadorTest {

    private static final String ENC = "CST, artículo 1. Titulo\n";

    private Articulo art(String texto) {
        return new Articulo("cst-1", Coleccion.NORMAS, "CST", "1", "Titulo", null, texto, null, true);
    }

    @Test
    void cortoUnSoloFragmento() {
        List<Fragmento> f = Fragmentador.partir(art("Hola mundo."));
        assertThat(f).hasSize(1);
        assertThat(f.get(0).id()).isEqualTo("cst-1#0");
        assertThat(f.get(0).parte()).isZero();
        assertThat(f.get(0).texto()).isEqualTo(ENC + "Hola mundo.");
    }

    @Test
    void largoSeParteYRepiteEncabezado() {
        String p = "x".repeat(700);
        List<Fragmento> f = Fragmentador.partir(art(p + "\n\n" + p + "\n\n" + p));
        assertThat(f).hasSize(3);
        assertThat(f).allSatisfy(fr -> {
            assertThat(fr.texto()).startsWith(ENC);
            assertThat(fr.texto().length()).isLessThanOrEqualTo(1200);
        });
        assertThat(f.get(2).id()).isEqualTo("cst-1#2");
    }

    @Test
    void parrafoGiganteSeCortaEnPunto() {
        String frase = "Esta es una frase de prueba. ";
        String gigante = frase.repeat(100).trim();
        List<Fragmento> f = Fragmentador.partir(art(gigante));
        assertThat(f.size()).isGreaterThan(1);
        assertThat(f).allSatisfy(fr -> {
            assertThat(fr.texto()).startsWith(ENC);
            assertThat(fr.texto().length()).isLessThanOrEqualTo(1200);
            assertThat(fr.texto()).endsWith(".");
        });
    }

    @Test
    void crlfSeParteComoLf() {
        String p = "x".repeat(700);
        List<Fragmento> lf = Fragmentador.partir(art(p + "\n\n" + p + "\n\n" + p));
        List<Fragmento> crlf = Fragmentador.partir(art(p + "\r\n\r\n" + p + "\r\n \t\r\n" + p));
        assertThat(crlf).hasSize(3);
        assertThat(crlf).extracting(Fragmento::texto).isEqualTo(lf.stream().map(Fragmento::texto).toList());
    }

    @Test
    void exactamente1200UnSoloFragmento() {
        List<Fragmento> f = Fragmentador.partir(art("y".repeat(1200 - ENC.length())));
        assertThat(f).hasSize(1);
        assertThat(f.get(0).texto()).hasSize(1200);
    }

    @Test
    void gigantesSinPuntoNoPierdeContenido() {
        String t = "z".repeat(3000);
        List<Fragmento> f = Fragmentador.partir(art(t));
        assertThat(f).allSatisfy(fr -> assertThat(fr.texto().length()).isLessThanOrEqualTo(1200));
        String junto = f.stream().map(fr -> fr.texto().substring(ENC.length())).reduce("", String::concat);
        assertThat(junto).isEqualTo(t);
    }

    @Test
    void encabezadoSinEspacioLanza() {
        Articulo a = new Articulo("n-1", Coleccion.NORMAS, "N".repeat(1300), "1", "T", null, "t", null, true);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> Fragmentador.partir(a));
    }
}
