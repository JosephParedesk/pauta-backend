package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Corpus;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee los documentos markdown bajo {@code classpath:corpus}. Cada archivo trae un encabezado
 * ({@code # Nombre}, {@code fuente:}, {@code consultado:}, {@code coleccion:}, {@code laboral:}, {@code sigla:})
 * y luego artículos {@code ## Artículo N | Título}, con líneas opcionales {@code fuente:} (enlace propio del artículo)
 * y {@code nota:} antes del texto.
 */
@Component
public class LectorDeCorpus implements Corpus {

    private final String patron;
    private static final Pattern ENCABEZADO = Pattern.compile("Artículo (\\S+)(?: \\|(.*))?");

    private record Documento(String ruta, byte[] contenido) {
    }

    public LectorDeCorpus() {
        this("classpath:corpus/**/*.md");
    }

    /** Para pruebas: cualquier patrón de recursos de Spring cuyas rutas contengan {@code corpus/}. */
    public LectorDeCorpus(String patron) {
        this.patron = patron;
    }

    @Override
    public List<Articulo> leer() {
        List<Articulo> articulos = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Documento documento : documentos()) {
            for (Articulo articulo : articulos(documento)) {
                if (!ids.add(articulo.id())) {
                    throw new IllegalStateException("Artículo repetido " + articulo.id() + " en " + documento.ruta());
                }
                articulos.add(articulo);
            }
        }
        return articulos;
    }

    /** SHA-256 de la ruta y el contenido de cada archivo, en orden de ruta. Ignora CRLF/LF: Git en Windows cambia los fines de línea. */
    @Override
    public String huella() {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (Documento documento : documentos()) {
                sha.update(documento.ruta().getBytes(StandardCharsets.UTF_8));
                sha.update((byte) 0);
                sha.update(texto(documento).getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Documento> documentos() {
        try {
            List<Documento> documentos = new ArrayList<>();
            for (Resource recurso : new PathMatchingResourcePatternResolver().getResources(patron)) {
                String url = recurso.getURL().toString();
                try (InputStream entrada = recurso.getInputStream()) {
                    documentos.add(new Documento(url.substring(url.lastIndexOf("corpus/")), entrada.readAllBytes()));
                }
            }
            documentos.sort(Comparator.comparing(Documento::ruta));
            if (documentos.isEmpty()) {
                throw new IllegalStateException("No hay documentos en " + patron);
            }
            return documentos;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Articulo> articulos(Documento documento) {
        String[] bloques = texto(documento).split("(?m)^## ");
        Map<String, String> cabecera = campos(bloques[0].lines().toList(), documento.ruta());
        String norma = requerido(cabecera, "#", documento.ruta());
        String fuente = requerido(cabecera, "fuente", documento.ruta());
        String sigla = requerido(cabecera, "sigla", documento.ruta());
        Coleccion coleccion = Coleccion.valueOf(requerido(cabecera, "coleccion", documento.ruta()).toUpperCase(Locale.ROOT));
        boolean laboral = switch (requerido(cabecera, "laboral", documento.ruta())) {
            case "si" -> true;
            case "no" -> false;
            default -> throw new IllegalStateException("«laboral:» debe ser si o no en " + documento.ruta());
        };

        List<Articulo> articulos = new ArrayList<>();
        for (int i = 1; i < bloques.length; i++) {
            List<String> lineas = bloques[i].lines().toList();
            Matcher encabezado = ENCABEZADO.matcher(lineas.get(0).strip());
            if (!encabezado.matches()) {
                throw new IllegalStateException("Encabezado inválido en " + documento.ruta() + ": " + lineas.get(0));
            }
            String numero = encabezado.group(1);
            String titulo = encabezado.group(2) == null ? "" : encabezado.group(2).strip();
            int j = 1;
            String url = fuente;
            String nota = null;
            for (; j < lineas.size(); j++) {
                if (lineas.get(j).startsWith("fuente: ")) {
                    url = lineas.get(j).substring(8).strip();
                } else if (lineas.get(j).startsWith("nota: ")) {
                    nota = lineas.get(j).substring(6).strip();
                } else {
                    break;
                }
            }
            String texto = String.join("\n", lineas.subList(j, lineas.size())).strip();
            if (texto.isEmpty()) {
                throw new IllegalStateException("Artículo sin texto en " + documento.ruta() + ": " + numero);
            }
            articulos.add(new Articulo(sigla + "-" + numero.toLowerCase(Locale.ROOT), coleccion, norma, numero, titulo,
                    nota, texto, url.startsWith("http") ? url : null, laboral));
        }
        return articulos;
    }

    private static String texto(Documento documento) {
        return new String(documento.contenido(), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static Map<String, String> campos(List<String> lineas, String ruta) {
        Map<String, String> campos = new HashMap<>();
        for (String linea : lineas) {
            if (linea.startsWith("# ")) {
                campos.put("#", linea.substring(2).strip());
            } else if (linea.contains(": ")) {
                campos.put(linea.substring(0, linea.indexOf(": ")).strip(), linea.substring(linea.indexOf(": ") + 2).strip());
            } else if (!linea.isBlank()) {
                throw new IllegalStateException("Línea inesperada en el encabezado de " + ruta + ": " + linea);
            }
        }
        return campos;
    }

    private static String requerido(Map<String, String> campos, String clave, String ruta) {
        String valor = campos.get(clave);
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("Falta «" + clave + ":» en " + ruta);
        }
        return valor;
    }
}
